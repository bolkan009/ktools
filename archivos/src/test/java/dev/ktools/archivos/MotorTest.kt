package dev.ktools.archivos

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.util.concurrent.CancellationException

class MotorTest {
    @get:Rule val temporal = TemporaryFolder()
    private lateinit var raiz: File
    private lateinit var papelera: Papelera
    private var hoy = 1_000_000_000_000L
    private val nada = Control { _, _ -> }

    @Before fun preparar() {
        raiz = temporal.newFolder("memoria")
        papelera = Papelera({ listOf(raiz) }, { hoy })
    }

    private fun archivo(ruta: String, texto: String = ruta) = File(raiz, ruta).apply { parentFile!!.mkdirs(); writeText(texto) }
    private fun carpeta(ruta: String) = File(raiz, ruta).apply { mkdirs() }
    private fun pasar(o: File, d: File, mover: Boolean, c: Conflicto = Conflicto.CONSERVAR, control: Control = nada) =
        Motor.pasar(listOf(o), d, mover, c, papelera, control)
    private fun sinRestos() = assertTrue(raiz.walk().none { it.name.endsWith(Motor.PARTE) })
    private fun falla(motivo: Motivo, accion: () -> Unit) = try {
        accion()
        fail("Debía fallar con $motivo")
    } catch (e: ErrorArchivo) {
        assertEquals(motivo, e.motivo)
    }

    @Test fun copiaCarpetaEnteraConSuFecha() {
        val a = archivo("a/b/uno.txt").apply { setLastModified(1_500_000_000_000) }
        val r = pasar(File(raiz, "a"), carpeta("destino"), mover = false)
        assertEquals(1, r.bien)
        assertTrue(a.exists())
        assertEquals("a/b/uno.txt", File(raiz, "destino/a/b/uno.txt").readText())
        assertEquals(1_500_000_000_000, File(raiz, "destino/a/b/uno.txt").lastModified())
        sinRestos()
    }

    @Test fun moverQuitaElOriginal() {
        val o = archivo("x.txt")
        assertEquals(1, pasar(o, carpeta("d"), mover = true).bien)
        assertFalse(o.exists())
        assertEquals("x.txt", File(raiz, "d/x.txt").readText())
    }

    @Test fun nuncaSobrescribeSinPapelera() {
        val o = archivo("x.txt", "nuevo")
        val viejo = archivo("d/x.txt", "viejo")
        assertEquals(1, pasar(o, File(raiz, "d"), false, Conflicto.SALTAR).saltados)
        assertEquals("viejo", viejo.readText())
        pasar(o, File(raiz, "d"), false, Conflicto.CONSERVAR)
        assertEquals("viejo", viejo.readText())
        assertEquals("nuevo", File(raiz, "d/x (2).txt").readText())
        pasar(o, File(raiz, "d"), false, Conflicto.REEMPLAZAR)
        assertEquals("nuevo", viejo.readText())
        assertEquals("viejo", papelera.listar().single().datos.readText())
    }

    @Test fun noMueveUnaCarpetaDentroDeSiMisma() {
        archivo("a/b/uno.txt")
        val r = pasar(File(raiz, "a"), File(raiz, "a/b"), mover = true)
        assertEquals(Motivo.DENTRO_DE_SI, r.fallos.single().second)
        assertTrue(File(raiz, "a/b/uno.txt").exists())
    }

    @Test fun reemplazarLaCarpetaQueContieneAlOriginalNoLoPierde() {
        archivo("a/a/uno.txt")
        val r = pasar(File(raiz, "a/a"), raiz, true, Conflicto.REEMPLAZAR)
        assertEquals(Motivo.DENTRO_DE_SI, r.fallos.single().second)
        assertTrue(File(raiz, "a/a/uno.txt").exists())
    }

    @Test fun copiarEnLaMismaCarpetaHaceOtraCopia() {
        val o = archivo("foto.jpg")
        pasar(o, raiz, false, Conflicto.REEMPLAZAR)
        assertTrue(o.exists())
        assertTrue(File(raiz, "foto (2).jpg").exists())
        assertEquals(1, pasar(o, raiz, mover = true).saltados)
    }

    @Test fun cancelarNoDejaRestosNiBorraElOriginal() {
        val o = archivo("grande.bin", "x".repeat(700_000))
        val d = carpeta("d")
        var vistos = 0L
        try {
            pasar(o, d, false) { b, _ -> vistos += b; if (vistos > 0) throw CancellationException() }
            fail()
        } catch (e: CancellationException) {
            // lo esperado
        }
        assertEquals(700_000, o.length())
        assertEquals(0, d.list()!!.size)
    }

