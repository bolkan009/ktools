package dev.ktools.archivos

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileInputStream
import java.util.concurrent.CancellationException
import kotlin.random.Random

class BovedaTest {
    @get:Rule val temporal = TemporaryFolder()
    private lateinit var raiz: File
    private lateinit var boveda: Boveda
    private val nada = Control { _, _ -> }
    private val clave get() = "clave larga".toCharArray()

    @Before fun preparar() {
        raiz = temporal.newFolder("memoria")
        boveda = Boveda.crear(File(raiz, "Privado"), clave)
    }

    private fun archivo(ruta: String, datos: ByteArray = ruta.toByteArray()) = File(raiz, ruta).apply { parentFile!!.mkdirs(); writeBytes(datos) }
    private fun guardar(vararg f: File, mover: Boolean = false, en: String = "", control: Control = nada) = boveda.guardar(f.toList(), en, mover, control)
    private fun rutas() = boveda.listar().map { it.ruta }.sorted()
    private fun sinRestos() = assertTrue(raiz.walk().none { it.name.endsWith(Motor.PARTE) })

    @Test fun moverCifraYQuitaElOriginal() {
        val datos = Random(1).nextBytes(2_500_000)
        val f = archivo("foto secreta.jpg", datos).apply { setLastModified(1_500_000_000_000) }
        val r = guardar(f, mover = true)
        assertEquals(1, r.bien)
        assertTrue(r.fallos.isEmpty())
        assertFalse(f.exists())
        // Ni el nombre ni el contenido quedan a la vista.
        val trozo = datos.copyOf(64).toList()
        for (x in boveda.carpeta.listFiles()!!) {
            assertFalse("foto" in x.name)
            val b = x.readBytes()
            assertFalse(String(b, Charsets.ISO_8859_1).contains("foto secreta"))
            assertFalse((0..(b.size - 64).coerceAtMost(2000)).any { b[it] == trozo[0] && b.copyOfRange(it, it + 64).toList() == trozo })
        }
        val todos = boveda.listar()
        assertEquals(1, boveda.sacar(Boveda.dentro(todos, ""), todos, raiz, nada).bien)
        assertArrayEquals(datos, f.readBytes())
        assertEquals(1_500_000_000_000, f.lastModified())
        assertTrue(boveda.listar().isEmpty())
        sinRestos()
    }

    @Test fun carpetasEnterasIncluidasLasVacias() {
        archivo("Viaje/a.txt")
        archivo("Viaje/dia 2/b.txt")
        archivo("Viaje/vacio.bin", ByteArray(0))
        File(raiz, "Viaje/nada").mkdirs()
        assertEquals(1, guardar(File(raiz, "Viaje"), mover = true).bien)
        assertFalse(File(raiz, "Viaje").exists())
        val todos = boveda.listar()
        assertEquals(listOf("Viaje"), Boveda.dentro(todos, "").map { it.nombre })
        assertEquals(listOf("dia 2", "nada", "a.txt", "vacio.bin"), Boveda.dentro(todos, "Viaje/").map { it.nombre })
        assertEquals(1, boveda.sacar(Boveda.dentro(todos, ""), todos, raiz, nada).bien)
        assertEquals("Viaje/dia 2/b.txt", File(raiz, "Viaje/dia 2/b.txt").readText())
        assertTrue(File(raiz, "Viaje/nada").isDirectory)
        assertEquals(0, File(raiz, "Viaje/vacio.bin").length())
        assertTrue(boveda.listar().isEmpty())
    }

    @Test fun nombresRepetidosSeNumeran() {
        guardar(archivo("a.txt"))
        guardar(archivo("otro/a.txt"))
        assertEquals(listOf("a (2).txt", "a.txt"), rutas())
        archivo("a.txt", "la de fuera".toByteArray())
        val todos = boveda.listar()
        boveda.sacar(Boveda.dentro(todos, "").filter { it.nombre == "a.txt" }, todos, raiz, nada)
        assertEquals("la de fuera", File(raiz, "a.txt").readText())
        assertEquals("a.txt", File(raiz, "a (2).txt").readText())
    }

