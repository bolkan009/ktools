package dev.ktools.archivos

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class GruposTest {
    @get:Rule val tmp = TemporaryFolder()
    private val raices = setOf("/m")

    @Test fun salenLasQueMasTienen() {
        val l = Grupos.elegir(mapOf("/m/A" to 3, "/m/B" to 90, "/m" to 500, "/m/Android/data/x" to 900, "/m/Android/media/w" to 40), raices, listOf("/m/D"), emptyList())
        assertEquals(listOf("/m/B", "/m/Android/media/w", "/m/A", "/m/D"), l)
    }

    @Test fun nadaCambiaDeSitioAlMoverArchivos() {
        val antes = Grupos.elegir(mapOf("/m/A" to 30, "/m/B" to 29), raices, emptyList(), emptyList())
        assertEquals(antes, Grupos.elegir(mapOf("/m/A" to 1, "/m/B" to 58, "/m/C" to 5), raices, emptyList(), antes).take(2))
    }

    @Test fun hayUnLimite() = assertEquals(Grupos.MAXIMO, Grupos.elegir((1..30).associate { "/m/c$it" to it }, raices, listOf("/m/x"), emptyList()).size)

    @Test fun borrarParaSiempreEscribeEncimaYAvisa() {
        val raiz = tmp.newFolder("sd")
        val f = File(raiz, "Fotos/secreto.txt").apply { parentFile!!.mkdirs(); writeText("clave ".repeat(30_000)) }
        // Otro nombre para el mismo contenido: deja ver qué quedó en el disco después de borrar.
        val espejo = File(tmp.root, "espejo").also { java.nio.file.Files.createLink(it.toPath(), f.toPath()) }
        val rutas = ArrayList<String>()
        val p = Papelera({ listOf(raiz) }).apply { machacar = { true }; alBorrar = { _, l -> rutas += l } }
        p.borrar(p.tirar(f, listOf(7L, 8L)).also { assertEquals(listOf(7L, 8L), p.listar().single().medios) })
        assertTrue(p.listar().isEmpty())
        assertFalse(File(raiz, Papelera.NOMBRE).walk().any { it.name == "secreto.txt" })
        assertEquals(0, espejo.length())
        assertEquals(listOf(f.path), rutas)
    }

    @Test fun borrarUnaCarpetaCuentaLoDeDentro() {
        val raiz = tmp.newFolder("sd")
        File(raiz, "Viaje/a/b.txt").apply { parentFile!!.mkdirs(); writeText("x") }
        val rutas = ArrayList<String>()
        val p = Papelera({ listOf(raiz) }).apply { machacar = { true }; alBorrar = { _, l -> rutas += l } }
        p.borrar(p.tirar(File(raiz, "Viaje")))
        assertTrue(File(raiz, "Viaje/a/b.txt").path in rutas)
    }
}
