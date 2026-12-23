package dev.ktools.archivos

import java.io.DataInputStream
import java.io.EOFException
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.InputStream
import java.nio.ByteBuffer
import java.security.GeneralSecurityException
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

/**
 * Archivos `.ktc`: PBKDF2-HMAC-SHA256 y AES-256-GCM, criptografía estándar de Android.
 *
 * Cabecera: "KTC1", vueltas (4 bytes) y sal (16). Después, trozos de 1 MiB. Cada archivo tiene su propia clave, los trozos
 * van numerados y el último lleva una marca: cambiar, reordenar o cortar algo se detecta al abrirlo.
 */
object Cifrado {
    const val EXTENSION = ".ktc"
    private const val VUELTAS = 600_000
    private const val TROZO = 1024 * 1024
    private const val ETIQUETA = 16
    private val MARCA = "KTC1".toByteArray()

    fun cifrar(origen: File, destino: File, contrasena: CharArray, control: Control, vueltas: Int = VUELTAS) = enParte(destino) { parte ->
        val sal = ByteArray(16).also { SecureRandom().nextBytes(it) }
        val cabeza = ByteBuffer.allocate(24).put(MARCA).putInt(vueltas).put(sal).array()
        val clave = derivar(contrasena, sal, vueltas)
        FileInputStream(origen).use { entrada ->
            FileOutputStream(parte).use { salida ->
                salida.write(cabeza)
                porTrozos(entrada, TROZO) { numero, ultimo, datos, n ->
                    salida.write(gcm(Cipher.ENCRYPT_MODE, clave, numero, ultimo, datos, n, cabeza))
                    control.avanzar(n.toLong(), origen.name)
                }
                salida.fd.sync()
            }
        }
        // Se descifra entero antes de darlo por bueno.
        val original = Motor.huella(origen) { _, n -> control.avanzar(0, n) }
        val h = java.security.MessageDigest.getInstance("SHA-256")
        leer(parte, clave) { d -> h.update(d); control.avanzar(0, origen.name) }
        if (!h.digest().contentEquals(original)) throw ErrorArchivo(Motivo.COPIA_DISTINTA)
    }

    fun descifrar(origen: File, destino: File, contrasena: CharArray, control: Control) = enParte(destino) { parte ->
        FileOutputStream(parte).use { salida ->
            leer(origen, null, contrasena) { d ->
                salida.write(d)
                control.avanzar(d.size.toLong(), origen.name)
            }
            salida.fd.sync()
        }
    }

    private fun enParte(destino: File, accion: (File) -> Unit) {
        val parte = Motor.provisional(destino.parentFile!!)
        try {
            accion(parte)
            Motor.colocar(parte, destino)
        } finally {
            parte.delete()
        }
    }

    private fun leer(f: File, conocida: SecretKeySpec?, contrasena: CharArray = CharArray(0), alLeer: (ByteArray) -> Unit) {
        FileInputStream(f).use { entrada ->
            val cabeza = ByteArray(24)
            try {
                DataInputStream(entrada).readFully(cabeza)
            } catch (e: EOFException) {
                throw ErrorArchivo(Motivo.CONTRASENA)
            }
            val b = ByteBuffer.wrap(cabeza, 4, 20)
            val vueltas = b.getInt()
            if (!cabeza.copyOf(4).contentEquals(MARCA) || vueltas !in 1..10_000_000) throw ErrorArchivo(Motivo.CONTRASENA)
            val sal = ByteArray(16).also { b.get(it) }
            val clave = conocida ?: derivar(contrasena, sal, vueltas)
            try {
                porTrozos(entrada, TROZO + ETIQUETA) { numero, ultimo, datos, n ->
                    alLeer(gcm(Cipher.DECRYPT_MODE, clave, numero, ultimo, datos, n, cabeza))
                }
            } catch (e: GeneralSecurityException) {
                throw ErrorArchivo(Motivo.CONTRASENA)
            }
        }
    }

    /** Lee un trozo por adelantado para saber cuál es el último. Un archivo vacío tiene un único trozo vacío. */
    private fun porTrozos(entrada: InputStream, largo: Int, accion: (Int, Boolean, ByteArray, Int) -> Unit) {
        var actual = ByteArray(largo)
        var siguiente = ByteArray(largo)
        var n = llenar(entrada, actual)
        var numero = 0
        while (true) {
            val m = if (n == largo) llenar(entrada, siguiente) else 0
            accion(numero++, m == 0, actual, n)
            if (m == 0) return
            actual = siguiente.also { siguiente = actual }
            n = m
        }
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

    private fun derivar(contrasena: CharArray, sal: ByteArray, vueltas: Int): SecretKeySpec {
        val datos = PBEKeySpec(contrasena, sal, vueltas, 256)
        try {
            return SecretKeySpec(SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(datos).encoded, "AES")
        } finally {
            datos.clearPassword()
        }
    }

    // La clave es distinta en cada archivo (sal al azar), así que el número de trozo nunca se repite con la misma clave.
    private fun gcm(modo: Int, clave: SecretKeySpec, numero: Int, ultimo: Boolean, d: ByteArray, n: Int, cabeza: ByteArray): ByteArray =
        Cipher.getInstance("AES/GCM/NoPadding").run {
            val nonce = ByteBuffer.allocate(12).putInt(0, numero).put(11, if (ultimo) 1 else 0).array()
            init(modo, clave, GCMParameterSpec(ETIQUETA * 8, nonce))
            updateAAD(cabeza)
            doFinal(d, 0, n)
        }
}
