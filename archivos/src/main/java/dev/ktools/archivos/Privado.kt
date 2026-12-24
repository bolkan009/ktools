package dev.ktools.archivos

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.content.pm.PackageManager
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.CancellationSignal
import android.os.IBinder
import android.os.ParcelFileDescriptor
import android.os.RemoteException
import android.provider.DocumentsContract
import android.provider.DocumentsContract.Document
import android.provider.DocumentsContract.Root
import android.provider.DocumentsProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import rikka.shizuku.Shizuku
import java.io.File
import java.io.FileNotFoundException
import java.io.IOException
import java.util.concurrent.CompletableFuture
import java.util.concurrent.TimeUnit

/**
 * Entrar en Android/data y Android/obb, que Android 11 cerró a todas las apps. Shizuku, otra app que la persona instala y pone en marcha,
 * presta para ello los permisos que tiene un ordenador conectado por USB. Está apagado mientras no se active en Ajustes.
 */
object Privado {
    enum class Estado { FALTA, PARADO, SIN_PERMISO, LISTO }

    const val SHIZUKU = "moe.shizuku.privileged.api"
    private const val PEDIDO = 41
    val RAICES = listOf("Android/data", "Android/obb")
    val hayFalta get() = Build.VERSION.SDK_INT >= 30

    var estado by mutableStateOf(Estado.FALTA)
        private set
    private var iniciado = false

    /** Desde aquí se sigue si Shizuku arranca, se para o da permiso. */
    fun iniciar(contexto: Context) {
        val app = contexto.applicationContext
        if (!iniciado) {
            iniciado = true
            Shizuku.addBinderReceivedListenerSticky { mirar(app) }
            Shizuku.addBinderDeadListener { mirar(app) }
            Shizuku.addRequestPermissionResultListener { _, _ -> mirar(app) }
        }
        mirar(app)
    }

    private fun mirar(app: Context) {
        estado = try {
            when {
                !Shizuku.pingBinder() || Shizuku.isPreV11() -> if (instalado(app)) Estado.PARADO else Estado.FALTA
                Shizuku.checkSelfPermission() != PackageManager.PERMISSION_GRANTED -> Estado.SIN_PERMISO
                else -> Estado.LISTO
            }
        } catch (e: RuntimeException) {
            Estado.PARADO // se paró justo ahora
        }
    }

    private fun instalado(app: Context) = try {
        app.packageManager.getPackageInfo(SHIZUKU, 0)
        true
    } catch (e: PackageManager.NameNotFoundException) {
        false
    }

    /** Lo que toca hacer para que funcione, según [estado]. */
    fun avanzar(contexto: Context): Boolean = runCatching {
        when (estado) {
            Estado.FALTA -> contexto.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://shizuku.rikka.app/download/")))
            Estado.PARADO -> contexto.startActivity(contexto.packageManager.getLaunchIntentForPackage(SHIZUKU)!!)
            Estado.SIN_PERMISO -> {
                // Tras rechazarlo para siempre, solo se puede cambiar dentro de Shizuku.
                if (Shizuku.shouldShowRequestPermissionRationale()) contexto.startActivity(contexto.packageManager.getLaunchIntentForPackage(SHIZUKU)!!)
                else Shizuku.requestPermission(PEDIDO)
            }
            Estado.LISTO -> {}
        }
    }.isSuccess

    fun arbol(contexto: Context, raiz: String): Uri = DocumentsContract.buildTreeDocumentUri("${contexto.packageName}.privado", raiz)

    fun es(arbol: Uri) = arbol.authority.orEmpty().endsWith(".archivos.privado")

    // --- El servicio que corre con los permisos de Shizuku ---

    private var conexion: CompletableFuture<IPrivado>? = null