    @Test fun cancelarNoPierdeNiDejaNada() {
        val f = archivo("grande.bin", Random(2).nextBytes(5_000_000))
        var vistos = 0L
        try {
            guardar(f, mover = true, control = { n, _ -> vistos += n; if (vistos > 2_000_000) throw CancellationException() })
            fail("Debía cancelarse")
        } catch (e: CancellationException) {
            // lo esperado
        }
        assertEquals(5_000_000, f.length())
        assertTrue(boveda.listar().isEmpty())
        assertEquals(setOf(".nomedia", Boveda.CABECERA), boveda.carpeta.list()!!.toSet())
    }

    @Test fun siCambiaMientrasSeCifraElOriginalSeQueda() {
        val f = archivo("a.txt", ByteArray(100))
        val r = guardar(f, mover = true, control = { n, _ -> if (n > 0) f.appendBytes(ByteArray(5)) })
        assertEquals(listOf("a.txt" to Motivo.CAMBIO), r.fallos)
        assertTrue(f.exists())
    }

    @Test fun noSeGuardaDentroDeSiMisma() {
        assertEquals(Motivo.DENTRO_DE_SI, guardar(boveda.carpeta, mover = true).fallos.single().second)
        assertEquals(Motivo.DENTRO_DE_SI, guardar(raiz, mover = true).fallos.single().second)
        assertTrue(Boveda.es(boveda.carpeta))
    }

    @Test fun noSaleEnRecientesPeroCuentaSuEspacio() {
        guardar(archivo("a.txt", ByteArray(5000)), mover = true)
        archivo("b.txt")
        val ix = Indice.crear(listOf(raiz)) {}
        assertEquals(listOf("b.txt"), ix.recientes.map { it.nombre })
        assertTrue(ix.suma(Tipo.CIFRADO) > 5000)
    }

    @Test fun otraContrasenaNoAbre() {
        try {
            Boveda.abrir(boveda.carpeta, "otra cosa".toCharArray())
            fail("No debía abrirse")
        } catch (e: ErrorArchivo) {
            assertEquals(Motivo.CONTRASENA, e.motivo)
        }
    }

    @Test fun crearNoPisaUnaCarpetaQueYaExiste() {
        archivo("Cosas/x.txt")
        try {
            Boveda.crear(File(raiz, "Cosas"), clave)
            fail("Ya existía")
        } catch (e: ErrorArchivo) {
            assertEquals(Motivo.YA_EXISTE, e.motivo)
        }
        assertTrue(File(raiz, "Cosas/x.txt").exists())
    }

    @Test fun unArchivoDanadoNoSaleNiSeBorra() {
        guardar(archivo("a.bin", Random(3).nextBytes(3_000_000)), mover = true)
        val kta = boveda.listar().single().archivo
        kta.writeBytes(kta.readBytes().also { it[it.size - 100] = (it[it.size - 100] + 1).toByte() })
        val todos = boveda.listar()
        assertEquals(Motivo.CONTRASENA, boveda.sacar(Boveda.dentro(todos, ""), todos, raiz, nada).fallos.single().second)
        assertTrue(kta.exists())
        assertFalse(File(raiz, "a.bin").exists())
        sinRestos()
    }

    @Test fun cerrarBorraLaClaveYLaCopiaSigue() {
        guardar(archivo("a.txt"))
        val copia = boveda.copia()
        boveda.cerrar()
        assertTrue(boveda.listar().isEmpty())
        val g = copia.listar().single()
        val salida = ByteArrayOutputStream()
        FileInputStream(g.archivo).use { copia.lector(it).copiar(salida) }
        assertEquals("a.txt", salida.toString())
    }
}
