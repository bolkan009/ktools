package dev.ktools.red

import android.content.Context
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import android.os.Bundle
import android.os.CancellationSignal
import android.os.Handler
import android.os.HandlerThread
import android.os.ParcelFileDescriptor
import android.os.ProxyFileDescriptorCallback
import android.os.storage.StorageManager
import android.provider.DocumentsContract
import android.provider.DocumentsContract.Document
import android.provider.DocumentsContract.Root
import android.provider.DocumentsProvider
import android.system.ErrnoException
import android.system.OsConstants
import android.webkit.MimeTypeMap
import java.io.ByteArrayInputStream
import java.io.FileNotFoundException
import java.io.IOException
import java.util.concurrent.CompletableFuture
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

/** Ofrece los servidores a las apps que la persona elija, mediante el sistema de Android. Cada documento es "conexión:/ruta". */
class Proveedor : DocumentsProvider() {
    /** Lo que se está enviando. Quien quiera leerlo espera a que termine. */
    private val enviando = ConcurrentHashMap<String, CompletableFuture<Unit>>()

    override fun onCreate() = true

    private fun partir(doc: String): Pair<String, String> {
        val id = doc.substringBefore(':')
        val ruta = doc.substringAfter(':', "")
        if (!ruta.startsWith("/") || ruta.split('/').any { it == ".." || it == "." }) throw FileNotFoundException(doc)
        return id to ruta
    }

    private fun <T> pedir(id: String, accion: (Servidor) -> T): T = try {
        Sesiones.usar(context!!, id, accion = accion)
    } catch (e: ErrorRed) {
        throw FileNotFoundException(explicar(context!!, e))
    }

    private fun MatrixCursor.poner(doc: String, f: Ficha, raiz: Boolean) {
        newRow().add(Document.COLUMN_DOCUMENT_ID, doc).add(Document.COLUMN_DISPLAY_NAME, f.nombre)
            .add(Document.COLUMN_MIME_TYPE, if (f.esCarpeta) Document.MIME_TYPE_DIR else mime(f.nombre))
            .add(Document.COLUMN_SIZE, if (f.esCarpeta) null else f.tamano)
            .add(Document.COLUMN_LAST_MODIFIED, f.fecha.takeIf { it > 0 })
            .add(
                Document.COLUMN_FLAGS,
                (if (f.esCarpeta) Document.FLAG_DIR_SUPPORTS_CREATE else Document.FLAG_SUPPORTS_WRITE) or
                    if (raiz) 0 else Document.FLAG_SUPPORTS_DELETE or Document.FLAG_SUPPORTS_RENAME,
            )
    }

    override fun queryRoots(columnas: Array<out String>?): Cursor = MatrixCursor(columnas ?: RAICES).apply {
        for (c in Conexiones(context!!).todas()) {
            newRow().add(Root.COLUMN_ROOT_ID, c.id).add(Root.COLUMN_DOCUMENT_ID, raizDe(c.id)).add(Root.COLUMN_TITLE, c.nombre)
                .add(Root.COLUMN_SUMMARY, c.datos.host).add(Root.COLUMN_ICON, R.mipmap.ic_launcher)
                .add(Root.COLUMN_FLAGS, Root.FLAG_SUPPORTS_CREATE or Root.FLAG_SUPPORTS_IS_CHILD)
        }
    }

    override fun queryDocument(doc: String, columnas: Array<out String>?): Cursor {
        val (id, ruta) = partir(doc)
        // La raíz se sabe sin conectar: así se ve en las listas aunque el servidor esté apagado.
        if (ruta == "/") {
            val c = Conexiones(context!!).una(id) ?: throw FileNotFoundException(doc)
            return MatrixCursor(columnas ?: COLUMNAS).apply { poner(doc, Ficha(c.nombre, true, 0, 0), true) }
        }
        esperar(doc)
        val f = pedir(id) { it.ficha(ruta) } ?: throw FileNotFoundException(doc)
        return MatrixCursor(columnas ?: COLUMNAS).apply { poner(doc, f, false) }
    }

