package dev.ktools.galeria

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.nio.ByteBuffer
import java.nio.channels.FileChannel
import java.security.GeneralSecurityException
import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.Mac
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

/**
 * Formato de la bóveda. Solo usa criptografía estándar de Android: PBKDF2, HMAC-SHA256 y AES-256-GCM.
 *
 * - `boveda.ktools`: una clave maestra al azar, cifrada con la contraseña.
 * - `*.kta`: un archivo cada uno, con claves propias derivadas de la maestra y una sal al azar. El contenido va en
 *   trozos numerados y el último lleva una marca, así que cambiar, reordenar o cortar algo se detecta al abrirlo.
 */
object Cifrado {
    private const val VUELTAS = 600_000
    private const val ETIQUETA = 16
    private const val TROZO = 1024 * 1024
    private val MARCA_BOVEDA = "KTBV1".toByteArray()
    private val MARCA_ARCHIVO = "KTA1".toByteArray()
    private val COMUNES = setOf(
        "password", "passw0rd", "contraseña", "contrasena", "clave", "secreto", "secreta", "qwerty", "qwertyui", "qwertyuiop", "asdfghjk",
        "asdfghjkl", "zxcvbnm", "iloveyou", "teamo", "tequiero", "bienvenido", "welcome", "princesa", "princess", "football", "futbol",
        "galeria", "boveda", "bóveda", "ktools", "alkoba", "admin", "administrador", "letmein",
    )
    private val azar = SecureRandom()

    class Ficha(
        val nombre: String, val mime: String, val esVideo: Boolean, val fecha: Long, val duracion: Long, val miniatura: ByteArray,
    )

    /**
     * Quien copie la carpeta puede probar contraseñas sin límite en su computadora. Esto no mide lo buena que es:
     * solo descarta las que caerían en minutos u horas.
     */
    fun esDebil(contrasena: CharSequence): Boolean {
        if (contrasena.length < 8 || contrasena.toSet().size < 5) return true
        if (contrasena.all { it.isDigit() } && contrasena.length < 14) return true
        if (contrasena.zipWithNext { a, b -> b - a }.count { it in -1..1 } >= contrasena.length - 3) return true // abcdefgh1, 87654321a
        return contrasena.toString().lowercase().trim { !it.isLetter() } in COMUNES
    }

    /** Devuelve el contenido de `boveda.ktools` y la clave maestra. */
    fun crear(contrasena: CharArray, vueltas: Int = VUELTAS): Pair<ByteArray, ByteArray> {
        val maestra = ByteArray(32).also(azar::nextBytes)
        val sal = ByteArray(16).also(azar::nextBytes)
        val nonce = ByteArray(12).also(azar::nextBytes)
        val cabeza = ByteBuffer.allocate(MARCA_BOVEDA.size + 4 + 16 + 12).put(MARCA_BOVEDA).putInt(vueltas).put(sal).put(nonce).array()
        return cabeza + gcm(Cipher.ENCRYPT_MODE, derivar(contrasena, sal, vueltas), nonce, maestra, 0, maestra.size, cabeza) to maestra
    }

    /** Null si la contraseña no es correcta. */
    fun abrir(boveda: ByteArray, contrasena: CharArray): ByteArray? {
        val largoCabeza = MARCA_BOVEDA.size + 32
        if (boveda.size != largoCabeza + 32 + ETIQUETA || !boveda.copyOf(MARCA_BOVEDA.size).contentEquals(MARCA_BOVEDA)) {
            throw IOException("No es una bóveda")
        }
        val b = ByteBuffer.wrap(boveda, MARCA_BOVEDA.size, 32)
        val vueltas = b.getInt()
        if (vueltas !in 1..10_000_000) throw IOException("Bóveda dañada")
        val sal = ByteArray(16).also { b.get(it) }
        val nonce = ByteArray(12).also { b.get(it) }
        return try {
            gcm(
                Cipher.DECRYPT_MODE, derivar(contrasena, sal, vueltas), nonce, boveda, largoCabeza, 32 + ETIQUETA,
                boveda.copyOf(largoCabeza),
            )
        } catch (e: GeneralSecurityException) {
            null
        }
    }

    /** Cifra y devuelve la huella SHA-256 de lo leído, para comprobar después que se guardó bien. */
    fun cifrar(entrada: InputStream, ficha: Ficha, maestra: ByteArray, salida: OutputStream, alAvanzar: (Long) -> Unit = {}): ByteArray {
        val sal = ByteArray(16).also(azar::nextBytes)
        val datosFicha = ByteArrayOutputStream().also { b ->
            DataOutputStream(b).run {
                writeUTF(ficha.nombre)
                writeUTF(ficha.mime)
                writeBoolean(ficha.esVideo)
                writeLong(ficha.fecha)
                writeLong(ficha.duracion)
                writeInt(ficha.miniatura.size)
                write(ficha.miniatura)
            }
        }.toByteArray()
        val fichaCifrada = gcm(Cipher.ENCRYPT_MODE, subclave(maestra, "ficha", sal), nonce(0, true), datosFicha, 0, datosFicha.size, null)
        salida.write(MARCA_ARCHIVO)
        salida.write(sal)
        salida.write(ByteBuffer.allocate(4).putInt(fichaCifrada.size).array())
        salida.write(fichaCifrada)

        val clave = subclave(maestra, "datos", sal)
        val huella = MessageDigest.getInstance("SHA-256")
        var actual = ByteArray(TROZO)
        var siguiente = ByteArray(TROZO)
        var n = llenar(entrada, actual)
        var numero = 0
        var total = 0L
        while (true) {
            val m = if (n == TROZO) llenar(entrada, siguiente) else 0
            huella.update(actual, 0, n)
            salida.write(gcm(Cipher.ENCRYPT_MODE, clave, nonce(numero++, m == 0), actual, 0, n, null))
            total += n
            alAvanzar(total)
            if (m == 0) return huella.digest()
            actual = siguiente.also { siguiente = actual }
            n = m
        }
    }

