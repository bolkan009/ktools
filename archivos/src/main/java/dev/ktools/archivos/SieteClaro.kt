package dev.ktools.archivos

import org.tukaani.xz.LZMAInputStream
import java.io.ByteArrayOutputStream
import java.io.Closeable
import java.io.DataInputStream
import java.io.File
import java.io.IOException
import java.io.RandomAccessFile
import java.security.MessageDigest
import java.util.zip.CRC32
import javax.crypto.Cipher
import javax.crypto.spec.IvParameterSpec
import javax.crypto.spec.SecretKeySpec

/**
 * Lee un 7z con contraseña como si no la tuviera, para que lo descomprima libarchive: los datos se descifran según se piden, sin el relleno
 * del cifrado, y el índice del final se sustituye por otro igual sin los pasos de descifrar. Sigue la descripción pública del formato
 * (7zFormat.txt, de 7-Zip). Nada de lo descifrado se escribe en ningún sitio.
 */
class SieteClaro(archivo: File, private val clave: CharArray) : Closeable {
    /** Unos datos seguidos: [ocupan] bytes desde [real] en el archivo, que salen como [largo] bytes desde [pos]. */
    private class Tramo(val real: Long, val ocupan: Long) {
        var pos = 0L
        var largo = ocupan
        var aes: SecretKeySpec? = null
        var iv = ByteArray(0)
    }

    private val f = RandomAccessFile(archivo, "r")
    private var tramos: List<Tramo> = emptyList()
    private val claves = HashMap<String, SecretKeySpec>()
    private val firma: ByteArray
    private val indice: ByteArray
    private val finDatos: Long
    val tamano: Long

    init {
        try {
            val b = leerDe(0, 32)
            if (b.copyOf(6).toList() != FIRMA.toList()) throw ErrorArchivo(Motivo.ZIP)
            val desde = 32 + le(b, 12, 8)
            val largo = le(b, 20, 8)
            if (desde < 32 || largo < 0 || desde + largo > f.length()) throw ErrorArchivo(Motivo.ZIP)
            var cabecera = leerDe(desde, medida(largo))
            if (crc32(cabecera) != le(b, 28, 4)) throw ErrorArchivo(Motivo.ZIP)
            // Lo normal es que el propio índice vaya comprimido, y cifrado si se ocultaron los nombres.
            while (cabecera.isNotEmpty() && cabecera[0].toInt() == 0x17) cabecera = desempaquetar(Lector(cabecera, 1))
            indice = if (cabecera.isEmpty()) cabecera else sinCifrado(cabecera)
            finDatos = tramos.lastOrNull()?.let { it.pos + it.largo } ?: 32
            tamano = finDatos + indice.size
            val propia = aLe(finDatos - 32, 8) + aLe(indice.size.toLong(), 8) + aLe(crc32(indice), 4)
            firma = b.copyOf(8) + aLe(crc32(propia), 4) + propia
        } catch (e: Throwable) {
            f.close()
            throw e
        }
    }

    override fun close() = f.close()

    /** Lee desde [pos] y devuelve cuánto, como mucho [n]. −1 al final. */
    fun leer(pos: Long, b: ByteArray, n: Int = b.size): Int {
        if (pos >= tamano) return -1
        if (pos < 32) return copiar(firma, pos.toInt(), b, n)
        if (pos >= finDatos) return copiar(indice, (pos - finDatos).toInt(), b, n)
        var a = 0
        var z = tramos.size - 1
        while (a < z) {
            val m = (a + z + 1) ushr 1
            if (tramos[m].pos <= pos) a = m else z = m - 1
        }
        val t = tramos[a]
        val dentro = pos - t.pos
        val k = minOf(n.toLong(), t.largo - dentro).toInt()
        if (t.aes != null) return copiar(descifrar(t, dentro, k), 0, b, k)
        f.seek(t.real + dentro)
        f.readFully(b, 0, k)
        return k
    }

