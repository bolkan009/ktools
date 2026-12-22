package dev.ktools.galeria

import java.io.InputStream

/** Lo que una foto cuenta de ti. */
class DatosExif(
    val orientacion: Int = 1,
    val fecha: String? = null,
    val desfase: String? = null,
    val marca: String? = null,
    val modelo: String? = null,
    /** Latitud y longitud. */
    val lugar: DoubleArray? = null,
    /** Hay rastro de una ubicación, pero no se pudo leer: nunca debe mostrarse como "no contiene". */
    val lugarIlegible: Boolean = false,
    /** "Foto en movimiento": lleva un video dentro, que no se revisa. */
    val movimiento: Boolean = false,
)

/**
 * Lector de EXIF para JPEG, PNG y WebP. Nunca lanza errores ni se queda en bucle con archivos dañados:
 * cada paso avanza en el archivo o termina. La entrada debe tener búfer.
 */
object LectorExif {
    private const val MAXIMO = 4 * 1024 * 1024

    /** Devuelve null si el formato no es uno de los tres. */
    fun leer(entrada: InputStream): DatosExif? {
        val inicio = entrada.hasta(2) ?: return null
        if (inicio[0] == 0xFF.toByte() && inicio[1] == 0xD8.toByte()) return jpeg(entrada)
        val resto = entrada.hasta(10) ?: return null
        val cabecera = String(inicio + resto, Charsets.ISO_8859_1)
        return when {
            cabecera.startsWith("\u0089PNG\r\n\u001A\n") -> png(entrada, (inicio + resto).copyOfRange(8, 12))
            cabecera.startsWith("RIFF") && cabecera.endsWith("WEBP") -> webp(entrada)
            else -> null
        }
    }

    private class Hallado {
        var exif: DatosExif? = null
        var gpsEnXmp = false
        var movimiento = false
        fun xmp(datos: ByteArray) {
            val texto = String(datos, Charsets.ISO_8859_1)
            if (texto.contains("GPSLatitude")) gpsEnXmp = true
            if (texto.contains("MotionPhoto") || texto.contains("MicroVideo")) movimiento = true
        }
        fun resultado(): DatosExif {
            val e = exif ?: DatosExif()
            val ilegible = e.lugarIlegible || (gpsEnXmp && e.lugar == null)
            return DatosExif(e.orientacion, e.fecha, e.desfase, e.marca, e.modelo, e.lugar, ilegible, movimiento)
        }
    }

    private fun jpeg(entrada: InputStream): DatosExif {
        val h = Hallado()
        while (true) {
            if (entrada.read() != 0xFF) break
            var m = entrada.read()
            while (m == 0xFF) m = entrada.read()
            if (m < 0 || m == 0xD9 || m == 0xDA) break // fin, o empiezan los píxeles
            if (m == 0x01 || m in 0xD0..0xD7) continue
            val largo = entrada.hasta(2)?.let { (it.u8(0) shl 8) or it.u8(1) } ?: break
            if (largo < 2) break
            if (m != 0xE1) {
                if (!entrada.saltar(largo - 2L)) break
                continue
            }
            val datos = entrada.hasta(largo - 2) ?: break
            when {
                datos.empieza("Exif\u0000\u0000") -> if (h.exif == null) h.exif = tiff(datos.copyOfRange(6, datos.size))
                datos.empieza("http://ns.adobe.com/x") -> h.xmp(datos)
            }
        }
        return h.resultado()
    }

    private fun png(entrada: InputStream, primerLargo: ByteArray): DatosExif {
        val h = Hallado()
        var largo = primerLargo.u32(0, false)
        while (true) {
            val tipo = entrada.hasta(4)?.let { String(it, Charsets.ISO_8859_1) } ?: break
            if (tipo == "IEND" || largo < 0) break
            if ((tipo == "eXIf" || tipo == "iTXt") && largo <= MAXIMO) {
                val datos = entrada.hasta(largo.toInt()) ?: break
                if (tipo == "eXIf") h.exif = tiff(datos) else h.xmp(datos)
            } else if (!entrada.saltar(largo)) break
            if (!entrada.saltar(4)) break // CRC
            largo = entrada.hasta(4)?.u32(0, false) ?: break
        }
        return h.resultado()
    }

    private fun webp(entrada: InputStream): DatosExif {
        val h = Hallado()
        while (true) {
            val c = entrada.hasta(8) ?: break
            val tipo = String(c, 0, 4, Charsets.ISO_8859_1)
            val largo = c.u32(4, true)
            if ((tipo == "EXIF" || tipo == "XMP ") && largo <= MAXIMO) {
                val datos = entrada.hasta(largo.toInt()) ?: break
                if (tipo == "XMP ") h.xmp(datos)
                else h.exif = tiff(if (datos.empieza("Exif\u0000\u0000")) datos.copyOfRange(6, datos.size) else datos)
            } else if (!entrada.saltar(largo)) break
            if (largo % 2 == 1L && !entrada.saltar(1)) break
        }
        return h.resultado()
    }

