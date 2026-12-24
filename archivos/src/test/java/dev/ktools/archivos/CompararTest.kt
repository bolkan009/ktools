package dev.ktools.archivos

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class CompararTest {
    @get:Rule val tmp = TemporaryFolder()
    private val nada = Control { _, _ -> }
    private lateinit var a: File
    private lateinit var b: File
    private lateinit var papelera: Papelera

    private fun File.con(ruta: String, texto: String) = File(this, ruta).apply { parentFile!!.mkdirs(); writeText(texto) }

    @Before fun preparar() {
        a = tmp.newFolder("a")
        b = tmp.newFolder("b")
        papelera = Papelera({ listOf(tmp.root) })
        for (r in listOf(a, b)) { r.con("igual.txt", "lo mismo"); r.con("sub/igual.txt", "también") }
        a.con("sub/nuevo.txt", "12345")
        a.con("viaje/1.jpg", "uno"); a.con("viaje/dia 2/2.jpg", "dos!")
        b.con("solo b.txt", "b")
        a.con("contenido.txt", "abc"); b.con("contenido.txt", "abX")
        a.con("largo.txt", "abc"); b.con("largo.txt", "abcdef")
        a.con("choque/x.txt", "x"); b.con("choque", "soy un archivo")
        a.con(".AlkobaPapelera/1/datos/x", "no cuenta")
    }

    @Test fun encuentraLasDiferencias() {
        File(a, "igual.txt").setLastModified(1_000_000_000_000) // otra fecha no lo hace distinto
        var total = 0L
        val d = Comparar.comparar(a, b, nada) { total = it }
        assertEquals(listOf("sub/nuevo.txt", "viaje"), d.soloA.map { it.ruta })
        assertEquals(listOf(1 to 5L, 2 to 7L), d.soloA.map { it.archivos to it.bytes })
        assertEquals(listOf("solo b.txt"), d.soloB.map { it.ruta })
        assertEquals(listOf("choque", "contenido.txt", "largo.txt"), d.distintos.map { it.ruta })
        assertEquals(2, d.iguales)
        assertTrue(d.ilegibles.isEmpty())
        assertEquals(2L * (8 + 8 + 3), total)
    }

    @Test fun completarCopiaSoloLoQueFalta() {
        val d = Comparar.comparar(a, b, nada)
        b.con("viaje/1.jpg", "apareció después")
        val r = Comparar.completar(a, b, d.soloA, papelera, nada)
        assertEquals(1, r.bien)
        assertEquals(1, r.saltados)
        assertEquals("12345", File(b, "sub/nuevo.txt").readText())
        assertEquals("apareció después", File(b, "viaje/1.jpg").readText())
        assertEquals("abX", File(b, "contenido.txt").readText())
        assertTrue(File(a, "viaje/dia 2/2.jpg").exists())
    }

    @Test fun heredaLaPapeleraAunqueYaHayaOtra() {
        val c = File(tmp.root, ".KtoolsPapelera/1-vieja").apply { File(this, "datos").mkdirs() }
        File(c, "datos/vieja.txt").writeText("hola")
        File(c, "info").writeText("ruta=Documents/vieja.txt\nfecha=5\n")
        File(tmp.root, ".KtoolsPapelera/.nomedia").createNewFile()
        papelera.tirar(tmp.newFile("nueva.txt"))
        papelera.heredar()
        assertEquals(setOf("nueva.txt", "vieja.txt"), papelera.listar().map { it.original.name }.toSet())
        assertFalse(File(tmp.root, ".KtoolsPapelera").exists())
    }

    @Test fun igualesDespuesDeCompletar() {
        listOf("contenido.txt", "largo.txt", "choque").forEach { File(a, it).deleteRecursively(); File(b, it).deleteRecursively() }
        val d = Comparar.comparar(a, b, nada)
        assertFalse(d.nada)
        Comparar.completar(a, b, d.soloA, papelera, nada)
        Comparar.completar(b, a, d.soloB, papelera, nada)
        val e = Comparar.comparar(a, b, nada)
        assertTrue(e.nada)
        assertEquals(6, e.iguales)
    }
}
