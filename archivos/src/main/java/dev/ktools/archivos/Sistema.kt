package dev.ktools.archivos

import android.Manifest
import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.media.MediaScannerConnection
import android.media.ThumbnailUtils
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.storage.StorageManager
import android.provider.MediaStore
import android.provider.Settings
import android.util.LruCache
import android.util.Size
import android.webkit.MimeTypeMap
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.FileProvider
import androidx.core.graphics.drawable.toBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import java.util.Collections
import java.io.ByteArrayOutputStream
import java.io.File

object Permisos {
    fun hay(contexto: Context) = if (Build.VERSION.SDK_INT >= 30) Environment.isExternalStorageManager()
    else contexto.checkSelfPermission(Manifest.permission.WRITE_EXTERNAL_STORAGE) == PackageManager.PERMISSION_GRANTED

    fun pantallaDelSistema(contexto: Context): Intent {
        val paquete = Uri.fromParts("package", contexto.packageName, null)
        return if (Build.VERSION.SDK_INT >= 30) Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION, paquete)
        else Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, paquete)
    }
}

/** Una memoria: la interna, una tarjeta SD o un USB. */
data class Volumen(val nombre: String, val raiz: String, val total: Long, val libre: Long, val extraible: Boolean) {
    companion object {
        fun todos(contexto: Context): List<Volumen> {
            val interna = Environment.getExternalStorageDirectory()
            val gestor = contexto.getSystemService(StorageManager::class.java)
            val lista = mutableListOf(crear(contexto.getString(R.string.memoria_interna), interna, false))
            val otras = if (Build.VERSION.SDK_INT >= 30) {
                gestor.storageVolumes.filter { it.isRemovable && it.state == Environment.MEDIA_MOUNTED }
                    .mapNotNull { v -> v.directory?.let { it to v.getDescription(contexto) } }
            } else {
                contexto.getExternalFilesDirs(null).filterNotNull().map { File(it.path.substringBefore("/Android/")) }.filter { it != interna }
                    .map { it to (gestor.getStorageVolume(it)?.getDescription(contexto) ?: it.name) }
            }
            otras.forEach { (raiz, nombre) -> lista += crear(nombre, raiz, true) }
            return lista
        }

        private fun crear(nombre: String, raiz: File, extraible: Boolean) = Volumen(nombre, raiz.path, raiz.totalSpace, raiz.usableSpace, extraible)
    }
}

enum class Vista { LISTA, COMPACTA, CUADRICULA }

/** Cómo se recorren los archivos: con las dos interfaces y un botón para cambiar, o solo con una. */
enum class Exploracion { MIXTA, PUNTOS, CLASICA }

/** Preferencias. Se guardan solo en el teléfono. */
class Ajustes(contexto: Context) {
    private val p: SharedPreferences = contexto.applicationContext.getSharedPreferences("ajustes", Context.MODE_PRIVATE)

    var vista by mutableStateOf(Vista.entries.firstOrNull { it.name == p.getString("vista", null) } ?: Vista.LISTA)
        private set
    var ocultos by mutableStateOf(p.getBoolean("ocultos", false))
        private set
    var dosPaneles by mutableStateOf(p.getBoolean("paneles", true))
        private set
    var bloqueo by mutableStateOf(p.getBoolean("bloqueo", false))
        private set
    var sinUbicacion by mutableStateOf(p.getBoolean("sin_ubicacion", true))
        private set
    /** Entrar en Android/data y Android/obb con Shizuku. */
    var privado by mutableStateOf(p.getBoolean("privado", false))
        private set
    /** Dónde están las carpetas cifradas que se crearon o abrieron. */
    var cifradas by mutableStateOf(p.getStringSet("cifradas", null).orEmpty().toSet())
        private set
    var diasPapelera by mutableIntStateOf(p.getInt("papelera", 30))
        private set
    var favoritos by mutableStateOf(p.getStringSet("favoritos", null).orEmpty().toSet())
        private set
    var exploracion by mutableStateOf(Exploracion.entries.firstOrNull { it.name == p.getString("exploracion", null) } ?: Exploracion.MIXTA)
        private set
    /** Con la exploración mixta, cuál de las dos se ve ahora. */
    private var campoAhora by mutableStateOf(p.getBoolean("campo", true))
    val enCampo get() = exploracion == Exploracion.PUNTOS || (exploracion == Exploracion.MIXTA && campoAhora)
    /** La papelera del campo: un muro o un agujero. */
    var agujero by mutableStateOf(p.getBoolean("agujero", false))
        private set
    var vibracion by mutableStateOf(p.getBoolean("vibracion", true))
        private set
    /** Al borrar para siempre, olvidar también miniaturas, favoritos y copias. */
    var sinRastro by mutableStateOf(p.getBoolean("sin_rastro", true))
        private set
    var ordenCampo by mutableStateOf(Orden.entries.firstOrNull { it.name == p.getString("orden_campo", null) } ?: Orden.FECHA)
        private set
    /** Carpetas creadas desde el campo: se ven en él aunque estén vacías. */
    var carpetasCampo by mutableStateOf(p.getStringSet("carpetas_campo", null).orEmpty().toSet())
        private set
    /** El tema de un paquete aparte, si se eligió. null: el de la app. */
    var temaPaquete by mutableStateOf(p.getString("tema_paquete", null))
        private set
    private var orden by mutableStateOf(p.getString("orden", null) ?: "NOMBRE")
    private var porCarpeta by mutableStateOf(p.getStringSet("orden_carpetas", null).orEmpty().associate { it.substringAfter('|') to it.substringBefore('|') })