    override fun queryChildDocuments(padre: String, columnas: Array<out String>?, orden: String?): Cursor {
        val (id, ruta) = partir(padre)
        val r = MatrixCursor(columnas ?: COLUMNAS)
        r.setNotificationUri(context!!.contentResolver, hijosDe(padre))
        try {
            Sesiones.usar(context!!, id) { it.listar(ruta) }.forEach { if (!it.nombre.endsWith(PROVISIONAL)) r.poner(id + ":" + unir(ruta, it.nombre), it, false) }
        } catch (e: ErrorRed) {
            r.extras = Bundle().apply { putString(DocumentsContract.EXTRA_ERROR, explicar(context!!, e)) }
        }
        return r
    }

    override fun isChildDocument(padre: String, doc: String) = doc.startsWith(padre.trimEnd('/') + "/")

    private fun esperar(doc: String) {
        try {
            enviando[doc]?.get(15, TimeUnit.MINUTES)
        } catch (e: Exception) {
            throw FileNotFoundException("No se pudo guardar: ${e.cause?.message ?: e}")
        }
    }

    override fun openDocument(doc: String, modo: String, senal: CancellationSignal?): ParcelFileDescriptor {
        val (id, ruta) = partir(doc)
        esperar(doc)
        return when (modo) {
            "r" -> leer(id, ruta)
            "w", "wt" -> escribir(doc, id, ruta)
            else -> throw FileNotFoundException("Solo se puede leer o reemplazar entero")
        }
    }

    private fun leer(id: String, ruta: String): ParcelFileDescriptor {
        val l = try {
            Sesiones.abrir(context!!, id, ruta)
        } catch (e: ErrorRed) {
            throw FileNotFoundException(explicar(context!!, e))
        }
        val hilo = HandlerThread("leer").apply { start() }
        try {
            return context!!.getSystemService(StorageManager::class.java).openProxyFileDescriptor(
                ParcelFileDescriptor.MODE_READ_ONLY,
                object : ProxyFileDescriptorCallback() {
                    override fun onGetSize() = l.tamano
                    override fun onRead(pos: Long, cuantos: Int, destino: ByteArray): Int {
                        try {
                            var n = 0
                            while (n < cuantos) {
                                val k = l.leer(pos + n, destino, n, cuantos - n)
                                if (k < 0) break
                                n += k
                            }
                            return n
                        } catch (e: Exception) {
                            throw ErrnoException("onRead", OsConstants.EIO)
                        }
                    }

                    override fun onRelease() {
                        l.close()
                        hilo.quitSafely()
                    }
                },
                Handler(hilo.looper),
            )
        } catch (e: IOException) {
            l.close()
            hilo.quitSafely()
            throw FileNotFoundException(e.message)
        }
    }

    /** Se envía con un nombre provisional y solo reemplaza al anterior cuando ha llegado entero. */
    private fun escribir(doc: String, id: String, ruta: String): ParcelFileDescriptor {
        pedir(id) { it.ficha(padreDe(ruta)) } // si no hay conexión, mejor saberlo antes de empezar
        val (lee, escribe) = ParcelFileDescriptor.createReliablePipe()
        val fin = CompletableFuture<Unit>()
        enviando[doc] = fin
        Thread({
            val parte = unir(padreDe(ruta), "." + nombreDe(ruta) + PROVISIONAL)
            try {
                ParcelFileDescriptor.AutoCloseInputStream(lee).use { entrada ->
                    // Si la otra app se cae a la mitad, la lectura falla y no se reemplaza nada.
                    Sesiones.usar(context!!, id, otraVez = false) { it.guardar(parte, entrada) }
                }
                Sesiones.usar(context!!, id) { s ->
                    if (s.ficha(ruta) != null) s.borrar(ruta)
                    s.mover(parte, ruta)
                }
                fin.complete(Unit)
            } catch (e: Throwable) {
                runCatching { Sesiones.usar(context!!, id) { it.borrar(parte) } }
                fin.completeExceptionally(e)
            } finally {
                avisar(doc)
                // El fallo se recuerda un momento, para que quien compruebe la copia se entere.
                if (fin.isCompletedExceptionally) Thread.sleep(5000)
                enviando.remove(doc, fin)
            }
        }, "enviar").start()
        return escribe
    }

