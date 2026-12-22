package dev.ktools.galeria

import java.io.InputStream

/**
 * Busca señales de ubicación en un MP4 o MOV. Android solo entiende una de las formas de guardarla,
 * así que esto cubre las demás. Recorre los bloques sin leer la imagen ni el sonido.
 */
object RastroVideo {
    private const val MAXIMO = 48L * 1024 * 1024
    private val SENALES = listOf("\u00A9xyz", "loci", "location.ISO6709", "GPSLatitude", "gpmd", "GPS ")
        .map { it.toByteArray(Charsets.ISO_8859_1) }

    /** true: hay señales. false: no las hay. null: no se pudo comprobar. */
    fun revisar(entrada: InputStream): Boolean? {
        var vioMoov = false
        val cabecera = ByteArray(8)
        while (true) {
            val leidos = entrada.llenar(cabecera)
            if (leidos == 0) return if (vioMoov) false else null
            if (leidos < 8) return null
            var largo = numero(cabecera, 0, 4) - 8
            val tipo = String(cabecera, 4, 4, Charsets.ISO_8859_1)
            if (!vioMoov && tipo.any { it.code !in 32..126 }) return null
            if (largo == -7L) { // tamaño de 64 bits
                val grande = ByteArray(8)
                if (entrada.llenar(grande) < 8) return null
                largo = numero(grande, 0, 8) - 16
            }
            if (largo == -8L) return if (vioMoov) false else null // llega hasta el final del archivo
            if (largo < 0) return null
            if (tipo == "mdat" || tipo == "free" || tipo == "skip" || tipo == "wide") {
                if (!entrada.saltar(largo)) return null
                continue
            }
            if (largo > MAXIMO) return null
            val datos = ByteArray(largo.toInt())
            if (entrada.llenar(datos) < datos.size) return null
            if (haySenales(datos)) return true
            if (tipo == "moov") vioMoov = true
        }
    }

    fun haySenales(datos: ByteArray) = SENALES.any { datos.contiene(it) }

    private fun numero(d: ByteArray, desde: Int, cuantos: Int): Long {
        var n = 0L
        for (i in 0 until cuantos) n = (n shl 8) or (d[desde + i].toLong() and 0xFF)
        return n
    }

    private fun ByteArray.contiene(patron: ByteArray): Boolean {
        for (i in 0..size - patron.size) {
            if (this[i] == patron[0] && patron.indices.all { this[i + it] == patron[it] }) return true
        }
        return false
    }

    private fun InputStream.llenar(d: ByteArray): Int {
        var n = 0
        while (n < d.size) {
            val r = read(d, n, d.size - n)
            if (r <= 0) break
            n += r
        }
        return n
    }

    private fun InputStream.saltar(n: Long): Boolean {
        var falta = n
        while (falta > 0) {
            val s = skip(falta)
            if (s > 0) falta -= s else if (read() < 0) return false else falta--
        }
        return true
    }
}
