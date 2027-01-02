package dev.ktools.galeria

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

/** A dónde se puede lanzar una foto. */
sealed interface Destino {
    data object Muro : Destino
    data object Bolsillo : Destino
    data object Estrella : Destino
    data object Compartir : Destino
    /** Un álbum, con los puntos de algunas de sus fotos. */
    class A(val album: Long, val nombre: String, val x: Float, val y: Float, val colores: List<Long>, @JvmField var foco: Float = 0f) : Destino
}

/** Lo que el campo necesita de la app. El campo no sabe de archivos ni de Android. */
interface Anfitrion {
    /** Algo que la interfaz de alrededor tiene que enseñar ha cambiado. */
    fun cambio()
    fun vibrar(fuerte: Boolean)
    /** Se entró con un gesto en un álbum, o se volvió a todas (null). */
    fun alElegir(album: Long?)
    fun alAbrir(id: Long)
    fun alLanzar(ids: List<Long>, destino: Destino)
    fun alDeshacer()
    fun alMantenerAlbum(album: Long)
    /** Algo que conviene explicar: falta cerrar el círculo, o no hay más fotos del momento. */
    fun alDudar(solas: Boolean)
}

/**
 * El campo de puntos: cada punto es una foto. Separar los dedos acerca en el tiempo, de los álbumes a los días, y cada foto viaja
 * de su sitio en un nivel a su sitio en el siguiente. Mantener una la levanta para lanzarla a un destino o para que atraiga a las de su momento.
 * Solo se mueven las fotos que están a la vista. Medidas en dp, tiempos en milisegundos.
 */
class Campo(private val anfitrion: Anfitrion, private val rotulos: Rotulos) {
    class Dedo(@JvmField var x: Float, @JvmField var y: Float, @JvmField val t: Long) {
        @JvmField val x0 = x; @JvmField val y0 = y
        @JvmField var vx = 0f; @JvmField var vy = 0f; @JvmField var ut = t
    }
    class Onda(@JvmField val x: Float, @JvmField val y: Float, @JvmField val f: Float, @JvmField val t: Long)
    /** [fotos]: las que se ven alrededor del dedo. [resto]: las demás elegidas, que van con ellas sin dibujarse una a una. */
    class Lleva(val fotos: MutableList<Pieza>, @JvmField var x: Float, @JvmField var y: Float, @JvmField val t: Long, val satelites: List<Destino.A>, val resto: List<Pieza> = emptyList()) {
        @JvmField val x0 = x; @JvmField val y0 = y
        @JvmField var zona: Destino? = null
        @JvmField var movida = false
        @JvmField var atrae = false
    }
    /** [reserva]: las parecidas que aún no se han jalado. [jaladas]: cuántas se trajeron después de las primeras. */
    class Iman(val fotos: List<Pieza>, val parecidas: Boolean, val reserva: List<Pieza> = emptyList(), val jaladas: Int = 0) { val lleno get() = fotos.size >= TOPE_IMAN }
    private class Pinza(@JvmField val z: Float, @JvmField val t: Long) {
        @JvmField var v = 0f; @JvmField var d = 1f; @JvmField var foto: Pieza? = null; @JvmField var album: Long? = null
    }
    private enum class Gesto { NADA, TOQUE, RUEDA, PINZA, LLEVA, PINTA, JALA }

    // --- Las fotos
    var piezas: List<Pieza> = emptyList(); private set
    private var porId = HashMap<Long, Pieza>()
    private var albumes: List<AlbumCampo> = emptyList()
    private var viva = BooleanArray(0)
    /** Las que se enseñan en años, meses y días. [corte]: desde dónde van las que solo se parecen a lo buscado. */
    private var lista = IntArray(0)
    private var corte = Int.MAX_VALUE
    private var grupo: List<Long>? = null
    private var clave: String? = null
    var album: Long? = null; private set
    private val todo get() = album == null && grupo == null
    private var enMuro: Set<Long> = emptySet()
    private val planos = arrayOfNulls<Plano>(4)
    val activas = ArrayList<Pieza>()
    private var cuenta = 0

    // --- La vista
    @JvmField var w = 0f
    @JvmField var h = 0f
    private var medidas = Medidas(0f, 0f, 0f, 0f)
    /** Lo que tapan la barra de estado y la de navegación. */
    var bordeArriba = 0f; private set
    var bordeAbajo = 0f; private set
    /** 0 álbumes, 1 años, 2 meses, 3 días. Más de 3: una foto que crece hacia la pantalla entera. */
    @JvmField var z = 0f
    private var meta = 0f
    val rueda = FloatArray(4)
    private var impulso = 0f
    /** Sin animaciones, si se quitaron en los ajustes de Android. */
    var calma = false
    var ahora = 0L; private set
    private var antes = 0L
    private var quieto = 0
    private var colocar = true

    // --- Los dedos
    val dedos = LinkedHashMap<Long, Dedo>()
    private var gesto = Gesto.NADA
    private var principal = -1L
    private var tocada: Pieza? = null
    private var pinza: Pinza? = null
    var abierta: Pieza? = null; private set
    var lleva: Lleva? = null; private set
    var iman: Iman? = null; private set
    /** Las fotos elegidas a mano. Mientras haya alguna, tocar elige en vez de abrir. */
    val elegidas = LinkedHashSet<Long>()
    val eligiendo get() = elegidas.isNotEmpty()
    private var desdeFoto = -1
    private var antesDePintar: List<Long> = emptyList()
    private var abertura = 1f
    val ondas = ArrayList<Onda>()
    @JvmField var muroAbre = 0f
    @JvmField var muroX = 0f
    @JvmField var muroCerca = 0f
    private var tragando = 0L
    private val vuelan = ArrayList<Pieza>()

    var alDespertar: () -> Unit = {}
    val vivo get() = quieto < 4
    val nivel get() = meta.roundToInt().coerceIn(0, 3)
    fun cuantas() = if (todo) viva.count { it } else lista.size

