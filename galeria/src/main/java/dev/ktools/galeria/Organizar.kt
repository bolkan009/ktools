package dev.ktools.galeria

import android.content.ContentValues
import android.content.Context
import android.media.MediaScannerConnection
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import java.io.File
import java.io.IOException
import java.io.OutputStream
import java.security.MessageDigest

/** Crear, mover y comparar archivos de la galería. */
object Organizar {
    private val raiz: File get() = Environment.getExternalStorageDirectory()

    /** Por ejemplo "DCIM/Camera/". Null si está en otra memoria o en una carpeta donde Android no deja escribir. */
    fun carpeta(medio: Medio): String? {
        val padre = medio.rutaVisible?.let { File(it).parent } ?: return null
        val relativa = padre.removePrefix(raiz.path + "/").takeIf { it != padre } ?: return null
        return "$relativa/".takeIf { it.startsWith("DCIM/") || it.startsWith("Pictures/") }
    }

    fun nombreValido(texto: String): String? =
        texto.trim().replace(Regex("""[\\/:*?"<>|\u0000-\u001F]"""), "_").trim('.', ' ').take(60).ifEmpty { null }

    /** En Android 11+ hay que tener antes el permiso de escritura que da el sistema. */
    fun mover(contexto: Context, medio: Medio, destino: String): Boolean = try {
        if (carpeta(medio) == destino) true
        else if (hayPapelera) {
            val cambio = ContentValues().apply { put(MediaStore.MediaColumns.RELATIVE_PATH, destino) }
            contexto.contentResolver.update(medio.uri, cambio, null, null) > 0
        } else {
            val viejo = File(medio.rutaVisible!!)
            val nuevo = libre(File(raiz, destino).apply { mkdirs() }, viejo.name)
            viejo.renameTo(nuevo).also { bien ->
                if (bien) MediaScannerConnection.scanFile(contexto, arrayOf(viejo.path, nuevo.path), null, null)
            }
        }
    } catch (e: Exception) {
        false
    }

    /** Crea un archivo nuevo en la galería. Si algo falla a medias, no deja restos. */
    fun crear(contexto: Context, nombre: String, mime: String, destino: String, escribir: (OutputStream) -> Unit): Uri {
        val cr = contexto.contentResolver
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) {
            val archivo = libre(File(raiz, destino).apply { mkdirs() }, nombre)
            try {
                archivo.outputStream().use(escribir)
            } catch (e: Throwable) {
                archivo.delete()
                throw e
            }
            MediaScannerConnection.scanFile(contexto, arrayOf(archivo.path), arrayOf(mime), null)
            return Uri.fromFile(archivo)
        }
        val coleccion = if (mime.startsWith("video/")) MediaStore.Video.Media.EXTERNAL_CONTENT_URI
        else MediaStore.Images.Media.EXTERNAL_CONTENT_URI
        val fila = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, nombre)
            put(MediaStore.MediaColumns.MIME_TYPE, mime)
            put(MediaStore.MediaColumns.RELATIVE_PATH, destino)
            put(MediaStore.MediaColumns.IS_PENDING, 1)
        }
        val uri = cr.insert(coleccion, fila) ?: throw IOException("No se pudo crear")
        try {
            (cr.openOutputStream(uri) ?: throw IOException("No se pudo escribir")).use(escribir)
            cr.update(uri, ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }, null, null)
        } catch (e: Throwable) {
            cr.delete(uri, null, null)
            throw e
        }
        return uri
    }

    private fun libre(carpeta: File, nombre: String): File {
        var f = File(carpeta, nombre)
        var n = 1
        while (f.exists()) f = File(carpeta, "${nombre.substringBeforeLast('.')} (${n++}).${nombre.substringAfterLast('.', "")}")
        return f
    }

    /**
     * Copias exactas, byte por byte. De cada grupo se queda fuera de la lista la más antigua, que es la que se conserva.
     * Solo lee los archivos que pesan lo mismo que otro.
     */
    fun copiasExactas(contexto: Context, medios: List<Medio>, alAvanzar: (Int, Int) -> Unit): List<Medio> {
        val sospechosos = medios.filter { it.bytes > 0 }.groupBy { it.bytes }.values.filter { it.size > 1 }
        val total = sospechosos.sumOf { it.size }
        var hechos = 0
        return sospechosos.flatMap { grupo ->
            grupo.groupBy { m -> huella(contexto, m).also { alAvanzar(++hechos, total) } ?: "sin leer ${m.id}" }
                .values.filter { it.size > 1 }
                .flatMap { iguales -> iguales.sortedWith(compareBy({ it.fecha }, { it.nombre.length }, { it.id })).drop(1) }
        }
    }

    private fun huella(contexto: Context, medio: Medio): String? = try {
        medio.abrir(contexto)?.use { e ->
            val suma = MessageDigest.getInstance("SHA-256")
            val bufer = ByteArray(256 * 1024)
            while (true) {
                val n = e.read(bufer)
                if (n < 0) break
                suma.update(bufer, 0, n)
            }
            suma.digest().joinToString("") { "%02x".format(it) }
        }
    } catch (e: Exception) {
        null
    }
}
