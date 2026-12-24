package dev.ktools.galeria

import org.junit.Assert.assertEquals
import org.junit.Test

class ImagenesTest {
    @Test
    fun `la foto llena la pantalla en vertical y en horizontal, sin puntos de mas`() {
        assertEquals(1440, ladoEnPantalla(4000, 3000, 1080, 2340)) // en horizontal ocupa 1440 x 1080
        assertEquals(1440, ladoEnPantalla(3000, 4000, 1080, 2340))
        assertEquals(2340, ladoEnPantalla(1080, 2340, 1080, 2340)) // una captura queda idéntica
        assertEquals(2340, ladoEnPantalla(12000, 2000, 1080, 2340)) // panorámica: manda el largo
    }

    @Test
    fun `una foto sin medidas no rompe nada`() = assertEquals(2340, ladoEnPantalla(0, 0, 1080, 2340))
}