    fun despertar() { quieto = 0; alDespertar() }

    // ---- Qué hay

    /** Cambia las fotos sin que las que siguen ahí pierdan su sitio. */
    fun poner(nuevas: List<Pieza>, deAlbumes: List<AlbumCampo>) {
        val viejas = porId
        porId = HashMap(nuevas.size * 2)
        piezas = nuevas.mapIndexed { i, n ->
            val p = viejas[n.id]?.also { it.dia = n.dia; it.fecha = n.fecha; it.album = n.album; it.proporcion = n.proporcion } ?: n
            p.i = i
            porId[p.id] = p
            p
        }
        activas.removeAll { p -> (porId[p.id] !== p).also { if (it) { p.activa = false; p.vuelo = null } } }
        vuelan.removeAll { porId[it.id] !== it }
        albumes = deAlbumes
        iman?.let { q -> if (q.fotos.any { porId[it.id] !== it }) iman = null }
        lleva?.let { q -> if (q.fotos.any { porId[it.id] !== it }) soltarTodo() }
        if (abierta?.let { porId[it.id] !== it } == true) { abierta = null; if (z > 3) { z = 3f; meta = 3f } }
        rehacer()
    }

    /** Lo que espera en el muro deja de verse en su sitio. */
    fun ponerMuro(ids: Set<Long>) { if (ids != enMuro) { enMuro = ids; rehacer() } }

    /** Qué se enseña: un álbum, una lista ([ids]; desde [corte], solo parecidas) o todo. No mueve el nivel. */
    fun elegir(album: Long?, ids: List<Long>? = null, corte: Int = Int.MAX_VALUE, clave: String? = null) {
        if (this.album == album && grupo == ids && (ids == null || this.corte == corte)) return
        this.album = album
        grupo = ids
        this.corte = if (ids == null) Int.MAX_VALUE else corte
        // La misma búsqueda con una foto menos no vuelve al principio.
        if (ids == null || clave == null || clave != this.clave) for (n in 1..3) rueda[n] = 0f
        this.clave = if (ids == null) null else clave
        rehacer()
    }

    private fun rehacer() {
        planos.fill(null)
        if (viva.size != piezas.size) viva = BooleanArray(piezas.size)
        for (p in piezas) viva[p.i] = p.id !in enMuro
        elegidas.removeAll { id -> porId[id]?.let { !viva[it.i] } ?: true }
        val g = grupo
        lista = when {
            g != null -> {
                // El corte se cuenta sobre las que de verdad están.
                val l = g.mapIndexedNotNull { k, id -> porId[id]?.takeIf { viva[it.i] }?.let { k to it.i } }
                if (corte != Int.MAX_VALUE) corteReal = l.count { it.first < corte }
                IntArray(l.size) { l[it].second }
            }
            album != null -> piezas.filter { viva[it.i] && it.album == album }.let { l -> IntArray(l.size) { l[it].i } }
            else -> piezas.filter { viva[it.i] }.let { l -> IntArray(l.size) { l[it].i } }
        }
        if (g == null || corte == Int.MAX_VALUE) corteReal = Int.MAX_VALUE
        if (w > 0) for (n in 0..3) rueda[n] = rueda[n].coerceIn(0f, tope(n))
        anfitrion.cambio() // el total de arriba
        despertar()
    }
    private var corteReal = Int.MAX_VALUE

    fun medir(ancho: Float, alto: Float, mandosArriba: Float, mandosAbajo: Float, arriba: Float, abajo: Float, columnas: Int) {
        val m = medidas
        bordeArriba = arriba
        bordeAbajo = abajo
        if (m.w == ancho && m.h == alto && m.arriba == mandosArriba && m.abajo == mandosAbajo && m.columnas == columnas) return
        // Que aparezca o se vaya un botón de abajo no mueve las fotos.
        val igual = m.w == ancho && m.h == alto && m.arriba == mandosArriba && m.columnas == columnas
        val p = if (w > 0 && z > .5f && !igual) masCerca(w / 2, h * .4f) else null
        val y = p?.y ?: 0f
        w = ancho; h = alto
        muroX = w / 2
        medidas = Medidas(ancho, alto, mandosArriba, mandosAbajo, columnas)
        planos.fill(null)
        if (p != null) anclar(p, y.coerceAtMost(h * .6f)) else for (n in 0..3) rueda[n] = rueda[n].coerceIn(0f, tope(n))
        despertar()
    }

    fun plano(n: Int): Plano = planos[n] ?: when (n) {
        0 -> Planos.albumes(piezas, viva, albumes, medidas, rotulos)
        1 -> Planos.anios(piezas, lista, corteReal, medidas, rotulos)
        else -> Planos.fechas(piezas, lista, corteReal, n == 2, medidas, rotulos)
    }.also { planos[n] = it }

    private fun tope(n: Int) = max(0f, plano(n).alto - h + medidas.abajo)
    val arriba get() = medidas.arriba
    val abajo get() = medidas.abajo

    /** Mueve todos los niveles para que [p] quede a la altura [y] en cada uno. */
    private fun anclar(p: Pieza, y: Float, salvo: Int = -1) {
        for (n in 0..3) if (n != salvo) { val l = plano(n); if (l.en[p.i]) rueda[n] = (l.y[p.i] - y).coerceIn(0f, tope(n)) }
    }

    // ---- Moverse

    /** Va a un nivel. Con [onda], el gesto se hizo con un botón y el campo lo acusa. */
    fun ir(n: Int, onda: Boolean = false, ancla: Boolean = false) {
        // Arriba del todo se sigue arriba, con lo más nuevo. En otro sitio se conserva la foto del centro.
        if (ancla && rueda[z.roundToInt().coerceIn(0, 3)] < 1f) { for (k in 1..3) rueda[k] = 0f }
        else if (ancla && z > .5f && z < 3.5f) masCerca(w / 2, h * .4f)?.let { anclar(it, it.y.coerceIn(medidas.arriba, h * .6f), z.roundToInt()) }
        meta = n.toFloat()
        if (calma) z = meta
        if (onda) onda(w / 2, h * .45f, 1f)
        abierta = null
        if (z > 3) z = 3f
        anfitrion.cambio()
        despertar()
    }

