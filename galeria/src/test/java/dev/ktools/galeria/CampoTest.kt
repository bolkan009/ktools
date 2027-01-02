package dev.ktools.galeria

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Maneja el campo con dedos inventados y un reloj propio. */
class CampoTest {
    private val rotulos = Rotulos({ "$it" }, { "${it.month} ${it.year}" }, { it.toString() }, "parecidas")
    private val hecho = ArrayList<String>()
    private val lanzadas = ArrayList<Pair<List<Long>, Destino>>()
    private val campo = Campo(object : Anfitrion {
        override fun cambio() = Unit
        override fun vibrar(fuerte: Boolean) = Unit
        override fun alElegir(album: Long?) { hecho += "elige $album" }
        override fun alAbrir(id: Long) { hecho += "abre $id" }
        override fun alLanzar(ids: List<Long>, destino: Destino) { lanzadas += ids to destino }
        override fun alDeshacer() { hecho += "deshace" }
        override fun alMantenerAlbum(album: Long) { hecho += "mantiene $album" }
        override fun alDudar(solas: Boolean) { hecho += "duda $solas" }
    }, rotulos)
    private var t = 1000L

    /** 3 fotos por día y de [n] en total, un día sí y otro no. Ocho álbumes. */
    private fun llenar(n: Int = 600) {
        val dia = 86_400_000L
        campo.poner(
            (0 until n).map { k ->
                val d = 20_000L - k / 3 * 2
                Pieza(k + 1L).apply { this.dia = d; fecha = d * dia + 40_000_000 - k % 3 * 60_000; album = (k / 3 % 8).toLong(); proporcion = 1.5f }
            },
            (0L until 8).map { AlbumCampo(it, "Album $it") },
        )
        campo.destinos = (0L until 8).toList()
        campo.medir(390f, 780f, 166f, 152f, 24f, 16f, 3)
    }

    private fun pasar(ms: Int) = repeat(ms / 16) { t += 16; campo.cuadro(t) }
    private fun pieza(id: Long) = campo.piezas.first { it.id == id }
    private fun pinza(de: Float, a: Float, y: Float = 400f) {
        campo.pulsa(1, 195f - de / 2, y, t); campo.pulsa(2, 195f + de / 2, y, t)
        repeat(20) { k -> val d = de + (a - de) * (k + 1) / 20; campo.mueve(1, 195f - d / 2, y, t); campo.mueve(2, 195f + d / 2, y, t); pasar(16) }
        campo.levanta(1, 0f, 0f, false, t); campo.levanta(2, 0f, 0f, false, t)
        pasar(1500)
    }
    private fun coger(id: Long, espera: Int = 400): Pieza { val p = pieza(id); campo.pulsa(1, p.x, p.y, t); pasar(espera); return p }
    private fun llevar(x: Float, y: Float, pasos: Int = 20) {
        val d = campo.dedos.getValue(1); val x0 = d.x; val y0 = d.y
        repeat(pasos) { k -> campo.mueve(1, x0 + (x - x0) * (k + 1) / pasos, y0 + (y - y0) * (k + 1) / pasos, t); pasar(16) }
    }
    private fun soltar() { val d = campo.dedos.getValue(1); campo.levanta(1, d.x, d.y, false, t); pasar(1200) }

    @Test fun pellizcarRecorreLosNivelesYElDedoConservaSuFoto() {
        llenar(); campo.ir(1); pasar(1500)
        pinza(100f, 200f); assertEquals(2, campo.nivel)
        pinza(100f, 200f); assertEquals(3, campo.nivel)
        val antes = campo.activas.filter { it.a > .5f }.minByOrNull { Math.hypot(195.0 - it.x, 400.0 - it.y) }!!
        val y = antes.y
        pinza(200f, 100f); assertEquals(2, campo.nivel)
        assertEquals("la foto de debajo de los dedos sigue a su altura", y, antes.y, 60f)
        pinza(240f, 60f); assertEquals(0, campo.nivel)
    }

