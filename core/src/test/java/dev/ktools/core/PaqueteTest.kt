package dev.ktools.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Con un tema inventado: los de los paquetes de pago no se guardan en este repositorio. */
class PaqueteTest {
    private val interfaz = """{"fondo":"#101010","tinta":"#fefefe","sobreTinta":"#000000","pieza":"#202020","suave":"#aaaaaa",
        "media":"#bbbbbb","claro":"#cccccc","linea":"#777777","rotulo":"#dddddd"}"""
    private val canales = """{"titulo":"#010203","ac":"#040506","ico":"#070809"}"""

    private fun tema(id: String = "prueba", canales: String = this.canales, extra: String = "") =
        """{"id":"$id","nombre":{"es":"Prueba","en":"Test"},"interfaz":$interfaz,"muestra":["#111111","#222222","#333333"]$extra,"canales":$canales}"""
    private fun paquete(vararg temas: String, version: Int = 1) = """{"version":$version,"id":"de_prueba","temas":[${temas.joinToString()}]}"""
    private fun uno(canales: String, extra: String = "") = leerPaquete(paquete(tema(canales = canales, extra = extra)))!!.temas.single()
    private fun c(v: Int) = v or (0xFF shl 24)

    @Test fun loQueFaltaTomaElColorMasParecido() {
        val t = uno(canales)
        assertEquals(c(0x070809), t.malla(1f, 1f, 1f, 1f, 1f, 1f))
        assertEquals(c(0x070809), t.canal("bolsillo", 1f, 1f, 1f))
        assertEquals(c(0x040506), t.canal("choque", 1f, 1f, 1f))
        assertEquals(c(0x040506), t.canal("pc", 1f, 1f, 1f))
        assertEquals(c(0x010203), t.canal("estrella", 1f, 1f, 1f))
        assertEquals(t.linea, t.canal("linea", 1f, 1f, 1f))
        assertEquals(c(0x070809), t.canal("uno_futuro", 1f, 1f, 1f))
        assertFalse(t.roto || t.aurora)
        assertNull(t.tonos)
        assertEquals(.13f, t.base)
    }

    @Test fun lasReglasSeMiranEnOrden() {
        val t = uno(
            """{"titulo":"#010203","ac":"#040506","ico":"#070809",
            "malla":[{"si":{"onda":{"menor":0.1}},"color":"#000001"},{"si":{"lejos":{"menor":16}},"color":"#000002"},{"si":{"dy":{"menor":0}},"color":"#000003"},"#000004"],
            "archivo":[{"si":{"tipo":"video"},"color":"#000005"},{"si":{"parte":{"menor":0.5}},"color":"#000006"},"#000007"]}""",
        )
        assertEquals(c(1), t.malla(0f, 0f, 0f, 0f, 0f, 0f))
        assertEquals(c(2), t.malla(0f, 105f, 0f, 1f, 0f, 100f))
        assertEquals(c(3), t.malla(0f, 50f, 0f, 1f, 0f, 100f))
        assertEquals(c(4), t.malla(0f, 150f, 0f, 1f, 0f, 100f))
        assertEquals(c(5), t.archivo("video", 9, 10, 0f, 0f, 0f))
        assertEquals(c(6), t.archivo("otro", 1, 10, 0f, 0f, 0f))
        assertEquals(c(7), t.archivo("otro", 9, 10, 0f, 0f, 0f))
        assertEquals(c(6), t.archivo("otro", 0, 0, 0f, 0f, 0f))
    }

    @Test fun laRuedaGiraYLaOndaLaEmpuja() {
        val t = uno("""{"titulo":{"rueda":{"x":1}},"ac":"#040506","ico":"#070809","malla":{"rueda":{"x":1,"fase":60}}}""")
        assertEquals(t.titulo(0f, 0f, 0f), t.titulo(360f, 0f, 0f))
        assertEquals(t.titulo(350f, 0f, 0f), t.titulo(-10f, 0f, 0f))
        assertEquals(c(0xFF3D3D), t.titulo(0f, 0f, 0f))
        assertEquals(t.titulo(0f, 0f, 0f), t.malla(0f, 0f, 0f, 0f, 2f, 0f))
        assertEquals(t.titulo(120f, 0f, 0f), t.malla(0f, 0f, 0f, 1f, 2f, 0f))
    }

    @Test fun unTemaRotoNoEstropeaLosDemas() {
        val p = leerPaquete(
            paquete(
                tema("bueno"), tema("Mal Id"), tema("bueno"), "{}", "7", tema("sin_titulo", """{"ac":"#040506","ico":"#070809"}"""),
                tema("color", """{"titulo":"rojo","ac":"#040506","ico":"#070809"}"""),
                tema("regla", """{"titulo":[{"si":{},"color":"#000000"},"#000000"],"ac":"#040506","ico":"#070809"}"""),
                tema("desconocida", """{"titulo":[{"si":{"luna":{"mayor":1}},"color":"#000000"},"#000000"],"ac":"#040506","ico":"#070809"}"""),
                tema("ultimo"),
            ),
        )!!
        assertEquals(listOf("bueno", "ultimo"), p.temas.map { it.id })
    }

    @Test fun loQueNoEsUnPaqueteSeIgnoraSinFallar() {
        assertNull(leerPaquete(""))
        assertNull(leerPaquete("[]"))
        assertNull(leerPaquete("hola"))
        assertNull(leerPaquete(paquete(tema(), version = 2)))
        assertNull(leerPaquete("[".repeat(100_000)))
        assertNull(leerPaquete("""{"version":1,"id":"x","temas":""" + "[".repeat(100_000)))
        assertNull(leerPaquete(paquete(tema()) + " ".repeat(Paquete.MAX_JSON)))
        assertNotNull(leerPaquete(paquete()))
    }

    @Test fun losNumerosRarosSeAcotan() {
        assertEquals(1f, uno(canales, ""","base":1e30""").base)
        assertEquals(0f, uno(canales, ""","base":-3""").base)
    }

    @Test fun idiomaYColoresClasicos() {
        val con = paquete(tema(extra = ""","sombras":["#0000aa","#0000bb"],"aurora":true,"clasica":[${(1..9).joinToString { "\"#00000$it\"" }}]"""))
        val t = leerPaquete(con, "en")!!.temas.single()
        assertEquals("Test", t.nombre)
        assertEquals("Prueba", leerPaquete(con, "fr")!!.temas.single().nombre)
        assertTrue(t.roto && t.aurora)
        assertEquals(c(0xAA), t.sombraA)
        assertNotNull(t.tonos)
    }

    @Test fun soloSeOfrecenLosArchivosConocidos() {
        assertTrue(Paquete.admite("paquete.json") && Paquete.admite("marcos/tarjeta-3.png") && Paquete.admite("carta.txt"))
        for (r in listOf("marcos/tarjeta-4.png", "marcos/../paquete.json", "../datos", "marcos/", "", "/paquete.json")) assertFalse(r, Paquete.admite(r))
    }
}
