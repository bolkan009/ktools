package dev.ktools.galeria

import java.io.EOFException
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream

/**
 * Copia una imagen sin metadatos (EXIF, GPS, XMP, IPTC, comentarios), sin recomprimirla.
 * Usa lista blanca: todo bloque que no se reconoce como necesario se descarta.
 * Los flujos deben tener búfer: se leen byte por byte.
 */
object LimpiadorMetadatos {
    enum class Formato { JPEG, PNG, GIF, OTRO }

    fun detectar(inicio: ByteArray): Formato = when {
        inicio.size >= 3 && inicio[0] == 0xFF.toByte() && inicio[1] == 0xD8.toByte() &&
            inicio[2] == 0xFF.toByte() -> Formato.JPEG
        inicio.size >= 8 && inicio.copyOf(8).contentEquals(FIRMA_PNG) -> Formato.PNG
        inicio.empiezaCon("GIF8") -> Formato.GIF
        else -> Formato.OTRO
    }

    /** [orientacion]: valor EXIF de 1 a 8. Es lo único que se conserva, para que la foto no salga girada. */
    fun limpiarJpeg(entrada: InputStream, salida: OutputStream, orientacion: Int, fecha: String? = null) {
        if (entrada.byte() != 0xFF || entrada.byte() != 0xD8) throw IOException("No es JPEG")
        salida.write(0xFF); salida.write(0xD8)
        if (fecha != null) salida.write(exifFecha(fecha))
        else if (orientacion in 2..8) salida.write(exifOrientacion(orientacion))

        var marcador = siguienteMarcador(entrada)
        while (true) {
            when (marcador) {
                0xD9 -> { // Fin. Lo que venga detrás (miniaturas, video de "foto en movimiento") no se copia.
                    salida.write(0xFF); salida.write(0xD9)
                    return
                }
                0x01, in 0xD0..0xD7 -> marcador = siguienteMarcador(entrada)
                else -> {
                    val largo = (entrada.byte() shl 8) or entrada.byte()
                    if (largo < 2) throw IOException("Segmento dañado")
                    val datos = entrada.exactos(largo - 2)
                    if (seConserva(marcador, datos)) {
                        salida.write(0xFF); salida.write(marcador)
                        salida.write(largo shr 8); salida.write(largo and 0xFF)
                        salida.write(datos)
                    }
                    marcador = if (marcador == 0xDA) copiarPixeles(entrada, salida) else siguienteMarcador(entrada)
                }
            }
        }
    }

    fun limpiarPng(entrada: InputStream, salida: OutputStream) {
        if (!entrada.exactos(8).contentEquals(FIRMA_PNG)) throw IOException("No es PNG")
        salida.write(FIRMA_PNG)
        while (true) {
            val cabecera = entrada.exactos(8)
            val largo = ((cabecera[0].toInt() and 0xFF) shl 24) or ((cabecera[1].toInt() and 0xFF) shl 16) or
                ((cabecera[2].toInt() and 0xFF) shl 8) or (cabecera[3].toInt() and 0xFF)
            if (largo < 0) throw IOException("Bloque dañado")
            val tipo = String(cabecera, 4, 4, Charsets.ISO_8859_1)
            val conservar = tipo in BLOQUES_PNG
            if (conservar) salida.write(cabecera)
            copiar(entrada, if (conservar) salida else null, largo.toLong() + 4) // + CRC
            if (tipo == "IEND") return
        }
    }

    /** Conserva cuadros, tiempos y repetición; descarta comentarios, XMP y cualquier extensión desconocida. */
    fun limpiarGif(entrada: InputStream, salida: OutputStream) {
        val cabecera = entrada.exactos(13)
        if (!cabecera.empiezaCon("GIF8")) throw IOException("No es GIF")
        salida.write(cabecera)
        copiar(entrada, salida, tablaDeColores(cabecera[10]))
        while (true) {
            when (val tipo = entrada.byte()) {
                0x3B -> {
                    salida.write(tipo)
                    return
                }
                0x2C -> {
                    val imagen = entrada.exactos(9)
                    salida.write(tipo)
                    salida.write(imagen)
                    copiar(entrada, salida, tablaDeColores(imagen[8]) + 1) // + tamaño mínimo LZW
                    copiarTrozos(entrada, salida)
                }
                0x21 -> {
                    val etiqueta = entrada.byte()
                    val largo = entrada.byte()
                    val primero = entrada.exactos(largo)
                    val conservar = etiqueta == 0xF9 || etiqueta == 0x01 || (etiqueta == 0xFF &&
                        (primero.empiezaCon("NETSCAPE2.0") || primero.empiezaCon("ANIMEXTS1.0")))
                    if (conservar) {
                        salida.write(tipo); salida.write(etiqueta); salida.write(largo)
                        salida.write(primero)
                    }
                    if (largo > 0) copiarTrozos(entrada, if (conservar) salida else null)
                }
                else -> throw IOException("Bloque desconocido")
            }
        }
    }

