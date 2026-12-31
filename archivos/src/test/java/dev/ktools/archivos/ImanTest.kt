package dev.ktools.archivos

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Calendar

class ImanTest {
    private fun dia(ano: Int, mes: Int, d: Int) = Calendar.getInstance().apply { clear(); set(ano, mes - 1, d, 12, 0) }.timeInMillis
    private val ahora = dia(2026, 6, 15)
    private val todos = listOf(
        Entrada("/m/Facturas/Factura luz marzo.pdf", false, 200_000, dia(2026, 3, 4)),
        Entrada("/m/Facturas/Factura agua.pdf", false, 100_000, dia(2026, 3, 9)),
        Entrada("/m/Facturas/Factura luz.pdf", false, 100_000, dia(2026, 5, 4)),
        Entrada("/m/DCIM/IMG_1.jpg", false, 4_000_000, dia(2026, 6, 14)),
        Entrada("/m/DCIM/IMG_2.jpg", false, 3_000_000, dia(2026, 1, 2)),
        Entrada("/m/Videos/Playa.mp4", false, 900_000_000, dia(2025, 8, 14)),
        Entrada("/m/Música/Canción.mp3", false, 5_000_000, dia(2024, 1, 1)),
    )
    private fun pide(t: String) = Iman.entender(t, ahora)!!.buscar(todos).map { it.nombre }

    @Test fun juntaPalabraYMes() = assertEquals(listOf("Factura agua.pdf", "Factura luz marzo.pdf"), pide("facturas de marzo"))
    @Test fun tipoYFecha() { assertEquals(listOf("IMG_1.jpg"), pide("fotos de la semana")); assertEquals(listOf("IMG_1.jpg"), pide("ayer")) }
    @Test fun loPesadoVaPorTamano() = assertEquals("Playa.mp4", pide("lo más pesado").first())
    @Test fun sinTildesNiMayusculas() { assertEquals(listOf("Canción.mp3"), pide("CANCION.mp3 música")) }
    @Test fun nadaQueBuscar() { assertNull(Iman.entender("  de la ", ahora)); assertNull(Iman.entender("", ahora)) }
    @Test fun ordenes() { assertTrue(Iman.entender("repetidos", ahora)!!.repetidos); assertTrue(Iman.entender("papelera", ahora)!!.papelera) }
    @Test fun enIngles() = assertEquals(listOf("IMG_2.jpg"), pide("photos from january"))
    /** Las ideas que ofrece la app se tienen que entender a sí mismas. */
    @Test fun lasIdeasDeLaApp() {
        for (f in listOf("Esta semana", "This week")) assertEquals(f, listOf("semana"), Iman.entender(f, ahora)!!.ideas.map { (it as Iman.Idea.Conocida).clave })
        for (f in listOf("Lo más pesado", "Largest")) assertTrue(f, Iman.entender(f, ahora)!!.let { it.pesado && it.ideas.size == 1 })
        for (f in listOf("Repetidos", "Duplicates")) assertTrue(f, Iman.entender(f, ahora)!!.let { it.repetidos && it.ideas.size == 1 })
        for (f in listOf("Fotos de enero", "Photos from January")) assertEquals(f, 2, Iman.entender(f, ahora)!!.ideas.count { it !is Iman.Idea.Palabra })
    }
    @Test fun parecidos() = assertEquals("Factura agua.pdf", Iman.parecidos(todos[0], todos)[1].nombre)
}