    fun explorar(e: Exploracion) { exploracion = e; p.edit().putString("exploracion", e.name).apply() }
    fun verCampo(si: Boolean) { campoAhora = si; p.edit().putBoolean("campo", si).apply() }
    fun usarAgujero(si: Boolean) { agujero = si; p.edit().putBoolean("agujero", si).apply() }
    fun vibrar(si: Boolean) { vibracion = si; p.edit().putBoolean("vibracion", si).apply() }
    fun borrarSinRastro(si: Boolean) { sinRastro = si; p.edit().putBoolean("sin_rastro", si).apply() }
    fun ordenarCampo(o: Orden) { ordenCampo = o; p.edit().putString("orden_campo", o.name).apply() }
    fun recordarCampo(rutas: Set<String>) { carpetasCampo = rutas; p.edit().putStringSet("carpetas_campo", rutas).apply() }
    fun usarTemaPaquete(id: String?) { temaPaquete = id; p.edit().putString("tema_paquete", id).apply() }

    /** Cada gesto se enseña dos veces, al usar su botón. true si toca enseñarlo. */
    fun toca(gesto: String): Boolean {
        val veces = p.getInt("gesto_$gesto", 0)
        if (veces < 2) p.edit().putInt("gesto_$gesto", veces + 1).apply()
        return veces < 2
    }

    /** Quita de los ajustes cualquier mención a estas rutas. */
    fun olvidar(rutas: Set<String>) {
        if (favoritos.any { it in rutas }) cambiarFavoritos(favoritos - rutas)
        if (cifradas.any { it in rutas }) recordarCifradas(cifradas - rutas)
        if (carpetasCampo.any { it in rutas }) recordarCampo(carpetasCampo - rutas)
        if (porCarpeta.keys.any { it in rutas }) guardarCarpetas(porCarpeta - rutas)
    }

    fun usar(v: Vista) { vista = v; p.edit().putString("vista", v.name).apply() }
    fun mostrarOcultos(si: Boolean) { ocultos = si; p.edit().putBoolean("ocultos", si).apply() }
    fun usarDosPaneles(si: Boolean) { dosPaneles = si; p.edit().putBoolean("paneles", si).apply() }
    fun bloquear(si: Boolean) { bloqueo = si; p.edit().putBoolean("bloqueo", si).apply() }
    fun quitarUbicacion(si: Boolean) { sinUbicacion = si; p.edit().putBoolean("sin_ubicacion", si).apply() }
    fun usarPrivado(si: Boolean) { privado = si; p.edit().putBoolean("privado", si).apply() }
    fun recordarCifradas(rutas: Set<String>) { cifradas = rutas; p.edit().putStringSet("cifradas", rutas).apply() }
    fun caducarEn(dias: Int) { diasPapelera = dias; p.edit().putInt("papelera", dias).apply() }

    fun cambiarFavoritos(nuevos: Set<String>) {
        favoritos = nuevos
        p.edit().putStringSet("favoritos", nuevos).apply()
    }

    fun tieneOrdenPropio(ruta: String?) = ruta != null && ruta in porCarpeta

    /** El orden y si va al revés. */
    fun ordenDe(ruta: String?): Pair<Orden, Boolean> {
        val texto = porCarpeta[ruta] ?: orden
        return (Orden.entries.firstOrNull { it.name == texto.removeSuffix("-") } ?: Orden.NOMBRE) to texto.endsWith("-")
    }