    private fun copiar(de: ByteArray, desde: Int, a: ByteArray, n: Int): Int = minOf(n, de.size - desde).also { de.copyInto(a, 0, desde, desde + it) }

    /** Cada bloque solo depende del anterior, así que se puede empezar por cualquiera. */
    private fun descifrar(t: Tramo, desde: Long, n: Int): ByteArray {
        val q = desde / 16 * 16
        val fin = minOf(t.ocupan / 16 * 16, (desde + n + 15) / 16 * 16)
        if (fin <= q) throw ErrorArchivo(Motivo.ZIP)
        val iv = if (q == 0L) t.iv else leerDe(t.real + q - 16, 16)
        val c = Cipher.getInstance("AES/CBC/NoPadding").apply { init(Cipher.DECRYPT_MODE, t.aes, IvParameterSpec(iv)) }
        return c.doFinal(leerDe(t.real + q, (fin - q).toInt())).let { it.copyOfRange((desde - q).toInt(), it.size) }
    }

    private fun leerDe(pos: Long, n: Int): ByteArray {
        if (pos + n > f.length()) throw ErrorArchivo(Motivo.ZIP)
        f.seek(pos)
        return ByteArray(n).also(f::readFully)
    }

    // --- El índice ---

    private class Lector(val b: ByteArray, var i: Int = 0) {
        fun byte() = (b.getOrNull(i++) ?: throw ErrorArchivo(Motivo.ZIP)).toInt() and 0xff
        fun trozo(n: Int): ByteArray {
            if (n < 0 || n > b.size - i) throw ErrorArchivo(Motivo.ZIP)
            return b.copyOfRange(i, i + n).also { i += n }
        }

        /** Los unos del principio dicen cuántos bytes siguen. */
        fun numero(): Long {
            val primero = byte()
            var r = 0L
            var mascara = 0x80
            for (k in 0 until 8) {
                if (primero and mascara == 0) return r or ((primero and (mascara - 1)).toLong() shl (8 * k))
                r = r or (byte().toLong() shl (8 * k))
                mascara = mascara shr 1
            }
            return r
        }

        fun cuantos() = numero().let { if (it < 0 || it > MAXIMO_COSAS) throw ErrorArchivo(Motivo.ZIP) else it.toInt() }

        /** Salta una lista de sumas de comprobación y devuelve la primera. */
        fun sumas(n: Int): Long? {
            val todas = byte() != 0
            val puestas = if (todas) n else trozo((n + 7) / 8).withIndex().sumOf { (k, x) ->
                (0 until 8).count { k * 8 + it < n && x.toInt() and (0x80 shr it) != 0 }
            }
            val s = trozo(puestas * 4)
            return if (puestas > 0) le(s, 0, 4) else null
        }
    }

    private fun numero(n: Long): ByteArray {
        if (n in 0..0x7f) return byteArrayOf(n.toByte())
        return byteArrayOf(0xff.toByte()) + aLe(n, 8)
    }

    private class Paso(val id: List<Byte>, val entran: Int, val salen: Int, val datos: ByteArray?)

    /** Varios pasos encadenados, como «descifrar, descomprimir y deshacer el filtro». [uniones]: a qué entrada va cada salida. */
    private class Carpeta(val pasos: MutableList<Paso>, val uniones: MutableList<IntArray>, val llegan: MutableList<Int>) {
        var tamanos: MutableList<Long> = ArrayList()
    }

    private class Flujos(var datos: Long = 0, var ocupan: List<Long> = emptyList(), var carpetas: List<Carpeta> = emptyList(), var suma: Long? = null) {
        var sumasCarpetas = ByteArray(0)
    }

