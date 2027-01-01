package dev.ktools.archivos

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/** Los dieciséis gestos, hechos con dedos de mentira sobre el campo de verdad. */
class CampoTest {
    private val hechos = ArrayList<String>()
    private val anfitrion = object : Anfitrion {
        fun nota(que: String, fs: List<Punto>) { hechos += que + " " + fs.joinToString(",") { it.e.nombre } }
        override fun entrar(p: Punto) = nota("entrar", listOf(p))
        override fun mandar(fs: List<Punto>, a: Destino, copia: Boolean) = nota((if (copia) "copiar a " else "mover a ") + a.nombre, fs)
        override fun tirar(fs: List<Punto>) = nota("tirar", fs)
        override fun recuperar(fs: List<Punto>) = nota("recuperar", fs)
        override fun compartir(fs: List<Punto>) = nota("compartir", fs)
        override fun comprimir(fs: List<Punto>) = nota("comprimir", fs)
        override fun extraer(f: Punto) = nota("extraer", listOf(f))
        override fun cifrar(f: Punto) = nota("cifrar", listOf(f))
        override fun crearCarpeta() { hechos += "crear" }
        override fun alBolsillo(fs: List<Punto>) = nota("bolsillo", fs)
        override fun tocarBolsillo() { hechos += "abrir bolsillo" }
        override fun fijar(fs: List<Punto>) = nota("fijar", fs)
        override fun comparar(a: Punto, b: Punto) = nota("comparar", listOf(a, b))
        override fun deshacer() { hechos += "deshacer" }
    }
    private val tema = TemaPropio("p", "Puntos", 0xFF shl 24, -1, 0xFF shl 24, 0x1B1B1D, 0xB4B4B4, 0xFF2B2B, 0xFF6B66)
    private val campo = Campo(anfitrion, tema, Palabras("Compartir", "Bolsillo", "Fijar", "Otra", "copia", "devolver"))
    private val nada = object : Lienzo {
        override fun circulo(x: Float, y: Float, r: Float, color: Int) = Unit
        override fun anillo(x: Float, y: Float, r: Float, grosor: Float, color: Int) = Unit
        override fun cuadro(x: Float, y: Float, ancho: Float, alto: Float, color: Int) = Unit
        override fun cuadros(xy: FloatArray, n: Int, lado: Float, color: Int) = Unit
        override fun texto(t: String, x: Float, y: Float, tamano: Float, color: Int, puntos: Boolean, centrado: Boolean) = Unit
        override fun ancho(t: String, tamano: Float, puntos: Boolean) = t.length * tamano * .5f
    }
    private var reloj = 5000L
    private val hoy = System.currentTimeMillis()

    private fun pasa(ms: Int) { repeat(ms / 16 + 1) { reloj += 16; campo.cuadro(nada, reloj) } }
    private fun e(ruta: String, tamano: Long = 3_000_000, carpeta: Boolean = false) = Entrada(ruta, carpeta, if (carpeta) 0 else tamano, hoy)
    private fun fotos(n: Int) = (0 until n).map { e("/m/Fotos/f$it.jpg") }

    private fun montar(fotos: List<Entrada> = fotos(12)) {
        campo.medir(400f, 860f, 24f, 24f)
        campo.poner(
            listOf(
                DatosGrupo("/m/Fotos", "Fotos", "imagen", Clase.CARPETA, fotos),
                DatosGrupo("/m/Docs", "Docs", "documento", Clase.CARPETA, listOf(e("/m/Docs/a.pdf"), e("/m/Docs/b.pdf"), e("/m/Docs/c.zip"))),
                DatosGrupo("/m/Musica", "Música", "audio", Clase.CARPETA, listOf(e("/m/Musica/x.mp3"))),
                DatosGrupo("papelera", "Papelera", "papelera", Clase.PAPELERA, listOf(e("/m/.p/1/viejo.txt"))),
                DatosGrupo("pc1", "Mi PC", "red", Clase.PC, emptyList()),
            ),
        )
        pasa(2500)
    }