    @Synchronized
    private fun conectar(contexto: Context): CompletableFuture<IPrivado> {
        conexion?.let { if (!it.isCompletedExceptionally && (!it.isDone || it.get().asBinder().isBinderAlive)) return it }
        val promesa = CompletableFuture<IPrivado>()
        conexion = promesa
        try {
            if (!Shizuku.pingBinder() || Shizuku.checkSelfPermission() != PackageManager.PERMISSION_GRANTED) throw IOException("Shizuku no está listo")
            val datos = contexto.packageManager.getPackageInfo(contexto.packageName, 0)
            val servicio = Shizuku.UserServiceArgs(ComponentName(contexto.packageName, ServicioPrivado::class.java.name))
                .daemon(false).processNameSuffix("privado").version(datos.versionCode)
            Shizuku.bindUserService(servicio, object : ServiceConnection {
                override fun onServiceConnected(nombre: ComponentName, binder: IBinder?) {
                    if (binder != null) promesa.complete(IPrivado.Stub.asInterface(binder)) else promesa.completeExceptionally(IOException("Sin servicio"))
                }

                override fun onServiceDisconnected(nombre: ComponentName) = olvidar(promesa)
            })
        } catch (e: Exception) {
            promesa.completeExceptionally(e)
        }
        return promesa
    }

    @Synchronized
    private fun olvidar(cual: CompletableFuture<IPrivado>) { if (conexion === cual) conexion = null }

    /** Espera a la respuesta: no llamar desde el hilo de la pantalla. */
    fun <T> pedir(contexto: Context, accion: (IPrivado) -> T): T {
        repeat(2) { vez ->
            val c = conectar(contexto)
            try {
                return accion(c.get(15, TimeUnit.SECONDS))
            } catch (e: RemoteException) {
                olvidar(c) // Shizuku se reinició: se intenta una vez más
                if (vez == 1) throw IOException(e)
            } catch (e: Exception) {
                if (e is java.util.concurrent.ExecutionException || e is java.util.concurrent.TimeoutException) {
                    olvidar(c)
                    throw IOException(e)
                }
                throw e
            }
        }
        throw IOException()
    }
}

/** Lo crea Shizuku en otro proceso, con sus permisos. Solo acepta rutas dentro de Android/data y Android/obb. */
class ServicioPrivado : IPrivado.Stub() {
    private fun archivo(ruta: String): File {
        val f = File(ruta)
        if (!RUTA.matches(ruta) || f.normalize().path != ruta) throw SecurityException("Fuera de lugar")
        return f
    }

    /** Las dos carpetas principales no se tocan. */
    private fun cambiable(ruta: String) = archivo(ruta).also { if (it.parentFile!!.name == "Android") throw SecurityException("Fuera de lugar") }

    private fun empaquetar(lista: List<File>) = Bundle().apply {
        putStringArray("nombres", Array(lista.size) { lista[it].name })
        putBooleanArray("carpetas", BooleanArray(lista.size) { lista[it].isDirectory })
        putLongArray("tamanos", LongArray(lista.size) { lista[it].length() })
        putLongArray("fechas", LongArray(lista.size) { lista[it].lastModified() })
    }

    override fun dato(ruta: String): Bundle? = archivo(ruta).takeIf { it.exists() }?.let { empaquetar(listOf(it)) }

    override fun listar(ruta: String, desde: Int): Bundle? {
        val todos = archivo(ruta).listFiles() ?: return null
        todos.sortBy { it.name }
        return empaquetar(todos.drop(desde).take(TROZO)).apply { putInt("total", todos.size) }
    }

    override fun abrir(ruta: String, modo: String): ParcelFileDescriptor? = try {
        ParcelFileDescriptor.open(if (modo == "r") archivo(ruta) else cambiable(ruta), ParcelFileDescriptor.parseMode(modo))
    } catch (e: IOException) {
        null
    }

    override fun crear(ruta: String, carpeta: Boolean) = try {
        cambiable(ruta).let { if (carpeta) it.mkdir() else it.createNewFile() }
    } catch (e: IOException) {
        false
    }

    override fun renombrar(ruta: String, otra: String): Boolean {
        val b = cambiable(otra)
        return !b.exists() && cambiable(ruta).renameTo(b)
    }

    override fun borrar(ruta: String) = cambiable(ruta).deleteRecursively()

    override fun destroy() = System.exit(0)

    private companion object {
        const val TROZO = 500
        val RUTA = Regex("/storage/emulated/\\d+/Android/(data|obb)(/.*)?", RegexOption.DOT_MATCHES_ALL)
    }
}

/**
 * Ofrece esas carpetas a esta misma app como si fueran las de otra, y así sirve la misma pantalla de las ubicaciones. No aparece en el
 * selector de Android. Las demás apps solo ven el archivo que la persona abre con ellas.
 */
class ProveedorPrivado : DocumentsProvider() {
    private val raiz by lazy { android.os.Environment.getExternalStorageDirectory().path }