    @Test fun cambiarDeNivelArribaDelTodoEmpiezaPorLoMasNuevo() {
        llenar()
        for (n in listOf(1, 2, 3)) { campo.ir(n, ancla = true); pasar(1500) }
        assertEquals(0f, campo.rueda[3], 0f)
    }

    @Test fun unBotonNuevoAbajoNoMueveLasFotos() {
        llenar(); campo.ir(3); pasar(1500); campo.rueda[3] = 200f; pasar(100)
        campo.ponerMuro(setOf(0L, 1L)); pasar(48)
        campo.medir(390f, 780f, 166f, 204f, 24f, 16f, 3); pasar(1500)
        assertEquals(200f, campo.rueda[3], 0f)
    }

    @Test fun abrirUnAlbumPellizcandoOTocando() {
        llenar(); pasar(1500)
        val a = campo.plano(0).tramos[0]
        campo.pulsa(1, a.x, a.y - 40, t); pasar(48); campo.levanta(1, a.x, a.y - 40, false, t); pasar(1500)
        assertEquals(3, campo.nivel); assertEquals(a.album, campo.album)
        assertTrue(campo.plano(3).lista.all { campo.piezas[it].album == a.album })
        assertTrue(campo.volver()); pasar(1500)
        assertNull("al volver se ve todo", campo.album); assertEquals("elige null", hecho.last())
        campo.pulsa(1, a.x, a.y - 40, t); pasar(400); campo.levanta(1, a.x, a.y - 40, false, t); assertEquals("mantiene ${a.album}", hecho.last()); pasar(500)
        pinza(60f, 230f, a.arriba + 50); assertNotNull(campo.album)
    }

    @Test fun tocarAbreYPellizcarMasAlla() {
        llenar(); campo.ir(3); pasar(1500)
        val p = pieza(2); campo.pulsa(1, p.x, p.y, t); pasar(48); campo.levanta(1, p.x, p.y, false, t)
        assertEquals("abre 2", hecho.last())
        hecho.clear(); pinza(60f, 200f, p.y); assertTrue(hecho.last().startsWith("abre"))
        campo.seguir(300); pasar(64)
        assertNotNull("al cerrar vuelve a la que se veía", campo.lugar(300)); assertNull(campo.lugar(1))
    }

    @Test fun llevarDespacioACadaDestino() {
        llenar(); campo.ir(3); pasar(1500)
        fun suelta(x: Float, y: Float): Destino { coger(5); llevar(x, y); pasar(200); soltar(); return lanzadas.last().second }
        assertEquals(Destino.Muro, suelta(220f, 740f))
        assertEquals(Destino.Bolsillo, suelta(40f, 700f))
        assertEquals(Destino.Estrella, suelta(30f, 60f))
        assertEquals(Destino.Compartir, suelta(195f, 40f))
        coger(5); val s = campo.lleva!!.satelites
        assertEquals(5, s.size); assertTrue("nunca su propio álbum", s.none { it.album == pieza(5).album })
        assertTrue("lejos del dedo", s.all { Math.hypot((it.x - campo.lleva!!.x).toDouble(), (it.y - campo.lleva!!.y).toDouble()) > 90 })
        llevar(s[4].x, s[4].y); pasar(200); soltar()
        assertEquals(s[4], lanzadas.last().second); assertEquals(listOf(5L), lanzadas.last().first)
    }

    @Test fun lanzarConFuerzaLlegaAlBorde() {
        llenar(); campo.ir(3); pasar(1500)
        val p = coger(8); llevar(p.x, p.y + 130, 4); soltar()
        assertEquals(Destino.Muro, lanzadas.last().second)
        coger(8); llevar(p.x + 2, p.y - 130, 4); soltar()
        assertTrue("${lanzadas.last().second}", lanzadas.last().second.let { it == Destino.Compartir || it == Destino.Estrella })
    }

