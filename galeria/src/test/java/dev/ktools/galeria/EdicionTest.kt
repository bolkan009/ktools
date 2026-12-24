package dev.ktools.galeria

import androidx.compose.ui.geometry.Rect
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException
import java.time.LocalDateTime
import kotlin.math.cos
import kotlin.math.sin

class EdicionTest {
    @Test fun enderezarNoDejaEsquinasVacias() {
        for (aspecto in listOf(0.5f, 1f, 1.5f, 7.5f)) for (g in listOf(-15f, -3f, 0f, 8f, 15f)) {
            val s = escalaParaLlenar(aspecto, g)
            val a = Math.toRadians(-g.toDouble())
            // Cada esquina del marco, llevada de vuelta a la foto, debe caer dentro.
            for (x in listOf(-aspecto / 2, aspecto / 2)) for (y in listOf(-0.5f, 0.5f)) {
                val u = (x * cos(a) - y * sin(a)) / s
                val v = (x * sin(a) + y * cos(a)) / s
                assertTrue("$aspecto $g", u in -aspecto / 2 - 1e-4..aspecto / 2 + 1e-4 && v in -0.5 - 1e-4..0.5 + 1e-4)
            }
        }
    }

    @Test fun lasZonasTapadasGiranConLaFoto() {
        val r = Rect(0.1f, 0.2f, 0.3f, 0.6f)
        val g = r.girado()
        assertEquals(0.4f, g.left, 1e-5f)
        assertEquals(0.1f, g.top, 1e-5f)
        assertEquals(0.8f, g.right, 1e-5f)
        assertEquals(0.3f, g.bottom, 1e-5f)
        val vuelta = g.girado().girado().girado()
        assertEquals(r.left, vuelta.left, 1e-5f)
        assertEquals(r.bottom, vuelta.bottom, 1e-5f)
    }

    @Test fun elInformeNoRevelaNombres() {
        val texto = Fallos.describir(IllegalStateException("/DCIM/secreto.jpg", IOException("viaje.mp4")), LocalDateTime.of(2026, 1, 2, 3, 4))
        assertFalse("secreto" in texto || "viaje" in texto)
        assertTrue("IllegalStateException" in texto && "Causa: java.io.IOException" in texto && "EdicionTest" in texto)
    }
}