    private fun flujos(l: Lector): Flujos {
        val r = Flujos()
        var tipo = l.byte()
        if (tipo == 0x06) {
            r.datos = 32 + l.numero()
            val n = l.cuantos()
            while (true) {
                when (l.byte()) {
                    0x00 -> break
                    0x09 -> r.ocupan = List(n) { l.numero().also { x -> if (x < 0) throw ErrorArchivo(Motivo.ZIP) } }
                    0x0a -> l.sumas(n)
                    else -> throw ErrorArchivo(Motivo.ZIP)
                }
            }
            tipo = l.byte()
        }
        if (tipo == 0x07) {
            if (l.byte() != 0x0b) throw ErrorArchivo(Motivo.ZIP)
            val n = l.cuantos()
            if (l.byte() != 0) throw ErrorArchivo(Motivo.SIN_SOPORTE)
            r.carpetas = List(n) { carpeta(l) }
            if (l.byte() != 0x0c) throw ErrorArchivo(Motivo.ZIP)
            for (c in r.carpetas) c.tamanos = MutableList(c.pasos.sumOf { it.salen }) { l.numero() }
            while (true) {
                val antes = l.i
                when (l.byte()) {
                    0x00 -> break
                    0x0a -> {
                        r.suma = l.sumas(n)
                        r.sumasCarpetas = l.b.copyOfRange(antes, l.i)
                    }
                    else -> throw ErrorArchivo(Motivo.ZIP)
                }
            }
        } else l.i--
        return r
    }

    private fun carpeta(l: Lector): Carpeta {
        val pasos = MutableList(l.cuantos().also { if (it !in 1..32) throw ErrorArchivo(Motivo.ZIP) }) {
            val m = l.byte()
            if (m and 0xc0 != 0) throw ErrorArchivo(Motivo.SIN_SOPORTE)
            val id = l.trozo(m and 0xf).toList()
            val complejo = m and 0x10 != 0
            val entran = if (complejo) l.cuantos() else 1
            val salen = if (complejo) l.cuantos() else 1
            if (entran > 32 || salen > 32) throw ErrorArchivo(Motivo.ZIP)
            Paso(id, entran, salen, if (m and 0x20 != 0) l.trozo(l.cuantos()) else null)
        }
        val uniones = MutableList(pasos.sumOf { it.salen } - 1) { intArrayOf(l.cuantos(), l.cuantos()) }
        val entradas = pasos.sumOf { it.entran }
        val n = entradas - uniones.size
        if (n < 1) throw ErrorArchivo(Motivo.ZIP)
        val llegan = if (n == 1) mutableListOf((0 until entradas).firstOrNull { e -> uniones.none { it[0] == e } } ?: throw ErrorArchivo(Motivo.ZIP))
        else MutableList(n) { l.cuantos() }
        return Carpeta(pasos, uniones, llegan)
    }

    /** Quita de la carpeta los pasos de descifrado y apunta en sus tramos que habrá que descifrarlos al leerlos. */
    private fun quitarCifrado(c: Carpeta, suyos: List<Tramo>) {
        while (true) {
            val cual = c.pasos.indexOfFirst { it.id == AES }
            if (cual < 0) return
            val paso = c.pasos[cual]
            val entrada = c.pasos.take(cual).sumOf { it.entran }
            val salida = c.pasos.take(cual).sumOf { it.salen }
            val llega = c.llegan.indexOf(entrada)
            if (llega < 0 || paso.entran != 1 || paso.salen != 1) throw ErrorArchivo(Motivo.SIN_SOPORTE)
            val t = suyos[llega]
            if (t.aes != null) throw ErrorArchivo(Motivo.SIN_SOPORTE)
            val (aes, iv) = claveDe(paso.datos ?: throw ErrorArchivo(Motivo.ZIP))
            t.aes = aes
            t.iv = iv
            t.largo = c.tamanos[salida]
            if (t.largo < 0 || t.largo > t.ocupan / 16 * 16) throw ErrorArchivo(Motivo.ZIP)
            // libarchive se queda sin datos al final de lo comprimido con PPMd si no le sobra algo: se le deja el relleno.
            if (c.pasos.any { it.id == PPMD }) t.largo = t.ocupan / 16 * 16
            if (c.pasos.size == 1) {
                c.pasos[0] = Paso(COPIA, 1, 1, null)
                return
            }
            // Lo que salía de descifrar pasa a llegar directamente del archivo.
            val union = c.uniones.firstOrNull { it[1] == salida } ?: throw ErrorArchivo(Motivo.SIN_SOPORTE)
            c.uniones -= union
            c.llegan[llega] = union[0]
            c.pasos.removeAt(cual)
            c.tamanos.removeAt(salida)
            for (u in c.uniones) {
                if (u[0] > entrada) u[0]--
                if (u[1] > salida) u[1]--
            }
            for (k in c.llegan.indices) if (c.llegan[k] > entrada) c.llegan[k]--
        }
    }

