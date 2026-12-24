package dev.ktools.archivos

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MapaTest {
    private fun comprobar(pesos: List<Long>, ancho: Float, alto: Float) {
        val cajas = Mapa.repartir(pesos, ancho, alto)
        assertEquals(pesos.indices.toList(), cajas.map { it.indice }.sorted())
        val total = pesos.sum().toDouble()
        for (c in cajas) {
            assertTrue(c.x >= -.1f && c.y >= -.1f && c.x + c.ancho <= ancho + .5f && c.y + c.alto <= alto + .5f)
            assertEquals(pesos[c.indice] / total, c.ancho * c.alto / (ancho * alto).toDouble(), .002)
        }
        for (a in cajas) for (b in cajas) if (a.indice < b.indice) {
            val comunX = minOf(a.x + a.ancho, b.x + b.ancho) - maxOf(a.x, b.x)
            val comunY = minOf(a.y + a.alto, b.y + b.alto) - maxOf(a.y, b.y)
            assertTrue("se pisan ${a.indice} y ${b.indice}", comunX < .5f || comunY < .5f)
        }
    }

    @Test fun cadaUnoOcupaLoSuyoSinPisarse() {
        comprobar(listOf(60, 30, 20, 10, 10, 5, 5, 1), 1000f, 700f)
        comprobar(listOf(1), 300f, 900f)
        comprobar(List(40) { 1L }, 500f, 1200f)
        comprobar(listOf(90_000_000_000L, 4_000_000_000L, 300_000_000L, 200_000_000L), 1080f, 1500f)
    }

    @Test fun sonCasiCuadrados() {
        val c = Mapa.repartir(listOf(6, 6, 4, 3, 2, 2, 1), 600f, 400f)
        assertTrue(c.all { maxOf(it.ancho / it.alto, it.alto / it.ancho) < 3.5f })
    }

    @Test fun vacioNoFalla() {
        assertTrue(Mapa.repartir(emptyList(), 100f, 100f).isEmpty())
        assertTrue(Mapa.repartir(listOf(1), 0f, 100f).isEmpty())
    }

    @Test fun ritmo() {
        val r = Ritmo(100_000_000, 0)
        for (t in 100L..5000L step 100) { r.sumar(1_000_000); r.porSegundo(t) }
        assertEquals(10_000_000.0, r.porSegundo(5000).toDouble(), 500_000.0)
        assertEquals(5.0, r.restan(5000).toDouble(), 1.0)
        // Se atasca: la velocidad reciente baja aunque la media siga alta.
        for (t in 5100L..9000L step 100) { r.sumar(100_000); r.porSegundo(t) }
        assertTrue(r.porSegundo(9000) < 1_500_000)
        assertTrue(r.media(9000) > 5_000_000)
        assertEquals(-1, Ritmo(0, 0).restan(9000))
        assertEquals(0, Ritmo(10, 0).also { it.sumar(10) }.media(300))
    }
}