    @Test fun soltarEnMedioNoHaceNada() {
        llenar(); campo.ir(3); pasar(1500)
        val p = coger(8); val x = p.x; val y = p.y
        llevar(x + 60, 420f); pasar(300); soltar()
        assertTrue(lanzadas.isEmpty()); assertNull(campo.lleva)
        campo.plano(3).let { assertEquals(it.x[p.i], p.x, 1f); assertEquals(it.y[p.i] - campo.rueda[3], p.y, 1f) }
        coger(8); soltar(); assertEquals("duda false", hecho.last())
        coger(8); campo.levanta(1, 0f, 0f, true, t); assertNull("si Android se queda el gesto, se suelta", campo.lleva)
    }

    @Test fun elImanAtraeElMomentoYSeLanzanJuntas() {
        llenar(); campo.ir(3); pasar(1500)
        coger(5, 1100); assertEquals(setOf(4L, 5L, 6L), campo.lleva!!.fotos.map { it.id }.toSet())
        llevar(220f, 740f); pasar(200); soltar()
        assertEquals(3, lanzadas.last().first.size)
        coger(5, 1100); soltar()
        val iman = campo.iman!!; assertEquals(5L, iman.fotos[0].id); assertFalse(iman.parecidas)
        campo.volver(); assertNull(campo.iman)
    }

    @Test fun soltarProntoEligeYTocarAgregaOQuita() {
        llenar(); campo.ir(3); pasar(1500)
        fun toca(id: Long) { val p = pieza(id); campo.pulsa(1, p.x, p.y, t); pasar(48); soltar() }
        coger(5); soltar(); assertEquals(setOf(5L), campo.elegidas.toSet())
        toca(8); toca(9); toca(8); assertEquals(setOf(5L, 9L), campo.elegidas.toSet()); assertTrue("no abre", hecho.none { it.startsWith("abre") })
        pinza(200f, 100f); assertEquals(2, campo.nivel); assertEquals("el zoom las conserva", 2, campo.elegidas.size)
        pinza(100f, 200f)
        coger(9); assertEquals(2, campo.lleva!!.fotos.size); llevar(220f, 740f); pasar(200); soltar()
        assertEquals(setOf(5L, 9L), lanzadas.last().first.toSet()); assertFalse(campo.eligiendo)
        campo.rueda[3] = 0f; pasar(500)
        coger(5); soltar(); assertTrue(campo.eligiendo); assertTrue(campo.volver()); assertFalse("atrás termina", campo.eligiendo); assertEquals(3, campo.nivel)
    }

    @Test fun deslizarDeLadoJalaYHaciaAbajoMueveLaLista() {
        llenar(); campo.ir(3); pasar(1500)
        coger(4); soltar()
        val a = pieza(4); val b = pieza(9)
        campo.pulsa(1, a.x, a.y, t); pasar(32); llevar(b.x, a.y); assertEquals((4L..6).toSet(), campo.elegidas.toSet())
        llevar(b.x, b.y); assertEquals((4L..9).toSet(), campo.elegidas.toSet())
        llevar(b.x, a.y); assertEquals("al volver las suelta", (4L..6).toSet(), campo.elegidas.toSet())
        llevar(200f, 640f); pasar(2500); assertTrue("avanza sola", campo.rueda[3] > 100); assertTrue(campo.elegidas.size > 20); soltar()
        val antes = campo.elegidas.size; val r = campo.rueda[3]
        campo.pulsa(1, 200f, 500f, t); pasar(32); llevar(205f, 400f); soltar()
        assertEquals(antes, campo.elegidas.size); assertTrue(campo.rueda[3] > r + 60)
        coger(pieza(campo.activas.first { it.y in 250f..500f }.id).id); assertEquals(15, campo.lleva!!.fotos.size)
        llevar(40f, 700f); pasar(200); soltar(); assertTrue("van todas", lanzadas.last().first.size >= antes)
    }

