package dev.ktools.galeria

import org.junit.Assert.assertEquals
import org.junit.Test
import java.nio.ByteBuffer

class RastroVideoTest {
    private fun bloque(tipo: String, datos: String = "") = datos.toByteArray(Charsets.ISO_8859_1).let {
        ByteBuffer.allocate(8 + it.size).putInt(8 + it.size).put(tipo.toByteArray()).put(it).array()
    }
    private fun revisar(b: ByteArray) = RastroVideo.revisar(b.inputStream())

    @Test fun distingueLosTresCasos() {
        val inicio = bloque("ftyp", "isom") + bloque("mdat", "loci dentro de la imagen no cuenta")
        assertEquals(false, revisar(inicio + bloque("moov", "trak")))
        assertEquals(true, revisar(inicio + bloque("moov", "xxloci+19.4")))
        assertEquals(true, revisar(bloque("ftyp") + bloque("moov", "\u00A9xyz+19.4-99.1/")))
        assertEquals(null, revisar(inicio)) // sin índice: no se puede asegurar nada
        assertEquals(null, revisar("esto no es un video".toByteArray()))
        assertEquals(null, revisar((inicio + bloque("moov", "trak")).copyOf(60)))
    }
}