    private fun repartir(r: Flujos): List<Tramo> {
        var real = r.datos
        val todos = r.ocupan.map { n -> Tramo(real, n).also { real += n } }
        if (r.datos < 32 || real < 0 || real > f.length()) throw ErrorArchivo(Motivo.ZIP)
        var k = 0
        for (c in r.carpetas) {
            if (k + c.llegan.size > todos.size) throw ErrorArchivo(Motivo.ZIP)
            quitarCifrado(c, todos.subList(k, k + c.llegan.size))
            k += c.llegan.size
        }
        var pos = 32L
        for (t in todos) {
            t.pos = pos
            pos += t.largo
        }
        return todos
    }

    private fun desempaquetar(l: Lector): ByteArray {
        val r = flujos(l)
        val c = r.carpetas.singleOrNull() ?: throw ErrorArchivo(Motivo.ZIP)
        val t = repartir(r).singleOrNull() ?: throw ErrorArchivo(Motivo.ZIP)
        val conClave = t.aes != null
        try {
            val paso = c.pasos.singleOrNull() ?: throw ErrorArchivo(Motivo.SIN_SOPORTE)
            val largo = medida(c.tamanos[0])
            val dato = if (conClave) descifrar(t, 0, medida(t.largo)) else leerDe(t.real, medida(t.largo))
            val b = when (paso.id) {
                COPIA -> dato.copyOf(largo)
                LZMA -> {
                    val p = paso.datos?.takeIf { it.size == 5 } ?: throw ErrorArchivo(Motivo.ZIP)
                    val diccionario = medida(minOf(le(p, 1, 4), maxOf(largo.toLong(), 4096)))
                    LZMAInputStream(dato.inputStream(), largo.toLong(), p[0], diccionario).use { e ->
                        ByteArray(largo).also { DataInputStream(e).readFully(it) }
                    }
                }
                else -> throw ErrorArchivo(Motivo.SIN_SOPORTE)
            }
            if (r.suma != null && crc32(b) != r.suma) throw IOException("suma")
            return b
        } catch (e: ErrorArchivo) {
            throw e
        } catch (e: IOException) {
            throw ErrorArchivo(if (conClave) Motivo.CONTRASENA else Motivo.ZIP)
        }
    }