    /** Vuelve un paso. false si ya no hay de dónde volver. */
    fun volver(): Boolean {
        if (lleva != null) { soltarTodo(); return true }
        if (iman != null) { cerrarIman(); return true }
        if (eligiendo) { dejarDeElegir(); return true }
        if (meta > .5f) { ir(0); return true }
        return false
    }
    val puedeVolver get() = lleva != null || iman != null || eligiendo || meta > .5f

    /** Al pasar fotos en el visor, el campo lo sigue por detrás: al cerrar, se vuelve a la foto que se veía. */
    fun seguir(id: Long) {
        val p = porId[id] ?: return
        abierta = null
        iman = null
        z = 3f; meta = 3f
        val l = plano(3)
        if (!l.en[p.i]) return
        val y = l.y[p.i] - rueda[3]
        if (y < medidas.arriba + l.s[p.i] / 2 || y > h - medidas.abajo - l.s[p.i] / 2) anclar(p, h * .42f)
        colocar = true
        despertar()
    }

    /** Dónde está la foto: izquierda, arriba, ancho y alto. Null si no se ve. */
    fun lugar(id: Long): FloatArray? {
        val p = porId[id] ?: return null
        if (p === abierta && p.activa) return floatArrayOf(p.x - p.w / 2, p.y - p.h / 2, p.w, p.h)
        val l = plano(3)
        if (z != 3f || !l.en[p.i]) return null
        val y = l.y[p.i] - rueda[3]; val s = l.s[p.i]
        return if (y < -s || y > h + s) null else floatArrayOf(l.x[p.i] - s / 2, y - s / 2, s, s)
    }

    private fun rodar(d: Float) {
        val n = z.roundToInt().coerceIn(0, 3)
        val v = rueda[n]
        rueda[n] = (v + d).coerceIn(0f, tope(n))
        val r = rueda[n] - v
        if (r == 0f) { impulso = 0f; return }
        if (abs(z - n) < .05f) for (p in activas) if (p.vuelo == null) p.y -= r
        despertar()
    }

    fun onda(x: Float, y: Float, f: Float = 1f) {
        if (!calma && ondas.size < 6) ondas += Onda(x, y, f, ahora)
        despertar()
    }

    /** La caja de una foto a pantalla completa. */
    private fun cajaW(p: Pieza) = min(w, h * p.proporcion)

    // ---- Cuadro a cuadro

    private class Sitio { @JvmField var x = 0f; @JvmField var y = 0f; @JvmField var w = 0f; @JvmField var h = 0f; @JvmField var a = 0f }
    private val sitio = Sitio()

    private fun suave(t: Float) = t * t * (3 - 2 * t)
    private fun mezcla(a: Float, b: Float, t: Float) = a + (b - a) * t
    private fun Sitio.en(x: Float, y: Float, w: Float, h: Float, a: Float): Sitio { this.x = x; this.y = y; this.w = w; this.h = h; this.a = a; return this }
    /** Con la forma de la foto y el lado mayor [s]. */
    private fun Sitio.conForma(p: Pieza, x: Float, y: Float, s: Float) = en(x, y, if (p.proporcion > 1) s else s * p.proporcion, if (p.proporcion > 1) s / p.proporcion else s, 1f)

    private fun objetivo(p: Pieza): Sitio {
        val m = sitio
        p.vuelo?.let { v ->
            if (ahora < v.t) return m.en(p.x, p.y, p.w, p.h, p.a)
            if (ahora < v.t + v.dura) return m.en(v.x, v.y, v.s, v.s, if (v.s > 8) 1f else ((v.t + v.dura - ahora) / 160f).coerceIn(0f, 1f))
            p.vuelo = null
        }
        lleva?.let { q ->
            val i = q.fotos.indexOf(p)
            if (i == 0) return m.conForma(p, q.x, q.y, if (q.zona != null) 64f else 112f)
            if (i > 0) {
                val n = q.fotos.size - 1
                val g = i * Planos.TAU / n + if (calma) 0f else (ahora % 9_424_778) / 1500f
                val r = if (q.zona != null) 40f else 86f
                val s = (300f / n).coerceIn(26f, 46f)
                return m.en(q.x + cos(g) * r, q.y + sin(g) * r, s, s, 1f)
            }
        }
        iman?.let { q ->
            val i = q.fotos.indexOf(p)
            val cy = centroIman()
            val lado = min(w, h * .6f)
            if (i >= 0 && q.fotos.size > CERCA + 1) return enRejilla(m, p, i, q.fotos.size)
            if (i == 0) return m.conForma(p, w / 2, cy, lado * .4f)
            if (i > 0) {
                val dentro = min(q.fotos.size - 1, 8)
                val j = i - 1
                val k = j - dentro
                if (k < 0) {
                    val g = j * Planos.TAU / dentro - PI.toFloat() / 2
                    return m.en(w / 2 + cos(g) * lado * .36f, cy + sin(g) * lado * .37f, lado * .17f, lado * .17f, 1f)
                }
                val u = ARCO[k / 2]
                return m.en(w / 2 + u * lado * .41f, cy + (if (k % 2 == 1) 1 else -1) * (min(lado * .62f, h * .32f) - u * u * lado * .08f), lado * .14f, lado * .14f, 1f)
            }
            return m.en(p.x, p.y, 3f, 3f, 0f)
        }
        val v = z.coerceIn(0f, 4f)
        val i = p.i
        if (v > 3f) {
            val l = plano(3)
            val f = suave(v - 3)
            val y = l.y[i] - rueda[3]
            if (p === abierta) {
                val cw = cajaW(p)
                return m.en(mezcla(l.x[i], w / 2, f), mezcla(y, h / 2, f), mezcla(l.s[i], cw, f), mezcla(l.s[i], cw / p.proporcion, f), 1f)
            }
            return m.en(l.x[i], y, l.s[i], l.s[i], if (l.en[i]) (1 - f * 1.25f).coerceIn(0f, 1f) else 0f)
        }
        val n = min(floor(v).toInt(), 3)
        val f = suave(v - n)
        val a = plano(n)
        val b = plano(min(n + 1, 3))
        val ea = a.en[i]
        val eb = f > 0 && b.en[i]
        val yb = b.y[i] - rueda[min(n + 1, 3)]
        return when {
            ea && eb -> { val s = mezcla(a.s[i], b.s[i], f); m.en(mezcla(a.x[i], b.x[i], f), mezcla(a.y[i] - rueda[n], yb, f), s, s, 1f) }
            ea -> m.en(a.x[i], a.y[i] - rueda[n], a.s[i], a.s[i], (1 - f * 2.2f).coerceIn(0f, 1f))
            eb -> m.en(b.x[i], yb, b.s[i] * f, b.s[i] * f, ((f - .4f) / .6f).coerceIn(0f, 1f))
            else -> m.en(p.x, p.y, min(p.w, 5f), min(p.h, 5f), 0f)
        }
    }