    @Test fun renombrar() {
        val f = archivo("a.txt", "A")
        archivo("b.txt", "B")
        falla(Motivo.YA_EXISTE) { Motor.renombrar(f, "b.txt") }
        falla(Motivo.NOMBRE) { Motor.renombrar(f, "../fuera.txt") }
        falla(Motivo.NOMBRE) { Motor.renombrar(f, " ") }
        assertEquals("B", File(raiz, "b.txt").readText())
        assertEquals("A", Motor.renombrar(f, "A.TXT").readText())
        assertEquals(2, raiz.list()!!.size)
    }

    @Test fun renombrarVariosPuedeIntercambiarYDeshaceSiFalla() {
        val a = archivo("a", "A")
        val b = archivo("b", "B")
        Motor.renombrarVarios(listOf(a, b), listOf("b", "a"))
        assertEquals("B", a.readText())
        assertEquals("A", b.readText())
        archivo("ocupado")
        falla(Motivo.YA_EXISTE) { Motor.renombrarVarios(listOf(a, b), listOf("libre", "ocupado")) }
        assertEquals("B", a.readText())
        assertEquals("A", b.readText())
        assertEquals(3, raiz.list()!!.size)
        assertEquals(listOf("V 1.jpg", "V 2"), Motor.numerar(listOf("x.jpg", "y"), "V"))
    }

    @Test fun nombresSeguros() {
        assertEquals("_.._etc_passwd", Motor.limpiarNombre("/../etc/passwd"))
        assertEquals("archivo", Motor.limpiarNombre("..."))
        assertTrue(Motor.nombreValido(Motor.limpiarNombre("a:b\u0000?.txt")))
    }

    @Test fun papeleraRestauraEnSuSitio() {
        val f = archivo("docs/carta.txt", "1")
        val t = papelera.tirar(f)
        assertFalse(f.exists())
        archivo("docs/carta.txt", "2")
        assertEquals("carta (2).txt", papelera.restaurar(papelera.listar().single()).name)
        assertEquals("2", f.readText())
        assertFalse(t.carpeta.exists())
        papelera.tirar(File(raiz, "docs"))
        papelera.restaurar(papelera.listar().single())
        assertEquals("2", f.readText())
    }

    @Test fun papeleraCaducaSoloLoViejo() {
        papelera.tirar(archivo("vieja"))
        hoy += 20 * 86_400_000L
        papelera.tirar(archivo("nueva"))
        hoy += 15 * 86_400_000L
        assertEquals(0, papelera.caducar(0))
        assertEquals(1, papelera.caducar(30))
        assertEquals("nueva", papelera.listar().single().original.name)
    }

    @Test fun papeleraNoSeTiraASiMismaNiAceptaRutasDeFuera() {
        val t = papelera.tirar(archivo("x"))
        falla(Motivo.DENTRO_DE_SI) { papelera.tirar(File(raiz, Papelera.NOMBRE)) }
        falla(Motivo.DENTRO_DE_SI) { papelera.tirar(raiz) }
        File(t.carpeta, "info").writeText("ruta=../fuera\nfecha=1\n")
        assertEquals(0, papelera.listar().size)
    }

    @Test fun cifraYDescifra() {
        for (largo in listOf(0, 5, 1024 * 1024, 1024 * 1024 + 1)) {
            val datos = ByteArray(largo) { (it * 31).toByte() }
            val f = File(raiz, "s$largo").apply { writeBytes(datos) }
            val c = File(raiz, "s$largo.ktc")
            Cifrado.cifrar(f, c, "clave buena".toCharArray(), nada, vueltas = 10)
            val d = File(raiz, "d$largo")
            Cifrado.descifrar(c, d, "clave buena".toCharArray(), nada)
            assertArrayEquals(datos, d.readBytes())
            falla(Motivo.CONTRASENA) { Cifrado.descifrar(c, File(raiz, "no"), "otra".toCharArray(), nada) }
            if (largo > 1024 * 1024) { // cortado justo en un trozo
                c.writeBytes(c.readBytes().copyOf(24 + 1024 * 1024 + 16))
                falla(Motivo.CONTRASENA) { Cifrado.descifrar(c, File(raiz, "no"), "clave buena".toCharArray(), nada) }
            }
        }
        assertFalse(File(raiz, "no").exists())
        sinRestos()
    }

    @Test fun textoQueNoEsUtf8SoloSeLee() {
        assertEquals("ñ" to true, Textos.leer("ñ".toByteArray()))
        assertEquals("ñ" to false, Textos.leer("ñ".toByteArray(Charsets.ISO_8859_1)))
        assertNull(raiz.list()!!.firstOrNull())
    }
}