    private fun grupo(n: String) = campo.grupos.first { it.nombre == n }
    private fun punto(n: String) = campo.grupos.flatMap { it.puntos }.first { it.e.nombre == n }
    private fun toca(x: Float, y: Float) { campo.pulsa(1, x, y); pasa(60); campo.levanta(1, x, y); pasa(1200) }
    private fun desliza(id: Long, x0: Float, y0: Float, x1: Float, y1: Float, ms: Int) {
        val n = ms / 16
        for (i in 1..n) { pasa(1); campo.mueve(id, x0 + (x1 - x0) * i / n, y0 + (y1 - y0) * i / n) }
    }
    private fun abrir(g: String) { grupo(g).let { toca(it.x, it.y) }; assertEquals(g, campo.abierto?.nombre) }

    /** Mantiene pulsado un punto hasta que se coge. */
    private fun coger(n: String): Pair<Float, Float> {
        val p = punto(n)
        val (x, y) = p.sx to p.sy
        campo.pulsa(1, x, y)
        pasa(600)
        assertTrue("no se cogió $n", campo.llevando)
        return x to y
    }

    /** Lo lleva despacio, para que no cuente como lanzado, y lo suelta. */
    private fun llevarA(n: String, x: Float, y: Float, espera: Int = 200) {
        val (x0, y0) = coger(n)
        desliza(1, x0, y0, x, y, 700)
        pasa(espera)
        campo.levanta(1, x, y)
        pasa(1500)
    }

    @Test fun seEntraYSeVuelve() {
        montar()
        abrir("Fotos")
        assertTrue(campo.volver())
        assertNull(campo.abierto)
        assertFalse(campo.volver())
    }

    @Test fun tocarUnPuntoLoAbreYTocarFueraLoCierra() {
        montar(); abrir("Fotos")
        punto("f3.jpg").let { toca(it.sx, it.sy) }
        assertEquals("f3.jpg", campo.archivo?.e?.nombre)
        toca(200f, 845f)
        assertNull(campo.archivo)
    }

    @Test fun compartirArriba() { montar(); abrir("Docs"); llevarA("a.pdf", 200f, 40f); assertEquals(listOf("compartir a.pdf"), hechos) }
    @Test fun alMuroSeTira() { montar(); abrir("Docs"); llevarA("a.pdf", 250f, 800f); assertEquals(listOf("tirar a.pdf"), hechos) }
    @Test fun alAgujeroTambien() { montar(); campo.agujero = true; abrir("Docs"); llevarA("a.pdf", 200f, 732f); assertEquals(listOf("tirar a.pdf"), hechos) }
    @Test fun alBolsillo() { montar(); abrir("Docs"); llevarA("a.pdf", 50f, 780f); assertEquals(listOf("bolsillo a.pdf"), hechos) }
    @Test fun aUnaEsquinaSeFija() { montar(); abrir("Docs"); llevarA("a.pdf", 370f, 60f); assertEquals(listOf("fijar a.pdf"), hechos) }

    @Test fun lanzarHaciaAbajoTira() {
        montar(); abrir("Docs")
        val (x, y) = coger("a.pdf")
        desliza(1, x, y, x + (200 - x) * .3f, y + 130, 90)
        campo.levanta(1, x + (200 - x) * .3f, y + 130)
        pasa(1500)
        assertEquals(listOf("tirar a.pdf"), hechos)
    }

    @Test fun lanzarAUnaEsquinaFija() {
        montar(); abrir("Docs")
        val (x, y) = coger("a.pdf")
        val dx = 370f - x; val dy = 64f - y
        desliza(1, x, y, x + dx * .4f, y + dy * .4f, 90)
        campo.levanta(1, x + dx * .4f, y + dy * .4f)
        pasa(1500)
        assertEquals(listOf("fijar a.pdf"), hechos)
    }

