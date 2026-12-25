package dev.ktools.galeria

import java.io.InputStream

/** Encuentra los metadatos dentro de un HEIC o AVIF, que los guarda como piezas sueltas con un índice. */
object Heif {
    private const val MAXIMO = 16 * 1024 * 1024
    private val MARCAS = setOf("heic", "heix", "hevc", "hevx", "heim", "heis", "mif1", "msf1", "avif")

    class Bloque(val esExif: Boolean, val pos: Long, val datos: ByteArray)

    /** Null si no es de esta familia o si el índice usa algo que no entendemos. */
    fun bloques(abrir: () -> InputStream?): List<Bloque>? {
        val meta = abrir()?.buffered()?.use { cajaMeta(it) } ?: return null
        return try {
            interpretar(meta, abrir)
        } catch (e: IndexOutOfBoundsException) {
            null
        }
    }

    private fun cajaMeta(e: InputStream): ByteArray? {
        var primera = true
        while (true) {
            val c = e.hasta(8) ?: return null
            val largo = c.num(0, 4) - 8
            val tipo = String(c, 4, 4, Charsets.ISO_8859_1)
            if (primera) {
                if (tipo != "ftyp" || largo !in 4..4096) return null
                val marcas = e.hasta(largo.toInt()) ?: return null
                val lista = (marcas.indices step 4).filter { it + 4 <= marcas.size }.map { String(marcas, it, 4, Charsets.ISO_8859_1) }
                if (lista.none { it in MARCAS }) return null
                primera = false
                continue
            }
            if (largo < 0) return null
            if (tipo == "meta") return if (largo in 4..MAXIMO) e.hasta(largo.toInt()) else null
            if (!e.saltar(largo)) return null
        }
    }

    private fun interpretar(m: ByteArray, abrir: () -> InputStream?): List<Bloque>? {
        var iinf = -1
        var iloc = -1
        recorrer(m, 4, m.size) { tipo, desde, _ ->
            if (tipo == "iinf") iinf = desde
            if (tipo == "iloc") iloc = desde
        }
        if (iinf < 0 || iloc < 0) return null

        val interesan = HashMap<Long, Boolean>() // número de pieza -> es Exif
        val vi = m[iinf].toInt()
        val cuantas = m.num(iinf + 4, if (vi == 0) 2 else 4)
        recorrer(m, iinf + if (vi == 0) 6 else 8, m.size, cuantas) { tipo, p, fin ->
            val v = m[p].toInt()
            if (tipo != "infe" || v < 2) return@recorrer
            val ancho = if (v == 2) 2 else 4
            val id = m.num(p + 4, ancho)
            val clase = String(m, p + 4 + ancho + 2, 4, Charsets.ISO_8859_1)
            if (clase == "Exif") interesan[id] = true
            if (clase == "mime" && String(m, p, fin - p, Charsets.ISO_8859_1).contains("application/rdf+xml")) interesan[id] = false
        }
        if (interesan.isEmpty()) return emptyList()

        val v = m[iloc].toInt()
        if (v > 2) return null
        val tam = m.num(iloc + 4, 2).toInt()
        val anchoPos = tam shr 12
        val anchoLargo = (tam shr 8) and 15
        val anchoBase = (tam shr 4) and 15
        val anchoIndice = if (v == 0) 0 else tam and 15
        var p = iloc + 6
        val total = m.num(p, if (v < 2) 2 else 4).also { p += if (v < 2) 2 else 4 }
        // Sin tamaños no hay nada que leer, y un índice preparado a propósito daría miles de millones de vueltas.
        if (anchoPos + anchoLargo + anchoIndice == 0) return null
        val lugares = ArrayList<Triple<Boolean, Long, Int>>()
        var suma = 0L
        for (n in 0 until total) {
            val id = m.num(p, if (v < 2) 2 else 4).also { p += if (v < 2) 2 else 4 }
            val metodo = if (v == 0) 0 else (m.num(p, 2) and 15).toInt().also { p += 2 }
            p += 2
            val base = m.num(p, anchoBase).also { p += anchoBase }
            val trozos = m.num(p, 2).toInt().also { p += 2 }
            for (t in 0 until trozos) {
                p += anchoIndice
                val pos = m.num(p, anchoPos).also { p += anchoPos }
                val largo = m.num(p, anchoLargo).also { p += anchoLargo }
                val esExif = interesan[id] ?: continue
                if (metodo != 0 || trozos != 1 || largo !in 1..MAXIMO) return null
                // Muchas piezas pueden señalar los mismos bytes: sin este límite, una foto pequeña llenaría la memoria.
                suma += largo
                if (suma > MAXIMO) return null
                lugares += Triple(esExif, base + pos, largo.toInt())
            }
        }
        if (lugares.size != interesan.size) return null
        return lugares.map { (esExif, pos, largo) ->
            val datos = abrir()?.buffered()?.use { if (it.saltar(pos)) it.hasta(largo) else null } ?: return null
            Bloque(esExif, pos, datos)
        }
    }

    private inline fun recorrer(m: ByteArray, desde: Int, hasta: Int, maximo: Long = Long.MAX_VALUE, accion: (String, Int, Int) -> Unit) {
        var p = desde
        var n = 0L
        while (p + 8 <= hasta && n++ < maximo) {
            val largo = m.num(p, 4)
            if (largo < 8 || p + largo > hasta) return
            accion(String(m, p + 4, 4, Charsets.ISO_8859_1), p + 8, p + largo.toInt())
            p += largo.toInt()
        }
    }

    /** Dónde empieza el EXIF dentro del bloque, o null si no cuadra. */
    fun inicioTiff(b: ByteArray): Int? = if (b.size < 12) null else (4 + b.num(0, 4)).takeIf { it + 8 < b.size }?.toInt()

    private fun ByteArray.num(p: Int, cuantos: Int): Long {
        var n = 0L
        for (i in 0 until cuantos) n = (n shl 8) or (this[p + i].toLong() and 0xFF)
        return n
    }
}

internal fun InputStream.hasta(n: Int): ByteArray? {
    val datos = ByteArray(n)
    var leidos = 0
    while (leidos < n) {
        val r = read(datos, leidos, n - leidos)
        if (r <= 0) return null
        leidos += r
    }
    return datos
}

internal fun InputStream.saltar(n: Long): Boolean {
    var falta = n
    while (falta > 0) {
        val s = skip(falta)
        if (s > 0) falta -= s else if (read() < 0) return false else falta--
    }
    return true
}