    /** Lee un `.kta` desde cualquier punto, sin escribir nunca el contenido descifrado en el disco. */
    class Lector(private val canal: FileChannel, maestra: ByteArray) {
        val ficha: Ficha
        val tamano: Long
        private val clave: SecretKeySpec
        private val inicio: Long
        private val trozos: Int
        private var guardado = -1
        private var contenido = ByteArray(0)

        init {
            val cabeza = leerDe(0, MARCA_ARCHIVO.size + 20)
            if (!cabeza.copyOf(MARCA_ARCHIVO.size).contentEquals(MARCA_ARCHIVO)) throw IOException("No es de la bóveda")
            val sal = cabeza.copyOfRange(MARCA_ARCHIVO.size, MARCA_ARCHIVO.size + 16)
            val largo = ByteBuffer.wrap(cabeza, MARCA_ARCHIVO.size + 16, 4).getInt()
            if (largo !in ETIQUETA..(4 * TROZO)) throw IOException("Archivo dañado")
            val f = protegido { gcm(Cipher.DECRYPT_MODE, subclave(maestra, "ficha", sal), nonce(0, true), leerDe(cabeza.size.toLong(), largo), 0, largo, null) }
            ficha = DataInputStream(ByteArrayInputStream(f)).run {
                Ficha(readUTF(), readUTF(), readBoolean(), readLong(), readLong(), ByteArray(readInt().coerceIn(0, f.size)).also { readFully(it) })
            }
            clave = subclave(maestra, "datos", sal)
            inicio = cabeza.size.toLong() + largo
            val cifrado = canal.size() - inicio
            val paso = (TROZO + ETIQUETA).toLong()
            trozos = ((cifrado + paso - 1) / paso).toInt()
            tamano = cifrado - trozos.toLong() * ETIQUETA
            if (trozos < 1 || tamano < 0) throw IOException("Archivo incompleto")
        }

        /** Devuelve cuántos bytes copió, o -1 si [pos] está al final. */
        @Synchronized
        fun leer(pos: Long, destino: ByteArray, desde: Int, cuantos: Int): Int {
            if (pos >= tamano) return -1
            val numero = (pos / TROZO).toInt()
            cargar(numero)
            val dentro = (pos % TROZO).toInt()
            val n = minOf(cuantos, contenido.size - dentro)
            System.arraycopy(contenido, dentro, destino, desde, n)
            return n
        }

        /** Descifra todo comprobando cada trozo y devuelve su huella SHA-256. */
        @Synchronized
        fun copiar(salida: OutputStream?): ByteArray {
            val huella = MessageDigest.getInstance("SHA-256")
            for (i in 0 until trozos) {
                cargar(i)
                huella.update(contenido)
                salida?.write(contenido)
            }
            return huella.digest()
        }

        private fun cargar(numero: Int) {
            if (numero == guardado) return
            val pos = inicio + numero.toLong() * (TROZO + ETIQUETA)
            val largo = minOf((TROZO + ETIQUETA).toLong(), canal.size() - pos).toInt()
            contenido = protegido { gcm(Cipher.DECRYPT_MODE, clave, nonce(numero, numero == trozos - 1), leerDe(pos, largo), 0, largo, null) }
            guardado = numero
        }

        private fun leerDe(pos: Long, largo: Int): ByteArray {
            val b = ByteBuffer.allocate(largo)
            while (b.hasRemaining()) if (canal.read(b, pos + b.position()) < 0) throw IOException("Archivo incompleto")
            return b.array()
        }

        private inline fun protegido(accion: () -> ByteArray) = try {
            accion()
        } catch (e: GeneralSecurityException) {
            throw IOException("Archivo dañado o de otra bóveda", e)
        }
    }

    private fun derivar(contrasena: CharArray, sal: ByteArray, vueltas: Int): SecretKeySpec {
        val datos = PBEKeySpec(contrasena, sal, vueltas, 256)
        try {
            return SecretKeySpec(SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(datos).encoded, "AES")
        } finally {
            datos.clearPassword()
        }
    }

    private fun subclave(maestra: ByteArray, uso: String, sal: ByteArray): SecretKeySpec {
        val mac = Mac.getInstance("HmacSHA256").apply { init(SecretKeySpec(maestra, "HmacSHA256")) }
        mac.update("ktools/$uso/".toByteArray())
        return SecretKeySpec(mac.doFinal(sal), "AES")
    }

    // Cada clave se usa en un solo archivo, así que el número de trozo nunca se repite con la misma clave.
    private fun nonce(numero: Int, ultimo: Boolean) =
        ByteBuffer.allocate(12).putInt(0, numero).put(11, if (ultimo) 1 else 0).array()

    private fun gcm(modo: Int, clave: SecretKeySpec, nonce: ByteArray, d: ByteArray, desde: Int, n: Int, extra: ByteArray?): ByteArray =
        Cipher.getInstance("AES/GCM/NoPadding").run {
            init(modo, clave, GCMParameterSpec(ETIQUETA * 8, nonce))
            if (extra != null) updateAAD(extra)
            doFinal(d, desde, n)
        }

    private fun llenar(e: InputStream, d: ByteArray): Int {
        var n = 0
        while (n < d.size) {
            val r = e.read(d, n, d.size - n)
            if (r < 0) break
            n += r
        }
        return n
    }
}
