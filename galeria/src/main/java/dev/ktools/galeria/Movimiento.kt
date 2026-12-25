package dev.ktools.galeria

import android.content.Context
import android.media.MediaPlayer
import android.os.ParcelFileDescriptor
import java.io.FileInputStream
import java.io.IOException
import java.nio.ByteBuffer
import java.nio.channels.FileChannel

/** Encuentra el video corto que algunas cámaras guardan dentro de la foto. */
object Movimiento {
    private const val CABECERA = 512 * 1024
    private const val COLA = 64 * 1024
    private const val TROZO = 256 * 1024
    private val TIPOS = setOf("image/jpeg", "image/heic", "image/heif")

    private val ANTIGUO = Regex("""MicroVideoOffset(?:="|>)(\d{1,12})""")
    private val ELEMENTO = Regex("""<[^<>]*Semantic="MotionPhoto"[^<>]*>""")
    private val LARGO = Regex("""Length="(\d{1,12})"""")

    class Video(val inicio: Long, val largo: Long)

    fun buscar(contexto: Context, medio: Medio): Video? {
        if (medio.esVideo || medio.mime !in TIPOS) return null
        return try {
            descriptor(contexto, medio).use { fd -> FileInputStream(fd.fileDescriptor).use { buscar(it.channel) } }
        } catch (e: Exception) {
            null
        }
    }

    fun preparar(contexto: Context, medio: Medio, video: Video, jugador: MediaPlayer) =
        descriptor(contexto, medio).use { jugador.setDataSource(it.fileDescriptor, video.inicio, video.largo) }

    private fun descriptor(contexto: Context, medio: Medio): ParcelFileDescriptor =
        medio.archivo()?.let { ParcelFileDescriptor.open(it, ParcelFileDescriptor.MODE_READ_ONLY) }
            ?: contexto.contentResolver.openFileDescriptor(medio.uri, "r") ?: throw IOException("No se pudo abrir")

    /** Primero cree lo que dice la foto. Si no cuadra, busca el inicio del video, pero solo si hay señales de que existe. */
    fun buscar(canal: FileChannel): Video? {
        val total = canal.size()
        val inicio = canal.texto(0, CABECERA)
        val cola = canal.texto((total - COLA).coerceAtLeast(0), COLA)
        val desdeElFinal = ANTIGUO.find(inicio)?.groupValues?.get(1)?.toLong()
            ?: ELEMENTO.find(inicio)?.let { LARGO.find(it.value) }?.groupValues?.get(1)?.toLong()
        if (desdeElFinal != null) {
            val pos = total - desdeElFinal
            if (pos > 4 && canal.esVideo(pos)) return Video(pos, desdeElFinal)
        }
        val hayPistas = desdeElFinal != null || "MotionPhoto" in inicio || "MicroVideo" in inicio ||
            "MotionPhoto_Data" in cola || "LIVE_" in cola // Samsung; Huawei y Honor
        if (!hayPistas) return null
        var intentos = 0
        var pos = 8L // un HEIC también empieza por "ftyp": ese no cuenta
        while (pos < total) {
            val trozo = canal.texto(pos, TROZO)
            var i = trozo.indexOf("ftyp")
            while (i >= 0) {
                if (++intentos > 1000) return null
                val caja = pos + i - 4
                if (caja > 4 && canal.esVideo(caja)) return Video(caja, total - caja)
                i = trozo.indexOf("ftyp", i + 1)
            }
            if (trozo.length < TROZO) break
            pos += TROZO - 3
        }
        return null
    }

    /** Un MP4 empieza con una caja "ftyp" pequeña, precedida por su tamaño. */
    private fun FileChannel.esVideo(pos: Long): Boolean {
        val c = texto(pos, 12)
        if (c.length < 12 || c.substring(4, 8) != "ftyp") return false
        val largo = c.take(4).fold(0L) { n, letra -> n * 256 + letra.code }
        return largo in 8L..512L && !c.startsWith("hei", 8) && !c.startsWith("mif", 8)
    }

    private fun FileChannel.texto(pos: Long, cuanto: Int): String {
        val b = ByteBuffer.allocate(minOf(cuanto.toLong(), (size() - pos).coerceAtLeast(0)).toInt())
        while (b.hasRemaining()) if (read(b, pos + b.position()) < 0) break
        return String(b.array(), 0, b.position(), Charsets.ISO_8859_1)
    }
}
