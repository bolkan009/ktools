package dev.ktools.archivos

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.ByteBuffer

class FotosTest {
    @get:Rule val temporal = TemporaryFolder()
    private val nada = Control { _, _ -> }
    private fun archivo(nombre: String, datos: ByteArray) = File(temporal.root, nombre).apply { writeBytes(datos) }

    /** Marca "Ka" y 19° 26' N, 99° 8' O. */
    private fun exif(): ByteArray = ByteBuffer.allocate(140).apply {
        fun campo(etiqueta: Int, tipo: Int, cuantos: Int) = putShort(etiqueta.toShort()).putShort(tipo.toShort()).putInt(cuantos)
        put("MM".toByteArray()).putShort(42).putInt(8)
        putShort(2)
        campo(0x010F, 2, 3).put("Ka\u0000\u0000".toByteArray())
        campo(0x8825, 4, 1).putInt(38) // el índice GPS está en 38
        putInt(0)
        putShort(4)
        campo(1, 2, 2).put("N\u0000\u0000\u0000".toByteArray())
        campo(2, 5, 3).putInt(92) // y sus números, en 92 y 116
        campo(3, 2, 2).put("W\u0000\u0000\u0000".toByteArray())
        campo(4, 5, 3).putInt(116)
        putInt(0)
        for (x in intArrayOf(19, 26, 0, 99, 8, 0)) putInt(x).putInt(1)
    }.array()

    private fun jpeg(exif: ByteArray? = exif(), extra: ByteArray = ByteArray(0), detras: ByteArray = ByteArray(0)) = ByteArrayOutputStream().apply {
        fun segmento(marca: Int, datos: ByteArray) {
            write(0xFF); write(marca); write((datos.size + 2) shr 8); write(datos.size + 2); write(datos)
        }
        write(0xFF); write(0xD8)
        if (exif != null) segmento(0xE1, "Exif\u0000\u0000".toByteArray() + exif)
        if (extra.isNotEmpty()) segmento(0xE1, extra)
        segmento(0xDB, ByteArray(65) { 1 })
        segmento(0xDA, byteArrayOf(1, 1, 0, 0, 63, 0))
        write(PIXELES)
        write(0xFF); write(0xD9)
        write(detras)
    }.toByteArray()

    @Test fun leeDondeSeTomo() {
        val d = Fotos.datos(archivo("a.jpg", jpeg()))!!
        assertEquals("Ka", d.marca)
        assertEquals(19.4333, d.lugar!![0], .001)
        assertEquals(-99.1333, d.lugar!![1], .001)
    }

    @Test fun laCopiaPierdeSoloLaUbicacion() {
        val f = archivo("a.jpg", jpeg())
        val antes = f.readBytes()
        val copia = File(temporal.root, "copia.jpg")
        assertEquals(Fotos.Ubicacion.CON, Fotos.revisar(f))
        assertTrue(Fotos.copiaSinUbicacion(f, copia, nada))
        assertArrayEquals(antes, f.readBytes())
        assertEquals(antes.size, copia.readBytes().size)
        val d = Fotos.datos(copia)!!
        assertNull(d.lugar)
        assertEquals("Ka", d.marca)
        assertEquals(Fotos.Ubicacion.SIN, Fotos.revisar(copia))
    }

    @Test fun elVideoDeUnaFotoEnMovimientoSeQuita() {
        val xmp = "http://ns.adobe.com/xap/1.0/\u0000<x GCamera:MotionPhoto=\"1\"/>".toByteArray()
        val f = archivo("mov.jpg", jpeg(exif = null, extra = xmp, detras = "VIDEO CON UBICACION".toByteArray()))
        assertEquals(Fotos.Ubicacion.NO_SE, Fotos.revisar(f))
        val copia = File(temporal.root, "copia.jpg")
        assertTrue(Fotos.copiaSinUbicacion(f, copia, nada))
        val texto = String(copia.readBytes(), Charsets.ISO_8859_1)
        assertFalse("VIDEO" in texto)
        assertTrue(String(PIXELES, Charsets.ISO_8859_1) in texto)
    }

    @Test fun siNoEstaSeguroLoDiceYNoDejaNada() {
        val raw = archivo("a.dng", ByteArray(500) { it.toByte() })
        val rota = archivo("rota.mp4", ByteArray(500) { it.toByte() })
        for (f in listOf(raw, rota)) {
            assertEquals(Fotos.Ubicacion.NO_SE, Fotos.revisar(f))
            val copia = File(temporal.root, "copia-${f.name}")
            assertFalse(Fotos.copiaSinUbicacion(f, copia, nada))
            assertFalse(copia.exists())
        }
    }

    @Test fun loQueNoEsFotoNoSeRevisa() {
        assertEquals(Fotos.Ubicacion.SIN, Fotos.revisar(archivo("a.pdf", ByteArray(10))))
        assertEquals(Fotos.Ubicacion.SIN, Fotos.revisar(archivo("a.jpg", jpeg(exif = null))))
        assertNotNull(Fotos.datos(archivo("b.jpg", jpeg(exif = null))))
    }

    private companion object {
        val PIXELES = ByteArray(300) { (it % 200).toByte() }
    }
}
