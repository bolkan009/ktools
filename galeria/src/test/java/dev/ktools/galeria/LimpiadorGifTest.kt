package dev.ktools.galeria

import org.junit.Assert.assertArrayEquals
import org.junit.Test
import java.io.ByteArrayOutputStream

class LimpiadorGifTest {
    private fun b(vararg v: Int) = ByteArray(v.size) { v[it].toByte() }

    @Test fun quitaComentariosYXmpPeroNoLaAnimacion() {
        val cabeza = "GIF89a".toByteArray() + b(1, 0, 1, 0, 0x80, 0, 0) + ByteArray(6)
        val bucle = b(0x21, 0xFF, 11) + "NETSCAPE2.0".toByteArray() + b(3, 1, 0, 0, 0)
        val tiempo = b(0x21, 0xF9, 4, 0, 10, 0, 0, 0)
        val cuadro = b(0x2C, 0, 0, 0, 0, 1, 0, 1, 0, 0, 2, 2, 0x44, 1, 0)
        val comentario = b(0x21, 0xFE, 3) + "GPS".toByteArray() + b(0)
        val xmp = b(0x21, 0xFF, 11) + "XMP DataXMP".toByteArray() + b(2, 9, 9, 0)
        val salida = ByteArrayOutputStream()
        val sucio = cabeza + xmp + bucle + comentario + tiempo + cuadro + b(0x3B) + "cola".toByteArray()
        LimpiadorMetadatos.limpiarGif(sucio.inputStream(), salida)
        assertArrayEquals(cabeza + bucle + tiempo + cuadro + b(0x3B), salida.toByteArray())
    }
}
