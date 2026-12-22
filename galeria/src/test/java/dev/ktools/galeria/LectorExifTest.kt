package dev.ktools.galeria

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.random.Random

class LectorExifTest {
    companion object {
        fun fotoConGps() = jpeg(ByteOrder.BIG_ENDIAN)

        /** JPEG mínimo con cámara, orientación y GPS 19°25'N 99°8'W. */
        fun jpeg(orden: ByteOrder, denominador: Int = 1): ByteArray {
            val t = ByteBuffer.allocate(200).order(orden)
            t.put((if (orden == ByteOrder.BIG_ENDIAN) "MM" else "II").toByteArray()).putShort(42).putInt(8)
            fun campo(id: Int, tipo: Int, n: Int, v: Int) { t.putShort(id.toShort()).putShort(tipo.toShort()).putInt(n).putInt(v) }
            t.putShort(3)
            campo(0x10F, 2, 6, 60)
            t.putShort(0x112).putShort(3).putInt(1).putShort(6).putShort(0)
            campo(0x8825, 4, 1, 70)
            t.position(60); t.put("ACME!\u0000".toByteArray())
            t.position(70); t.putShort(4)
            t.putShort(1).putShort(2).putInt(2).put("N\u0000\u0000\u0000".toByteArray())
            campo(2, 5, 3, 130)
            t.putShort(3).putShort(2).putInt(2).put("W\u0000\u0000\u0000".toByteArray())
            campo(4, 5, 3, 154)
            t.position(130)
            listOf(19, 25, 0, 99, 8, 0).forEach { t.putInt(it).putInt(denominador) }
            val datos = "Exif\u0000\u0000".toByteArray() + t.array()
            val n = datos.size + 2
            return byteArrayOf(-1, 0xD8.toByte(), -1, 0xE1.toByte(), (n shr 8).toByte(), n.toByte()) + datos + byteArrayOf(-1, 0xD9.toByte())
        }
    }

    private fun leer(b: ByteArray) = LectorExif.leer(b.inputStream())

    @Test fun leeEnAmbosOrdenes() = listOf(ByteOrder.BIG_ENDIAN, ByteOrder.LITTLE_ENDIAN).forEach {
        val e = leer(jpeg(it))!!
        assertEquals("ACME!", e.marca)
        assertEquals(6, e.orientacion)
        assertEquals(19.41667, e.lugar!![0], 0.0001)
        assertEquals(-99.13333, e.lugar!![1], 0.0001)
    }

    @Test fun siNoPuedeLeerElLugarLoAdvierte() {
        val e = leer(jpeg(ByteOrder.BIG_ENDIAN, denominador = 0))!!
        assertNull(e.lugar)
        assertTrue(e.lugarIlegible)
    }

    @Test(timeout = 20_000) fun nuncaFallaConArchivosDanados() {
        val bueno = jpeg(ByteOrder.LITTLE_ENDIAN)
        for (n in bueno.indices) leer(bueno.copyOf(n)) // cortado en cualquier punto
        val azar = Random(1)
        repeat(100_000) { leer(bueno.copyOf().also { b -> repeat(6) { b[azar.nextInt(b.size)] = azar.nextInt().toByte() } }) }
    }
}