    // Cuando son muchas: una rejilla con la primera en medio, y las demás de la más cercana a la más lejana.
    private var rejilla = FloatArray(0)
    private var rejillaDe = ""
    private var celda = 0f

    private fun enRejilla(m: Sitio, p: Pieza, i: Int, n: Int): Sitio {
        val alto = h - bordeArriba - bordeAbajo - 64 - 140
        val cy = bordeArriba + 64 + alto / 2
        val firma = "$n $w $h $bordeArriba $bordeAbajo"
        if (firma != rejillaDe) {
            rejillaDe = firma
            celda = 84f
            while (true) {
                val cols = max(1, ((w - 12) / celda).toInt()); val filas = max(1, (alto / celda).toInt())
                val hx = if (cols % 2 == 0) 2 else 3; val hy = if (filas % 2 == 0) 2 else 3
                if (cols * filas - hx * hy >= n - 1 || celda < 12) {
                    val l = ArrayList<Pair<Float, Float>>()
                    for (f in 0 until filas) for (k in 0 until cols) {
                        val x = k - (cols - 1) / 2f; val y = f - (filas - 1) / 2f
                        if (abs(x) > hx / 2f || abs(y) > hy / 2f) l += x * celda to y * celda
                    }
                    l.sortBy { hypot(it.first, it.second) }
                    rejilla = FloatArray(l.size * 2) { if (it % 2 == 0) l[it / 2].first else l[it / 2].second }
                    break
                }
                celda -= 2
            }
        }
        if (i == 0) return m.conForma(p, w / 2, cy, celda * 2 - 6)
        val k = (i - 1) * 2
        return if (k + 1 < rejilla.size) m.en(w / 2 + rejilla[k], cy + rejilla[k + 1], celda - 5, celda - 5, 1f) else m.en(w / 2, cy, 3f, 3f, 0f)
    }

    fun centroIman() = bordeArriba + (h - bordeArriba - bordeAbajo - 90) / 2

    private fun activar(p: Pieza) {
        p.vista = cuenta
        if (p.activa) return
        p.activa = true
        activas += p
        p.a = 0f
        val m = objetivo(p)
        p.x = m.x; p.y = m.y; p.w = min(m.w, 4f); p.h = min(m.h, 4f)
    }

    private fun mirar(n: Int) {
        val l = plano(n)
        val de = rueda[n] - 60
        l.entre(de, de + h + 120) { activar(piezas[it]) }
    }

    /** Avanza hasta el instante [t]. Después se pinta con lo que haya en [activas]. */
    fun cuadro(t: Long) {
        if (w <= 0) return
        val dt = ((t - antes) / 1000f).coerceIn(.001f, .05f)
        antes = t
        ahora = max(t, ahora)
        cuenta++
        var mueve = false
        if (abs(meta - z) > .001f && pinza == null) {
            z += (meta - z) * if (calma) 1f else 1 - exp(-dt * 10)
            if (abs(meta - z) < .002f) z = meta
            mueve = true
            if (z == meta) anfitrion.cambio()
        }
        if (abierta != null && meta <= 3f && z <= 3.03f && pinza == null) abierta = null
        if (abs(impulso) > 8 && dedos.isEmpty()) { rodar(-impulso * dt); impulso *= exp(-dt * 2.6f); mueve = true }
        mirarPulsacion()
        if (gesto == Gesto.PINTA) { rodarAlPintar(dt); mueve = true }
        // Al quedarse en los álbumes se vuelve a ver todo.
        if (z < .04f && meta == 0f && !todo && pinza == null) { elegir(null); anfitrion.alElegir(null) }

        if (iman == null) {
            val n = min(floor(z.coerceIn(0f, 3f)).toInt(), 3)
            mirar(n)
            if (z > n && n < 3) mirar(n + 1)
        } else iman?.fotos?.forEach(::activar)
        lleva?.fotos?.forEach(::activar)
        abierta?.let(::activar)
        for (p in vuelan) activar(p)

        val k = if (calma || colocar) 1f else 1 - exp(-dt * if (pinza != null) 26f else if (iman != null) 9f else 13f)
        val primera = lleva?.fotos?.get(0)
        var queda = 0
        for (j in activas.indices) {
            val p = activas[j]
            val volando = p.vuelo != null
            val m = objetivo(p)
            val q = if (colocar) 1f else if (volando) 1 - exp(-dt * 11) else if (p === primera) 1 - exp(-dt * 24) else k
            if (abs(m.x - p.x) + abs(m.y - p.y) + abs(m.w - p.w) > .3f || abs(m.a - p.a) > .01f) {
                p.x += (m.x - p.x) * q; p.y += (m.y - p.y) * q; p.w += (m.w - p.w) * q; p.h += (m.h - p.h) * q
                p.a += (m.a - p.a) * if (m.a < p.a && iman != null) .22f else q
                mueve = true
            } else { p.x = m.x; p.y = m.y; p.w = m.w; p.h = m.h; p.a = m.a }
            if (volando) mueve = true
            val marca = if (iman == null && p.id in elegidas) 1f else 0f
            if (p.marca != marca) { p.marca = if (calma || abs(marca - p.marca) < .02f) marca else p.marca + (marca - p.marca) * (1 - exp(-dt * 16)); mueve = true }
            if (p.vista == cuenta || p.a > .01f && p.y > -h && p.y < h * 2) activas[queda++] = p else p.activa = false
        }
        while (activas.size > queda) activas.removeAt(activas.lastIndex)
        vuelan.removeAll { it.vuelo == null }
        colocar = false

        val abre = lleva != null || t < tragando
        if (if (abre) muroAbre < 1 else muroAbre > 0) { muroAbre = (muroAbre + if (abre) dt / .4f else -dt / .3f).coerceIn(0f, 1f); mueve = true }
        ondas.removeAll { t - it.t > 1400 }
        if (mueve || lleva != null || dedos.isNotEmpty() || ondas.isNotEmpty() || muroAbre > 0) quieto = 0 else quieto++
    }

