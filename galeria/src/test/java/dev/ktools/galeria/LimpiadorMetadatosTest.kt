package dev.ktools.galeria

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.EOFException

class LimpiadorMetadatosTest {
    private fun b(vararg v: Int) = ByteArray(v.size) { v[it].toByte() }
    private fun segmento(marcador: Int, datos: ByteArray): ByteArray {
        val largo = datos.size + 2
        return b(0xFF, marcador, largo shr 8, largo and 0xFF) + datos
    }
    private fun limpiar(jpeg: ByteArray, orientacion: Int = 1) = ByteArrayOutputStream().also {
        LimpiadorMetadatos.limpiarJpeg(ByteArrayInputStream(jpeg), it, orientacion)
    }.toByteArray()

    private val tabla = segmento(0xDB, ByteArray(65))
    private val pixeles = segmento(0xDA, b(1, 1, 0, 0, 63, 0)) + b(0x12, 0xFF, 0x00, 0x34, 0xFF, 0xD0, 0x56)
    private val fin = b(0xFF, 0xD9)

    @Test fun quitaTodosLosMetadatos() {
        val sucio = b(0xFF, 0xD8) + segmento(0xE1, "Exif\u0000\u0000GPS-SECRETO".toByteArray()) +
            segmento(0xED, "IPTC-SECRETO".toByteArray()) + segmento(0xFE, "SECRETO".toByteArray()) +
            tabla + pixeles + fin + "video SECRETO al final".toByteArray()
        val limpio = limpiar(sucio)
        assertFalse(String(limpio, Charsets.ISO_8859_1).contains("SECRETO"))
        assertArrayEquals(b(0xFF, 0xD8) + tabla + pixeles + fin, limpio)
    }

    @Test fun conservaSoloLaOrientacion() {
        val limpio = limpiar(b(0xFF, 0xD8) + tabla + pixeles + fin, orientacion = 6)
        assertEquals(0xE1.toByte(), limpio[3])
        assertEquals(6.toByte(), limpio[2 + 4 + 6 + 8 + 2 + 9])
    }

    @Test(expected = EOFException::class)
    fun unArchivoCortadoFallaEnVezDeCompartirse() {
        limpiar(b(0xFF, 0xD8) + tabla + pixeles)
    }

    @Test fun laCopiaEditadaConservaSoloLaFecha() {
        val salida = ByteArrayOutputStream()
        LimpiadorMetadatos.limpiarJpeg(ByteArrayInputStream(b(0xFF, 0xD8) + tabla + pixeles + fin), salida, 1, "2021:07:15 18:30:00")
        val e = LectorExif.leer(ByteArrayInputStream(salida.toByteArray()))!!
        assertEquals("2021:07:15 18:30:00", e.fecha)
        assertEquals(null, e.lugar)
        assertFalse(e.lugarIlegible)
    }
}