    override fun createDocument(padre: String, mime: String, nombre: String): String {
        val (id, ruta) = partir(padre)
        if (nombre.isBlank() || '/' in nombre || nombre == "." || nombre == "..") throw FileNotFoundException(nombre)
        val nuevo = pedir(id) { s ->
            val ext = nombre.lastIndexOf('.').let { if (it > 0 && mime != Document.MIME_TYPE_DIR) nombre.substring(it) else "" }
            val libre = generateSequence(1) { it + 1 }.map { if (it == 1) nombre else "${nombre.removeSuffix(ext)} ($it)$ext" }.first { s.ficha(unir(ruta, it)) == null }
            unir(ruta, libre).also { if (mime == Document.MIME_TYPE_DIR) s.crearCarpeta(it) else s.guardar(it, ByteArrayInputStream(ByteArray(0))) }
        }
        return "$id:$nuevo".also(::avisar)
    }

    override fun renameDocument(doc: String, nombre: String): String {
        val (id, ruta) = partir(doc)
        if (ruta == "/" || nombre.isBlank() || '/' in nombre || nombre == "." || nombre == "..") throw FileNotFoundException(nombre)
        esperar(doc)
        val otra = unir(padreDe(ruta), nombre)
        pedir(id) { it.mover(ruta, otra) }
        avisar(doc)
        return "$id:$otra"
    }

    override fun deleteDocument(doc: String) {
        val (id, ruta) = partir(doc)
        if (ruta == "/") throw FileNotFoundException(doc)
        runCatching { esperar(doc) }
        pedir(id) { it.borrar(ruta) }
        avisar(doc)
        revokeDocumentPermission(doc)
    }

    private fun hijosDe(padre: String): Uri = DocumentsContract.buildChildDocumentsUri(autoridad(context!!), padre)

    private fun avisar(doc: String) {
        val (id, ruta) = partir(doc)
        context!!.contentResolver.notifyChange(hijosDe("$id:" + padreDe(ruta)), null)
    }

    companion object {
        private const val PROVISIONAL = ".alkparte"
        private val RAICES = arrayOf(Root.COLUMN_ROOT_ID, Root.COLUMN_DOCUMENT_ID, Root.COLUMN_TITLE, Root.COLUMN_SUMMARY, Root.COLUMN_ICON, Root.COLUMN_FLAGS)
        private val COLUMNAS = arrayOf(
            Document.COLUMN_DOCUMENT_ID, Document.COLUMN_DISPLAY_NAME, Document.COLUMN_MIME_TYPE, Document.COLUMN_SIZE,
            Document.COLUMN_LAST_MODIFIED, Document.COLUMN_FLAGS,
        )

        fun autoridad(contexto: Context) = "${contexto.packageName}.documentos"
        fun raizDe(id: String) = "$id:/"
        fun avisarRaices(contexto: Context) = contexto.contentResolver.notifyChange(DocumentsContract.buildRootsUri(autoridad(contexto)), null)
        private fun mime(nombre: String) =
            MimeTypeMap.getSingleton().getMimeTypeFromExtension(nombre.substringAfterLast('.', "").lowercase()) ?: "application/octet-stream"
    }
}

fun explicar(contexto: Context, e: ErrorRed): String = contexto.getString(
    when (e.fallo) {
        Fallo.SIN_CONEXION -> R.string.fallo_sin_conexion
        Fallo.CLAVE -> R.string.fallo_clave
        Fallo.DESCONOCIDO, Fallo.CAMBIADO -> R.string.fallo_cambiado
        Fallo.PERMISO -> R.string.fallo_permiso
        Fallo.NO_EXISTE -> R.string.fallo_no_existe
        Fallo.YA_EXISTE -> R.string.fallo_ya_existe
        Fallo.OTRO -> R.string.fallo_otro
    },
)