    // ---- Dedos

    private fun fotoEn(x: Float, y: Float, margen: Float = 0f): Pieza? {
        var mejor: Pieza? = null
        var d = Float.MAX_VALUE
        for (p in iman?.fotos ?: activas) {
            if (p.a < .3f || p.vuelo != null || abs(x - p.x) > p.w / 2 + margen || abs(y - p.y) > p.h / 2 + margen) continue
            val q = hypot(x - p.x, y - p.y)
            if (q < d) { d = q; mejor = p }
        }
        return mejor
    }

    private fun masCerca(x: Float, y: Float): Pieza? {
        val en = plano(z.roundToInt().coerceIn(0, 3)).en
        return activas.filter { en[it.i] && it.a > .2f }.minByOrNull { hypot(x - it.x, y - it.y) }
    }

    fun pulsa(id: Long, x: Float, y: Float, t: Long) {
        ahora = max(ahora, t)
        dedos[id] = Dedo(x, y, t)
        if (dedos.size == 1) { impulso = 0f; gesto = Gesto.TOQUE; principal = id; tocada = fotoEn(x, y, if (z < 1.5f) 0f else 2f) }
        else if (dedos.size == 2 && gesto != Gesto.LLEVA) empezarPinza()
        despertar()
    }

    fun mueve(id: Long, x: Float, y: Float, t: Long) {
        val d = dedos[id] ?: return
        ahora = max(ahora, t)
        val dt = max(t - d.ut, 1L).toFloat()
        val dx = x - d.x; val dy = y - d.y
        d.vx = mezcla(d.vx, dx / dt, .5f); d.vy = mezcla(d.vy, dy / dt, .5f)
        d.x = x; d.y = y; d.ut = t
        despertar()
        if (gesto == Gesto.PINZA) return pinzar()
        if (gesto == Gesto.JALA) return jalarConDedos()
        if (id != principal) return
        if (gesto == Gesto.TOQUE && hypot(x - d.x0, y - d.y0) > 9) {
            gesto = if (iman != null) Gesto.NADA else if (abs(x - d.x0) > abs(y - d.y0) * 1.2f && empezarAPintar(d)) Gesto.PINTA else Gesto.RUEDA
        }
        if (gesto == Gesto.PINTA) pintar(x, y) else if (gesto == Gesto.RUEDA) rodar(-dy) else if (gesto == Gesto.LLEVA) arrastrar(x, y)
    }

    /** [anulado]: Android se quedó el gesto, por ejemplo para volver atrás. */
    fun levanta(id: Long, x: Float, y: Float, anulado: Boolean, t: Long) {
        if (id !in dedos) return
        ahora = max(ahora, t)
        // Con un teléfono lento puede no haber habido ningún cuadro desde que el toque se hizo largo.
        if (!anulado && id == principal && gesto == Gesto.TOQUE) mirarPulsacion()
        val d = dedos.remove(id) ?: return
        despertar()
        if (t - d.ut > 90) { d.vx = 0f; d.vy = 0f }
        if (gesto == Gesto.PINZA) {
            val q = pinza
            if (dedos.size < 2 && q != null) {
                pinza = null
                gesto = Gesto.NADA
                if (!anulado && t - q.t < 300 && abs(q.v) < .08f) {
                    meta = z.coerceIn(0f, 3f).roundToInt().toFloat()
                    anfitrion.alDeshacer()
                } else soltarPinza(q)
            }
            return
        }
        if (gesto == Gesto.JALA) { if (dedos.isEmpty()) gesto = Gesto.NADA; return }
        if (id != principal) return
        val g = gesto
        gesto = Gesto.NADA
        if (anulado) { if (g == Gesto.LLEVA) soltarTodo(); return }
        when (g) {
            Gesto.TOQUE -> tocar(d.x0, d.y0, tocada)
            Gesto.RUEDA -> impulso = if (abs(d.vy) > .15f && !calma) d.vy * 1000 else 0f
            Gesto.LLEVA -> lanzar(d)
            else -> Unit
        }
    }

