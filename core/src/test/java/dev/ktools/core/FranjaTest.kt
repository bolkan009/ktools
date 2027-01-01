package dev.ktools.core

import androidx.compose.ui.graphics.Color
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class FranjaTest {
    private val n = 0xFF000000.toInt()
    private val b = 0xFFFFFFFF.toInt()

    @Test fun `va de punta a punta`() {
        val f = intArrayOf(n, b, n)
        assertEquals(n, colorDeFranja(f, 0f)); assertEquals(b, colorDeFranja(f, .5f)); assertEquals(n, colorDeFranja(f, 1f))
        assertEquals(0xFF808080.toInt(), colorDeFranja(f, .25f))
    }

    @Test fun `un color por letra, sin partir emojis ni tocar el texto`() {
        val r = enFranja("a😀b", intArrayOf(n, b))
        assertEquals("a😀b", r.text)
        assertEquals(listOf(0 to 1, 1 to 3, 3 to 4), r.spanStyles.map { it.start to it.end })
        assertEquals(Color(0xFF808080), r.spanStyles[1].item.color)
    }

    @Test fun `sin franja o sin texto no cambia nada`() {
        assertTrue(enFranja("hola", IntArray(0)).spanStyles.isEmpty())
        assertEquals("", enFranja("", intArrayOf(n, b)).text)
    }
}