    private class Campo(val tipo: Int, val cuantos: Int, val pos: Int)

    internal fun tiff(d: ByteArray): DatosExif {
        val pequeno = when {
            d.empieza("II") -> true
            d.empieza("MM") -> false
            else -> return DatosExif()
        }
        val bytesPorTipo = intArrayOf(0, 1, 1, 2, 4, 8, 1, 1, 2, 4, 8, 4, 8)

        fun carpeta(pos: Long): Map<Int, Campo> {
            if (pos < 8 || pos + 2 > d.size) return emptyMap()
            val campos = HashMap<Int, Campo>()
            for (i in 0 until d.u16(pos.toInt(), pequeno)) {
                val p = pos.toInt() + 2 + i * 12
                if (p + 12 > d.size) break
                val tipo = d.u16(p + 2, pequeno)
                val cuantos = d.u32(p + 4, pequeno)
                val total = cuantos * (bytesPorTipo.getOrNull(tipo) ?: continue)
                val donde = if (total <= 4) p + 8L else d.u32(p + 8, pequeno)
                if (total > 0 && donde + total <= d.size) {
                    campos[d.u16(p, pequeno)] = Campo(tipo, cuantos.toInt(), donde.toInt())
                }
            }
            return campos
        }
        fun texto(c: Campo?) = c?.takeIf { it.tipo == 2 }
            ?.let { String(d, it.pos, it.cuantos, Charsets.UTF_8).substringBefore('\u0000').trim() }?.ifEmpty { null }
        fun entero(c: Campo?): Long? = when (c?.tipo) {
            3 -> d.u16(c.pos, pequeno).toLong()
            4 -> d.u32(c.pos, pequeno)
            else -> null
        }
        fun grados(c: Campo?): Double? {
            if (c == null || c.tipo != 5 || c.cuantos < 3) return null
            var suma = 0.0
            for ((i, divisor) in listOf(1.0, 60.0, 3600.0).withIndex()) {
                val abajo = d.u32(c.pos + i * 8 + 4, pequeno)
                if (abajo == 0L) return null
                suma += d.u32(c.pos + i * 8, pequeno).toDouble() / abajo / divisor
            }
            return suma
        }

        val principal = carpeta(d.takeIf { it.size >= 8 }?.u32(4, pequeno) ?: return DatosExif())
        val exif = entero(principal[0x8769])?.let(::carpeta).orEmpty()
        val punteroGps = entero(principal[0x8825])
        val gps = punteroGps?.let(::carpeta).orEmpty()
        val latitud = grados(gps[2])?.let { if (texto(gps[1]).equals("S", true)) -it else it }
        val longitud = grados(gps[4])?.let { if (texto(gps[3]).equals("W", true)) -it else it }
        val lugar = if (latitud != null && longitud != null && latitud in -90.0..90.0 && longitud in -180.0..180.0) {
            doubleArrayOf(latitud, longitud)
        } else null
        // Un bloque GPS con solo la versión (etiqueta 0) es común y no revela nada.
        val rastro = punteroGps != null && (gps.isEmpty() || gps.keys.any { it != 0 })
        return DatosExif(
            orientacion = entero(principal[0x0112])?.toInt()?.takeIf { it in 1..8 } ?: 1,
            fecha = texto(exif[0x9003]),
            desfase = texto(exif[0x9011]),
            marca = texto(principal[0x010F]),
            modelo = texto(principal[0x0110]),
            lugar = lugar,
            lugarIlegible = lugar == null && rastro,
        )
    }

    private fun InputStream.hasta(n: Int): ByteArray? {
        val datos = ByteArray(n)
        var leidos = 0
        while (leidos < n) {
            val r = read(datos, leidos, n - leidos)
            if (r <= 0) return null
            leidos += r
        }
        return datos
    }

    private fun InputStream.saltar(n: Long): Boolean {
        var falta = n
        while (falta > 0) {
            val s = skip(falta)
            if (s > 0) falta -= s else if (read() < 0) return false else falta--
        }
        return true
    }

    private fun ByteArray.empieza(texto: String) =
        size >= texto.length && texto.indices.all { this[it] == texto[it].code.toByte() }
    private fun ByteArray.u8(p: Int) = this[p].toInt() and 0xFF
    private fun ByteArray.u16(p: Int, pequeno: Boolean) =
        if (pequeno) u8(p) or (u8(p + 1) shl 8) else (u8(p) shl 8) or u8(p + 1)
    private fun ByteArray.u32(p: Int, pequeno: Boolean): Long =
        if (pequeno) u16(p, true).toLong() or (u16(p + 2, true).toLong() shl 16)
        else (u16(p, false).toLong() shl 16) or u16(p + 2, false).toLong()
}
