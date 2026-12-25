package dev.ktools.galeria

import java.io.InputStream

/** Bytes que hay que escribir en una posición del archivo. */
class Parche(val pos: Long, val bytes: ByteArray)

/**
 * Calcula cómo borrar la ubicación sin rehacer el archivo: mismo tamaño, mismos píxeles, misma fecha.
 * Solo se tocan los bytes de la ubicación, así que una interrupción no puede dañar la imagen.
 *
 * Devuelve una lista vacía si no hay nada que borrar y null si no se puede hacer con seguridad.
 */
object BorradorUbicacion {
    private const val MAXIMO = 48L * 1024 * 1024
    private const val NIVELES = 8
    private val XMP = "http://ns.adobe.com/xap/1.0/\u0000"
    // Con longitudes limitadas: sin ellas, un archivo preparado a propósito tendría a la app buscando sin fin.
    private val GPS_ATRIBUTO = Regex("""\b\w{1,40}:GPS\w{0,60}\s{0,20}=\s{0,20}("[^"]{0,300}"|'[^']{0,300}')""")
    private val GPS_ELEMENTO = Regex("""<(\w{1,40}:GPS\w{0,60})\b[^<>]{0,300}>[^<]{0,300}</\1\s{0,20}>""")

    fun jpeg(entrada: InputStream): List<Parche>? {
        val e = Contador(entrada)
        if (e.leer(2)?.let { it.u8(0) == 0xFF && it.u8(1) == 0xD8 } != true) return null
        val parches = ArrayList<Parche>()
        while (true) {
            if (e.leer(1)?.u8(0) != 0xFF) return null
            var m = 0xFF
            while (m == 0xFF) m = e.leer(1)?.u8(0) ?: return null
            if (m == 0xD9 || m == 0xDA) return parches
            if (m == 0x01 || m in 0xD0..0xD7) continue
            val largo = e.leer(2)?.let { (it.u8(0) shl 8) or it.u8(1) } ?: return null
            if (largo < 2) return null
            if (m != 0xE1) {
                if (!e.saltar(largo - 2L)) return null
                continue
            }
            val pos = e.pos
            val datos = e.leer(largo - 2) ?: return null
            when {
                datos.empieza("Exif\u0000\u0000") -> {
                    val nuevo = sinGps(datos.copyOfRange(6, datos.size)) ?: return null
                    parches += diferencias(datos, datos.copyOf(6) + nuevo, pos)
                }
                datos.empieza(XMP) -> parches += diferencias(datos, xmpSinGps(datos), pos)
                // XMP extendido lleva una suma de control: no se puede cambiar sin romperlo.
                String(datos, Charsets.ISO_8859_1).contains("GPSLatitude") -> return null
            }
        }
    }

    /** HEIC y AVIF: los metadatos son una pieza suelta y se corrigen en su sitio. */
    fun heif(abrir: () -> InputStream?): List<Parche>? {
        val parches = ArrayList<Parche>()
        for (b in Heif.bloques(abrir) ?: return null) {
            val nuevo = if (b.esExif) {
                val inicio = Heif.inicioTiff(b.datos) ?: return null
                b.datos.copyOf(inicio) + (sinGps(b.datos.copyOfRange(inicio, b.datos.size)) ?: return null)
            } else xmpSinGps(b.datos)
            parches += diferencias(b.datos, nuevo, b.pos)
        }
        return parches
    }

    /** Las cajas de ubicación pasan a llamarse "free", que en MP4 significa espacio sin usar. */
    fun mp4(entrada: InputStream): List<Parche>? {
        val e = Contador(entrada)
        while (true) {
            val c = e.leer(8) ?: return null // se acabó sin encontrar el índice
            val tipo = String(c, 4, 4, Charsets.ISO_8859_1)
            var largo = c.u32(0) - 8
            if (largo == -7L) largo = (e.leer(8) ?: return null).let { (it.u32(0) shl 32) or it.u32(4) } - 16
            if (largo < 0) return null
            if (tipo != "moov") {
                if (!e.saltar(largo)) return null
                continue
            }
            if (largo > MAXIMO) return null
            val pos = e.pos
            val moov = e.leer(largo.toInt()) ?: return null
            val nuevo = moov.copyOf()
            if (!vaciarCajas(nuevo, 0, nuevo.size)) return null
            // Si queda otra forma de ubicación que no sabemos borrar, mejor no decir que quedó limpio.
            return if (RastroVideo.haySenales(nuevo)) null else diferencias(moov, nuevo, pos)
        }
    }

    private fun vaciarCajas(d: ByteArray, desde: Int, hasta: Int, nivel: Int = 0): Boolean {
        if (nivel > NIVELES) return false // un video normal tiene dos o tres
        var p = desde
        while (p + 8 <= hasta) {
            val largo = d.u32(p)
            if (largo == 0L) return true // udta puede terminar con un cero
            if (largo < 8 || p + largo > hasta) return false
            val fin = p + largo.toInt()
            when (String(d, p + 4, 4, Charsets.ISO_8859_1)) {
                "trak", "udta" -> if (!vaciarCajas(d, p + 8, fin, nivel + 1)) return false
                "\u00A9xyz", "loci" -> {
                    "free".forEachIndexed { i, l -> d[p + 4 + i] = l.code.toByte() }
                    d.fill(0, p + 8, fin)
                }
            }
            p = fin
        }
        return true
    }