    private fun tablaDeColores(banderas: Byte): Long {
        val b = banderas.toInt()
        return if (b and 0x80 != 0) 3L * (2 shl (b and 7)) else 0L
    }

    private fun copiarTrozos(entrada: InputStream, salida: OutputStream?) {
        while (true) {
            val n = entrada.byte()
            salida?.write(n)
            if (n == 0) return
            copiar(entrada, salida, n.toLong())
        }
    }

    private fun seConserva(marcador: Int, datos: ByteArray): Boolean = when (marcador) {
        0xE0 -> datos.empiezaCon("JFIF\u0000")
        0xE2 -> datos.empiezaCon("ICC_PROFILE\u0000") // perfil de color
        0xEE -> datos.empiezaCon("Adobe")
        in 0xE1..0xEF, 0xFE -> false
        else -> true
    }

    /** Copia los datos comprimidos hasta el siguiente marcador real y lo devuelve. */
    private fun copiarPixeles(entrada: InputStream, salida: OutputStream): Int {
        while (true) {
            val b = entrada.byte()
            if (b != 0xFF) { salida.write(b); continue }
            var m = entrada.byte()
            while (m == 0xFF) m = entrada.byte()
            if (m == 0x00 || m in 0xD0..0xD7) { salida.write(0xFF); salida.write(m) } else return m
        }
    }

    private fun siguienteMarcador(entrada: InputStream): Int {
        if (entrada.byte() != 0xFF) throw IOException("Se esperaba un marcador")
        var m = entrada.byte()
        while (m == 0xFF) m = entrada.byte()
        return m
    }

    /** EXIF con la fecha y nada más. [fecha]: "2021:07:15 18:30:00". */
    private fun exifFecha(fecha: String): ByteArray {
        require(fecha.length == 19)
        val cuerpo = "Exif\u0000\u0000".toByteArray(Charsets.ISO_8859_1) + byteArrayOf(
            0x4D, 0x4D, 0, 0x2A, 0, 0, 0, 8,
            0, 1, 0x87.toByte(), 0x69, 0, 4, 0, 0, 0, 1, 0, 0, 0, 26, 0, 0, 0, 0, // el índice EXIF está en 26
            0, 1, 0x90.toByte(), 0x03, 0, 2, 0, 0, 0, 20, 0, 0, 0, 44, 0, 0, 0, 0, // y el texto en 44
        ) + fecha.toByteArray(Charsets.US_ASCII) + byteArrayOf(0)
        val largo = cuerpo.size + 2
        return byteArrayOf(0xFF.toByte(), 0xE1.toByte(), (largo shr 8).toByte(), largo.toByte()) + cuerpo
    }

    private fun exifOrientacion(valor: Int): ByteArray {
        val cuerpo = "Exif\u0000\u0000".toByteArray(Charsets.ISO_8859_1) + byteArrayOf(
            0x4D, 0x4D, 0, 0x2A, 0, 0, 0, 8, // TIFF big-endian, IFD0 en 8
            0, 1, // una sola etiqueta
            0x01, 0x12, 0, 3, 0, 0, 0, 1, 0, valor.toByte(), 0, 0, // Orientation
            0, 0, 0, 0, // sin más IFD
        )
        val largo = cuerpo.size + 2
        return byteArrayOf(0xFF.toByte(), 0xE1.toByte(), (largo shr 8).toByte(), largo.toByte()) + cuerpo
    }

    private fun copiar(entrada: InputStream, salida: OutputStream?, total: Long) {
        val bufer = ByteArray(16 * 1024)
        var falta = total
        while (falta > 0) {
            val n = entrada.read(bufer, 0, minOf(falta, bufer.size.toLong()).toInt())
            if (n < 0) throw EOFException()
            salida?.write(bufer, 0, n)
            falta -= n
        }
    }

    private fun InputStream.byte(): Int = read().also { if (it < 0) throw EOFException() }

    private fun InputStream.exactos(n: Int): ByteArray {
        val datos = ByteArray(n)
        var leidos = 0
        while (leidos < n) {
            val r = read(datos, leidos, n - leidos)
            if (r < 0) throw EOFException()
            leidos += r
        }
        return datos
    }

    private fun ByteArray.empiezaCon(texto: String): Boolean =
        size >= texto.length && texto.indices.all { this[it] == texto[it].code.toByte() }

    private val FIRMA_PNG = byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A)
    private val BLOQUES_PNG = setOf(
        "IHDR", "PLTE", "IDAT", "IEND", "tRNS", "gAMA", "cHRM", "sRGB", "iCCP", "cICP", "sBIT", "bKGD", "pHYs",
        "acTL", "fcTL", "fdAT",
    )
}