    fun ordenar(ruta: String?, o: Orden, alReves: Boolean) {
        val texto = o.name + if (alReves) "-" else ""
        if (tieneOrdenPropio(ruta)) {
            guardarCarpetas(porCarpeta + (ruta!! to texto))
        } else {
            orden = texto
            p.edit().putString("orden", texto).apply()
        }
    }

    fun alternarOrdenPropio(ruta: String) {
        guardarCarpetas(if (ruta in porCarpeta) porCarpeta - ruta else porCarpeta + (ruta to orden))
    }

    private fun guardarCarpetas(nuevas: Map<String, String>) {
        porCarpeta = nuevas
        p.edit().putStringSet("orden_carpetas", nuevas.map { "${it.value}|${it.key}" }.toSet()).apply()
    }
}

object Abrir {
    fun mime(nombre: String): String = when (val e = extension(nombre)) {
        "apk" -> "application/vnd.android.package-archive"
        "md", "log", "ini", "conf", "yaml", "yml" -> "text/plain"
        else -> MimeTypeMap.getSingleton().getMimeTypeFromExtension(e) ?: "application/octet-stream"
    }

    private fun uri(contexto: Context, f: File): Uri = FileProvider.getUriForFile(contexto, "${contexto.packageName}.compartir", f)

    /** Devuelve false si ninguna app sabe abrirlo. */
    fun con(contexto: Context, f: File, tipo: String = mime(f.name), elegir: Boolean = false): Boolean = try {
        val ver = Intent(Intent.ACTION_VIEW).setDataAndType(uri(contexto, f), tipo).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        contexto.startActivity(if (elegir) Intent.createChooser(ver, null) else ver)
        true
    } catch (e: ActivityNotFoundException) {
        false
    } catch (e: IllegalArgumentException) {
        false
    }

    /** Un archivo de otra app o de una carpeta cifrada. */
    fun documento(contexto: Context, uri: Uri, tipo: String): Boolean =
        runCatching { contexto.startActivity(Intent(Intent.ACTION_VIEW).setDataAndType(uri, tipo).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)) }.isSuccess

    fun compartir(contexto: Context, archivos: List<File>): Boolean {
        val uris = try {
            ArrayList(archivos.map { uri(contexto, it) })
        } catch (e: IllegalArgumentException) {
            return false
        }
        val tipos = archivos.map { mime(it.name) }.toSet()
        val tipo = tipos.singleOrNull() ?: tipos.map { it.substringBefore('/') }.toSet().singleOrNull()?.let { "$it/*" } ?: "*/*"
        val envio = if (uris.size == 1) Intent(Intent.ACTION_SEND).putExtra(Intent.EXTRA_STREAM, uris[0])
        else Intent(Intent.ACTION_SEND_MULTIPLE).putParcelableArrayListExtra(Intent.EXTRA_STREAM, uris)
        envio.setType(tipo).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        envio.clipData = ClipData.newRawUri(null, uris[0]).apply { uris.drop(1).forEach { addItem(ClipData.Item(it)) } }
        return runCatching { contexto.startActivity(Intent.createChooser(envio, null)) }.isSuccess
    }

    /** Avisa a Android para que la galería y las demás apps vean los cambios. */
    fun avisarCambios(contexto: Context, rutas: List<File>) {
        val todas = ArrayList<String>()
        for (f in rutas) {
            if (f.isDirectory) runCatching { Motor.recorrer(f) { h, _ -> if (todas.size < 3000) todas += h.path } } else todas += f.path
        }
        if (todas.isNotEmpty()) MediaScannerConnection.scanFile(contexto.applicationContext, todas.toTypedArray(), null, null)
    }
}

/** Las coordenadas de un video tal como las lee Android, o null. */
fun lugarDeVideo(f: File): String? {
    val lector = MediaMetadataRetriever()
    return try {
        lector.setDataSource(f.path)
        lector.extractMetadata(MediaMetadataRetriever.METADATA_KEY_LOCATION)?.trimEnd('/')
    } catch (e: RuntimeException) {
        null
    } finally {
        lector.release()
    }
}

/** Cuántas cosas tiene una carpeta y si es de las cifradas. Se recuerda para no leerla otra vez al pasar por la lista. */
object Interiores {
    class Interior(val hijos: Int?, val cifrada: Boolean)

    // La fecha de una carpeta cambia cuando se le agrega o quita algo.
    private val memoria = LruCache<String, Interior>(3000)
    private fun clave(e: Entrada) = "${e.fecha}|${e.ruta}"