    private fun xmpSinGps(datos: ByteArray): ByteArray {
        val espacios = { r: MatchResult -> " ".repeat(r.value.length) }
        return String(datos, Charsets.ISO_8859_1).replace(GPS_ATRIBUTO, espacios).replace(GPS_ELEMENTO, espacios)
            .toByteArray(Charsets.ISO_8859_1)
    }

    /** Quita la entrada GPS del índice EXIF y pone en cero sus datos. Null si algo no cuadra. */
    private fun sinGps(original: ByteArray): ByteArray? {
        val d = original.copyOf()
        val pequeno = when {
            d.empieza("II") -> true
            d.empieza("MM") -> false
            else -> return null
        }
        if (d.size < 14) return null
        fun u16(p: Int) = if (pequeno) d.u8(p) or (d.u8(p + 1) shl 8) else (d.u8(p) shl 8) or d.u8(p + 1)
        fun u32(p: Int): Long = if (pequeno) u16(p).toLong() or (u16(p + 2).toLong() shl 16)
        else (u16(p).toLong() shl 16) or u16(p + 2).toLong()

        val ifd = u32(4)
        if (ifd < 8 || ifd + 2 > d.size) return null
        val n = u16(ifd.toInt())
        val primera = ifd.toInt() + 2
        val fin = primera + n * 12 + 4 // incluye el puntero al siguiente índice
        if (fin > d.size) return null
        val cual = (0 until n).firstOrNull { u16(primera + it * 12) == 0x8825 } ?: return d
        val entrada = primera + cual * 12
        val gps = u32(entrada + 8)
        if (gps < 8 || gps + 2 > d.size) return null
        val campos = u16(gps.toInt())
        val finGps = gps.toInt() + 2 + campos * 12
        if (finGps > d.size) return null
        val tamanos = intArrayOf(0, 1, 1, 2, 4, 8, 1, 1, 2, 4, 8, 4, 8)
        val borrar = arrayListOf(gps.toInt() until finGps)
        for (i in 0 until campos) {
            val p = gps.toInt() + 2 + i * 12
            val total = u32(p + 4) * (tamanos.getOrNull(u16(p + 2)) ?: return null)
            if (total <= 4) continue
            val donde = u32(p + 8)
            if (donde < 8 || donde + total > d.size) return null
            borrar += donde.toInt() until (donde + total).toInt()
        }
        if (borrar.any { it.first < fin && it.last >= ifd }) return null // se encimaría con el índice principal
        borrar.forEach { d.fill(0, it.first, it.last + 1) }
        // Las entradas siguientes y el puntero final se recorren un lugar.
        System.arraycopy(d, entrada + 12, d, entrada, fin - entrada - 12)
        d.fill(0, fin - 12, fin)
        val menos = n - 1
        d[ifd.toInt()] = (if (pequeno) menos else menos shr 8).toByte()
        d[ifd.toInt() + 1] = (if (pequeno) menos shr 8 else menos).toByte()

        // Todo lo demás debe leerse exactamente igual que antes.
        val antes = LectorExif.tiff(original)
        val despues = LectorExif.tiff(d)
        val igual = antes.fecha == despues.fecha && antes.desfase == despues.desfase && antes.marca == despues.marca &&
            antes.modelo == despues.modelo && antes.orientacion == despues.orientacion
        return if (igual && despues.lugar == null && !despues.lugarIlegible) d else null
    }

    private fun diferencias(antes: ByteArray, despues: ByteArray, pos: Long): List<Parche> {
        check(antes.size == despues.size)
        val lista = ArrayList<Parche>()
        var i = 0
        while (i < antes.size) {
            if (antes[i] == despues[i]) { i++; continue }
            val inicio = i
            while (i < antes.size && antes[i] != despues[i]) i++
            lista += Parche(pos + inicio, despues.copyOfRange(inicio, i))
        }
        return lista
    }

    private class Contador(private val e: InputStream) {
        var pos = 0L
            private set

        fun leer(n: Int): ByteArray? {
            val d = ByteArray(n)
            var leidos = 0
            while (leidos < n) {
                val r = e.read(d, leidos, n - leidos)
                if (r <= 0) return null
                leidos += r
            }
            pos += n
            return d
        }

        fun saltar(n: Long): Boolean {
            var falta = n
            while (falta > 0) {
                val s = e.skip(falta)
                if (s > 0) falta -= s else if (e.read() < 0) return false else falta--
            }
            pos += n
            return true
        }
    }

    private fun ByteArray.empieza(texto: String) =
        size >= texto.length && texto.indices.all { this[it] == texto[it].code.toByte() }
    private fun ByteArray.u8(p: Int) = this[p].toInt() and 0xFF
    private fun ByteArray.u32(p: Int): Long =
        (u8(p).toLong() shl 24) or (u8(p + 1).toLong() shl 16) or (u8(p + 2).toLong() shl 8) or u8(p + 3).toLong()
}
