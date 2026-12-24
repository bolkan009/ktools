package dev.ktools.galeria

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.util.zip.GZIPInputStream

class LectorTextoTest {
    private val modelos = File("src/main/assets/texto")
    private fun lector() = LectorTexto(File(modelos, "zonas.onnx").readBytes(), File(modelos, "letras.onnx").readBytes(), File(modelos, "letras.txt").readText(), 2)

    /** Un recibo inventado de 720 × 480, en grises. */
    private val recibo: Puntos by lazy {
        val grises = GZIPInputStream(javaClass.getResourceAsStream("/recibo.gris.gz")!!).use { it.readBytes() }
        Puntos(IntArray(grises.size) { (grises[it].toInt() and 255) * 0x010101 or (255 shl 24) }, 720, 480)
    }

    @Test fun leeEnOrdenConAcentos() = lector().use {
        assertEquals(listOf("FARMACIA SAN PABLO", "Teléfono 55 1234 5678", "Atención en español", "Total 482.50"), it.leer(recibo))
    }

    @Test fun leeInclinado() {
        // La misma imagen girada unos 8 grados.
        val c = Math.cos(.14); val s = Math.sin(.14)
        val girada = IntArray(720 * 480) { i ->
            val x = i % 720 - 360; val y = i / 720 - 240
            val u = (x * c + y * s + 360).toInt(); val v = (y * c - x * s + 240).toInt()
            if (u in 0 until 720 && v in 0 until 480) recibo.color[v * 720 + u] else -1
        }
        val texto = lector().use { it.leer(Puntos(girada, 720, 480)) }.joinToString(" ")
        assertTrue(texto, "FARMACIA" in texto && "482.50" in texto)
    }

    @Test fun sinTextoNoInventa() = lector().use {
        assertEquals(emptyList<String>(), it.leer(Puntos(IntArray(400 * 300) { i -> (255 shl 24) or (i / 400 / 2 + 60) }, 400, 300)))
        assertEquals(emptyList<String>(), it.leer(Puntos(IntArray(4), 2, 2)))
    }

    @Test fun palabrasDeLaBusqueda() = assertEquals(listOf("total", "farmacia"), Busqueda.palabras(" Total  FARMÁCIA "))
}