    fun olvidar(rutas: Set<String>) = memoria.snapshot().keys.filter { it.substringAfter('|') in rutas }.forEach { memoria.remove(it) }
    fun guardado(e: Entrada): Interior? = if (e.esCarpeta) memoria.get(clave(e)) else null

    suspend fun leer(e: Entrada): Interior = guardado(e) ?: withContext(Dispatchers.IO) {
        Interior(e.archivo.list()?.count { !it.startsWith(".") }, Boveda.es(e.archivo)).also { memoria.put(clave(e), it) }
    }
}

object Miniaturas {
    private val memoria = object : LruCache<String, Bitmap>((Runtime.getRuntime().maxMemory() / 8).toInt()) {
        override fun sizeOf(clave: String, b: Bitmap) = b.byteCount
    }
    private val turnos = Semaphore(4)
    private const val LADO = 256

    fun tiene(e: Entrada) = e.tipo == Tipo.IMAGEN || e.tipo == Tipo.VIDEO || (e.tipo == Tipo.APK && extension(e.nombre) == "apk") ||
        (e.tipo == Tipo.AUDIO && Build.VERSION.SDK_INT >= 29)
    private fun clave(e: Entrada) = "${e.ruta}|${e.fecha}|${e.tamano}"
    fun guardada(e: Entrada): Bitmap? = memoria.get(clave(e))
    fun olvidar(rutas: Set<String>) = memoria.snapshot().keys.filter { it.substringBeforeLast('|').substringBeforeLast('|') in rutas }.forEach { memoria.remove(it) }

    /** Las canciones sin carátula y lo que no se pudo leer: no se vuelve a intentar. */
    private val sin = Collections.synchronizedSet(HashSet<String>())

    suspend fun cargar(contexto: Context, e: Entrada): Bitmap? = guardada(e) ?: if (clave(e) in sin) null else withContext(Dispatchers.IO) {
        turnos.withPermit { crear(contexto, e) }.also { b ->
            if (b != null) memoria.put(clave(e), b) else { if (sin.size > 5000) sin.clear(); sin += clave(e) }
        }
    }

    private fun crear(contexto: Context, e: Entrada): Bitmap? = try {
        when (e.tipo) {
            Tipo.IMAGEN -> imagen(e.archivo)
            Tipo.VIDEO -> video(e.archivo)
            Tipo.AUDIO -> if (Build.VERSION.SDK_INT >= 29) ThumbnailUtils.createAudioThumbnail(e.archivo, Size(LADO, LADO), null) else null
            else -> icono(contexto, e.ruta)
        }
    } catch (x: Exception) {
        null
    } catch (x: OutOfMemoryError) {
        null
    }

    /** Para guardarla cifrada junto a su archivo. Vacía si no tiene. */
    fun enJpeg(contexto: Context, f: File): ByteArray {
        val e = Entrada.de(f)
        val b = (if (e.tipo == Tipo.IMAGEN || e.tipo == Tipo.VIDEO) guardada(e) ?: crear(contexto, e) else null) ?: return ByteArray(0)
        return ByteArrayOutputStream().also { b.compress(Bitmap.CompressFormat.JPEG, 80, it) }.toByteArray()
    }

    private fun imagen(f: File): Bitmap? {
        if (Build.VERSION.SDK_INT >= 29) return ThumbnailUtils.createImageThumbnail(f, Size(LADO, LADO), null)
        val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(f.path, o)
        o.inSampleSize = Integer.highestOneBit((minOf(o.outWidth, o.outHeight) / LADO).coerceAtLeast(1))
        o.inJustDecodeBounds = false
        return BitmapFactory.decodeFile(f.path, o)
    }

    @Suppress("DEPRECATION") // es la forma que ofrece Android 9 y anteriores
    private fun video(f: File): Bitmap? = if (Build.VERSION.SDK_INT >= 29) ThumbnailUtils.createVideoThumbnail(f, Size(LADO, LADO), null)
    else ThumbnailUtils.createVideoThumbnail(f.path, MediaStore.Video.Thumbnails.MINI_KIND)

    private fun icono(contexto: Context, ruta: String): Bitmap? {
        val info = contexto.packageManager.getPackageArchiveInfo(ruta, 0)?.applicationInfo ?: return null
        info.sourceDir = ruta
        info.publicSourceDir = ruta
        return info.loadIcon(contexto.packageManager).toBitmap(144, 144)
    }
}