    private fun empezarPinza() {
        val (a, b) = dedos.values.toList()
        if (iman != null) { gesto = Gesto.JALA; abertura = max(30f, hypot(a.x - b.x, a.y - b.y)); return }
        gesto = Gesto.PINZA
        meta = z
        val x = (a.x + b.x) / 2; val y = (a.y + b.y) / 2
        pinza = Pinza(z, ahora).also { q ->
            q.d = max(30f, hypot(a.x - b.x, a.y - b.y))
            if (z < .5f) q.album = albumEn(x, y)?.album
            else masCerca(x, y)?.let { q.foto = it; anclar(it, it.y, z.roundToInt()) }
        }
    }

    private fun pinzar() {
        val q = pinza ?: return
        if (dedos.size < 2) return
        val (a, b) = dedos.values.toList()
        q.v = ln(max(20f, hypot(a.x - b.x, a.y - b.y)) / q.d) / ln(2f) * 1.05f
        var nz = q.z + q.v
        val album = q.album
        if (z < .5f && nz > .03f && album != null && todo) {
            elegir(album)
            anfitrion.alElegir(album)
            q.foto = lista.firstOrNull()?.let(piezas::get)
        }
        nz = nz.coerceIn(0f, if (q.foto != null && q.z > 1.5f) 4f else 3f)
        if (nz > 3f && abierta == null) abierta = q.foto?.takeIf { plano(3).en[it.i] }
        if (abierta == null) nz = min(nz, 3f)
        z = nz
        meta = nz
    }

    private fun soltarPinza(q: Pinza) {
        val p = abierta
        if (p != null && z > 3.25f) { meta = z; anfitrion.alAbrir(p.id); return }
        val m = z - q.z
        meta = (if (abs(m) > .2f) (if (m > 0) ceil(z - .28f) else floor(z + .28f)) else z.roundToInt().toFloat()).coerceIn(0f, 3f)
        if (calma) z = meta
        anfitrion.cambio()
    }

    private fun mirarPulsacion() {
        if (gesto == Gesto.TOQUE && dedos.size == 1) {
            val d = dedos[principal]
            if (d != null && ahora - d.t > 330) {
                val p = tocada
                if (p != null && p.w > 24 && (z > 1.5f || iman != null)) coger(p, d.x, d.y)
                else {
                    gesto = Gesto.NADA
                    if (z < .5f && iman == null) albumEn(d.x, d.y)?.let { anfitrion.vibrar(true); anfitrion.alMantenerAlbum(it.album) }
                }
            }
        }
        val o = lleva ?: return
        if (!o.movida && !o.atrae && gesto == Gesto.LLEVA && ahora - o.t > CIRCULO) {
            o.atrae = true
            val mas = mismoMomento(o.fotos[0]).take(14)
            o.fotos += mas
            anfitrion.vibrar(true)
            onda(o.x, o.y, 1.5f)
            if (mas.isEmpty()) anfitrion.alDudar(solas = true)
        }
    }

    private fun coger(p: Pieza, x: Float, y: Float) {
        gesto = Gesto.LLEVA
        impulso = 0f
        // En la mitad libre de la pantalla, para que el dedo nunca los tape.
        val y0 = if (y < h * .42f) h - bordeAbajo - 292 else bordeArriba + 124
        val s = plano(0).tramos.filter { it.album != p.album && it.album in destinos }.sortedBy { destinos.indexOf(it.album) }.take(5)
        // Con varias elegidas se levantan todas, también la que se mantiene.
        val otras = if (iman == null && eligiendo) { elegidas += p.id; elegidas.mapNotNull(porId::get).filter { it !== p } } else emptyList()
        lleva = Lleva((listOf(p) + otras.take(14)).toMutableList(), x, y, ahora, s.mapIndexed { i, a ->
            Destino.A(a.album, a.titulo, if (i < 3) w * (i + .5f) / min(s.size, 3) else w * (i - 2) / (s.size - 2), y0 + if (i < 3) 0 else 102, a.muestra!!.take(22).map { piezas[it].id })
        }, otras.drop(14)).also { if (iman != null || eligiendo) it.atrae = true }
        anfitrion.vibrar(false)
        onda(x, y, 1.3f)
        anfitrion.cambio()
    }
    /** Álbumes a los que se puede mover, los más útiles primero. */
    var destinos: List<Long> = emptyList()

    private fun zonaEn(x: Float, y: Float): Destino? {
        lleva?.satelites?.firstOrNull { hypot(it.x - x, it.y - y) < 46 }?.let { return it }
        return when {
            y > h - bordeAbajo - 138 -> if (x < 96) Destino.Bolsillo else Destino.Muro
            y < bordeArriba + 88 && (x < 74 || x > w - 74) -> Destino.Estrella
            y < bordeArriba + 58 -> Destino.Compartir
            else -> null
        }
    }

    private fun arrastrar(x: Float, y: Float) {
        val o = lleva ?: return
        o.x = x; o.y = y
        val d = hypot(x - o.x0, y - o.y0)
        if (!o.movida && d > 16) o.movida = true
        if (!o.movida) return
        val a = if (d > 34) zonaEn(x, y) else null
        if (a !== o.zona) { o.zona = a; if (a != null) anfitrion.vibrar(false) }
        muroX = x.coerceIn(min(150f, w / 2), max(w - 40, w / 2))
        muroCerca = (1 - (h - bordeAbajo - y - 90) / 200).coerceIn(0f, 1f)
    }

