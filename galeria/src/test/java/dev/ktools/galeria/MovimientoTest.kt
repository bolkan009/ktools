package dev.ktools.galeria

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.io.File
import kotlin.random.Random

class MovimientoTest {
    private val video = byteArrayOf(0, 0, 0, 24) + "ftypmp42".toByteArray() + ByteArray(900_000) { 7 }

    private fun buscar(datos: ByteArray): Movimiento.Video? {
        val f = File.createTempFile("mov", null)
        return try {
            f.writeBytes(datos)
            f.inputStream().use { Movimiento.buscar(it.channel) }
        } finally {
            f.delete()
        }
    }

    private fun foto(xmp: String) = byteArrayOf(-1, -40) + xmp.toByteArray() + Random(3).nextBytes(400_000)

    @Test fun formatoDeGoogle() {
        val f = foto("""<Container:Item Item:Semantic="Primary" Item:Length="5"/><Container:Item Item:Length="${video.size}" Item:Semantic="MotionPhoto"/>""")
        val v = buscar(f + video)!!
        assertEquals(f.size.toLong(), v.inicio)
        assertEquals(video.size.toLong(), v.largo)
    }

    @Test fun formatoAntiguo() {
        val f = foto("""GCamera:MicroVideo="1" GCamera:MicroVideoOffset="${video.size}"""")
        assertEquals(f.size.toLong(), buscar(f + video)!!.inicio)
    }

    @Test fun largoEquivocadoOSoloMarcaFinal() {
        val f = foto("""Semantic="MotionPhoto"""")
        assertEquals(f.size.toLong(), buscar(foto("").let { f + video })!!.inicio)
        val g = foto("")
        assertEquals(g.size.toLong(), buscar(g + video + "LIVE_123456789".toByteArray())!!.inicio)
    }

    @Test fun fotosNormales() {
        assertNull(buscar(foto("")))
        assertNull(buscar(foto("""Semantic="MotionPhoto" Length="99999999999"""")))
        assertNull(buscar(ByteArray(0)))
        assertNull(buscar(byteArrayOf(0, 0, 0, 24) + "ftypheic".toByteArray() + "MotionPhoto".toByteArray() + ByteArray(5000)))
    }
}
