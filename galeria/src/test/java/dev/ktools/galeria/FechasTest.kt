package dev.ktools.galeria

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.Instant
import java.time.ZoneId

class FechasTest {
    private val zona = ZoneId.of("America/Mexico_City")
    private val hoy = Instant.parse("2026-12-22T18:00:00Z").toEpochMilli()
    private fun nombre(n: String) = Fechas.deNombre(n, hoy, zona)?.let { Instant.ofEpochMilli(it).atZone(zona).toLocalDateTime().toString() }

    @Test fun reconoceNombresDeCamaras() {
        assertEquals("2024-05-03T12:34:56", nombre("IMG_20240503_123456.jpg"))
        assertEquals("2024-05-03T12:34:56", nombre("IMG_20240503_123456789.jpg"))
        assertEquals("2024-05-03T12:34:56", nombre("Screenshot_2024-05-03-12-34-56-01_abc.png"))
        assertEquals("2022-03-10T12:00", nombre("IMG-20220310-WA0007.jpg"))
        assertEquals("2024-05-03T06:34:56", nombre("PXL_20240503_123456789.jpg"))
    }

    @Test fun noInventaFechas() {
        listOf("foto.jpg", "DSC_0042.jpg", "20241399.jpg", "IMG_20240231_101010.jpg", "1720240503123.jpg")
            .forEach { assertNull(it, nombre(it)) }
    }

    @Test fun mismoDiaConservaLaHoraDelArchivo() = assertEquals(hoy, Fechas.deNombre("IMG-20261222-WA0001.jpg", hoy, zona))

    @Test fun leeFechaExif() {
        assertEquals(Instant.parse("2021-07-16T00:30:00Z").toEpochMilli(), Fechas.deExif("2021:07:15 18:30:00", "-06:00", zona))
        assertEquals(Instant.parse("2021-07-15T23:30:00Z").toEpochMilli(), Fechas.deExif("2021:07:15 18:30:00", null, zona))
        assertNull(Fechas.deExif("0000:00:00 00:00:00", null, zona))
        assertNull(Fechas.deExif(null, null, zona))
    }

    @Test fun buscarIgnoraAcentosYMayusculas() = assertEquals("arbol nino", Busqueda.normalizar("Árbol NIÑO"))
}