    /** Prueba cada sitio alrededor del dedo hasta dar con las carpetas de destino. */
    private fun destinos(espera: Int): Set<String> {
        val vistos = HashSet<String>()
        for (i in 0 until 24) {
            montar(); if (campo.abierto == null) abrir("Docs")
            hechos.clear()
            val (x0, y0) = coger("a.pdf")
            val ox = x0.coerceIn(162f, 238f); val oy = y0.coerceIn(238f, 574f)
            val a = i * PI.toFloat() / 12
            val x = ox + cos(a) * 112; val y = oy + sin(a) * 122
            desliza(1, x0, y0, x, y, 500)
            pasa(espera)
            campo.levanta(1, x, y)
            pasa(1000)
            hechos.lastOrNull()?.let { vistos += it }
        }
        return vistos
    }

    @Test fun moverAUnaCarpetaOAlPc() {
        val d = destinos(100)
        assertTrue(d.toString(), "mover a Fotos a.pdf" in d && "mover a Música a.pdf" in d && "mover a Mi PC a.pdf" in d)
    }

    @Test fun esperarSobreLaCarpetaCopia() { val d = destinos(1100); assertTrue(d.toString(), "copiar a Fotos a.pdf" in d) }

    @Test fun chocarDosArchivosLosCompara() {
        montar(); abrir("Docs")
        val b = punto("b.pdf")
        val (x0, y0) = coger("a.pdf")
        // Sale del corro de carpetas y vuelve sobre el otro.
        desliza(1, x0, y0, x0 + 70, y0 + 10, 200)
        desliza(1, x0 + 70, y0 + 10, b.sx, b.sy, 300)
        pasa(500)
        campo.levanta(1, b.sx, b.sy)
        pasa(300)
        if (kotlin.math.hypot(b.sx - x0, b.sy - y0) > 58) assertEquals(listOf("comparar a.pdf,b.pdf"), hechos)
    }

    @Test fun dosDedosDeshacen() {
        montar()
        campo.pulsa(1, 150f, 400f); pasa(20); campo.pulsa(2, 220f, 410f); pasa(80)
        campo.levanta(1, 150f, 400f); campo.levanta(2, 220f, 410f)
        assertEquals(listOf("deshacer"), hechos)
    }

    @Test fun pellizcarNoDeshace() {
        montar()
        campo.pulsa(1, 180f, 400f); campo.pulsa(2, 220f, 400f)
        desliza(2, 220f, 400f, 380f, 400f, 200)
        campo.levanta(2, 380f, 400f); campo.levanta(1, 180f, 400f)
        assertTrue(hechos.isEmpty())
    }

    private fun circulo(x: Float, y: Float, r: Float) {
        campo.pulsa(1, x + r, y)
        for (i in 1..30) { pasa(1); val a = i * 2 * PI.toFloat() / 30; campo.mueve(1, x + cos(a) * r, y + sin(a) * r) }
        campo.levanta(1, x + r, y)
        pasa(300)
    }

    @Test fun elLazoEligeYPellizcarComprime() {
        montar(); abrir("Fotos")
        circulo(200f, 420f, 170f)
        assertEquals(12, campo.elegidos.size)
        campo.pulsa(1, 80f, 420f); campo.pulsa(2, 320f, 420f)
        desliza(2, 320f, 420f, 110f, 420f, 300)
        campo.levanta(2, 110f, 420f); campo.levanta(1, 80f, 420f)
        assertEquals("comprimir", hechos.single().substringBefore(' '))
        assertEquals(12, hechos.single().substringAfter(' ').split(',').size)
    }

    @Test fun unCirculoVacioCreaCarpeta() {
        montar()
        val p = grupo("Mi PC")
        circulo(p.x, p.y, 45f)
        assertEquals(listOf("crear"), hechos)
    }

    @Test fun girarCifraYSepararExtrae() {
        montar(); abrir("Docs")
        for ((nombre, espera) in listOf("a.pdf" to "cifrar a.pdf", "c.zip" to "extraer c.zip")) {
            hechos.clear()
            campo.abrir(punto(nombre)); pasa(900)
            campo.pulsa(1, 150f, 300f); campo.pulsa(2, 250f, 300f)
            if (nombre == "a.pdf") for (i in 1..20) { val a = i * .07f; campo.mueve(1, 200 - cos(a) * 50, 300 - sin(a) * 50); campo.mueve(2, 200 + cos(a) * 50, 300 + sin(a) * 50); pasa(1) }
            else { desliza(2, 250f, 300f, 390f, 300f, 200) }
            campo.levanta(1, 0f, 0f); campo.levanta(2, 0f, 0f)
            assertEquals(listOf(espera), hechos)
            campo.cerrar(); pasa(600)
        }
    }