    @Test fun enElImanJuntarLosDedosJalaMas() {
        llenar(); campo.ir(3); pasar(1500)
        coger(5, 1100); soltar(); assertEquals(3, campo.iman!!.fotos.size)
        pinza(200f, 130f); assertEquals(15, campo.iman!!.fotos.size); assertTrue("las más cercanas en fecha", campo.iman!!.fotos.all { it.id <= 20 })
        pinza(130f, 200f); assertEquals(3, campo.iman!!.fotos.size)
        pinza(130f, 200f); assertEquals("nunca menos que al abrir", 3, campo.iman!!.fotos.size)
        repeat(9) { campo.jalarMas() }; pasar(1500)
        assertTrue(campo.iman!!.lleno); val f = campo.iman!!.fotos; assertEquals(60, f.toSet().size)
        for (p in f) assertTrue("fuera: ${p.x} ${p.y} ${p.w}", p.x - p.w / 2 >= 0 && p.x + p.w / 2 <= 390 && p.y - p.h / 2 >= 24 && p.y + p.h / 2 <= 780 - 16 - 130)
        for (i in f.indices) for (j in 0 until i) assertTrue("encima", Math.abs(f[i].x - f[j].x) >= (f[i].w + f[j].w) / 2 - 1 || Math.abs(f[i].y - f[j].y) >= (f[i].h + f[j].h) / 2 - 1)
        campo.elegirDelIman(); assertNull(campo.iman); assertEquals(60, campo.elegidas.size)
        campo.atraerParecidas(5, (100L..140).toList()); assertEquals(19, campo.iman!!.fotos.size)
        campo.jalarMas(); assertEquals("siguen las parecidas", 129L, campo.iman!!.fotos.last().id); campo.soltarUltimas(); campo.jalarMas(); assertEquals(129L, campo.iman!!.fotos.last().id)
    }

    @Test fun dosDedosDeshacen() {
        llenar(); campo.ir(3); pasar(1500)
        campo.pulsa(1, 100f, 400f, t); campo.pulsa(2, 220f, 400f, t); pasar(64)
        campo.levanta(1, 100f, 400f, false, t); campo.levanta(2, 220f, 400f, false, t); pasar(300)
        assertEquals("deshace", hecho.last()); assertEquals(3, campo.nivel)
    }

    @Test fun conVeinteMilFotosSoloMueveLasQueSeVen() {
        llenar(20_000); pasar(800)
        assertTrue("álbumes: ${campo.activas.size}", campo.activas.size <= 8 * Planos.POR_ALBUM)
        var mayor = 0
        for (n in listOf(1, 2, 3, 2, 1, 0)) { campo.ir(n, ancla = true); repeat(60) { pasar(16); mayor = maxOf(mayor, campo.activas.size) } }
        assertTrue("a la vez: $mayor", mayor < 5000)
        campo.ir(3); pasar(1500); assertTrue("días: ${campo.activas.size}", campo.activas.size < 60)
        pasar(500); assertFalse("en reposo no gasta", campo.vivo)
    }

    @Test fun losPlanosNoPierdenFotosNiLasEnciman() {
        llenar(); campo.ponerMuro(setOf(1L, 2L))
        for (n in 2..3) {
            val l = campo.plano(n); assertEquals(598, l.lista.size)
            val vistas = ArrayList<Int>(); l.entre(0f, l.alto) { vistas += it }
            assertArrayEquals(l.lista, vistas.toIntArray())
            l.lista.toList().zipWithNext { a, b -> assertTrue(l.y[a] < l.y[b] || l.x[b] - l.x[a] >= l.s[a]) }
        }
        campo.elegir(null, listOf(10, 11, 400, 12), corte = 2)
        assertEquals("parecidas", campo.plano(3).tramos.last().titulo); assertEquals(2, campo.plano(3).tramos.last().total)
        campo.elegir(null, emptyList()); for (n in 0..3) campo.plano(n); pasar(100)
    }

    @Test fun sinAnimacionesTodoEsInmediato() {
        campo.calma = true; llenar(); campo.ir(3); pasar(32)
        assertEquals(3f, campo.z, 0f); val p = pieza(1); assertTrue(p.a == 1f && p.w > 100)
        coger(1); llevar(220f, 740f); pasar(200); soltar(); assertEquals(Destino.Muro, lanzadas.last().second)
    }
}
