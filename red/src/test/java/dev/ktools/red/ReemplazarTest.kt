package dev.ktools.red

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.InputStream

/** Reemplazar un archivo del servidor nunca puede dejar a la persona sin el viejo y sin el nuevo. */
class ReemplazarTest {
    /** Un servidor de mentira que deja de responder después de [vida] operaciones. */
    private class EnMemoria(val hay: MutableMap<String, String>, var vida: Int = Int.MAX_VALUE) : Servidor {
        private fun <T> hacer(accion: () -> T): T = if (vida-- > 0) accion() else throw ErrorRed(Fallo.SIN_CONEXION)
        override fun listar(ruta: String) = emptyList<Ficha>()
        override fun ficha(ruta: String) = hacer { hay[ruta]?.let { Ficha(nombreDe(ruta), false, it.length.toLong(), 0) } }
        override fun abrir(ruta: String): Lector = throw UnsupportedOperationException()
        override fun guardar(ruta: String, datos: InputStream) = hacer { hay[ruta] = datos.reader().readText() }
        override fun crearCarpeta(ruta: String) = Unit
        override fun borrar(ruta: String) = hacer { hay.remove(ruta) ?: throw ErrorRed(Fallo.NO_EXISTE); Unit }
        override fun mover(ruta: String, otra: String) = hacer {
            if (otra in hay) throw ErrorRed(Fallo.YA_EXISTE)
            hay[otra] = hay.remove(ruta) ?: throw ErrorRed(Fallo.NO_EXISTE)
        }
        override fun close() = Unit
    }

    private fun inicio() = mutableMapOf("/a/x" to "viejo", "/a/.x.parte" to "nuevo")

    @Test
    fun `pone el nuevo y no deja restos`() {
        val s = EnMemoria(inicio()).apply { reemplazar("/a/.x.parte", "/a/x") }
        assertEquals(mapOf("/a/x" to "nuevo"), s.hay)
        val vacio = EnMemoria(mutableMapOf("/a/x" to "", "/a/.x.parte" to "nuevo")).apply { reemplazar("/a/.x.parte", "/a/x") }
        assertEquals(mapOf("/a/x" to "nuevo"), vacio.hay)
    }

    @Test
    fun `si se corta en cualquier punto, siguen los dos y se puede repetir`() {
        for (vida in 0..8) {
            val s = EnMemoria(inicio(), vida)
            runCatching { s.reemplazar("/a/.x.parte", "/a/x") }
            assertTrue("con $vida: ${s.hay}", "nuevo" in s.hay.values && ("viejo" in s.hay.values || s.hay["/a/x"] == "nuevo"))
            s.vida = Int.MAX_VALUE
            if ("/a/.x.parte" in s.hay) s.reemplazar("/a/.x.parte", "/a/x")
            assertEquals("con $vida", "nuevo", s.hay["/a/x"])
        }
    }

    @Test
    fun `si falta el nuevo, vuelve el viejo`() {
        val s = EnMemoria(mutableMapOf("/a/x" to "viejo"))
        assertTrue(runCatching { s.reemplazar("/a/.x.parte", "/a/x") }.isFailure)
        assertEquals(mapOf("/a/x" to "viejo"), s.hay)
    }
}
