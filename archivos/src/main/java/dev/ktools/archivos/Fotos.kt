package dev.ktools.archivos

import dev.ktools.galeria.BorradorUbicacion
import dev.ktools.galeria.DatosExif
import dev.ktools.galeria.LectorExif
import dev.ktools.galeria.LimpiadorMetadatos
import dev.ktools.galeria.RastroVideo
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.io.RandomAccessFile

/** Lo que una foto o un video cuentan de ti, y cómo hacer una copia que no diga dónde se tomó. */
object Fotos {
    enum class Ubicacion { SIN, CON, NO_SE }

    private val HEIF = setOf("heic", "heif", "avif")
    private val CON_EXIF = setOf("jpg", "jpeg", "png", "webp")
    private val MP4 = setOf("mp4", "m4v", "mov", "3gp")

    // Estos formatos no guardan la ubicación.
    private val SIN_LUGAR = setOf("gif", "bmp", "svg")

    private fun File.abrir(): InputStream = inputStream().buffered(64 * 1024)

    /** Null si no es una foto que se sepa leer. */
    fun datos(f: File): DatosExif? = try {
        when (extension(f.name)) {
            in HEIF -> LectorExif.leerHeif { f.abrir() }
            // Una foto HEIC renombrada a .jpg sigue siendo HEIC.
            in CON_EXIF -> f.abrir().use { LectorExif.leer(it) } ?: LectorExif.leerHeif { f.abrir() }
            else -> null
        }
    } catch (e: IOException) {
        null
    }

    fun revisar(f: File): Ubicacion {
        val tipo = Tipo.de(f.name)
        val ext = extension(f.name)
        return when {
            tipo != Tipo.IMAGEN && tipo != Tipo.VIDEO -> Ubicacion.SIN
            ext in SIN_LUGAR -> Ubicacion.SIN
            ext in MP4 -> try {
                when (f.abrir().use { RastroVideo.revisar(it) }) {
                    true -> Ubicacion.CON
                    false -> Ubicacion.SIN
                    null -> Ubicacion.NO_SE
                }
            } catch (e: IOException) {
                Ubicacion.NO_SE
            }
            else -> {
                val d = datos(f)
                when {
                    d == null -> Ubicacion.NO_SE
                    d.lugar != null || d.lugarIlegible -> Ubicacion.CON
                    d.movimiento -> Ubicacion.NO_SE // el video que lleva dentro no se revisa
                    else -> Ubicacion.SIN
                }
            }
        }
    }

    /**
     * Crea en [destino] una copia sin ubicación y con los mismos píxeles. Devuelve false, sin dejar nada, si no puede asegurarlo.
     * El original solo se lee.
     */
    fun copiaSinUbicacion(f: File, destino: File, control: Control): Boolean {
        var bien = false
        try {
            bien = conParches(f, destino, control) || rehecha(f, destino)
        } catch (e: IOException) {
            bien = false
        } finally {
            if (!bien) destino.delete()
        }
        return bien
    }

    /** Lo más fiel: cambia solo los bytes de la ubicación y deja la fecha, la cámara y lo demás como estaba. */
    private fun conParches(f: File, destino: File, control: Control): Boolean {
        val parches = when (extension(f.name)) {
            in HEIF -> BorradorUbicacion.heif { f.abrir() }
            in MP4 -> f.abrir().use { BorradorUbicacion.mp4(it) }
            "jpg", "jpeg" -> f.abrir().use { BorradorUbicacion.jpeg(it) }
            else -> null
        } ?: return false
        if (f.length() > destino.parentFile!!.usableSpace) throw ErrorArchivo(Motivo.SIN_ESPACIO)
        f.inputStream().use { e ->
            destino.outputStream().use { s ->
                val b = ByteArray(256 * 1024)
                while (true) {
                    val n = e.read(b)
                    if (n < 0) break
                    s.write(b, 0, n)
                    control.avanzar(n.toLong(), f.name)
                }
            }
        }
        RandomAccessFile(destino, "rw").use { r ->
            for (p in parches) {
                r.seek(p.pos)
                r.write(p.bytes)
            }
        }
        return revisar(destino) == Ubicacion.SIN
    }

    /** Si no basta con parches, copia solo la imagen y descarta todos los datos ocultos, incluido el video de una foto en movimiento. */
    private fun rehecha(f: File, destino: File): Boolean {
        val inicio = ByteArray(8)
        f.abrir().use { it.read(inicio) }
        val formato = LimpiadorMetadatos.detectar(inicio)
        if (formato != LimpiadorMetadatos.Formato.JPEG && formato != LimpiadorMetadatos.Formato.PNG) return false
        f.abrir().use { e ->
            destino.outputStream().buffered(64 * 1024).use { s ->
                if (formato == LimpiadorMetadatos.Formato.JPEG) LimpiadorMetadatos.limpiarJpeg(e, s, datos(f)?.orientacion ?: 1)
                else LimpiadorMetadatos.limpiarPng(e, s)
            }
        }
        return revisar(destino) == Ubicacion.SIN
    }
}