    private fun sinCifrado(b: ByteArray): ByteArray {
        val l = Lector(b)
        if (l.byte() != 0x01) throw ErrorArchivo(Motivo.ZIP)
        var tipo = l.byte()
        if (tipo == 0x02) {
            while (l.byte() != 0) l.trozo(l.cuantos())
            tipo = l.byte()
        }
        if (tipo == 0x03) throw ErrorArchivo(Motivo.SIN_SOPORTE)
        if (tipo != 0x04) return b // no hay nada con contenido
        val r = flujos(l)
        tramos = repartir(r)
        val s = ByteArrayOutputStream(b.size)
        fun mas(vararg x: Int) = x.forEach(s::write)
        fun mas(n: Long) = s.write(numero(n))
        mas(0x01, 0x04)
        if (r.ocupan.isNotEmpty()) {
            mas(0x06)
            mas(0L)
            mas(tramos.size.toLong())
            mas(0x09)
            tramos.forEach { mas(it.largo) }
            mas(0x00)
        }
        if (r.carpetas.isNotEmpty()) {
            mas(0x07, 0x0b)
            mas(r.carpetas.size.toLong())
            mas(0x00)
            for (c in r.carpetas) {
                mas(c.pasos.size.toLong())
                for (p in c.pasos) {
                    val complejo = p.entran != 1 || p.salen != 1
                    mas(p.id.size or (if (complejo) 0x10 else 0) or if (p.datos != null) 0x20 else 0)
                    s.write(p.id.toByteArray())
                    if (complejo) { mas(p.entran.toLong()); mas(p.salen.toLong()) }
                    if (p.datos != null) { mas(p.datos.size.toLong()); s.write(p.datos) }
                }
                for (u in c.uniones) { mas(u[0].toLong()); mas(u[1].toLong()) }
                if (c.llegan.size > 1) c.llegan.forEach { mas(it.toLong()) }
            }
            mas(0x0c)
            for (c in r.carpetas) c.tamanos.forEach(::mas)
            s.write(r.sumasCarpetas)
            mas(0x00)
        }
        s.write(b, l.i, b.size - l.i)
        return s.toByteArray()
    }

    private fun claveDe(p: ByteArray): Pair<SecretKeySpec, ByteArray> {
        val l = Lector(p)
        val a = l.byte()
        var sal = ByteArray(0)
        var iv = ByteArray(0)
        if (a and 0xc0 != 0) {
            val b = l.byte()
            sal = l.trozo((a shr 7 and 1) + (b shr 4))
            iv = l.trozo((a shr 6 and 1) + (b and 0xf))
        }
        val vueltas = a and 0x3f
        val aes = claves.getOrPut(sal.joinToString(",") + "/" + vueltas) {
            val octetos = String(clave).toByteArray(Charsets.UTF_16LE)
            if (vueltas == 0x3f) return@getOrPut SecretKeySpec((sal + octetos).copyOf(32), "AES")
            if (vueltas > 24) throw ErrorArchivo(Motivo.SIN_SOPORTE)
            val h = MessageDigest.getInstance("SHA-256")
            val fijo = sal.size + octetos.size
            val vuelta = (sal + octetos).copyOf(fijo + 8)
            for (i in 0L until (1L shl vueltas)) {
                h.update(vuelta)
                var k = fijo
                while (k < vuelta.size && ++vuelta[k] == 0.toByte()) k++
            }
            SecretKeySpec(h.digest(), "AES")
        }
        return aes to iv.copyOf(16)
    }

    private companion object {
        val FIRMA = byteArrayOf(0x37, 0x7a, 0xbc.toByte(), 0xaf.toByte(), 0x27, 0x1c)
        val AES = listOf<Byte>(0x06, 0xf1.toByte(), 0x07, 0x01)
        val LZMA = listOf<Byte>(0x03, 0x01, 0x01)
        val PPMD = listOf<Byte>(0x03, 0x04, 0x01)
        val COPIA = listOf<Byte>(0x00)
        const val MAXIMO_COSAS = 10_000_000L

        /** El índice se lee entero en memoria. */
        fun medida(n: Long): Int = if (n < 0 || n > 128 * 1024 * 1024) throw ErrorArchivo(Motivo.ZIP) else n.toInt()
        fun crc32(b: ByteArray) = CRC32().run { update(b); value }
        fun le(b: ByteArray, desde: Int, n: Int): Long {
            var r = 0L
            for (i in 0 until n) r = r or ((b[desde + i].toLong() and 0xff) shl (8 * i))
            return r
        }

        fun aLe(x: Long, n: Int) = ByteArray(n) { (x ushr (8 * it)).toByte() }
    }
}
