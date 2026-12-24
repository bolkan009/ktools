package dev.ktools.archivos

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.util.Base64
import java.util.Random

class ZipClaveTest {
    @get:Rule val tmp = TemporaryFolder()
    private val nada = Control { _, _ -> }
    private val clave = "contraseña 1".toCharArray()

    private fun falla(motivo: Motivo, accion: () -> Unit) {
        try {
            accion()
        } catch (e: ErrorArchivo) {
            assertEquals(motivo, e.motivo)
            return
        }
        fail("no falló")
    }

    private fun crear(): Pair<File, ByteArray> {
        val datos = ByteArray(700_000).also { Random(7).nextBytes(it) }
        val c = File(tmp.root, "Viaje a Ñuñoa").apply { File(this, "sub").mkdirs(); File(this, "vacía").mkdir() }
        File(c, "sub/datos.bin").writeBytes(datos)
        File(c, "nota.txt").writeText("SECRETO ".repeat(500))
        File(c, "cero.txt").writeText("")
        val zip = File(tmp.root, "x.zip")
        Zips.comprimir(listOf(c), zip, nada, clave)
        return zip to datos
    }

    @Test fun cifraYDevuelveLoMismo() {
        val (zip, datos) = crear()
        val lista = Zips.listar(zip)
        assertEquals(setOf("datos.bin", "nota.txt", "cero.txt"), lista.filter { it.cifrado }.map { it.nombre }.toSet())
        assertFalse(String(zip.readBytes(), Charsets.ISO_8859_1).contains("SECRETO"))
        assertTrue(Zips.claveSirve(zip, clave))
        val salida = Zips.extraer(zip, tmp.newFolder("s"), nada, clave)
        assertArrayEquals(datos, File(salida, "Viaje a Ñuñoa/sub/datos.bin").readBytes())
        assertEquals("SECRETO ".repeat(500), File(salida, "Viaje a Ñuñoa/nota.txt").readText())
        assertTrue(File(salida, "Viaje a Ñuñoa/vacía").isDirectory)
        assertEquals("", File(salida, "Viaje a Ñuñoa/cero.txt").readText())
        assertArrayEquals(datos, Zips.extraerUno(zip, "Viaje a Ñuñoa/sub/datos.bin", tmp.newFolder("u"), nada, clave).readBytes())
    }

    @Test fun otraClaveNoSirveYNoDejaRestos() {
        val (zip, _) = crear()
        assertFalse(Zips.claveSirve(zip, "otra".toCharArray()))
        val s = tmp.newFolder("s")
        falla(Motivo.CONTRASENA) { Zips.extraer(zip, s, nada, "otra".toCharArray()) }
        falla(Motivo.FALTA_CLAVE) { Zips.extraer(zip, s, nada) }
        assertEquals(0, s.list()!!.size)
    }

    @Test fun detectaUnCambioEnLoCifrado() {
        val (zip, _) = crear()
        val b = zip.readBytes()
        b[b.size / 2] = (b[b.size / 2] + 1).toByte()
        zip.writeBytes(b)
        falla(Motivo.CONTRASENA) { Zips.extraer(zip, tmp.newFolder("s"), nada, clave) }
    }

    /** Hecho con `zip -P clave123`, el cifrado antiguo que aún usan muchos programas. */
    @Test fun abreElCifradoAntiguo() {
        val zip = File(tmp.root, "viejo.zip").apply { writeBytes(Base64.getDecoder().decode(ANTIGUO)) }
        assertTrue(Zips.claveSirve(zip, "clave123".toCharArray()))
        // Este cifrado deja pasar 1 de cada 256 al empezar; con 600 malas seguro que alguna llega al final.
        repeat(600) { assertFalse(Zips.claveSirve(zip, "mala$it".toCharArray())) }
        assertEquals("hola desde un zip antiguo\n", Zips.extraerUno(zip, "h.txt", tmp.newFolder("u"), nada, "clave123".toCharArray()).readText())
    }

    private companion object {
        const val ANTIGUO = "UEsDBAoACQAAAIERmF14hByYJgAAABoAAAAFABwAaC50eHRVVAkAA3J/LGtyfyxrdXgLAAEEAAAAAAQAAAAANBVdfU2x6kYX3azW7ls2llAt9TB7nvDesL5pXJfsd+1r3g3r6BxQSwcIeIQcmCYAAAAaAAAAUEsBAh4DCgAJAAAAgRGYXXiEHJgmAAAAGgAAAAUAGAAAAAAAAQAAAKSBAAAAAGgudHh0VVQFAANyfyxrdXgLAAEEAAAAAAQAAAAAUEsFBgAAAAABAAEASwAAAHUAAAAAAA=="
    }
}