    /** A dónde va lo que se suelta con esta velocidad, en dp por milisegundo. */
    private fun punteria(d: Dedo, o: Lleva): Destino? {
        val v = hypot(d.vx, d.vy)
        // Un lanzamiento fuerte llega a los bordes aunque pase por encima de un álbum; uno suave se queda en el álbum.
        val fuerte = v > 1.3f
        val z = o.zona
        if (!o.movida || v < .45f || z != null && !(z is Destino.A && fuerte)) return z
        val a = atan2(d.vy, d.vx)
        fun desvio(x: Float, y: Float): Float { val k = atan2(y - d.y, x - d.x) - a; return abs(atan2(sin(k), cos(k))) }
        val fondo = h - bordeAbajo
        val blancos = mutableListOf<Pair<Float, Destino>>(
            desvio(d.x.coerceIn(min(130f, w / 2), w - 30), fondo - 30) - .5f to Destino.Muro,
            desvio(48f, fondo - 70) - .22f to Destino.Bolsillo,
            min(desvio(34f, bordeArriba + 42), desvio(w - 34, bordeArriba + 42)) - .2f to Destino.Estrella,
            desvio(d.x.coerceIn(100f, w - 100), bordeArriba) - .3f to Destino.Compartir,
        )
        for (s in o.satelites) if (s !== z) blancos += desvio(s.x, s.y) - (if (fuerte) .2f else .6f) to s
        return blancos.filter { it.first < 0 }.minByOrNull { it.first }?.second ?: z
    }

    private fun lanzar(d: Dedo) {
        val o = lleva ?: return
        val a = punteria(d, o)
        if (a != null) return hacer(o.fotos + o.resto, a)
        val fotos = o.fotos
        if (eligiendo && iman == null) return soltarTodo()
        if (!o.movida && fotos.size > 1 && iman == null) { lleva = null; return atraer(fotos[0]) }
        val dudo = !o.movida && iman == null && fotos.size == 1 && !o.atrae
        if (dudo) elegidas += fotos[0].id // soltar antes de que se cierre el círculo: a elegir varias
        soltarTodo()
        if (dudo) anfitrion.alDudar(solas = false)
    }

    private fun soltarTodo() { lleva = null; muroCerca = 0f; anfitrion.cambio(); despertar() }

    private fun volar(fs: List<Pieza>, x: Float, y: Float, s: Float = 5f) = fs.take(40).forEachIndexed { i, p ->
        if (calma) return@forEachIndexed
        if (!p.activa) activar(p)
        p.vuelo = Vuelo(x, y, s, ahora + min(i, 20) * 32, 430)
        if (p !in vuelan) vuelan += p
    }

    private fun hacer(fs: List<Pieza>, a: Destino) {
        lleva = null
        muroCerca = 0f
        anfitrion.vibrar(true)
        val fondo = h - bordeAbajo
        when (a) {
            Destino.Muro -> { muroX = w / 2 + 48; tragando = ahora + 480 + min(fs.size, 20) * 32; volar(fs, muroX, fondo - 50); onda(muroX, fondo - 40, 1.4f) }
            Destino.Bolsillo -> { volar(fs, 48f, fondo - 70); onda(48f, fondo - 70, 1.1f) }
            Destino.Estrella -> { val x = if (fs[0].x < w / 2) 34f else w - 34; volar(fs, x, bordeArriba + 42); onda(x, bordeArriba + 42, 1.4f) }
            Destino.Compartir -> { volar(fs, w / 2, -20f, 20f); onda(w / 2, 0f, 1.8f) }
            is Destino.A -> { volar(fs, a.x, a.y); onda(a.x, a.y, 1.3f) }
        }
        if (a !is Destino.Estrella && a !is Destino.Compartir) iman = null
        // Al mover, Android aún puede preguntar: se siguen viendo elegidas hasta que de verdad se muevan.
        if (a !is Destino.A) elegidas.clear()
        anfitrion.alLanzar(fs.map { it.id }, a)
        anfitrion.cambio()
        despertar()
    }

    // ---- El imán

    /** Las tomadas seguidas: de una a otra no pasa más de media hora. Primero las más cercanas en el tiempo. */
    private fun mismoMomento(p: Pieza): List<Pieza> {
        // [piezas] va de la más nueva a la más antigua.
        val l = ArrayList<Pieza>()
        fun andar(paso: Int) {
            var t = p.fecha
            var k = p.i + paso
            var n = 0
            while (k in piezas.indices && n < 40) {
                val q = piezas[k]
                if (abs(q.fecha - t) > MOMENTO) break
                t = q.fecha
                if (viva[q.i]) { l += q; n++ }
                k += paso
            }
        }
        andar(1)
        andar(-1)
        return l.sortedBy { abs(it.fecha - p.fecha) }
    }

    private fun atraer(p: Pieza) { iman = Iman(listOf(p) + mismoMomento(p).take(CERCA), false); alAtraer() }
    private fun alAtraer() { impulso = 0f; lleva = null; onda(w / 2, centroIman(), 1.6f); anfitrion.cambio(); despertar() }

    /** Abre el imán en una foto, con las de su momento. */
    fun atraer(id: Long) { porId[id]?.let(::atraer) }

    /** Abre el imán con las fotos que se le parecen. */
    fun atraerParecidas(id: Long, ids: List<Long>) {
        val p = porId[id] ?: return
        val l = ids.mapNotNull(porId::get).filter { it !== p && viva[it.i] }
        iman = Iman(listOf(p) + l.take(CERCA), true, l.drop(CERCA))
        alAtraer()
    }

    /** Trae más: primero las que se parecen, si se pidieron, y luego las más cercanas en el tiempo aunque no sean del mismo momento. */
    fun jalarMas() {
        val q = iman ?: return
        if (q.lleno) return
        val caben = min(TANDA, TOPE_IMAN - q.fotos.size)
        val nuevas = ArrayList<Pieza>(q.reserva.take(caben))
        val ya = q.fotos.toHashSet().also { it += nuevas }
        val p = q.fotos[0]
        var a = p.i - 1; var b = p.i + 1
        while (nuevas.size < caben && (a >= 0 || b < piezas.size)) {
            val deA = b >= piezas.size || a >= 0 && abs(piezas[a].fecha - p.fecha) <= abs(piezas[b].fecha - p.fecha)
            val x = piezas[if (deA) a-- else b++]
            if (viva[x.i] && ya.add(x)) nuevas += x
        }
        if (nuevas.isEmpty()) return
        iman = Iman(q.fotos + nuevas, q.parecidas, q.reserva.drop(caben), q.jaladas + nuevas.size)
        anfitrion.vibrar(true)
        onda(w / 2, centroIman(), 1.3f)
        anfitrion.cambio()
    }

