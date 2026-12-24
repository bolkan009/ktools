package dev.ktools.archivos

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.io.File

/** libarchive no funciona fuera de Android: aquí se comprueba lo descifrado, y descomprimirlo, en el Android virtual. */
class ClaroTest {
    private val carpeta = File("../pruebas/comprimidos")
    private val clave = "clave123".toCharArray()

    private fun falla(motivo: Motivo, accion: () -> Unit) {
        try {
            accion()
        } catch (e: ErrorArchivo) {
            assertEquals(motivo, e.motivo)
            return
        }
        fail("no falló")
    }

    private fun rar(vararg nombres: String, clave: CharArray? = this.clave, soloLista: Boolean = false) =
        RarClaro(nombres.map { File(carpeta, it) }, clave, soloLista).use { it.readBytes() }

    private fun siete(clave: CharArray) = SieteClaro(File(carpeta, "clave-nombres.7z"), clave).use {
        val b = ByteArray(1000)
        val s = ByteArrayOutputStream()
        while (true) {
            val n = it.leer(s.size().toLong(), b)
            if (n < 0) break
            s.write(b, 0, n)
        }
        assertEquals(it.tamano, s.size().toLong())
        s.toByteArray()
    }

    private fun ByteArray.tiene(texto: String, juego: java.nio.charset.Charset = Charsets.UTF_8) = String(this, Charsets.ISO_8859_1).contains(String(texto.toByteArray(juego), Charsets.ISO_8859_1))

    @Test fun rarGuardadoSaleTalCual() {
        val b = rar("clave-guardado.rar")
        assertTrue(b.tiene("línea 0 "))
        assertTrue(b.tiene("\nlínea 2999 "))
    }

    @Test fun rarEnPartesSaleDeUnaPieza() {
        val partes = carpeta.list()!!.filter { it.startsWith("clave-partes.part") }.sorted().toTypedArray()
        assertTrue(partes.size > 2)
        val b = rar(*partes)
        assertEquals(1, Regex("Rar!").findAll(String(b, Charsets.ISO_8859_1)).count())
        assertTrue(b.tiene("año.txt") && b.tiene("vacío.txt"))
        assertTrue(rar(*partes, soloLista = true).size < 300)
    }

    @Test fun rarAntiguo() = assertTrue(rar("clave-antiguo.rar").tiene("vac"))

    @Test fun sieteConNombresOcultos() = assertTrue(siete(clave).tiene("año.txt", Charsets.UTF_16LE))

    @Test fun otraContrasena() {
        falla(Motivo.CONTRASENA) { rar("clave-partes.part1.rar", clave = "otra".toCharArray()) }
        falla(Motivo.CONTRASENA) { rar("clave-guardado.rar", clave = "otra".toCharArray()) }
        falla(Motivo.CONTRASENA) { rar("clave-antiguo.rar", clave = "otra".toCharArray()) }
        falla(Motivo.CONTRASENA) { siete("otra".toCharArray()) }
        falla(Motivo.FALTA_CLAVE) { rar("clave-guardado.rar", clave = null) }
    }

    @Test fun danadoNoSeCuelga() {
        val sano = File(carpeta, "clave-nombres.7z").readBytes()
        val roto = File.createTempFile("roto", ".7z")
        try {
            for (i in sano.indices step 97) {
                roto.writeBytes(sano.copyOf().also { it[i] = (it[i].toInt() xor 0x55).toByte() })
                runCatching { SieteClaro(roto, clave).close() }.exceptionOrNull()?.let { assertTrue("$i $it", it is ErrorArchivo) }
            }
        } finally {
            roto.delete()
        }
    }
}
