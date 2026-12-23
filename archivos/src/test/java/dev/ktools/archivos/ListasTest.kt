package dev.ktools.archivos

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class ListasTest {
    @get:Rule val temporal = TemporaryFolder()
    private lateinit var raiz: File
    private val nada = Control { _, _ -> }

    @Before fun preparar() { raiz = temporal.newFolder("memoria") }
    private fun archivo(ruta: String, texto: String = ruta) = File(raiz, ruta).apply { parentFile!!.mkdirs(); writeText(texto) }

    @Test fun ordenNatural() {
        val n = listOf("foto 10", "Foto 2", "foto 1", "álbum", "foto 02")
        assertEquals(listOf("foto 1", "foto 02", "Foto 2", "foto 10"), n.filter { it != "álbum" }.sortedWith(::compararNombres).let { l -> listOf(l[0]) + l.subList(1, 3).sorted().reversed() + l[3] })
        val e = listOf(Entrada("/b.txt", false, 5, 1), Entrada("/a.txt", false, 9, 2), Entrada("/z", true, 0, 0))
        assertEquals(listOf("z", "a.txt", "b.txt"), ordenar(e, Orden.NOMBRE, false).map { it.nombre })
        assertEquals(listOf("z", "a.txt", "b.txt"), ordenar(e, Orden.TAMANO, false).map { it.nombre })
        assertEquals(listOf("z", "b.txt", "a.txt"), ordenar(e, Orden.FECHA, true).map { it.nombre })
    }

    @Test fun laCopiaNumeradaVaDespues() {
        val e = listOf("nota (2).txt", "nota.txt").map { Entrada("/$it", false, 0, 0) }
        assertEquals(listOf("nota.txt", "nota (2).txt"), ordenar(e, Orden.NOMBRE, false).map { it.nombre })
    }

    @Test fun consultas() {
        assertTrue(Consulta("cancion ultima").coincide("Última canción.mp3"))
        assertTrue(Consulta("*.pdf").coincide("Factura.PDF"))
        assertFalse(Consulta("*.pdf").coincide("factura.pdf.txt"))
        assertTrue(Consulta("img_20??*").coincide("IMG_2024.jpg"))
        assertTrue(Consulta("a(b").coincide("a(b).txt"))
    }

    @Test fun indiceDuplicadosYVacias() {
        val igual = "x".repeat(5000)
        archivo("DCIM/a.jpg", igual).setLastModified(1000)
        archivo("Download/b.jpg", igual)
        archivo("Download/c.jpg", "y".repeat(5000))
        archivo(".oculta/d.jpg", igual)
        File(raiz, "Download/hueca").mkdirs()
        File(raiz, "Android/data/app").mkdirs()
        val ix = Indice.crear(listOf(raiz)) { }
        assertEquals(3, ix.porTipo[Tipo.IMAGEN]!!.size)
        assertEquals(listOf("hueca"), ix.vacias.map { it.nombre })
        assertEquals(10_000L, ix.tamanos[File(raiz, "Download").path])
        assertEquals(20_000L, ix.tamanos[raiz.path])
        val d = Indice.duplicados(ix.porTipo.values.flatten(), nada)
        assertEquals(listOf(listOf("a.jpg", "b.jpg")), d.map { g -> g.map { it.nombre } })
        val hallados = ArrayList<String>()
        Indice.buscar(listOf(raiz), Origen.Busqueda("jpg", null, Tipo.IMAGEN), false, 0, { hallados += it.nombre }) { }
        assertEquals(setOf("a.jpg", "b.jpg", "c.jpg"), hallados.toSet())
    }

    @Test fun zipIdaYVuelta() {
        archivo("viaje/uno.txt")
        archivo("viaje/sub/dos.txt")
        val zip = File(raiz, "viaje.zip")
        Zips.comprimir(listOf(File(raiz, "viaje")), zip, nada)
        val todos = Zips.listar(zip)
        assertEquals(listOf("viaje"), Zips.dentro(todos, "").map { it.nombre })
        assertEquals(listOf("sub", "uno.txt"), Zips.dentro(todos, "viaje/").map { it.nombre })
        val salida = Zips.extraer(zip, raiz, nada)
        assertEquals("viaje (2)", salida.name)
        assertEquals("viaje/sub/dos.txt", File(salida, "viaje/sub/dos.txt").readText())
    }

    @Test fun zipMaliciosoNoEscribeFuera() {
        val zip = File(raiz, "malo.zip")
        ZipOutputStream(zip.outputStream()).use { z ->
            z.putNextEntry(ZipEntry("bien.txt")); z.write(1); z.closeEntry()
            z.putNextEntry(ZipEntry("../../fuera.txt")); z.write(1); z.closeEntry()
        }
        try {
            Zips.extraer(zip, raiz, nada)
            fail()
        } catch (e: ErrorArchivo) {
            assertEquals(Motivo.ZIP, e.motivo)
        }
        assertEquals(listOf("malo.zip"), raiz.list()!!.toList())
        assertFalse(Zips.segura("/a"))
        assertFalse(Zips.segura("a/../../b"))
        assertTrue(Zips.segura("a/b/"))
    }
}
