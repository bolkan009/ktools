package dev.ktools.archivos

import java.io.DataInputStream
import java.io.EOFException
import java.io.File
import java.io.FilterInputStream
import java.io.InputStream
import java.io.RandomAccessFile
import java.security.MessageDigest
import java.util.zip.CRC32
import javax.crypto.Cipher
import javax.crypto.Mac
import javax.crypto.spec.IvParameterSpec
import javax.crypto.spec.SecretKeySpec

/**
 * Lee un RAR con contraseña como si no la tuviera: descifra cabeceras y datos al vuelo y entrega un RAR normal, que libarchive ya sabe
 * descomprimir. Un RAR 5 en partes sale además como si fuera de una sola pieza, porque libarchive a veces se pierde al pasar de una
 * parte a otra. Hecho a partir de la descripción pública del formato (rarlab.com/technote.htm). Cubre RAR 5 y RAR 3 y 4.
 *
 * [partes] son los volúmenes en orden. Con [soloLista] se saltan los datos, que en un archivo grande es lo que tarda. Nada de lo descifrado se escribe en ningún sitio.
 */
class RarClaro private constructor(
    private val partes: List<File>,
    private val clave: CharArray?,
    private val soloLista: Boolean,
    private val midiendo: Boolean,
) : InputStream() {
    constructor(partes: List<File>, clave: CharArray?, soloLista: Boolean = false) : this(partes, clave, soloLista, false)

    /** De cada archivo, en el orden en que aparecen: la suma de comprobación tal como quedó en el RAR, y lo que ocupa entre todas las partes. */
    private class Suma(var crc: Long = -1, var mac: SecretKeySpec? = null, var ocupa: Long = 0)

    private val sumas = ArrayList<Suma>()
    private var medidas: List<Suma> = emptyList()
    private var siguienteParte = 0
    private var entrada: Entrada? = null
    private var cinco = false

    private var listo = ByteArray(0) // lo que ya se puede entregar
    private var desde = 0
    private var acabada = false // esta parte: detrás de su bloque final puede quedar relleno
    private var porLeer = 0L // datos cifrados o no que quedan de este archivo en esta parte
    private var porEntregar = 0L // sin el relleno que añade el cifrado
    private var descifrar: Cipher? = null
    private var cifrado: Cifrado? = null // el del archivo en curso, que puede seguir en otra parte

    private var claveCabeceras: Claves? = null
    private var cabecerasRar4 = false
    private val calculadas = HashMap<String, Claves>()

    private class Cuenta(e: InputStream) : FilterInputStream(e) {
        var n = 0L
        override fun read() = super.read().also { if (it >= 0) n++ }
        override fun read(b: ByteArray, off: Int, len: Int) = super.read(b, off, len).also { if (it > 0) n += it }
        override fun skip(k: Long) = super.skip(k).also { n += it }
    }

    /** Un volumen, sabiendo siempre por qué byte va. */
    private class Entrada(val cuenta: Cuenta) : DataInputStream(cuenta) {
        constructor(f: File) : this(Cuenta(f.inputStream().buffered(BLOQUE)))
    }

    private class Claves(val aes: SecretKeySpec, val iv: ByteArray?, val mac: SecretKeySpec?, val prueba: ByteArray?)

    /** Comprueba el archivo número [cual] con el CRC de lo que salió. false: está dañado. */
    fun coincide(cual: Int, crc: Long): Boolean {
        val s = sumas.getOrNull(cual) ?: return true
        if (s.crc < 0) return true
        val mac = s.mac ?: return s.crc == crc
        // RAR 5 no guarda el CRC a la vista, para no dar pistas del contenido.
        val d = Mac.getInstance("HmacSHA256").run { init(mac); doFinal(ByteArray(4) { (crc shr (8 * it)).toByte() }) }
        var r = 0L
        d.forEachIndexed { i, b -> r = r xor ((b.toLong() and 0xff) shl ((i and 3) * 8)) }
        return r == s.crc
    }

    override fun read(): Int = ByteArray(1).let { if (read(it, 0, 1) < 0) -1 else it[0].toInt() and 0xff }

    override fun read(b: ByteArray, off: Int, len: Int): Int {
        if (len == 0) return 0
        while (true) {
            if (desde < listo.size) {
                val n = minOf(len, listo.size - desde)
                listo.copyInto(b, off, desde, desde + n)
                desde += n
                return n
            }
            if (porLeer > 0) datos() else if (!bloque()) return -1
        }
    }

    override fun close() { entrada?.close() }

    private fun entregar(b: ByteArray) {
        listo = b
        desde = 0
    }

    private fun datos() {
        val b = ByteArray(minOf(porLeer, BLOQUE.toLong()).toInt())
        try {
            entrada!!.readFully(b)
        } catch (e: EOFException) {
            throw ErrorArchivo(Motivo.ZIP)
        }
        porLeer -= b.size
        val claro = descifrar?.let { it.update(b) ?: ByteArray(0) } ?: b
        val n = minOf(porEntregar, claro.size.toLong()).toInt()
        porEntregar -= n
        entregar(if (n == claro.size) claro else claro.copyOf(n))
    }

    /** Prepara la entrega de los datos que siguen a una cabecera: [ocupa] bytes en el RAR, que quedan en [sale]. */
    private fun seguirCon(ocupa: Long, sale: Long, c: Cipher?) {
        porLeer = ocupa
        porEntregar = sale
        descifrar = c
        if (soloLista || midiendo) {
            saltar(entrada!!, ocupa)
            porLeer = 0
        }
    }

    /**
     * Los datos cifrados de un archivo, que forman una sola tira aunque estén repartidos entre partes. El cifrado los rellena hasta un
     * múltiplo de 16, y ese relleno hay que quitarlo: en lo guardado sin comprimir acabaría dentro del archivo, y en lo comprimido con
     * RAR 5 libarchive lo toma por otro bloque. Para saber dónde acaba lo comprimido se salta de un bloque al siguiente hasta el último.
     */
    private inner class Cifrado(private val k: Claves, private val vector: ByteArray, private var fin: Long, private val saltarBloques: Boolean) {
        val cipher: Cipher = Cipher.getInstance("AES/CBC/NoPadding").apply { init(Cipher.DECRYPT_MODE, k.aes, IvParameterSpec(vector)) }
        private var total = 0L // cifrado, hasta el final de esta parte
        private var cola = ByteArray(0) // el final cifrado de la parte anterior
        private var mirar = 0L // dónde sigue la cabecera del bloque
        private var visto = ByteArray(0)

        /** Cuántos bytes descifrados saldrán de esta parte, que guarda [ocupa] cifrados. */
        fun sumar(ocupa: Long): Long {
            val antes = total
            total += ocupa
            val hasta = total / 16 * 16 // el trozo suelto se descifra cuando llegue el resto
            if (saltarBloques && !soloLista) RandomAccessFile(partes[siguienteParte - 1], "r").use { f ->
                fun cifrados(desde: Long, n: Int): ByteArray {
                    val b = ByteArray(n)
                    for (i in 0 until n) {
                        val p = desde + i
                        if (p >= antes) {
                            f.seek(entrada!!.cuenta.n + p - antes)
                            f.readFully(b, i, n - i)
                            break
                        }
                        b[i] = cola[(cola.size - (antes - p)).toInt()]
                    }
                    return b
                }
                var tenido = -1L
                var claro = ByteArray(0)
                while (fin == Long.MAX_VALUE && mirar < hasta) {
                    val q = mirar / 16 * 16
                    if (q != tenido) {
                        val c = Cipher.getInstance("AES/CBC/NoPadding")
                        c.init(Cipher.DECRYPT_MODE, k.aes, IvParameterSpec(if (q == 0L) vector else cifrados(q - 16, 16)))
                        claro = c.update(cifrados(q, 16))
                        tenido = q
                    }
                    visto += claro[(mirar++ - q).toInt()]
                    val marcas = visto[0].toInt()
                    val bytes = (marcas shr 3 and 3) + 1
                    if (visto.size < 2 + bytes) continue
                    var suma = 0x5a xor marcas
                    var largo = 0L
                    for (i in 0 until bytes) {
                        suma = suma xor visto[2 + i].toInt()
                        largo = largo or ((visto[2 + i].toLong() and 0xff) shl (8 * i))
                    }
                    if (bytes > 3 || (suma xor visto[1].toInt()) and 0xff != 0) throw ErrorArchivo(Motivo.CONTRASENA)
                    mirar += largo
                    visto = ByteArray(0)
                    if (marcas and 0x40 != 0) fin = mirar
                }
                val desde = maxOf(antes - cola.size, hasta - 16, 0)
                cola = cifrados(desde, (total - desde).toInt())
            }
            return maxOf(0, minOf(hasta, fin) - minOf(antes / 16 * 16, fin))
        }
    }

    /** Pasa a la siguiente cabecera, o a la siguiente parte. */
    private fun bloque(): Boolean {
        val e = entrada ?: return abrirParte()
        val primero = if (acabada) -1 else e.read()
        if (primero < 0) return abrirParte()
        try {
            if (cinco) bloque5(e, primero) else bloque4(e, primero)
        } catch (x: EOFException) {
            // Con otra contraseña, el largo de la cabecera sale disparatado.
            throw ErrorArchivo(if (claveCabeceras != null || cabecerasRar4) Motivo.CONTRASENA else Motivo.ZIP)
        }
        return true
    }

    private fun abrirParte(): Boolean {
        entrada?.close()
        entrada = null
        val f = partes.getOrNull(siguienteParte++) ?: return false
        val e = Entrada(f)
        entrada = e
        acabada = false
        claveCabeceras = null
        cabecerasRar4 = false
        val firma = ByteArray(7).also(e::readFully)
        if (String(firma, 0, 6, Charsets.ISO_8859_1) != "Rar!\u001a\u0007") throw ErrorArchivo(Motivo.ZIP)
        cinco = firma[6].toInt() == 1
        if (cinco) firma5(firma + e.readByte()) else entregar(firma)
        return true
    }

    // --- RAR 5 ---

    private fun firma5(b: ByteArray) {
        if (siguienteParte > 1) return // de una sola pieza: solo cuenta la primera
        entregar(b)
        if (partes.size > 1 && !soloLista && !midiendo) medidas = RarClaro(partes, clave, soloLista = false, midiendo = true).use {
            while (it.bloque()) Unit
            it.sumas
        }
    }

    private class Lector(val b: ByteArray, var i: Int = 0) {
        fun byte() = (b.getOrNull(i++) ?: throw ErrorArchivo(Motivo.ZIP)).toInt() and 0xff
        fun trozo(n: Int): ByteArray {
            if (n < 0 || i + n > b.size) throw ErrorArchivo(Motivo.ZIP)
            return b.copyOfRange(i, i + n).also { i += n }
        }

        /** Número de largo variable: 7 bits por byte. */
        fun numero(): Long {
            var r = 0L
            for (k in 0 until 10) {
                val x = byte()
                r = r or ((x and 0x7f).toLong() shl (7 * k))
                if (x and 0x80 == 0) return r
            }
            throw ErrorArchivo(Motivo.ZIP)
        }

        fun entero() = numero().let { if (it < 0 || it > MAXIMO) throw ErrorArchivo(Motivo.ZIP) else it.toInt() }
    }

    private fun numero(n: Long): ByteArray {
        val r = ArrayList<Byte>()
        var x = n
        do {
            val mas = x ushr 7 != 0L
            r += ((x and 0x7f) or if (mas) 0x80 else 0).toByte()
            x = x ushr 7
        } while (mas)
        return r.toByteArray()
    }

    private fun bloque5(e: Entrada, primero: Int) {
        val k = claveCabeceras
        // Una cabecera: CRC32, largo y contenido. Si van cifradas, delante lleva su vector y ocupa múltiplos de 16.
        val cabecera: ByteArray
        val crc: Long
        if (k != null) {
            val iv = byteArrayOf(primero.toByte()) + ByteArray(15).also(e::readFully)
            val c = Cipher.getInstance("AES/CBC/NoPadding").apply { init(Cipher.DECRYPT_MODE, k.aes, IvParameterSpec(iv)) }
            var claro = c.update(ByteArray(16).also(e::readFully))
            val l = Lector(claro, 4)
            val largo = l.entero()
            val total = l.i + largo
            val quedan = (total + 15) / 16 * 16 - 16
            if (quedan > 0) claro += c.update(ByteArray(quedan).also(e::readFully))
            crc = le(claro, 0, 4)
            cabecera = claro.copyOfRange(4, total)
        } else {
            val inicio = byteArrayOf(primero.toByte()) + ByteArray(3).also(e::readFully)
            crc = le(inicio, 0, 4)
            var largo = ByteArray(0)
            do largo += e.readByte() while (largo.last() < 0 && largo.size < 4)
            cabecera = largo + ByteArray(Lector(largo).entero()).also(e::readFully)
        }
        if (crc32(cabecera) != crc) throw ErrorArchivo(if (k != null) Motivo.CONTRASENA else Motivo.ZIP)

        val l = Lector(cabecera)
        l.entero()
        val contenido = l.i
        val tipo = l.entero()
        val marcas = l.numero()
        val extra = if (marcas and 1L != 0L) l.entero() else 0
        val ocupa = if (marcas and 2L != 0L) l.numero() else 0L
        if (ocupa < 0) throw ErrorArchivo(Motivo.ZIP)
        when (tipo) {
            4 -> { // desde aquí las cabeceras van cifradas
                if (l.numero() != 0L) throw ErrorArchivo(Motivo.SIN_SOPORTE)
                val conPrueba = l.numero() and 1L != 0L
                val vueltas = l.byte()
                val sal = l.trozo(16)
                claveCabeceras = claves5(sal, vueltas, if (conPrueba) l.trozo(12) else null)
            }
            2 -> archivo5(cabecera, l, contenido, marcas, extra, ocupa)
            3 -> saltar(e, ocupa) // comentarios, datos de recuperación…
            1 -> if (siguienteParte == 1) {
                // Fuera las marcas de volumen (1) y de número de volumen (2), que lleva detrás el número.
                val propias = l.numero()
                if (propias and 2L != 0L) l.numero()
                entregar(empaquetar5(numero(1) + numero(marcas and 1L.inv()) + numero(propias and 3L.inv())))
            }
            5 -> {
                acabada = true
                if (siguienteParte == partes.size) entregar(empaquetar5(numero(5) + numero(marcas and 1L.inv()) + numero(0)))
            }
            else -> saltar(e, ocupa)
        }
    }

    private fun archivo5(cabecera: ByteArray, l: Lector, contenido: Int, marcas: Long, extra: Int, ocupa: Long) {
        val inicio = l.i
        val propias = l.numero()
        val tamano = l.numero()
        l.numero() // atributos
        if (propias and 2L != 0L) l.trozo(4) // fecha
        val antesCrc = l.i
        val crc = if (propias and 4L != 0L) le(l.trozo(4), 0, 4) else -1L
        val compresion = l.numero()
        val trasCompresion = l.i
        val finPropio = cabecera.size - extra
        if (finPropio < l.i) throw ErrorArchivo(Motivo.ZIP)

        val sigue = marcas and SIGUE_DE_ANTES != 0L
        val guardado = compresion shr 7 and 7 == 0L
        var c: Cifrado? = null
        var mac: SecretKeySpec? = null
        var extras = ByteArray(0)
        val x = Lector(cabecera, finPropio)
        while (x.i < cabecera.size) {
            val largo = x.entero()
            val dato = x.trozo(largo)
            val y = Lector(dato)
            when (y.entero()) {
                1 -> {
                    if (y.numero() != 0L) throw ErrorArchivo(Motivo.SIN_SOPORTE)
                    val m = y.numero()
                    val vueltas = y.byte()
                    val sal = y.trozo(16)
                    val iv = y.trozo(16)
                    val k = claves5(sal, vueltas, if (m and 1L != 0L) y.trozo(12) else null)
                    val fin = if (tamano == 0L) 0L else if (guardado && propias and 8L == 0L) tamano else Long.MAX_VALUE
                    c = cifrado.takeIf { sigue } ?: Cifrado(k, iv, fin, !guardado)
                    if (m and 2L != 0L) mac = k.mac
                }
                // Huella BLAKE2: es de cada parte, y con contraseña puede ir disfrazada.
                2 -> if (c == null && marcas and (SIGUE_DE_ANTES or SIGUE_DESPUES) == 0L) extras += numero(largo.toLong()) + dato
                else -> extras += numero(largo.toLong()) + dato
            }
        }
        if (!sigue) sumas += Suma()
        val suma = sumas.lastOrNull() ?: throw ErrorArchivo(Motivo.ZIP)
        if (marcas and SIGUE_DESPUES == 0L) { suma.crc = crc; suma.mac = mac }

        cifrado = c
        val sale = c?.sumar(ocupa) ?: ocupa
        suma.ocupa += sale
        seguirCon(ocupa, sale, c?.cipher)
        if (sigue || midiendo) return
        val dicho = if (soloLista) 0 else medidas.getOrNull(sumas.size - 1)?.ocupa ?: sale
        // Lo que no trae datos se da por guardado sin comprimir (y, en una lista, sin depender de lo anterior): libarchive los echaría en falta.
        val modo = if (soloLista) compresion and 0x3c0L.inv() else if (tamano == 0L && propias and 8L == 0L) compresion and 0x380L.inv() else compresion
        // Sin el CRC, que aquí puede no ser el de verdad: lo comprueba coincide().
        val cuerpo = numero(propias and 4L.inv()) + cabecera.copyOfRange(inicio + numero(propias).size, antesCrc) + numero(modo) + cabecera.copyOfRange(trasCompresion, finPropio)
        val nuevas = (marcas and (1L or SIGUE_DESPUES).inv()) or if (extras.isNotEmpty()) 1L else 0L
        entregar(
            empaquetar5(
                numero(2) + numero(nuevas) + (if (extras.isNotEmpty()) numero(extras.size.toLong()) else ByteArray(0)) +
                    (if (marcas and 2L != 0L) numero(dicho) else ByteArray(0)) + cuerpo + extras,
            ),
        )
    }

    private fun empaquetar5(contenido: ByteArray): ByteArray {
        val b = numero(contenido.size.toLong()) + contenido
        return aLe(crc32(b), 4) + b
    }

    private fun claves5(sal: ByteArray, vueltas: Int, prueba: ByteArray?): Claves {
        val clave = clave ?: throw ErrorArchivo(Motivo.FALTA_CLAVE)
        if (vueltas > 24) throw ErrorArchivo(Motivo.SIN_SOPORTE)
        val k = calculadas.getOrPut(sal.hex() + vueltas) {
            // PBKDF2 con HMAC-SHA256, y dos claves más sacadas 16 y 32 vueltas después.
            val octetos = String(clave).toByteArray()
            val h = Mac.getInstance("HmacSHA256").apply { init(SecretKeySpec(octetos, "HmacSHA256")) }
            var u = h.doFinal(sal + byteArrayOf(0, 0, 0, 1))
            val f = u.copyOf()
            fun mas(n: Int): ByteArray {
                repeat(n) {
                    u = h.doFinal(u)
                    for (i in f.indices) f[i] = (f[i].toInt() xor u[i].toInt()).toByte()
                }
                return f.copyOf()
            }
            val aes = mas((1 shl vueltas) - 1)
            val mac = mas(16)
            val comprobar = ByteArray(8)
            mas(16).forEachIndexed { i, b -> comprobar[i and 7] = (comprobar[i and 7].toInt() xor b.toInt()).toByte() }
            Claves(SecretKeySpec(aes, "AES"), null, SecretKeySpec(mac, "HmacSHA256"), comprobar)
        }
        // Los últimos 4 bytes dicen si la propia prueba está sana.
        if (prueba != null && MessageDigest.getInstance("SHA-256").digest(prueba.copyOf(8)).copyOf(4).contentEquals(prueba.copyOfRange(8, 12)) &&
            !prueba.copyOf(8).contentEquals(k.prueba)
        ) throw ErrorArchivo(Motivo.CONTRASENA)
        return k
    }

    // --- RAR 3 y 4 ---

    private fun bloque4(e: Entrada, primero: Int) {
        var b: ByteArray
        if (cabecerasRar4) {
            val sal = byteArrayOf(primero.toByte()) + ByteArray(7).also(e::readFully)
            val c = cifra4(sal)
            b = c.update(ByteArray(16).also(e::readFully))
            val largo = le(b, 5, 2).toInt()
            if (largo < 7) throw ErrorArchivo(Motivo.CONTRASENA)
            val quedan = (largo + 15) / 16 * 16 - 16
            if (quedan > 0) b += c.update(ByteArray(quedan).also(e::readFully))
            b = b.copyOf(largo)
        } else {
            b = byteArrayOf(primero.toByte()) + ByteArray(6).also(e::readFully)
            val largo = le(b, 5, 2).toInt()
            if (largo < 7) throw ErrorArchivo(Motivo.ZIP)
            b += ByteArray(largo - 7).also(e::readFully)
        }
        val tipo = b[2].toInt() and 0xff
        var marcas = le(b, 3, 2).toInt()
        if (crc32(b.copyOfRange(2, b.size)) and 0xffff != le(b, 0, 2)) throw ErrorArchivo(if (cabecerasRar4) Motivo.CONTRASENA else Motivo.ZIP)
        when (tipo) {
            0x73 -> {
                cabecerasRar4 = marcas and 0x80 != 0
                marcas = marcas and 0x80.inv()
                aLe(marcas.toLong(), 2).copyInto(b, 3)
                entregar(empaquetar4(b))
            }
            0x74 -> archivo4(b, marcas)
            0x7b -> {
                acabada = true
                entregar(b)
            }
            else -> saltar(e, if (marcas and 0x8000 != 0 && b.size >= 11) le(b, 7, 4) else 0) // comentarios, recuperación…
        }
    }

    private fun archivo4(b: ByteArray, marcas: Int) {
        if (b.size < 32) throw ErrorArchivo(Motivo.ZIP)
        val grande = marcas and 0x100 != 0
        val nombre = if (grande) 40 else 32
        val finNombre = nombre + le(b, 26, 2).toInt()
        if (finNombre > b.size) throw ErrorArchivo(Motivo.ZIP)
        val ocupa = le(b, 7, 4) or if (grande) le(b, 32, 4) shl 32 else 0L
        val tamano = le(b, 11, 4) or if (grande) le(b, 36, 4) shl 32 else 0L
        val conClave = marcas and 4 != 0
        val conSal = marcas and 0x400 != 0
        if (ocupa < 0) throw ErrorArchivo(Motivo.ZIP)
        // Antes de RAR 2.9 se usaba otro cifrado, abandonado en 2002.
        if (conClave && (b[24].toInt() and 0xff) < 29) throw ErrorArchivo(Motivo.SIN_SOPORTE)
        val sigue = marcas and 1 != 0
        if (!sigue) sumas += Suma()
        // El CRC del archivo entero está en la última parte.
        if (marcas and 2 == 0) sumas.lastOrNull()?.crc = le(b, 16, 4)

        val finSal = finNombre + if (conSal) 8 else 0
        if (finSal > b.size) throw ErrorArchivo(Motivo.ZIP)
        val c = if (!conClave) null else cifrado.takeIf { sigue } ?: run {
            val k = claves4(if (conSal) b.copyOfRange(finNombre, finSal) else ByteArray(0))
            Cifrado(k, k.iv!!, if (b[25].toInt() == 0x30) tamano else Long.MAX_VALUE, false)
        }
        cifrado = c
        val sale = c?.sumar(ocupa) ?: ocupa
        val dicho = if (soloLista) 0 else sale
        val nueva = b.copyOf(finNombre) + b.copyOfRange(finSal, b.size)
        aLe((marcas and (0x4 or 0x400).inv()).toLong(), 2).copyInto(nueva, 3)
        aLe(nueva.size.toLong(), 2).copyInto(nueva, 5)
        aLe(dicho and 0xffffffffL, 4).copyInto(nueva, 7)
        if (grande) aLe(dicho ushr 32, 4).copyInto(nueva, 32)
        entregar(empaquetar4(nueva))
        seguirCon(ocupa, sale, c?.cipher)
    }

    private fun empaquetar4(b: ByteArray): ByteArray {
        aLe(crc32(b.copyOfRange(2, b.size)) and 0xffff, 2).copyInto(b, 0)
        return b
    }

    private fun cifra4(sal: ByteArray): Cipher =
        claves4(sal).let { Cipher.getInstance("AES/CBC/NoPadding").apply { init(Cipher.DECRYPT_MODE, it.aes, IvParameterSpec(it.iv)) } }

    private fun claves4(sal: ByteArray): Claves =
        calculadas.getOrPut(sal.hex()) {
            val clave = clave ?: throw ErrorArchivo(Motivo.FALTA_CLAVE)
            // Con más de 28 letras, WinRAR modificaba la contraseña mientras calculaba la clave: sin imitar eso no saldría.
            if (clave.size > 28) throw ErrorArchivo(Motivo.SIN_SOPORTE)
            val semilla = String(clave).toByteArray(Charsets.UTF_16LE) + sal
            val h = MessageDigest.getInstance("SHA-1")
            val iv = ByteArray(16)
            val vuelta = semilla.copyOf(semilla.size + 3)
            for (i in 0 until VUELTAS4) {
                aLe(i.toLong(), 3).copyInto(vuelta, semilla.size)
                h.update(vuelta)
                if (i % (VUELTAS4 / 16) == 0) iv[i / (VUELTAS4 / 16)] = (h.clone() as MessageDigest).digest()[19]
            }
            val d = h.digest()
            Claves(SecretKeySpec(ByteArray(16) { d[it / 4 * 4 + 3 - it % 4] }, "AES"), iv, null, null)
        }

    // --- Comunes ---

    private fun saltar(e: Entrada, n: Long) {
        var quedan = n
        while (quedan > 0) {
            val k = e.skip(quedan)
            if (k > 0) quedan -= k else { e.readByte(); quedan-- }
        }
    }

    private companion object {
        const val BLOQUE = 64 * 1024 // múltiplo de 16
        const val MAXIMO = 2 * 1024 * 1024 // de una cabecera
        const val VUELTAS4 = 0x40000
        const val SIGUE_DE_ANTES = 8L
        const val SIGUE_DESPUES = 16L

        fun crc32(b: ByteArray) = CRC32().run { update(b); value }
        fun le(b: ByteArray, desde: Int, n: Int): Long {
            var r = 0L
            for (i in 0 until n) r = r or ((b[desde + i].toLong() and 0xff) shl (8 * i))
            return r
        }

        fun aLe(x: Long, n: Int) = ByteArray(n) { (x ushr (8 * it)).toByte() }
        fun ByteArray.hex() = joinToString("") { "%02x".format(it) }
    }
}