    override fun onCreate() = true

    private fun ruta(id: String): String {
        if (Privado.RAICES.none { id == it || id.startsWith("$it/") }) throw FileNotFoundException(id)
        return "$raiz/$id"
    }

    private fun <T> pedir(accion: (IPrivado) -> T): T {
        if (!context!!.getSharedPreferences("ajustes", Context.MODE_PRIVATE).getBoolean("privado", false)) throw FileNotFoundException("Apagado")
        return try {
            Privado.pedir(context!!, accion)
        } catch (e: IOException) {
            throw FileNotFoundException(e.toString())
        }
    }

    private fun MatrixCursor.poner(ids: List<String>, b: Bundle) {
        val carpetas = b.getBooleanArray("carpetas")!!
        val tamanos = b.getLongArray("tamanos")!!
        val fechas = b.getLongArray("fechas")!!
        ids.forEachIndexed { i, id ->
            val fija = id in Privado.RAICES
            newRow().add(Document.COLUMN_DOCUMENT_ID, id)
                .add(Document.COLUMN_DISPLAY_NAME, if (fija) id else id.substringAfterLast('/'))
                .add(Document.COLUMN_MIME_TYPE, if (carpetas[i]) Document.MIME_TYPE_DIR else Abrir.mime(id.substringAfterLast('/')))
                .add(Document.COLUMN_SIZE, if (carpetas[i]) null else tamanos[i])
                .add(Document.COLUMN_LAST_MODIFIED, fechas[i])
                .add(
                    Document.COLUMN_FLAGS,
                    (if (carpetas[i]) Document.FLAG_DIR_SUPPORTS_CREATE else Document.FLAG_SUPPORTS_WRITE) or
                        if (fija) 0 else Document.FLAG_SUPPORTS_DELETE or Document.FLAG_SUPPORTS_RENAME,
                )
        }
    }

    override fun queryRoots(columnas: Array<out String>?): Cursor = MatrixCursor(columnas ?: arrayOf(Root.COLUMN_ROOT_ID))

    override fun queryDocument(id: String, columnas: Array<out String>?): Cursor {
        val b = pedir { it.dato(ruta(id)) } ?: throw FileNotFoundException(id)
        return MatrixCursor(columnas ?: COLUMNAS).apply { poner(listOf(id), b) }
    }

    override fun queryChildDocuments(padre: String, columnas: Array<out String>?, orden: String?): Cursor {
        val c = MatrixCursor(columnas ?: COLUMNAS)
        var desde = 0
        while (true) {
            val b = pedir { it.listar(ruta(padre), desde) } ?: throw FileNotFoundException(padre)
            val nombres = b.getStringArray("nombres")!!
            c.poner(nombres.map { "$padre/$it" }, b)
            desde += nombres.size
            if (nombres.isEmpty() || desde >= b.getInt("total")) return c
        }
    }

    override fun isChildDocument(padre: String, id: String) = id.startsWith("$padre/")

    override fun openDocument(id: String, modo: String, senal: CancellationSignal?): ParcelFileDescriptor =
        pedir { it.abrir(ruta(id), if (modo == "w") "wt" else modo) } ?: throw FileNotFoundException(id)

    override fun createDocument(padre: String, mime: String, nombre: String): String {
        val id = "$padre/$nombre"
        if (!Motor.nombreValido(nombre) || !pedir { it.crear(ruta(id), mime == Document.MIME_TYPE_DIR) }) throw FileNotFoundException(id)
        return id
    }

    override fun renameDocument(id: String, nombre: String): String {
        val otro = "${id.substringBeforeLast('/')}/$nombre"
        if (!Motor.nombreValido(nombre) || !pedir { it.renombrar(ruta(id), ruta(otro)) }) throw FileNotFoundException(id)
        return otro
    }

    override fun deleteDocument(id: String) {
        if (!pedir { it.borrar(ruta(id)) }) throw FileNotFoundException(id)
    }

    private companion object {
        val COLUMNAS = arrayOf(
            Document.COLUMN_DOCUMENT_ID, Document.COLUMN_DISPLAY_NAME, Document.COLUMN_MIME_TYPE, Document.COLUMN_SIZE,
            Document.COLUMN_LAST_MODIFIED, Document.COLUMN_FLAGS,
        )
    }
}