    /** Suelta las últimas que se jalaron. */
    fun soltarUltimas() {
        val q = iman ?: return
        val n = min(TANDA, q.jaladas)
        if (n == 0) return
        // Las parecidas vuelven a la reserva; las demás se encuentran otra vez por su fecha.
        iman = Iman(q.fotos.dropLast(n), q.parecidas, if (q.parecidas) q.fotos.takeLast(n) + q.reserva else emptyList(), q.jaladas - n)
        anfitrion.vibrar(false)
        anfitrion.cambio()
        despertar()
    }

    private fun jalarConDedos() {
        if (dedos.size < 2) return
        val (a, b) = dedos.values.toList()
        val d = max(20f, hypot(a.x - b.x, a.y - b.y))
        val v = ln(d / abertura) / ln(2f)
        if (abs(v) < .5f) return
        abertura = d
        if (v < 0) jalarMas() else soltarUltimas()
    }

    fun cerrarIman() { iman = null; anfitrion.cambio(); despertar() }

    // ---- Elegir varias

    fun alternar(id: Long) {
        if (!elegidas.remove(id)) elegidas += id
        anfitrion.vibrar(false); anfitrion.cambio(); despertar()
    }

    fun dejarDeElegir() { if (eligiendo) { elegidas.clear(); anfitrion.cambio(); despertar() } }

    /** Las del imán pasan a estar elegidas, para quitar o agregar a mano. */
    fun elegirDelIman() {
        val q = iman ?: return
        iman = null
        elegidas += q.fotos.map { it.id }
        if (!todo && q.fotos.any { !plano(3).en[it.i] }) { elegir(null); anfitrion.alElegir(null) }
        anclar(q.fotos[0], h * .42f)
        anfitrion.cambio(); despertar()
    }

    /** Lo mismo que tocar una foto con el dedo. */
    fun tocarFoto(id: Long) { if (iman != null) atraer(id) else if (eligiendo) alternar(id) else anfitrion.alAbrir(id) }

    private fun lugarEnLista(x: Float, y: Float) = masCerca(x, y)?.let { lista.indexOf(it.i) } ?: -1

    /** De lado, lejos de los bordes, que Android usa para volver atrás. */
    private fun empezarAPintar(d: Dedo): Boolean {
        if (!eligiendo || z < 1.5f || d.x0 < 24 || d.x0 > w - 24) return false
        desdeFoto = lugarEnLista(d.x0, d.y0)
        antesDePintar = elegidas.toList()
        return desdeFoto >= 0
    }

    /** Jala todas las que van de la primera a la que está bajo el dedo. Si el dedo vuelve, las suelta. */
    private fun pintar(x: Float, y: Float) {
        val k = lugarEnLista(x, y)
        if (k < 0) return
        val habia = elegidas.size
        elegidas.clear()
        elegidas += antesDePintar
        for (j in min(k, desdeFoto)..max(k, desdeFoto)) elegidas += piezas[lista[j]].id
        if (elegidas.size != habia) { anfitrion.vibrar(false); anfitrion.cambio() }
    }

    /** Con el dedo cerca de los mandos, la lista avanza sola. */
    private fun rodarAlPintar(dt: Float) {
        val d = dedos[principal] ?: return
        val baja = d.y - (h - medidas.abajo - 30); val sube = medidas.arriba + 30 - d.y
        val v = if (baja > 0) min(baja, 60f) else if (sube > 0) -min(sube, 60f) else return
        rodar(v * 12 * dt)
        pintar(d.x, d.y)
    }

    // ---- Tocar

    private fun albumEn(x: Float, y: Float) = plano(0).tramos.firstOrNull { x >= it.izq && x < it.izq + it.ancho && y + rueda[0] >= it.arriba && y + rueda[0] < it.abajo }

    fun entrar(album: Long) { elegir(album); anfitrion.alElegir(album); ir(3) }

    /** Acerca hasta la foto [p], que queda a la altura [y]. */
    private fun acercar(p: Pieza, n: Int, y: Float) { anclar(p, y, n); ir(n + 1) }

    /** Entra en un rótulo de años o de meses: lo mismo que tocarlo. */
    fun entrar(t: Tramo, n: Int) { plano(n).lista.getOrNull(t.desde)?.let { acercar(piezas[it], n, medidas.arriba + 80) } }

    private fun tocar(x: Float, y: Float, p: Pieza?) {
        val q = iman
        if (q != null) {
            if (p == null) return cerrarIman()
            if (p !== q.fotos[0]) return atraer(p)
            iman = null
            if (!plano(3).en[p.i]) { elegir(null); anfitrion.alElegir(null) }
            return anfitrion.alAbrir(p.id)
        }
        when (val n = nivel) {
            0 -> albumEn(x, y)?.let { entrar(it.album) }
            1 -> plano(1).tramos.firstOrNull { y + rueda[1] >= it.arriba && y + rueda[1] < it.abajo }?.let { t -> (if (p != null) p else piezas[plano(1).lista[t.desde]]).let { acercar(it, 1, medidas.arriba + 80) } }
            2 -> if (p != null) { if (eligiendo) alternar(p.id) else acercar(p, n, y) }
            else -> if (p != null) { if (eligiendo) alternar(p.id) else anfitrion.alAbrir(p.id) }
        }
    }

    companion object {
        /** Lo que tarda en cerrarse el círculo después de levantar una foto. */
        const val CIRCULO = 620L
        /** Las que trae el imán de una vez, las de cada jalón y las que caben. */
        private const val CERCA = 18
        private const val TANDA = 12
        const val TOPE_IMAN = 60
        private const val MOMENTO = 30 * 60_000L
        private val ARCO = floatArrayOf(0f, -.5f, .5f, -1f, 1f)
    }
}