    @Test fun enLaPapeleraElMuroDevuelve() {
        montar(); abrir("Papelera")
        llevarA("viejo.txt", 200f, 820f)
        assertEquals(listOf("recuperar viejo.txt"), hechos)
    }

    @Test fun delBolsilloSeSacaDondeSeEsta() {
        montar(); abrir("Fotos")
        campo.enBolsillo = listOf(e("/m/Docs/a.pdf"))
        toca(48f, 860f - 174 - 4)
        assertEquals(listOf("abrir bolsillo"), hechos)
        hechos.clear()
        campo.pulsa(1, 48f, 682f); pasa(30)
        desliza(1, 48f, 682f, 200f, 640f, 700); pasa(200)
        campo.levanta(1, 200f, 640f); pasa(500)
        assertEquals(listOf("mover a Fotos a.pdf"), hechos)
    }

    @Test fun lasCarpetasDeDentroSeAbrenYRecibenArchivos() {
        montar(listOf(e("/m/Fotos/Viaje", carpeta = true)) + fotos(5)); abrir("Fotos")
        punto("Viaje").let { toca(it.sx, it.sy) }
        assertEquals(listOf("entrar Viaje"), hechos)
        campo.abrirDentro("/m/Fotos/Viaje", "Viaje")
        campo.ponerDentro(DatosGrupo("/m/Fotos/Viaje", "Viaje", "carpeta", Clase.CARPETA, listOf(e("/m/Fotos/Viaje/z.jpg"))))
        pasa(1500)
        assertTrue(campo.enSubcarpeta)
        assertTrue(campo.volver())
        assertEquals("Fotos", campo.abierto?.nombre)
    }

    @Test fun elImanTraeLoBuscadoYLoDeja() {
        montar()
        campo.atraer(listOf(e("/otra/z.txt"), e("/m/Docs/a.pdf")))
        pasa(2000)
        assertEquals(2, campo.iman!!.size)
        assertTrue(campo.iman!!.all { it.a > .9f })
        campo.volver()
        assertNull(campo.iman)
    }

    @Test fun conMilesDeArchivosNadaSePierde() {
        montar(fotos(3000)); abrir("Fotos")
        pasa(3000)
        val p = grupo("Fotos").puntos
        assertEquals(3000, p.size)
        assertTrue(p.all { it.x.isFinite() && it.y.isFinite() && it.r.isFinite() })
        assertNotNull(campo.abierto)
    }

    @Test fun elCampoSeDuermeSolo() {
        montar()
        pasa(16_000)
        assertFalse(campo.vivo)
        campo.despertar()
        assertTrue(campo.vivo)
    }

    /** Al rato de no tocar nada no pasan cuadros: el primer toque no puede parecer una pulsación larga. */
    @Test fun trasDormirUnToqueEsUnToque() {
        montar()
        campo.abrir(grupo("Fotos"))
        pasa(2500)
        val f = punto("f3.jpg")
        reloj += 60_000
        campo.pulsa(1, f.sx, f.sy, reloj)
        pasa(60)
        campo.levanta(1, f.sx, f.sy, milis = reloj)
        pasa(600)
        assertSame(f, campo.archivo)
    }

    /** Un toque corto en un teléfono atascado tampoco. */
    @Test fun unCuadroLentoNoAlargaElToque() {
        montar()
        campo.abrir(grupo("Fotos"))
        pasa(2500)
        val f = punto("f3.jpg")
        val x = f.sx
        val y = f.sy
        val t = reloj
        campo.pulsa(1, x, y, t)
        reloj += 700
        campo.cuadro(nada, reloj)
        campo.levanta(1, x, y, milis = t + 80)
        pasa(600)
        assertSame(f, campo.archivo)
    }

