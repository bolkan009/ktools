package dev.ktools.galeria

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Test
import kotlin.random.Random

class BorradorUbicacionTest {
    private fun aplicar(b: ByteArray, p: List<Parche>) = b.copyOf().also { n -> p.forEach { it.bytes.copyInto(n, it.pos.toInt()) } }

    @Test fun borraElLugarYConservaElResto() {
        val foto = LectorExifTest.fotoConGps()
        val limpia = aplicar(foto, BorradorUbicacion.jpeg(foto.inputStream())!!)
        val e = LectorExif.leer(limpia.inputStream())!!
        assertEquals(foto.size, limpia.size)
        assertNull(e.lugar)
        assertFalse(e.lugarIlegible)
        assertEquals("ACME!", e.marca)
        assertEquals(6, e.orientacion)
        assertEquals(0, BorradorUbicacion.jpeg(limpia.inputStream())!!.size) // la segunda vez no hay nada que hacer
    }

    /** Con archivos dañados puede negarse, pero nunca fallar ni tocar algo fuera de los metadatos. */
    @Test(timeout = 20_000) fun aguantaArchivosDanados() {
        val bueno = LectorExifTest.fotoConGps() + ByteArray(500) { 7 }
        val azar = Random(3)
        repeat(100_000) {
            val malo = bueno.copyOf().also { b -> repeat(4) { b[azar.nextInt(300)] = azar.nextInt().toByte() } }
            BorradorUbicacion.jpeg(malo.inputStream())?.let { p ->
                val e = LectorExif.leer(aplicar(malo, p).inputStream())!!
                assertNull(e.lugar)
                p.forEach { assert(it.pos + it.bytes.size <= malo.size) }
            }
        }
    }
}
