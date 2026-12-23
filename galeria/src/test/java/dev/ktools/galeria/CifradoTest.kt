package dev.ktools.galeria

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.io.RandomAccessFile
import kotlin.random.Random

class CifradoTest {
    private val ficha = Cifrado.Ficha("niño.jpg", "image/jpeg", false, 123L, 0L, byteArrayOf(1, 2, 3))
    private val maestra = ByteArray(32) { it.toByte() }

    private fun <T> conArchivo(datos: ByteArray, accion: (Cifrado.Lector) -> T): T {
        val f = File.createTempFile("kta", null)
        try {
            f.writeBytes(datos)
            return RandomAccessFile(f, "r").use { accion(Cifrado.Lector(it.channel, maestra)) }
        } finally {
            f.delete()
        }
    }
    private fun cifrar(d: ByteArray) = ByteArrayOutputStream().also { Cifrado.cifrar(d.inputStream(), ficha, maestra, it) }.toByteArray()

    @Test fun soloAbreConLaContrasena() {
        val (boveda, clave) = Cifrado.crear("cañón azul 9".toCharArray(), vueltas = 1000)
        assertArrayEquals(clave, Cifrado.abrir(boveda, "cañón azul 9".toCharArray()))
        assertNull(Cifrado.abrir(boveda, "canon azul 9".toCharArray()))
        assertNull(Cifrado.abrir(boveda.also { it[20] = (it[20] + 1).toByte() }, "cañón azul 9".toCharArray()))
    }

    @Test fun recuperaCualquierTamano() {
        val mb = 1024 * 1024
        for (n in listOf(0, 1, mb - 1, mb, mb + 1, 2 * mb, 3 * mb + 77)) {
            val d = Random(n).nextBytes(n)
            conArchivo(cifrar(d)) { l ->
                val s = ByteArrayOutputStream()
                l.copiar(s)
                assertArrayEquals(d, s.toByteArray())
                assertEquals(n.toLong(), l.tamano)
                assertEquals("niño.jpg", l.ficha.nombre)
                if (n > mb) {
                    val b = ByteArray(10)
                    assertEquals(1, l.leer(mb - 1L, b, 0, 10)) // hasta el borde del trozo
                    assertEquals(d[mb - 1], b[0])
                }
                assertEquals(-1, l.leer(n.toLong(), ByteArray(1), 0, 1))
            }
        }
    }

    @Test fun detectaCambiosYCortes() {
        val d = Random(5).nextBytes(2 * 1024 * 1024 + 500)
        val c = cifrar(d)
        assertFalse(String(c, Charsets.ISO_8859_1).contains("image/jpeg"))
        val azar = Random(8)
        repeat(30) {
            val malo = c.copyOf().also { b -> val i = azar.nextInt(b.size); b[i] = (b[i] + 1).toByte() }
            assertThrows(IOException::class.java) { conArchivo(malo) { it.copiar(null) } }
        }
        val trozo = 1024 * 1024 + 16
        val inicio = c.size - 2 * trozo - 516
        listOf(c.size - 1, c.size - 516, inicio + trozo, inicio + 5, 10).forEach { n -> // también en el borde exacto de un trozo
            assertThrows(IOException::class.java) { conArchivo(c.copyOf(n)) { it.copiar(null) } }
        }
        val cambiado = c.copyOf().also { System.arraycopy(c, inicio, it, inicio + trozo, trozo); System.arraycopy(c, inicio + trozo, it, inicio, trozo) }
        assertThrows(IOException::class.java) { conArchivo(cambiado) { it.copiar(null) } }
    }
}