    /** Se suelta más lejos que el último movimiento que llegó. */
    @Test fun soltarCuentaDondeSeSuelta() {
        montar()
        campo.abrir(grupo("Fotos"))
        pasa(2500)
        val f = punto("f3.jpg")
        campo.pulsa(1, f.sx, f.sy, reloj)
        pasa(600)
        campo.mueve(1, 200f, 130f, reloj)
        pasa(200)
        campo.levanta(1, 200f, 26f, milis = reloj)
        assertEquals("compartir f3.jpg", hechos.last())
    }

    /** Al abrir una carpeta, cada archivo es una ficha de tamaño de sobra para reconocerla, y los nombres salen. */
    @Test fun dentroDeUnaCarpetaSeVenLasCaras() {
        for (n in listOf(3, 12, 40, 3000)) {
            montar(fotos(n)); campo.alInicio(); pasa(600); campo.abrir(grupo("Fotos")); pasa(3000)
            val a = grupo("Fotos").puntos.filter { it.sx in 30f..370f && it.sy in 150f..680f }
            assertTrue("$n: ninguna a la vista", a.isNotEmpty())
            assertTrue("$n: " + a.minOf { it.r }, a.all { it.cara > .95f && it.r > 18 })
            for (x in a) for (y in a) if (x !== y) assertTrue("$n: se pisan", maxOf(kotlin.math.abs(x.sx - y.sx), kotlin.math.abs(x.sy - y.sy)) > x.r + y.r - 1)
            assertTrue("$n: nombres " + a.count { it.letra > .9f }, a.count { it.letra > .9f } >= a.size * 2 / 3)
        }
    }

    /** Si no caben todos, un dedo los recorre; al alejarse, los rodea. */
    @Test fun unaCarpetaGrandeSeRecorreYAlAlejarseSeRodea() {
        montar(fotos(40)); abrir("Fotos"); pasa(2000)
        val f = punto("f0.jpg"); val antes = f.sy
        campo.pulsa(1, 385f, 300f); desliza(1, 385f, 300f, 385f, 420f, 300); pasa(100); campo.levanta(1, 385f, 420f); pasa(900)
        assertTrue(f.sy > antes + 80)
        assertTrue(campo.elegidos.isEmpty())
        campo.pulsa(1, 60f, 420f); campo.pulsa(2, 340f, 420f)
        for (i in 1..20) { pasa(1); campo.mueve(1, 60f + i * 4, 420f); campo.mueve(2, 340f - i * 4, 420f) }
        campo.levanta(1, 140f, 420f); campo.levanta(2, 260f, 420f); pasa(1200)
        assertNotNull(campo.abierto)
        circulo(f.sx, f.sy, 90f)
        assertTrue(campo.elegidos.size > 3)
    }

    /** Muchos resultados también se ven bien y se recorren. */
    @Test fun unaBusquedaGrandeSeRecorre() {
        montar(fotos(60)); campo.atraer(fotos(60)); pasa(3500)
        val f = campo.iman!![0]; val antes = f.sy
        assertTrue(f.cara > .95f && f.r > 18)
        campo.pulsa(1, 385f, 300f); desliza(1, 385f, 300f, 385f, 400f, 300); pasa(100); campo.levanta(1, 385f, 400f); pasa(900)
        assertTrue(f.sy > antes + 60)
    }

    @Test fun cadaArchivoDiceQueEs() {
        fun d(n: String) = e("/m/$n").let { dibujoDe(it) + " " + siglas(it) }
        assertEquals("apk APK", d("juego.apk")); assertEquals("comprimido ZIP", d("cosas.zip")); assertEquals("pdf PDF", d("Factura luz.PDF"))
        assertEquals("hoja XLSX", d("cuentas.xlsx")); assertEquals("disco ISO", d("linux.iso")); assertEquals("otro ", d("LEEME")); assertEquals("otro ", d("raro.extensionlarga"))
        assertEquals("", siglas(e("/m/Viaje.zip", carpeta = true)))
    }
}
