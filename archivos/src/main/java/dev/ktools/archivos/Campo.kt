package dev.ktools.archivos

import dev.ktools.core.TemaCampo
import java.util.Calendar
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.ln
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/** Donde se pinta. Medidas en dp. Así el campo no depende de Android y se puede probar en cualquier sitio. */
interface Lienzo {
    fun circulo(x: Float, y: Float, r: Float, color: Int)
    fun anillo(x: Float, y: Float, r: Float, grosor: Float, color: Int)
    fun cuadro(x: Float, y: Float, ancho: Float, alto: Float, color: Int)

    /** Muchos cuadros iguales de una vez: [n] es cuántos números de [xy] se usan. */
    fun cuadros(xy: FloatArray, n: Int, lado: Float, color: Int)

    /** [y] es el centro de la línea. */
    fun texto(t: String, x: Float, y: Float, tamano: Float, color: Int, puntos: Boolean, centrado: Boolean)
    fun ancho(t: String, tamano: Float, puntos: Boolean): Float

    /** Un dibujo hecho a mano, si lo hay. Si no, devuelve false y se usa el trazo provisional. */
    fun pieza(cual: String, x: Float, y: Float, lado: Float, version: Int, color: Int): Boolean = false

    /** Un cuadro redondeado de centro a borde [medio]: relleno, o solo su filo si [grosor] no es 0. */
    fun ficha(x: Float, y: Float, medio: Float, color: Int, grosor: Float = 0f) {}

    /** La cara de un archivo: su miniatura, o su icono y su extensión mientras no la tenga. */
    fun cara(p: Punto, x: Float, y: Float, medio: Float, alfa: Float, tinta: Int, vivo: Int, fondo: Int) {}
}

/** Lo que el campo pide a la app. El campo solo dibuja y entiende gestos: nunca toca un archivo. */
interface Anfitrion {
    fun cambio() {}
    fun entrar(p: Punto) {}

    /** Tocar la imagen de un archivo abierto. */
    fun ver(p: Punto) {}
    fun mandar(fs: List<Punto>, a: Destino, copia: Boolean) {}
    fun tirar(fs: List<Punto>) {}
    fun recuperar(fs: List<Punto>) {}
    fun compartir(fs: List<Punto>) {}
    fun comprimir(fs: List<Punto>) {}
    fun extraer(f: Punto) {}
    fun cifrar(f: Punto) {}
    fun crearCarpeta() {}
    fun alBolsillo(fs: List<Punto>) {}
    fun tocarBolsillo() {}
    fun fijar(fs: List<Punto>) {}
    fun comparar(a: Punto, b: Punto) {}
    fun deshacer() {}
    fun vibrar(fuerza: Float, veces: Int = 1) {}
}

/** Las palabras que dibuja el campo. */
class Palabras(val compartir: String, val bolsillo: String, val fijar: String, val otra: String, val copiar: String, val devolver: String)

/** Adónde se manda algo: a una carpeta, o a un PC o NAS. */
class Destino(val ruta: String, val nombre: String, val esPc: Boolean)

enum class Clase { CARPETA, PAPELERA, PC }

/** Lo que hay que enseñar de una carpeta. [total] puede ser más de lo que se enseña. */
class DatosGrupo(val clave: String, val nombre: String, val dibujo: String, val clase: Clase, val entradas: List<Entrada>, val total: Int = entradas.size)

class Punto(var e: Entrada) {
    var grupo: Grupo? = null
    var i = 0
    var x = 0f; var y = 0f; var vx = 0f; var vy = 0f; var r = 0f; var a = 0f
    var px = 0f; var py = 0f // dedo
    var sx = 0f; var sy = 0f // en pantalla
    var letra = 0f
    /** De 0, un punto, a 1, una ficha con su miniatura. */
    var cara = 0f
    /** La miniatura ya preparada para pintar. La pone quien dibuja. */
    var mini: Any? = null
    var miniDesde = 0L
    var visto = 0L
    var pedida = false
    var nombres: Array<Rotulo?> = arrayOfNulls(3)
    val id = siguiente++
    val rigidez = 70 + azar(id.toFloat(), 3f) * 50
    var junto = -1 // su sitio entre los que se llevan a la vez
    var iman = -1 // su sitio en el resultado de una búsqueda
    var vuela = 0L
    var fijo: FloatArray? = null
    var yendo: Grupo? = null
    var yendoPunto: Punto? = null
    var yendoHasta = 0L
    var llega = 0L
    var lx = Float.NaN; var ly = 0f
    val esCarpeta get() = e.esCarpeta
    val cifrado get() = e.tipo == Tipo.CIFRADO
    val tipo = if (e.esCarpeta) "carpeta" else e.tipo.name.lowercase()
    val enPapelera get() = grupo?.clase == Clase.PAPELERA
    val tamano = min(1.5f + log10(e.tamano / 1e6f * 20 + 1) * 1.25f, 9f)

    private companion object { var siguiente = 0 }
}

/** Un nombre partido en una o dos líneas para que quepa en [cabe]. */
class Rotulo(val de: String, val cabe: Float, val a: String, val b: String?, val medio: Float)

class Grupo(val clave: String, var nombre: String, var dibujo: String, val clase: Clase, orden: Int) {
    var puntos: List<Punto> = emptyList()
    var total = 0
    var x = 0f; var y = 0f; var radio = 0f; var paso = 1f
    var giro = orden.toFloat()
    val sentido = if (orden % 2 == 1) 1 else -1
}

private const val TAU = (PI * 2).toFloat()
private const val ORO = 2.399963f
private fun cl(v: Float, a: Float = 0f, b: Float = 1f) = if (v < a) a else if (v > b) b else v
private fun mix(a: Float, b: Float, t: Float) = a + (b - a) * t
private fun sale3(t: Float) = 1 - (1 - t) * (1 - t) * (1 - t)
fun azar(a: Float, b: Float = 0f, c: Float = 0f): Float = (sin(a * 127.1 + b * 311.7 + c * 74.7) * 43758.5453).let { (it - floor(it)).toFloat() }
fun conAlfa(color: Int, a: Float): Int = (color and 0xFFFFFF) or ((cl(a) * 255 + .5f).toInt() shl 24)

/** Los dibujos de 9 × 9 como puntos alrededor del centro: x, y y si lleva acento. */
class Trazo(filas: String) {
    val puntos: List<Triple<Int, Int, Boolean>> = filas.split('|').flatMapIndexed { y, f -> f.indices.filter { f[it] != '.' }.map { Triple(it - 4, y - 4, f[it] == 'o') } }
    private val mapa = puntos.associate { (it.first to it.second) to it.third }
    fun en(x: Int, y: Int): Boolean? = mapa[x to y]
}

private val TRAZOS = HashMap<String, Trazo>()
fun trazo(cual: String) = TRAZOS.getOrPut(cual) { Trazo(DIBUJOS[cual] ?: DIBUJOS.getValue("otro")) }

/**
 * El campo de puntos: cada archivo es un punto. Es la traducción del prototipo, con sus mismos números; solo cambia de dónde salen los archivos.
 * Todo ocurre en el hilo de la pantalla.
 */
class Campo(private val anfitrion: Anfitrion, tema: TemaCampo, private val palabras: Palabras) {
    private class Onda(val x: Float, val y: Float, val f: Float, val t: Long, val dentro: Boolean)
    private class Satelite(val destino: Destino?, val grupo: Grupo?, val nombre: String, val dibujo: String, val angulo: Float, val x: Float, val y: Float) { var h = 0f }
    private class Orbita(val fs: List<Punto>, var copia: Boolean, val fija: Boolean, val x: Float, val y: Float, val t: Long, val destinos: List<Satelite>, val conBoton: Boolean) {
        val f = fs[0]
        val deFuera = f.grupo?.clase == Clase.PAPELERA
        var sel = -1
        var desde = 0L
        var hoyo = false
        var zona: Zona? = null
        var grupo: Grupo? = null
        var punto: Punto? = null
        var puntoDesde = 0L
        var choca = false
    }
    private class Trago(val fs: List<Punto>, val cada: Float, val t: Long, val a: Float, val d: Float)
    enum class Zona { BOLSILLO, ESTRELLA, COMPARTIR }

    // --- Lo que hay ---
    private val puntos = HashMap<String, Punto>()
    private var todos: List<Punto> = emptyList()
    var grupos: List<Grupo> = emptyList()
        private set
    /** El camino por el que se ha entrado: el primero es un grupo del inicio, y los demás, carpetas de dentro. */
    private val camino = ArrayList<Grupo>()
    val abierto: Grupo? get() = camino.lastOrNull()
    val enSubcarpeta get() = camino.size > 1
    var iman: List<Punto>? = null
        private set
    var archivo: Punto? = null
        private set
    /** Brillo de la miniatura del archivo abierto, de 0 a 1; 2 es acento. */
    var imagen: FloatArray? = null
    val elegidos = LinkedHashSet<Punto>()
    var eligiendo = false
        private set
    var enBolsillo: List<Entrada> = emptyList()
        set(v) { if (field == v) return; field = v; despertar() }
    /** El día que enseña la marea, de medianoche a medianoche. */
    var dia: LongRange? = null
        set(v) { field = v; despertar() }
    /** Las rutas fijadas: sus puntos brillan como estrellas. */
    var estrellas: Set<String> = emptySet()
        set(v) { if (field == v) return; field = v; despertar() }
    var agujero = false
        set(v) { if (field == v) return; field = v; despertar() }
    var calma = false
    var lista = false
        private set
    private var listaDesde = 0L
    val llevando get() = orbita != null || trago != null

    /** Se empezó con un botón: hace falta otro para dejarlo. */
    val llevandoConBoton get() = orbita?.conBoton == true

    // --- Pantalla ---
    var ancho = 0f; private set
    var alto = 0f; private set
    private var margenArriba = 0f
    private var margenAbajo = 0f
    private var arriba = 112f
    private var abajo = 150f
    private var cx = 0f; private var cy = 0f
    private var camX = 0f; private var camY = 0f; private var camZ = 1f
    /** Hacia dónde se ha corrido el resultado de una búsqueda que no cabe entero. */
    private var imX = 0f; private var imY = 0f
    private var irX = 0f; private var irY = 0f; private var irZ = 1f
    private var libre = false
    var casaX = 39f; var casaY = 0f

    // --- Tiempo ---
    private var origen = -1L
    private var ahora = 0L
    private var ultimo = 0L
    private var actividad = 0L
    private var fluido = 0f
    var vivo = false
        private set
    var alDespertar: () -> Unit = {}

    // --- Efectos ---
    private val ondas = ArrayList<Onda>()
    private var orbita: Orbita? = null
    private var trago: Trago? = null
    private var abre = 0f
    private var sale: Punto? = null
    private var gira = 0f
    private var escala = 1f
    private var aprieta = 0f
    private var separa = 0f
    private var carga = 0L
    private var lazo: ArrayList<FloatArray>? = null
    private var hoyoX = 0f; private var hoyoY = 0f; private var hoyoAbre = 0f; private var hoyoQuiere = false; private var hoyoCerca = 0f
    private var paso = 0f
    private var bolsilloH = 0f; private var estrellaH = 0f
    private var piensa = 0L
    private var arrancaT = 0L
    private var arrancando = false
    private var version = 0
    private var muestra: Pair<String, Long>? = null
    /** El punto de acento, que acompaña lo que se hace. */
    var pX = 0f; private set
    var pY = -20f; private set
    var pR = 6f; private set
    private var pvx = 0f; private var pvy = 0f; private var pa = 0f
    private val cola = ArrayDeque<FloatArray>()
    val puntoEnCasa get() = hypot(pX - casaX, pY - casaY) < 30 && archivo == null && orbita == null && !arrancando
    val colorAcento get() = t.ac(fluido)

    // --- Temas: el nuevo se extiende como una onda desde el lápiz ---
    private var t = tema
    private var tv = tema
    private var cambioT = 0L
    private var frente = 1e9f

    fun vestir(nuevo: TemaCampo, animado: Boolean) {
        if (nuevo === t) return
        tv = t
        t = nuevo
        cambioT = if (animado && !calma && ahora > 0) ahora else 0
        frente = if (cambioT > 0) 0f else 1e9f
        if (cambioT > 0) onda(ancho - 90, margenArriba + 40, 1.6f)
        despertar()
    }

    private fun te(x: Float, y: Float) = if (frente > 2000 || hypot(x - ancho + 90, y - margenArriba - 40) < frente) t else tv

    private fun onda(x: Float, y: Float, f: Float = 1f, dentro: Boolean = false) {
        if (calma) return
        ondas += Onda(x, y, f, ahora, dentro)
        if (ondas.size > 5) ondas.removeAt(0)
    }

    fun despertar() {
        actividad = ahora
        if (!vivo) {
            vivo = true
            ultimo = 0
            alDespertar()
        }
    }

    private fun pantX(x: Float) = (x - camX) * camZ + cx
    private fun pantY(y: Float) = (y - camY) * camZ + cy
    private fun mundX(x: Float) = (x - cx) / camZ + camX
    private fun mundY(y: Float) = (y - cy) / camZ + camY

    // --- Datos ---
    /** Un archivo cambió de sitio o de nombre: su punto es el mismo y vuela hasta el nuevo. */
    fun mudar(cambios: Map<String, String>) = cambios.forEach { (antes, despues) -> puntos.remove(antes)?.let { puntos[despues] = it } }

    /** Los grupos del inicio. */
    fun poner(datos: List<DatosGrupo>) {
        val previos = grupos.associateBy { it.clave }
        grupos = datos.mapIndexed { i, d -> llenar(previos[d.clave] ?: Grupo(d.clave, d.nombre, d.dibujo, d.clase, i), d) }
        if (camino.isNotEmpty() && camino[0] !in grupos) camino.clear()
        recontar()
        encajar()
        colocarCamino()
        if (camino.isEmpty()) inicio() else if (!libre) enfocar(camino.last())
        despertar()
        anfitrion.cambio()
    }

    /** Lo que hay en la carpeta abierta, sea del inicio o de más adentro. */
    fun ponerDentro(d: DatosGrupo) {
        val g = camino.lastOrNull { it.clave == d.clave } ?: return
        val antes = g.puntos.size
        llenar(g, d)
        recontar()
        colocarCamino()
        if (g === abierto && !libre && (antes == 0 || irZ < 1.5f)) enfocar(g)
        despertar()
        anfitrion.cambio()
    }

    private fun llenar(g: Grupo, d: DatosGrupo): Grupo {
        g.nombre = d.nombre
        g.dibujo = d.dibujo
        g.total = d.total
        g.puntos = d.entradas.mapIndexed { i, e -> tomar(e, g).also { it.i = i; it.grupo = g } }
        return g
    }

    private fun tomar(e: Entrada, cerca: Grupo?): Punto {
        val p = puntos[e.ruta]
        if (p != null) {
            if (p.e != e) {
                if (p.e.tipo == e.tipo && p.e.tamano == e.tamano) p.e = e
                else return Punto(e).also { n -> n.x = p.x; n.y = p.y; n.r = p.r; n.a = p.a; n.fijo = p.fijo; puntos[e.ruta] = n; if (archivo === p) archivo = n; if (sale === p) sale = n; if (elegidos.remove(p)) elegidos += n }
            }
            p.yendo = null
            p.yendoPunto = null
            return p
        }
        return Punto(e).also { it.x = cerca?.x ?: camX; it.y = cerca?.y ?: camY; puntos[e.ruta] = it }
    }

    private fun recontar() {
        val vistos = LinkedHashSet<Punto>()
        grupos.forEach { vistos += it.puntos }
        camino.forEach { vistos += it.puntos }
        iman?.let { vistos += it }
        orbita?.let { vistos += it.fs }
        trago?.let { vistos += it.fs }
        archivo?.let { vistos += it }
        puntos.values.retainAll(vistos)
        todos = vistos.toList()
        elegidos.retainAll(vistos)
    }

    private fun encajar() {
        val n = grupos.size
        if (n == 0 || ancho <= 0) return
        val a = max(alto - arriba - abajo, 120f)
        val col = if (a / ancho < 1.05f || n > 10) 3 else 2
        val fil = ceil(n / col.toFloat()).toInt()
        val ch = a / fil
        val cw = ancho / col
        val radio = max(min(cw * .42f, (ch - 42) / 2), 12f)
        val mayor = max(44, min(CAP_INICIO, grupos.maxOf { it.puntos.size }))
        grupos.forEachIndexed { i, g ->
            val f = i / col
            val k = i % col
            g.x = cw * (k + .5f) + (if (f % 2 == 1) 1 else -1) * (if (col == 2) 6 else 0)
            g.y = arriba + ch * f + radio + 4
            g.radio = radio
            g.paso = radio / sqrt(mayor.toFloat())
        }
    }

    private fun colocarCamino() {
        val base = camino.firstOrNull() ?: return
        camino.drop(1).forEach { it.x = base.x; it.y = base.y; it.radio = base.radio; it.paso = base.radio / sqrt(44f) }
    }

    /** [arribaDe] y [abajoDe] son las barras de Android. */
    fun medir(an: Float, al: Float, arribaDe: Float, abajoDe: Float, extraArriba: Float = 0f) {
        if (an <= 0 || al <= 0) return
        ancho = an
        alto = al
        margenArriba = arribaDe
        margenAbajo = abajoDe
        arriba = 112 + arribaDe + extraArriba
        abajo = 150 + abajoDe
        cx = an / 2
        cy = arriba + (al - arriba - abajo) / 2
        encajar()
        colocarCamino()
        val c = abierto
        if (c == null || iman != null) inicio() else enfocar(c)
        if (camX == 0f && camY == 0f) { camX = cx; camY = cy }
        despertar()
    }

    private fun radioDe(g: Grupo) = g.paso * sqrt(g.puntos.size + 1f)

    /** Cabe entera si se puede; si son muchos, con sitio para ver cada miniatura y leer su nombre. */
    private fun fino(g: Grupo): Float {
        val r = radioDe(g)
        val cabe = min(min((ancho / 2 - 34) / r, (alto - arriba - abajo) / 2 / r), 7f)
        return if (cabe * g.paso >= JUNTOS) cabe else SEPARADOS / g.paso
    }

    private fun cabe(g: Grupo) = radioDe(g) * camZ < ancho / 2 + 24

    /** La distancia entre los resultados de una búsqueda: todos a la vista si caben con su miniatura. */
    private fun separacion(n: Int) = ((ancho / 2 - 40) / sqrt(n + 1f)).let { if (it >= JUNTOS) min(it, 66f) else SEPARADOS }

    /** Cuánto se puede correr el resultado de una búsqueda. 0 si cabe entero. */
    private fun correIman(h: List<Punto>) = if (h.size < 8) 0f else max(0f, separacion(h.size) * sqrt(h.size + 1f) - ancho * .5f + 20)

    private fun enfocar(g: Grupo) { irX = g.x; irY = g.y; irZ = max(fino(g), 1.75f); libre = false }
    private fun inicio() { irX = cx; irY = cy; irZ = 1f; libre = false }

    // --- Navegar ---
    /** Abre un grupo del inicio. */
    fun abrir(g: Grupo) {
        camino.clear()
        camino += g
        dejar()
        enfocar(g)
        onda(pantX(g.x), pantY(g.y))
        despertar()
        anfitrion.cambio()
    }

    /** Entra en una carpeta de dentro. Sus puntos salen del que se ha tocado. */
    fun abrirDentro(clave: String, nombre: String, desde: Punto? = null) {
        val base = camino.firstOrNull() ?: grupos.firstOrNull() ?: return
        if (camino.isEmpty()) camino += base
        dejarIman()
        val g = Grupo(clave, nombre, "carpeta", Clase.CARPETA, camino.size)
        camino += g
        colocarCamino()
        if (desde != null) onda(desde.sx, desde.sy, 1.2f)
        libre = false
        dejar()
        irX = g.x; irY = g.y; irZ = 3f
        despertar()
        anfitrion.cambio()
    }

    /** true si había adonde volver dentro del campo. */
    fun volver(): Boolean {
        when {
            orbita != null -> soltar()
            archivo != null -> cerrar()
            eligiendo -> dejar()
            iman != null -> dejarIman()
            camino.isNotEmpty() -> {
                val g = camino.removeAt(camino.lastIndex)
                onda(cx, cy, 1f, true)
                g.puntos.forEach { it.letra = 0f }
                recontar()
                camino.lastOrNull()?.let(::enfocar) ?: inicio()
            }
            else -> return false
        }
        despertar()
        anfitrion.cambio()
        return true
    }

    fun alInicio() {
        camino.clear()
        archivo = null
        orbita = null
        dejar()
        dejarIman()
        recontar()
        inicio()
        despertar()
        anfitrion.cambio()
    }

    fun arrancar() {
        if (calma) return
        arrancando = true
        arrancaT = ahora
        todos.forEach { it.a = 0f; it.vx = 0f; it.vy = 0f }
        despertar()
    }
    val enArranque get() = arrancando

    /** Los puntos forman los iconos de la vista clásica. [filas] dice dónde está cada uno. */
    fun formarLista(filas: Map<String, Pair<Float, Float>>, alGrupo: Map<String, Pair<Float, Float>>) {
        todos.forEach { p ->
            val f = filas[p.e.ruta]
            val g = p.grupo?.let { alGrupo[it.clave] }
            when {
                f != null -> { p.lx = f.first; p.ly = f.second }
                g != null && camino.isEmpty() -> trazo(p.grupo!!.dibujo).puntos.let { d -> d[p.i % d.size] }.let { p.lx = g.first + it.first * 2.75f; p.ly = g.second + it.second * 2.75f }
                else -> p.lx = Float.NaN
            }
        }
        lista = true
        listaDesde = ahora
        despertar()
    }

    fun dejarLista() { lista = false; despertar() }

    // --- Imán ---
    fun atraer(l: List<Entrada>) {
        val nuevo = iman == null
        imX = 0f; imY = 0f
        todos.forEach { it.iman = -1 }
        piensa = ahora
        iman = l.mapIndexed { i, e ->
            val p = puntos[e.ruta] ?: Punto(e).also {
                val a = azar(it.id.toFloat()) * TAU
                it.x = mundX(cx + cos(a) * ancho * .7f)
                it.y = mundY(cy + sin(a) * alto * .6f)
                puntos[e.ruta] = it
            }
            p.iman = i
            if (nuevo || p.vuela == 0L) p.vuela = ahora + if (calma) 0 else 420 + min(i * 28, 700)
            p
        }
        todos.forEach { if (it.iman < 0) it.vuela = 0 }
        recontar()
        inicio()
        onda(cx, cy, 1.3f, true)
        despertar()
        anfitrion.cambio()
    }

    fun dejarIman() {
        if (iman == null) return
        iman = null
        todos.forEach { it.iman = -1; it.vuela = 0 }
        recontar()
        abierto?.let(::enfocar) ?: inicio()
        onda(cx, cy)
        despertar()
        anfitrion.cambio()
    }

    // --- Elegir ---
    fun elegir(l: Collection<Punto>) {
        eligiendo = true
        elegidos += l
        if (l.isNotEmpty()) anfitrion.vibrar(.4f)
        despertar()
        anfitrion.cambio()
    }

    fun elegirTodo() = elegir(iman ?: abierto?.puntos.orEmpty())

    private fun alternar(p: Punto) {
        if (!elegidos.remove(p)) elegidos += p
        anfitrion.vibrar(.2f)
        despertar()
        anfitrion.cambio()
    }

    fun dejar() {
        elegidos.clear()
        eligiendo = false
        aprieta = 0f
        despertar()
        anfitrion.cambio()
    }

    /** La app ya no va a comprimir: los puntos se separan otra vez. */
    fun noComprimir() { aprieta = 0f; despertar() }

    // --- Archivo abierto ---
    fun abrir(p: Punto) {
        if (p.esCarpeta) {
            if (!p.enPapelera) return anfitrion.entrar(p)
        }
        archivo = p
        abre = 0f
        gira = 0f
        escala = 1f
        sale = p
        imagen = null
        onda(pantX(p.x), pantY(p.y))
        anfitrion.vibrar(.25f)
        despertar()
        anfitrion.cambio()
    }

    fun cerrar() { archivo = null; despertar(); anfitrion.cambio() }

    val lado get() = min(min(ancho - 76, (alto - margenArriba - margenAbajo) * .4f), 340f)
    val centroImagen get() = margenArriba + 66 + lado / 2 + max(0f, alto - margenArriba - margenAbajo - 66 - 296 - lado) * .4f

    // --- Llevar puntos ---
    /** Con un botón en vez de con el dedo. */
    fun llevar(fs: List<Punto>, copia: Boolean) { archivo = null; orbitar(fs, cx, alto * .44f, copia, true) }

    /** Lo mismo que lanzarlo al muro. */
    fun tirarCon(fs: List<Punto>) { val y = if (archivo != null) centroImagen else alto * .42f; archivo = null; tragar(fs, ancho / 2, y, if (calma) 0 else 380) }

    fun puntosDe(l: List<Entrada>): List<Punto> = l.map { e -> puntos[e.ruta] ?: tomar(e, null).also { it.x = mundX(bolsilloX); it.y = mundY(bolsilloY) } }

    private fun orbitar(q: List<Punto>, x: Float, y: Float, copia: Boolean = false, conBoton: Boolean = false) {
        if (q.isEmpty()) return
        todos.forEach { it.junto = -1 }
        q.forEachIndexed { i, p -> p.junto = i }
        val f = q[0]
        separa = 0f
        val ox = cl(x, min(162f, ancho / 2), max(ancho - 162, ancho / 2))
        val oy = cl(y, margenArriba + 214, max(margenArriba + 215, alto - margenAbajo - 262))
        val aqui = abierto?.clave
        // Primero donde ya hay más de lo mismo, y si hay un PC conectado, siempre a mano.
        val fuera = f.grupo?.clase == Clase.PAPELERA
        val pcs = grupos.filter { it.clase == Clase.PC && !fuera }.take(1)
        val carpetas = grupos.filter { it.clase == Clase.CARPETA && it !== f.grupo && it.clave != aqui }
            .sortedByDescending { g -> g.puntos.count { it.tipo == f.tipo } }.take(4 - pcs.size)
        val d = carpetas + pcs
        val rx = if (ancho < 350) 104f else 116f
        val satelites = d.mapIndexed { i, g ->
            val a = -PI.toFloat() * 1.1f + i * PI.toFloat() * 1.2f / max(d.size - 1, 1)
            Satelite(Destino(g.clave, g.nombre, g.clase == Clase.PC), g, g.nombre, g.dibujo, a, ox + cos(a) * rx, oy + sin(a) * 122)
        } + if (conBoton && !fuera) listOf(Satelite(null, null, palabras.otra, "bolsillo", PI.toFloat() / 2, ox, oy + 96)) else emptyList()
        hoyoX = ancho / 2
        hoyoY = alto - margenAbajo - 104
        hoyoQuiere = true
        orbita = Orbita(q, copia, copia, ox, oy, ahora, satelites, conBoton)
        f.px = x
        f.py = y
        recontar()
        onda(x, y, 1.4f)
        anfitrion.vibrar(.3f + peso(q) * .7f)
        despertar()
        anfitrion.cambio()
    }

    /** De 0, una nota, a 1, un video de varios gigas. */
    private fun peso(q: List<Punto>) = cl(log10(q.sumOf { it.e.tamano } / 1e6f + 1) / 3.4f)

    private fun soltar() {
        orbita = null
        separa = 0f
        if (trago == null) hoyoQuiere = false
        todos.forEach { if (trago?.fs?.contains(it) != true) it.junto = -1 }
        recontar()
        despertar()
        anfitrion.cambio()
    }

    private val bolsilloX get() = 48f
    private val bolsilloY get() = alto - abajo - 4
    private val alturaMuro get() = 138f + margenAbajo
    private fun enHoyo(x: Float, y: Float) = hoyoQuiere && if (agujero) hypot(x - hoyoX, y - hoyoY) < 78 else y > alto - 150 - margenAbajo && (x > ANCHO_BOLSILLO || orbita?.deFuera == true)

    /** El bolsillo es un hueco en el propio muro, abajo a la izquierda. Las estrellas, en las esquinas de arriba. */
    private fun zonaDe(o: Orbita, x: Float, y: Float): Zona? = when {
        o.deFuera -> null
        x < ANCHO_BOLSILLO && y > alto - 150 - margenAbajo -> Zona.BOLSILLO
        y < margenArriba + 84 && (x < 72 || x > ancho - 72) -> Zona.ESTRELLA
        y < margenArriba + 46 -> Zona.COMPARTIR
        else -> null
    }

    private fun tragar(fs: List<Punto>, x: Float, y: Float, espera: Long = 0) {
        if (fs.isEmpty()) return
        hoyoQuiere = true
        hoyoX = if (agujero) ancho / 2 else cl(x, 60f, ancho - 60)
        hoyoY = alto - margenAbajo - 104
        orbita = null
        todos.forEach { it.junto = -1 }
        fs.forEachIndexed { i, f -> f.fijo = null; f.junto = i }
        trago = Trago(fs, min(40f, 500f / fs.size), ahora + espera, atan2(y - hoyoY, x - hoyoX), hypot(x - hoyoX, y - hoyoY))
        recontar()
        anfitrion.vibrar(.4f + peso(fs) * .6f)
        despertar()
        anfitrion.cambio()
    }

    private fun mandar(fs: List<Punto>, d: Destino, g: Grupo?, p: Punto?, copia: Boolean) {
        soltar()
        fs.forEach { it.fijo = null; if (!copia && !d.esPc) { it.yendo = g; it.yendoPunto = p; it.yendoHasta = ahora + 4000 } }
        fs[0].llega = ahora + 420
        anfitrion.vibrar(.3f + peso(fs) * .5f)
        dejar()
        if (g != null) onda(pantX(g.x), pantY(g.y), .8f)
        anfitrion.mandar(fs, d, copia)
    }

    /** Nadie se mueve al final: los puntos vuelven a su sitio. */
    fun quedarse() { todos.forEach { it.yendo = null; it.yendoPunto = null }; despertar() }

    /** Enseña un gesto con un dedo fantasma. */
    fun mostrar(gesto: String) { if (!calma) { muestra = gesto to ahora; despertar() } }

    // --- Dedos ---
    private class Dedo(var x: Float, var y: Float, val x0: Float, val y0: Float, val t: Long)
    private enum class Que { NADA, TOQUE, ORBITA, LAZO, MUEVE, PELLIZCO, JUNTA, DOS, BOLSILLO }
    private class Gesto(var que: Que, val x: Float, val y: Float, val t: Long, val id: Long) {
        var cx = 0f; var cy = 0f
        var ux = x; var uy = y; var ut = 0L; var vx = 0f; var vy = 0f
        var f: Punto? = null
        var d0 = 0f; var a0 = 0f; var z0 = 1f; var mx = 0f; var my = 0f
        var sep = -1f
        var alFondo = false
    }
    private val dedos = LinkedHashMap<Long, Dedo>()
    private var g: Gesto? = null
    private var dosDesde = 0L
    private var dosQuietos = false

    private fun distancia(): Float = dedos.values.toList().let { if (it.size < 2) 1f else hypot(it[0].x - it[1].x, it[0].y - it[1].y) }
    private fun angulo(): Float = dedos.values.toList().let { if (it.size < 2) 0f else atan2(it[1].y - it[0].y, it[1].x - it[0].x) }

    private fun visible(p: Punto): Boolean {
        if (iman != null) return p.iman >= 0
        val g = p.grupo ?: return false
        return if (camino.size > 1) g === abierto else g in grupos || g === abierto
    }

    private fun cerca(x: Float, y: Float, maximo: Float, salvo: Collection<Punto> = emptyList()): Punto? {
        var m: Punto? = null
        var d = maximo
        val h = iman
        for (f in todos) {
            if (!visible(f) || f in salvo) continue
            if (h == null && camZ > 1.7f && abierto != null && f.grupo !== abierto && f.fijo == null) continue
            if (f.cara > .5f && despejado(f) < .3f) continue
            val dx = f.sx - x
            val q = if (h != null && h.size < 8 && x > f.sx) abs(f.sy - y) else hypot(dx, f.sy - y)
            if (q < d) { d = q; m = f }
        }
        return m
    }

    /** Mientras el campo duerme no pasan cuadros: la hora la trae el propio toque, en el mismo reloj que los cuadros. */
    private fun ponerEnHora(milis: Long) { if (milis > 0 && origen >= 0) ahora = max(ahora, milis - origen) }

    /** [milis]: cuándo se tocó. 0 si no se sabe. */
    fun pulsa(id: Long, x: Float, y: Float, milis: Long = 0) {
        ponerEnHora(milis)
        dedos[id] = Dedo(x, y, x, y, ahora)
        despertar()
        if (dedos.size == 2) { dosDesde = ahora; dosQuietos = ahora - dedos.values.first().t < 220 } else if (dedos.size > 2) dosQuietos = false
        if (arrancando) { arrancaT = -100_000; return }
        if (archivo != null) {
            g = if (dedos.size == 2) Gesto(Que.DOS, x, y, ahora, id).also { it.d0 = distancia(); it.a0 = angulo() } else Gesto(if (dedos.size < 2) Que.TOQUE else Que.NADA, x, y, ahora, id).also { it.alFondo = true }
            return
        }
        if (trago != null) return
        if (orbita != null) {
            val s = g
            if (s?.que == Que.ORBITA) { if (dedos.size == 2) s.sep = distancia(); return }
            g = Gesto(Que.ORBITA, x, y, ahora, id)
            arrastrar(x, y)
            return
        }
        if (dedos.size == 1) {
            val s = Gesto(Que.TOQUE, x, y, ahora, id).also { it.cx = camX; it.cy = camY }
            g = s
            onda(x, y, .6f)
            if (enBolsillo.isNotEmpty() && hypot(x - bolsilloX, y - bolsilloY) < 34) { s.que = Que.BOLSILLO; return }
            carga = 0
            cerca(x, y, if (iman != null || camZ > 1.7f) 30f else 20f)?.let { s.f = it; carga = ahora }
        } else if (dedos.size == 2) {
            carga = 0
            lazo = null
            if (elegidos.size > 1 && camZ < max(4f, max(irZ, SEPARADOS / (abierto?.paso ?: 99f)) * 1.1f)) g = Gesto(Que.JUNTA, x, y, ahora, id).also { it.d0 = distancia() }
            else if (iman == null) {
                val l = dedos.values.toList()
                g = Gesto(Que.PELLIZCO, x, y, ahora, id).also {
                    it.d0 = distancia(); it.z0 = camZ
                    it.mx = mundX((l[0].x + l[1].x) / 2); it.my = mundY((l[0].y + l[1].y) / 2)
                }
                libre = true
            } else g = Gesto(Que.NADA, x, y, ahora, id)
        }
    }

    /** La pulsación larga se mira en cada cuadro. */
    private fun mirarCarga() {
        val s = g ?: return
        val f = s.f ?: return
        if (carga == 0L || ahora - carga < 430 || s.que != Que.TOQUE || dedos.size != 1) return
        carga = 0
        val q = if (f in elegidos) listOf(f) + elegidos.filter { it !== f } else listOf(f)
        orbitar(q, s.ux, s.uy)
        g = Gesto(Que.ORBITA, s.x, s.y, ahora, s.id).also { it.ux = s.ux; it.uy = s.uy }
    }

    private fun arrastrar(x: Float, y: Float) {
        val o = orbita ?: return
        o.f.px = x
        o.f.py = y
        var s = -1
        var m = 62f
        o.destinos.forEachIndexed { i, q ->
            val e = hypot(q.x - x, q.y - y) * if (q.destino == null) 1.4f else 1f
            if (e < m) { m = e; s = i }
        }
        // Justo encima de otro archivo, y con el destino algo apartado, se quiere ese archivo.
        if (s >= 0 && m > 18 && !o.deFuera && (camZ > 1.7f || iman != null) && hypot(x - (g?.x ?: x), y - (g?.y ?: y)) > 58 && cerca(x, y, 10f, o.fs) != null) s = -1
        val z = if (s < 0) zonaDe(o, x, y) else null
        if (z != o.zona) { o.zona = z; if (z != null) anfitrion.vibrar(.35f) }
        val h = s < 0 && z == null && enHoyo(x, y)
        if (h != o.hoyo) { o.hoyo = h; if (h) anfitrion.vibrar(.3f + peso(o.fs) * .7f, 2) }
        o.grupo = null
        var p: Punto? = null
        val lejos = hypot(x - (g?.x ?: x), y - (g?.y ?: y)) > 58
        if (s < 0 && !h && z == null && lejos && !o.deFuera) {
            if (camZ < 1.3f && iman == null) o.grupo = grupos.firstOrNull { it.clase != Clase.PAPELERA && hypot(pantX(it.x) - x, pantY(it.y) - y) < it.radio }
            else if (camZ > 1.7f || iman != null) p = cerca(x, y, 26f, o.fs)
        }
        if (p !== o.punto) { o.punto = p; o.puntoDesde = ahora; o.choca = false; if (p?.esCarpeta == true) anfitrion.vibrar(.2f) }
        if (s != o.sel) {
            o.sel = s
            o.desde = ahora
            o.copia = o.fija
            if (s >= 0) anfitrion.vibrar(.2f)
        }
    }

    private fun abrirSuelto() {
        val f = orbita?.f ?: return
        f.x = mundX(f.px); f.y = mundY(f.py); f.vx = 0f; f.vy = 0f
        g = Gesto(Que.NADA, 0f, 0f, ahora, -1)
        soltar()
        abrir(f)
    }

    fun mueve(id: Long, x: Float, y: Float, milis: Long = 0) {
        ponerEnHora(milis)
        val d = dedos[id] ?: return
        d.x = x
        d.y = y
        if (hypot(x - d.x0, y - d.y0) > 14) dosQuietos = false
        despertar()
        val s = g ?: return
        if (s.que == Que.ORBITA && s.sep >= 0) {
            if (dedos.size > 1) {
                separa = cl((distancia() - s.sep) / 80)
                if (separa >= 1) return abrirSuelto()
            }
            if (id != s.id) return
        }
        if (s.que != Que.PELLIZCO && id == s.id) {
            val dt = max(ahora - s.ut, 1L).toFloat()
            if (s.ut > 0 && ahora > s.ut) { s.vx = mix(s.vx, (x - s.ux) / dt, .6f); s.vy = mix(s.vy, (y - s.uy) / dt, .6f) }
            if (ahora > s.ut) { s.ux = x; s.uy = y; s.ut = ahora }
        }
        when (s.que) {
            Que.ORBITA -> arrastrar(x, y)
            Que.BOLSILLO -> if (hypot(x - s.x, y - s.y) > 9) {
                orbitar(puntosDe(enBolsillo), x, y)
                g = Gesto(Que.ORBITA, s.x, s.y, ahora, s.id)
            }
            Que.JUNTA -> if (dedos.size > 1) aprieta = cl(1.15f - distancia() / s.d0, 0f, .6f) / .6f
            Que.DOS -> if (dedos.size > 1) {
                val f = archivo ?: return
                val w = angulo() - s.a0
                gira = atan2(sin(w), cos(w))
                escala = cl(distancia() / s.d0, .4f, 1.8f)
                when {
                    f.enPapelera -> if (escala < .55f) { s.que = Que.NADA; cerrar() }
                    abs(gira) > 1.25f -> { s.que = Que.NADA; anfitrion.vibrar(.6f, 2); anfitrion.cifrar(f) }
                    escala < .55f -> { s.que = Que.NADA; cerrar() }
                    escala > 1.6f && f.e.tipo == Tipo.COMPRIMIDO -> { s.que = Que.NADA; onda(ancho / 2, centroImagen, 1.8f); archivo = null; anfitrion.extraer(f); anfitrion.cambio() }
                }
            }
            Que.PELLIZCO -> if (dedos.size > 1 && !dosQuietos) {
                val l = dedos.values.toList()
                camZ = cl(s.z0 * distancia() / s.d0, .75f, max(14f, abierto?.let { fino(it) * 1.9f } ?: 0f))
                camX = s.mx - ((l[0].x + l[1].x) / 2 - cx) / camZ
                camY = s.my - ((l[0].y + l[1].y) / 2 - cy) / camZ
            }
            Que.TOQUE -> if (hypot(x - s.x, y - s.y) > 9) {
                carga = 0
                if (s.alFondo) { s.que = Que.NADA; return }
                val c = abierto
                // Si no cabe todo, el dedo lo recorre; al alejarse hasta que quepa, vuelve a rodear.
                val cabeTodo = iman?.let { correIman(it) <= 0 } ?: (c == null || (cabe(c) && camZ < max(fino(c), 1.75f) * 1.08f))
                val conLazo = s.x > 14 && s.x < ancho - 14 && cabeTodo
                s.que = if (conLazo) Que.LAZO else Que.MUEVE
                if (iman != null) { s.cx = imX; s.cy = imY }
                if (conLazo) lazo = arrayListOf(floatArrayOf(s.x, s.y), floatArrayOf(x, y)) else if (iman == null) libre = true
            }
            Que.LAZO -> lazo?.add(floatArrayOf(x, y))
            Que.MUEVE -> iman?.let { h ->
                val m = correIman(h)
                imX = cl(s.cx + x - s.x, -m, m); imY = cl(s.cy + y - s.y, -m, m)
            } ?: run { camX = s.cx - (x - s.x) / camZ; camY = s.cy - (y - s.y) / camZ }
            Que.NADA -> {}
        }
    }

    fun levanta(id: Long, x: Float, y: Float, cancelado: Boolean = false, milis: Long = 0) {
        ponerEnHora(milis)
        val dedo = dedos.remove(id)
        carga = 0
        despertar()
        val s = g ?: return
        val dedosQuedan = dedos.isNotEmpty()
        // Dos dedos a la vez y quietos: deshacer.
        if (dosQuietos && s.que != Que.ORBITA && ahora - dosDesde < 320) {
            if (!dedosQuedan) {
                dosQuietos = false
                g = null
                aprieta = 0f
                asentar()
                if (!cancelado) { onda(x, y, 1.4f, true); anfitrion.deshacer() }
            }
            return
        }
        when (s.que) {
            Que.NADA -> { if (!dedosQuedan) g = null; return }
            Que.ORBITA -> {
                if (s.id != id) { s.sep = -1f; separa = 0f; return }
                // Con el teléfono atascado, un toque corto puede parecer largo. El propio toque sabe cuánto duró.
                if (!cancelado && milis > 0 && dedo != null && milis - origen - dedo.t < 380 && hypot(x - dedo.x0, y - dedo.y0) < 14 && orbita?.conBoton == false && s.t > dedo.t) {
                    g = null
                    soltar()
                    return alTocar(x, y)
                }
                // El dedo puede haber avanzado desde el último movimiento que llegó.
                if (!cancelado) arrastrar(x, y)
            }
            Que.PELLIZCO -> { g = if (dedosQuedan) Gesto(Que.NADA, x, y, ahora, -1) else null; asentar(); return }
            Que.DOS -> { g = if (dedosQuedan) Gesto(Que.NADA, x, y, ahora, -1) else null; return }
            Que.JUNTA -> {
                g = if (dedosQuedan) Gesto(Que.NADA, x, y, ahora, -1) else null
                if (aprieta >= 1 && !cancelado) anfitrion.comprimir(elegidos.toList()) else aprieta = 0f
                return
            }
            else -> if (dedosQuedan) return
        }
        g = null
        if (cancelado) {
            lazo = null
            aprieta = 0f
            if (orbita != null) soltar() else if (s.que == Que.MUEVE) asentar()
            return
        }
        when (s.que) {
            Que.ORBITA -> alSoltar(s, x, y)
            Que.BOLSILLO -> anfitrion.tocarBolsillo()
            Que.LAZO -> acabarLazo()
            Que.MUEVE -> if (iman != null) { if (ahora - s.ut < 60) correIman(iman!!).let { m -> imX = cl(imX + s.vx * 130, -m, m); imY = cl(imY + s.vy * 130, -m, m) } } else {
                if (ahora - s.ut < 60) { camX -= s.vx * 90 / camZ; camY -= s.vy * 90 / camZ }
                asentar()
            }
            else -> alTocar(x, y)
        }
    }

    private fun alSoltar(s: Gesto, x: Float, y: Float) {
        val o = orbita ?: return
        var i = o.sel
        val v = if (ahora - s.ut < 90) hypot(s.vx, s.vy) else 0f
        val lejos = hypot(x - s.x, y - s.y) > 58
        // Se puede lanzar: hacia el muro, hacia una esquina, hacia arriba o hacia una carpeta.
        if (i < 0 && !o.hoyo && o.zona == null && v > .6f) {
            val a = atan2(s.vy, s.vx)
            fun desvio(px: Float, py: Float) = (atan2(py - y, px - x) - a).let { abs(atan2(sin(it), cos(it))) }
            val blancos = ArrayList<Pair<Float, () -> Unit>>()
            blancos += desvio(hoyoX, hoyoY) - .5f to { o.hoyo = true }
            if (!o.deFuera) {
                blancos += desvio(ANCHO_BOLSILLO / 2, alto - margenAbajo - 70) - .22f to { o.zona = Zona.BOLSILLO }
                blancos += min(desvio(30f, margenArriba + 40), desvio(ancho - 30, margenArriba + 40)) - .2f to { o.zona = Zona.ESTRELLA }
                blancos += desvio(ancho / 2, margenArriba) - .3f to { o.zona = Zona.COMPARTIR }
            }
            o.destinos.forEachIndexed { j, q -> if (q.destino != null) blancos += desvio(q.x, q.y) - .7f to { i = j } }
            blancos.filter { it.first < 0 }.minByOrNull { it.first }?.second?.invoke()
        }
        val fs = o.fs
        val z = o.zona
        val p = o.punto
        when {
            i >= 0 -> {
                val q = o.destinos[i]
                fs.forEach { it.vx = s.vx * 900 / camZ; it.vy = s.vy * 900 / camZ }
                if (q.destino == null) { soltar(); anfitrion.alBolsillo(fs) } else mandar(fs, q.destino, q.grupo, null, o.copia)
            }
            o.hoyo -> tragar(fs, x, y)
            z != null -> {
                fs.forEach { it.x = mundX(x); it.y = mundY(y); it.vx = 0f; it.vy = 0f }
                soltar()
                dejar()
                when (z) {
                    Zona.BOLSILLO -> { onda(ANCHO_BOLSILLO / 2, alto - 60, 1.1f, true); anfitrion.alBolsillo(fs) }
                    Zona.ESTRELLA -> { onda(if (x < ancho / 2) 30f else ancho - 30, margenArriba + 40, 1.3f); anfitrion.fijar(fs) }
                    Zona.COMPARTIR -> { onda(ancho / 2, 0f, 1.8f); anfitrion.compartir(fs) }
                }
            }
            p != null && p.esCarpeta -> mandar(fs, Destino(p.e.ruta, p.e.nombre, false), null, p, o.copia)
            p != null && o.choca && fs.size == 1 && !fs[0].esCarpeta -> {
                fs[0].x = mundX(x); fs[0].y = mundY(y); fs[0].vx = 0f; fs[0].vy = 0f
                soltar()
                onda(p.sx, p.sy, 1.8f)
                anfitrion.vibrar(.5f + peso(fs) * .5f, 2)
                anfitrion.comparar(fs[0], p)
            }
            lejos && iman == null -> {
                val aqui = abierto
                val c = o.grupo ?: aqui?.takeIf { it.clase == Clase.CARPETA && fs.any { f -> f.e.ruta.substringBeforeLast('/') != it.clave } }
                if (c != null && fs.any { it.grupo !== c }) return mandar(fs, Destino(c.clave, c.nombre, c.clase == Clase.PC), c, null, o.copia)
                val f = o.f
                f.x = mundX(x); f.y = mundY(y); f.vx = 0f; f.vy = 0f
                soltar()
                val m = f.grupo ?: return
                if (fs.size == 1) {
                    val wx = mundX(cl(x, 20f, ancho - 20))
                    val wy = mundY(cl(y, arriba, alto - abajo))
                    f.fijo = if (hypot(m.x - wx, m.y - wy) < m.paso * sqrt(f.i + 1f) * .6f) null else floatArrayOf(wx, wy)
                    onda(x, y, .9f)
                    anfitrion.vibrar(.2f + peso(fs) * .6f)
                }
            }
            lejos -> soltar()
            ahora - s.t < 300 && ahora - o.t > 500 -> soltar()
            else -> { o.f.px = o.x; o.f.py = o.y }
        }
    }

    /** Lo mismo que tocar ese punto con el dedo. */
    fun tocar(f: Punto) = if (eligiendo) alternar(f) else abrir(f)

    /** Los puntos que se pueden tocar ahora mismo, para quien usa un lector de pantalla. */
    fun aLaVista(): List<Punto> = if (archivo != null || lista || llevando || (abierto == null && iman == null)) emptyList()
    else todos.filter { visible(it) && (iman != null || it.grupo === abierto) && it.sx in 0f..ancho && it.sy in arriba - 10..alto - abajo + 30 && (it.cara < .5f || despejado(it) > .5f) }.take(60)

    private fun alTocar(x: Float, y: Float) {
        if (archivo != null) {
            if (abs(x - ancho / 2) > lado / 2 || abs(y - centroImagen) > lado / 2) cerrar() else archivo?.let(anfitrion::ver)
            return
        }
        if (iman != null || camZ > 1.7f) {
            cerca(x, y, 34f)?.let(::tocar)
            return
        }
        todos.firstOrNull { it.fijo != null && visible(it) && hypot(it.sx - x, it.sy - y) < 26 }?.let { return tocar(it) }
        val c = grupos.minByOrNull { hypot(pantX(it.x) - x, pantY(it.y) - y) } ?: return
        if (hypot(pantX(c.x) - x, pantY(c.y) - y) < c.radio + 34) anfitrionAbre(c)
    }

    /** La app decide qué hacer al tocar un grupo: un PC se abre en su propia pantalla. */
    var alTocarGrupo: (Grupo) -> Unit = ::abrir
    private fun anfitrionAbre(g: Grupo) = alTocarGrupo(g)

    private fun acabarLazo() {
        val p = lazo ?: return
        lazo = null
        var largo = 0f
        for (i in 1 until p.size) largo += hypot(p[i][0] - p[i - 1][0], p[i][1] - p[i - 1][1])
        val a = p.first()
        val b = p.last()
        if (largo < 70 || hypot(a[0] - b[0], a[1] - b[1]) > largo * .45f) return
        val x0 = p.minOf { it[0] }; val x1 = p.maxOf { it[0] }
        val y0 = p.minOf { it[1] }; val y1 = p.maxOf { it[1] }
        val l = todos.filter { f -> visible(f) && (abierto == null || iman != null || f.grupo === abierto) && (abierto != null || iman != null || f.grupo?.clase != Clase.PAPELERA) && dentro(p, f.sx, f.sy) }
        when {
            l.isNotEmpty() -> elegir(l)
            iman == null && !eligiendo && abierto?.clase != Clase.PAPELERA && min(x1 - x0, y1 - y0) > 34 -> {
                onda((x0 + x1) / 2, (y0 + y1) / 2, 1.2f)
                anfitrion.crearCarpeta()
            }
        }
    }

    private fun asentar() {
        if (iman != null || archivo != null) return
        if (camZ < 1.45f) {
            val habia = camino.isNotEmpty()
            camino.clear()
            recontar()
            inicio()
            if (habia) anfitrion.cambio()
            return
        }
        val c = if (camino.size > 1) camino.last() else grupos.filter { it.clase != Clase.PC }.minByOrNull { hypot(it.x - camX, it.y - camY) - if (it === abierto) radioDe(it) else 0f } ?: return
        if (c !== abierto) { anfitrionAbre(c); return }
        val r = radioDe(c)
        irZ = cl(camZ, 1.8f, max(12f, fino(c) * 1.6f))
        val ex = max(0f, r - ancho * .4f / irZ)
        val ey = max(0f, r - (alto - arriba - abajo) * .4f / irZ)
        irX = cl(camX, c.x - ex, c.x + ex)
        irY = cl(camY, c.y - ey, c.y + ey)
        libre = false
    }

    // --- Dibujo ---
    private lateinit var l: Lienzo
    private fun bola(x: Float, y: Float, r: Float, color: Int, a: Float) { if (a > .004f && r > 0) l.circulo(x, y, r, conAlfa(color, a)) }

    private class Cubo(var color: Int) { var xy = FloatArray(512); var n = 0; var lado = 0f }
    private val cubos = HashMap<Long, Cubo>()

    /** La trama de fondo, que responde al dedo y a las ondas. */
    private fun malla() {
        cubos.values.forEach { it.n = 0 }
        if (cubos.size > 900) cubos.clear()
        ondas.removeAll { ahora - it.t > 1500 }
        val d = dedos.values.firstOrNull()
        val k = if (archivo != null || lista) .6f else 1f
        val nOndas = ondas.size
        var y = PASO_MALLA / 2
        while (y < alto) {
            var x = (ancho % PASO_MALLA) / 2
            while (x <= ancho) {
                var px = x
                var py = y
                var b = 0f
                var wm = 0f
                var wq = 0f
                var oy = 0f
                val q0 = te(x, y)
                for (i in 0 until nOndas) {
                    val o = ondas[i]
                    val e = (ahora - o.t) / 1000f
                    val dis = hypot(x - o.x, y - o.y)
                    val fr = if (o.dentro) (1 - e * 1.7f) * 420 else e * 430
                    val q = (dis - fr) / 34
                    if (q > -3 && q < 3 && fr > 0) {
                        val w = exp(-q * q) * o.f * if (o.dentro) cl(e * 2) else cl(1 - e / 1.4f)
                        b += w * if (q0.roto || q0.aurora) 1.5f else 1f
                        if (w > wm) { wm = w; wq = q; oy = o.y }
                        if (dis > 1) { px += (x - o.x) / dis * w * 4; py += (y - o.y) / dis * w * 4 }
                    }
                }
                if (d != null) {
                    val dis = hypot(x - d.x, y - d.y) + .1f
                    if (dis < 260) {
                        val w = exp(-dis * dis / 5000)
                        px += (x - d.x) / dis * w * 8
                        py += (y - d.y) / dis * w * 8
                        b += w * .5f
                    }
                }
                if (hoyoAbre > 0) {
                    val dis = hypot(x - hoyoX, y - hoyoY) + 1
                    val w = hoyoAbre * exp(-dis / 120) * if (agujero) 1f else .35f
                    px -= (x - hoyoX) / dis * min(dis * .7f, 46f) * w
                    py -= (y - hoyoY) / dis * min(dis * .7f, 46f) * w
                    b += w * .5f
                }
                var al = q0.base
                if (q0.roto) {
                    val fr = (y / 45).toInt().toFloat()
                    val z = azar(fr, (fluido * 3).toInt().toFloat())
                    px += (z - .5f) * wm * 46
                    if (z > .93f) px += (azar(fr, fluido.toInt().toFloat()) - .5f) * 14
                }
                if (q0.aurora) {
                    val n = .5f + .5f * sin(x * .011f + fluido * .9f + sin(y * .013f - fluido * .6f) * 1.7f)
                    al += n * n * .34f
                    b += n * n * .16f
                }
                val color = q0.malla(x, y, fluido, wm, wq, oy)
                val ni = min(4, (b * 4).toInt())
                val tam = (min(b, 1.2f) * 5).toInt()
                val clave = (color.toLong() and 0xFFFFFF) or (ni.toLong() shl 24) or (tam.toLong() shl 28) or ((al * 20).toLong() shl 32)
                val c = cubos.getOrPut(clave) { Cubo(0) }
                if (c.n == 0) { c.color = conAlfa(color, (al + ni * .13f) * k); c.lado = (.8f + tam / 5f * 1.1f) * 2 }
                if (c.n + 2 > c.xy.size) c.xy = c.xy.copyOf(c.xy.size * 2)
                c.xy[c.n++] = px
                c.xy[c.n++] = py
                x += PASO_MALLA
            }
            y += PASO_MALLA
        }
        cubos.values.forEach { if (it.n > 0) l.cuadros(it.xy, it.n, it.lado, it.color) }
    }

    private fun icono(cual: String, x: Float, y: Float, p: Float, r: Float, al: Float, ix: Float = 0f, iy: Float = 0f, im: Float = 0f) {
        for (o in trazo(cual).puntos) {
            var px = x + o.first * p
            var py = y + o.second * p
            if (im > 0) {
                val d = hypot(ix - px, iy - py) + 1
                val w = im * 9 * exp(-d / 46)
                px += (ix - px) / d * w
                py += (iy - py) / d * w
            }
            val q = te(px, py)
            bola(px, py, r, if (o.third) q.vivo(fluido) else q.ico(px, py, fluido), al)
        }
    }

    /** Las miniaturas se apagan antes de meterse debajo del título o de la búsqueda, para que los dos se lean. */
    private fun despejado(f: Punto) = min(cl((f.sy - f.r - (arriba - 42)) / 26), cl((alto - abajo + 32 - f.sy - f.r) / 26))

    /** Un archivo: un punto de lejos, y de cerca su miniatura o su icono. */
    private fun pintarCara(f: Punto, q: TemaCampo, color: Int, al: Float, dx: Float = 0f, dy: Float = 0f) {
        val x = f.sx + dx
        val y = f.sy + dy
        bola(x, y, f.r, color, al * (1 - f.cara))
        if (f.cara < .02f || f.r < 1) return
        if (f.esCarpeta) { l.ficha(x, y, f.r, conAlfa(q.pieza, al)); icono("carpeta", x, y, f.r * .13f, f.r * .055f, al) }
        else l.cara(f, x, y, f.r, al * f.cara, color, q.vivo(fluido), q.pieza)
    }

    private fun circuloA(x: Float, y: Float, r: Float, a: Float) {
        val c = t.ac(fluido)
        if (l.pieza("circulo", x, y, r * 2, version, conAlfa(c, a))) return
        val n = (r * .75f).toInt().coerceIn(12, 64)
        for (i in 0 until n) bola(x + cos(i * TAU / n) * r, y + sin(i * TAU / n) * r, 1f, c, a)
    }

    private fun corto(s: String, n: Int) = if (s.length > n) s.take(n - 1) + "…" else s

    /** Pinta un cuadro. Devuelve false cuando ya no queda nada en movimiento, para no gastar batería. */
    fun cuadro(lienzo: Lienzo, milis: Long): Boolean {
        l = lienzo
        if (origen < 0) { origen = milis - 1000 }
        ahora = max(ahora, milis - origen)
        if (ultimo == 0L) { ultimo = ahora - 16; if (actividad == 0L || !vivo) actividad = ahora }
        val dt = cl((ahora - ultimo) / 1000f, 0f, 1 / 30f)
        ultimo = ahora
        if (dedos.isNotEmpty()) actividad = ahora
        val quieto = (ahora - actividad) / 1000f
        val seg = ahora / 1000f
        version = if (calma) 0 else (ahora / 170).toInt()
        if (ancho <= 0) return true
        mirarCarga()
        if (!libre) {
            val q = if (calma) 1f else 1 - exp(-dt * 7.5f)
            camX = mix(camX, irX, q)
            camY = mix(camY, irY, q)
            camZ = exp(mix(ln(camZ), ln(irZ), q))
        }
        if (cambioT > 0) { frente = (ahora - cambioT) * 1.25f; if (frente > 2000) { cambioT = 0; frente = 1e9f } }
        fluido += if (calma) 0f else dt * cl((12 - quieto) / 3)
        val ei = if (arrancando) (ahora - arrancaT) / 1000f else 9f
        if (arrancando && ei > 1.9f) { arrancando = false; onda(cx, cy, 1.5f); anfitrion.cambio() }

        l.cuadro(0f, 0f, ancho, alto, (if (cambioT > 0) tv else t).fondo or (0xFF shl 24))
        if (cambioT > 0) l.circulo(ancho - 90, margenArriba + 40, frente, t.fondo or (0xFF shl 24))
        malla()

        val llevados = ArrayList<Punto>()
        val f0 = archivo
        abre = if (calma) (if (f0 != null) 1f else 0f) else cl(abre + if (f0 != null) dt / .75f else -dt / .4f)
        val k = abre
        if (camino.isEmpty() && !calma) grupos.forEach { it.giro += .05f * cl((12 - quieto) / 3) * dt * it.sentido }
        val z = camZ
        val zr = z.pow(.72f)
        val h = iman
        val col = h != null && h.size < 8
        val sh = if (h != null && !col) separacion(h.size) else 0f
        val gx = if (abierto != null || h != null) camX else cx
        val gy = if (abierto != null || h != null) camY else cy
        if (g?.que != Que.DOS && g?.que != Que.NADA) { gira = mix(gira, 0f, .16f); escala = mix(escala, 1f, .16f) }
        orbita?.let { o ->
            if (o.sel >= 0 && !o.copia && !o.deFuera && o.destinos[o.sel].destino != null && ahora - o.desde > 800 && dedos.isNotEmpty()) { o.copia = true; anfitrion.vibrar(.5f, 2) }
            val p = o.punto
            if (p != null && !o.choca && !p.esCarpeta && o.fs.size == 1 && !o.f.esCarpeta && ahora - o.puntoDesde > 280) { o.choca = true; anfitrion.vibrar(.45f) }
        }
        val apaga = (1 - k * .9f) * if (orbita != null) .22f else if (trago != null) .5f else 1f
        val solo = abierto?.takeIf { it.puntos.size > 60 || camino.size > 1 }
        val lejania = cl((z - 1.2f) / .8f)
        // Con los puntos lo bastante separados, cada uno enseña su cara.
        val entre = (abierto?.paso ?: 0f) * z
        val letreros = ArrayList<Punto>()
        val u = (ancho - 40) / 48
        val marea = dia
        val peso = orbita?.let { peso(it.fs) } ?: 0f

        for (f in todos) {
            val c = f.grupo
            val mio = orbita != null && f.junto >= 0
            val tr = trago
            val traga = if (tr != null && f.junto >= 0 && tr.fs.getOrNull(f.junto) === f) cl((ahora - tr.t - f.junto * tr.cada) / 560) else -1f
            var x: Float
            var y: Float
            var r: Float
            var a: Float
            var enPantalla = false
            val rec = exp(-max(0f, (System.currentTimeMillis() - f.e.fecha) / 86_400_000f) / 70)
            val base = if (f.esCarpeta) min((c?.paso ?: 6f) * .72f, 7f) else cl(f.tamano, 1.5f, max((c?.paso ?: 9f) * .86f, 1.6f))
            r = base * zr
            val plena = 21 + f.tamano * .6f // lo que pesa más también se ve algo mayor
            var cara = 0f
            if (c != null) {
                val pap = c.clase == Clase.PAPELERA
                a = if (pap) mix(.22f, .5f + .5f * rec, cl(paso * 2 - 1)) else if (f.esCarpeta) 1f else .34f + .66f * rec
                val an = f.i * ORO + c.giro
                val rad = c.paso * sqrt(f.i + .5f)
                x = c.x + cos(an) * rad
                y = c.y + sin(an) * rad
                // Con muchos puntos, o en una carpeta de dentro, los demás grupos se apartan.
                if (solo != null && c !== solo) a *= if (camino.size > 1 && c === camino[0]) 0f else 1 - lejania
                if (c !== abierto && c in camino && c !== camino[0]) a = 0f
                if (f.i >= CAP_INICIO && c !== abierto) a = 0f
                if (f.i >= CAP_INICIO && camino.isNotEmpty()) a *= lejania
                if (c === abierto && h == null) {
                    cara = cl((entre - 17) / 9) * cl((z - 1.45f) / .5f)
                    r = mix(r, min(entre * .47f, plena), cara)
                    if (!pap) a = mix(a, 1f, cara) else a = mix(a, max(a, .75f), cara)
                }
            } else { x = f.x; y = f.y; a = if (h != null || mio) 1f else 0f }
            if (arrancando) {
                val p = LETRERO[(f.id * 37) % LETRERO.size]
                cara = 0f; x = cx + p[0] * u; y = cy + p[1] * u; r = u * .4f; a = cl(ei * 1.6f - p[0] / 60); enPantalla = true
            } else if (lista) {
                a = 0f
                cara = 0f
                if (!f.lx.isNaN()) { x = f.lx; y = f.ly; enPantalla = true; r = 1.3f; a = if (ahora - listaDesde < 560) 1f else 0f }
            } else if (h != null) {
                cara = 0f
                if (f.iman >= 0) {
                    a = 1f
                    if (ahora > f.vuela) {
                        enPantalla = true
                        cara = 1f
                        if (col) { x = 48f; y = cy + (f.iman - (h.size - 1) / 2f) * min(66f, (alto - arriba - abajo) / h.size); r = min(plena, (alto - arriba - abajo) / h.size * .44f) }
                        else {
                            val q = f.iman + 1.3f
                            val an = f.iman * ORO
                            x = cx + imX + cos(an) * sh * sqrt(q); y = cy + imY + sin(an) * sh * sqrt(q); r = min(plena, sh * .47f)
                        }
                    } else r = base * 1.5f
                } else { a *= .16f; x += (x - cx) * .14f; y += (y - cy) * .1f }
            } else if (f.yendo != null || f.yendoPunto != null) {
                val d = f.yendo
                val p = f.yendoPunto
                if (ahora > f.yendoHasta) { f.yendo = null; f.yendoPunto = null }
                else if (d != null) { x = d.x; y = d.y } else if (p != null) { x = p.x; y = p.y; r *= .4f }
            } else f.fijo?.let { if (c === abierto || camino.isEmpty()) { x = it[0]; y = it[1]; a = max(a, .999f); if (camino.isEmpty()) { r = plena * .8f; cara = 1f } } }
            if (marea != null && !mio && f.iman < 0 && !f.esCarpeta && !lista && !arrancando) {
                if (f.e.fecha in marea) { a = 1f; r *= mix(1.45f + .15f * sin(seg * 4 + f.id), 1.06f, cara) } else a *= .16f
            }
            if (f.enPapelera && paso > .5f && !enPantalla && !calma) { val v = azar(f.id.toFloat(), (fluido * 1.5f).toInt().toFloat()); if (v > .8f) x += (v - .9f) * mix(110f, 16f, cara) / z }
            if (enPantalla) { x = mundX(x); y = mundY(y) }
            if (aprieta > 0 && f in elegidos) { val q = aprieta * aprieta; x = mix(x, gx, q); y = mix(y, gy, q); r = mix(r, 7f, q) }
            if (mio) {
                val o = orbita!!
                val n = o.fs.size
                val q = min(10f, 62 / sqrt(n.toFloat())) * sqrt(f.junto.toFloat())
                val an = f.junto * ORO + seg * .8f
                x = mundX(o.f.px + cos(an) * q); y = mundY(o.f.py + sin(an) * q); r = if (n > 1) 14f else 21 + peso * 5 + separa * 46; a = 1f; cara = 1f
            }
            if (traga >= 0) {
                val e = if (calma) 1f else traga * traga * traga
                val an = tr!!.a + e * 7
                val d = tr.d * (1 - e)
                f.x = mundX(hoyoX + cos(an) * d); f.y = mundY(hoyoY + sin(an) * d); f.vx = 0f; f.vy = 0f; f.r = 21 * (1 - e); f.a = 1f
            } else if (calma) {
                f.x = x; f.y = y; f.r = r; f.a = a; f.cara = cara
            } else {
                // Lo pesado va más despacio detrás del dedo y tarda más en frenar.
                val ri = if (mio) mix(420f, 75f, peso) else if (arrancando) 60 + f.rigidez * .5f else f.rigidez
                val am = 2 * sqrt(ri) * if (mio) .9f else .74f
                f.vx += ((x - f.x) * ri - f.vx * am) * dt
                f.vy += ((y - f.y) * ri - f.vy * am) * dt
                f.x += f.vx * dt
                f.y += f.vy * dt
                val q = 1 - exp(-dt * 9)
                f.r = mix(f.r, r, q)
                f.a = mix(f.a, a, q)
                f.cara = mix(f.cara, cara, q)
            }
            if (f.llega in 1..ahora) { f.llega = 0; f.yendo?.let { if (!lista) onda(pantX(it.x), pantY(it.y), 1.2f) } }
            f.sx = pantX(f.x)
            f.sy = pantY(f.y)
            if (f.sx < -36 || f.sx > ancho + 36 || f.sy < -36 || f.sy > alto + 36) continue
            if (mio || traga >= 0) { llevados += f; continue }
            val q = te(f.sx, f.sy)
            val el = eligiendo && f in elegidos
            val al = f.a * apaga * (if (f === sale && k > 0) 0f else 1f) * (1 - f.cara * (1 - despejado(f))) * if (eligiendo && elegidos.isNotEmpty() && !el) .5f else 1f
            if (al > .01f) {
                val color = if (marea != null && f.e.fecha in marea && !f.esCarpeta) q.canal("marea", f.sx, f.sy, fluido) else q.archivo(f.tipo, f.i, c?.puntos?.size ?: 1, f.sx, f.sy, fluido)
                if (q.roto) {
                    val v = cl(hypot(f.vx, f.vy) * z / 90, .9f, 9f)
                    if (f.cara > .5f && !f.esCarpeta) {
                        l.ficha(f.sx + v, f.sy, f.r, conAlfa(q.sombraA, al * .6f))
                        l.ficha(f.sx - v, f.sy, f.r, conAlfa(q.sombraB, al * .6f))
                    } else {
                        bola(f.sx + v, f.sy, f.r, q.sombraA, al * .6f)
                        bola(f.sx - v, f.sy, f.r, q.sombraB, al * .6f)
                    }
                }
                if (f.esCarpeta) {
                    // Una carpeta es un punto con otros alrededor.
                    bola(f.sx, f.sy, f.r * .5f, color, al * (1 - f.cara))
                    if (f.cara > .02f) icono("carpeta", f.sx, f.sy, f.r * .13f, f.r * .055f, al * f.cara)
                    val n = 9 + (f.cara * 11).toInt()
                    for (i in 0 until n) { val an = i * TAU / n + (if (calma) 0f else fluido * .5f) + f.id; bola(f.sx + cos(an) * f.r, f.sy + sin(an) * f.r, max(f.r * mix(.13f, .05f, f.cara), .8f), color, al * .9f) }
                } else pintarCara(f, q, color, if (el) apaga else al)
                if (f.e.ruta in estrellas) {
                    val e2 = q.canal("estrella", f.sx, f.sy, fluido)
                    if (f.cara > .5f) {
                        val ex = f.sx + f.r - 2
                        val ey = f.sy - f.r + 2
                        bola(ex, ey, 9.5f, q.fondo, al)
                        for (o in trazo("estrella").puntos) bola(ex + o.first * 1.6f, ey + o.second * 1.6f, .85f, e2, al)
                    } else for (i in 0 until 5) for (j in 1..2) { val an = i * TAU / 5 - TAU / 4; val d = f.r + 1.5f + j * max(f.r * .32f, 2f); bola(f.sx + cos(an) * d, f.sy + sin(an) * d, max(f.r * .2f, 1f) / j, e2, al) }
                }
                if (el) { if (f.cara > .5f && !f.esCarpeta) l.ficha(f.sx, f.sy, f.r + 3.4f, conAlfa(q.ac(fluido), 1f), 2.4f) else l.anillo(f.sx, f.sy, f.r + 3.2f, 1.6f, conAlfa(q.ac(fluido), 1f)) }
            }
            if (!lista && ((c != null && c === abierto && h == null) || (f.iman >= 0 && h != null && ahora > f.vuela + 250) || (h == null && f.fijo != null && camino.isEmpty() && f.cara > .5f))) letreros += f else f.letra = 0f
        }

        // Hueco, y encima lo que se lleva el dedo.
        val o = orbita
        hoyoCerca = mix(hoyoCerca, if (o != null) cl(1 - (hypot(o.f.sx - hoyoX, o.f.sy - hoyoY) - 60) / 190) else if (trago != null) 1f else 0f, .18f)
        pintarHoyo(dt)
        if (o != null && !o.deFuera) pintarZonas(o, seg)
        o?.grupo?.let { circuloA(pantX(it.x), pantY(it.y), it.radio + 8, 1f) }
        o?.punto?.let { p ->
            if (p.esCarpeta) circuloA(p.sx, p.sy, p.r + 14, 1f)
            else if (o.choca) for (i in 0 until 22) { val an = i * TAU / 22 + seg * 2; bola(p.sx + cos(an) * (p.r + 12), p.sy + sin(an) * (p.r + 12), 1.7f, t.canal("choque", p.sx, p.sy, fluido), 1f) }
        }
        for (f in llevados) {
            val q = te(f.sx, f.sy)
            if (q.roto) { l.ficha(f.sx + 3, f.sy, f.r, conAlfa(q.sombraA, .7f)); l.ficha(f.sx - 3, f.sy, f.r, conAlfa(q.sombraB, .7f)) }
            val sobreMuro = !agujero && hoyoAbre > .5f && f.sy > alto - alturaMuro && f.sx > ANCHO_BOLSILLO
            val color = q.archivo(f.tipo, f.i, 9, f.sx, f.sy, fluido).let { if (sobreMuro) sobreNegro(it) else it }
            // Una copia va detrás, asomando.
            if (o != null && o.copia) { val c2 = if (o.fija) 1f else cl((ahora - o.desde - 800) / 200f); pintarCara(f, q, color, .6f, 14 * c2, -12 * c2) }
            pintarCara(f, q, color, 1f)
            if (o != null) {
                if (separa > .02f) for (i in 0 until 30) { val an = i * TAU / 30 + fluido; bola(f.sx + cos(an) * (f.r + 8), f.sy + sin(an) * (f.r + 8), 1.8f, color, separa) }
            }
        }
        trago?.let { tr ->
            if (ahora - tr.t >= 560 + tr.cada * (tr.fs.size - 1)) {
                val fs = tr.fs
                trago = null
                hoyoQuiere = false
                onda(hoyoX, hoyoY, 1.7f)
                val pap = grupos.firstOrNull { it.clase == Clase.PAPELERA }
                val vuelve = fs[0].enPapelera
                fs.forEach { it.junto = -1; it.r = 0f; it.a = 0f; if (!vuelve) { it.yendo = pap; it.yendoHasta = ahora + 4000; pap?.let { g -> it.x = g.x; it.y = g.y } } }
                dejar()
                recontar()
                if (vuelve) anfitrion.recuperar(fs) else anfitrion.tirar(fs)
                anfitrion.cambio()
            }
        }
        lazo?.let { p ->
            p.forEachIndexed { i, q -> if (i % 2 == 0) bola(q[0], q[1], 2.2f, t.ac(fluido - i * .02f), .95f) }
            val a = p.first()
            val b = p.last()
            val n = (hypot(a[0] - b[0], a[1] - b[1]) / 9).toInt()
            for (i in 1 until n) bola(mix(b[0], a[0], i / n.toFloat()), mix(b[1], a[1], i / n.toFloat()), 1.3f, t.ico(b[0], b[1], fluido), .3f)
        }

        pintarBolsillo(seg, apaga)
        pintarNombres(letreros, h, col, z, apaga)
        pintarPaso(dt)
        pintarImagen(k, if (calma) 1f else seg)
        if (k == 0f) sale = null
        pintarOrbita(seg)
        val s = g
        val fc = s?.f
        if (carga > 0 && ahora - carga > 110 && fc != null) {
            val n = 24 * cl((ahora - carga - 110) / 320f)
            var i = 0
            while (i < n) { val an = i / 24f * TAU - TAU / 4; bola(fc.sx + cos(an) * 34, fc.sy + sin(an) * 34, 2f, t.ico(fc.sx, fc.sy, fluido), .95f); i++ }
        }
        pintarMuestra()
        pintarPunto(dt, seg, ei, u, h, col)

        val duerme = if (calma) quieto > .5f && dedos.isEmpty() && trago == null && !arrancando
        else quieto > 12 && dedos.isEmpty() && !(f0 != null && (f0.e.tipo == Tipo.AUDIO || f0.e.tipo == Tipo.VIDEO)) && orbita == null && trago == null && hoyoAbre <= 0 &&
            (paso == 0f || paso == 1f) && cambioT == 0L && lazo == null && aprieta == 0f && !arrancando
        if (duerme) vivo = false
        return !duerme
    }

    private fun pintarHoyo(dt: Float) {
        hoyoAbre = if (calma) (if (hoyoQuiere) 1f else 0f) else cl(hoyoAbre + if (hoyoQuiere) dt / .45f else -dt / .32f)
        if (hoyoAbre <= 0) return
        val e = if (hoyoQuiere) sale3(hoyoAbre) else hoyoAbre * hoyoAbre
        val s = if (calma) 1f else ahora / 1000f
        val c = hoyoCerca
        if (agujero) {
            val radio = (40 + c * 12) * e
            fun disco(delante: Boolean) {
                for (j in 0 until 4) {
                    val n = 26 + j * 9
                    val r = radio * (1.28f + j * .24f)
                    for (i in 0 until n) {
                        val a = i * TAU / n + s * (1.9f - j * .36f) + j
                        val sa = sin(a)
                        if ((sa >= 0) != delante) continue
                        val ox = cos(a) * r * 1.12f
                        val oy = sa * r * .36f
                        val x = hoyoX + ox * COS32 + oy * SEN32
                        val y = hoyoY - ox * SEN32 + oy * COS32
                        val q = te(x, y)
                        bola(x, y, (2.5f - j * .34f) * e, if (j == 0) q.ac(fluido) else q.ico(x, y, fluido), e * (1 - j * .17f) * (.62f + .38f * sa))
                    }
                }
            }
            disco(false)
            bola(hoyoX, hoyoY, radio, 0, 1f)
            for (i in 0 until 44) {
                val a = i * TAU / 44 - s * .7f
                val x = hoyoX + cos(a) * radio
                val y = hoyoY + sin(a) * radio
                bola(x, y, 1.7f, te(x, y).ico(x, y, fluido), e * (.55f + .45f * sin(a * 2 + s * 2)))
            }
            disco(true)
            return
        }
        val al = alturaMuro * e
        val o = orbita
        if (hoyoQuiere && o != null) hoyoX = cl(o.f.sx, 60f, ancho - 60)
        val an = (16 + c * 42) * e
        val desde = if (o != null && !o.deFuera) ANCHO_BOLSILLO else 0f
        for (i in 0..ceil(ancho / P).toInt()) {
            val x = i * P
            if (x < desde) continue
            val alt = al * (.84f + .2f * azar(i.toFloat(), (s * 2.2f).toInt().toFloat()) * azar(i.toFloat(), 3f)) - max(0f, 1 - abs(x - hoyoX) / 90) * c * 34
            val y0 = alto - alt
            l.cuadro(x - P / 2 - .5f, y0, P + 1, alt + 1, 0xFF shl 24)
            var y = y0 + 4
            var j = 0
            while (y < alto) {
                val v = azar(i.toFloat(), j.toFloat(), (s * 2.6f + azar(i.toFloat(), j.toFloat()) * 5).toInt().toFloat())
                val ry = (y - (alto - al * .46f)) / (al * .62f + 1)
                val h2 = 1 - ry * ry
                val lim = if (h2 > 0) an * sqrt(h2) * (.8f + .4f * azar(j.toFloat(), (s * 4).toInt().toFloat())) else 0f
                val dx = x - hoyoX
                val borde = abs(dx) - lim < P * 1.3f && lim > 4
                if (abs(dx) >= lim && (borde || v >= .34f)) muro(x, y, v, borde, (if (borde) 1f else if (v > .9f) .95f else .12f + v * .45f) * e, if (v > .94f) (v - .97f) * 160 else 0f)
                y += P
                j++
            }
        }
    }

    /** El muro es negro también en los temas claros. */
    private fun muro(x: Float, y: Float, v: Float, borde: Boolean, a: Float, corre: Float) {
        val q = te(x, y)
        val w = if (v > .8f && !borde) P * .9f else 3.2f
        l.cuadro(x - w / 2 + corre, y - 1.6f, w, 3.2f, conAlfa(if (borde || v > .9f) q.ac(fluido) else sobreNegro(q.ico(x, y, fluido)), a))
    }

    private fun sobreNegro(c: Int) = if (((c shr 16 and 255) * 3 + (c shr 8 and 255) * 6 + (c and 255)) < 900) 0xFFFFFF else c

    private fun pintarZonas(o: Orbita, seg: Float) {
        val e = cl((ahora - o.t) / 300f)
        // Compartir: el borde de arriba.
        val cercaArriba = cl(1 - (o.f.sy - margenArriba - 30) / 90)
        var i = 0
        while (i < ancho / 11) {
            val x = i * 11 + 5f
            val d = abs(x - ancho / 2) / ancho
            bola(x, margenArriba + 9 + sin(i * .5f + seg * 2) * 2 * (1 + cercaArriba * 2), 1.5f + cercaArriba, t.ico(x, 0f, fluido), e * (.8f - d) * (.5f + cercaArriba * .5f))
            i++
        }
        l.texto(palabras.compartir, ancho / 2, margenArriba + 30, 14f, conAlfa(t.media, e * (.6f + (if (o.zona == Zona.COMPARTIR) .4f else 0f))), false, true)
        // Fijar: las dos esquinas.
        estrellaH = mix(estrellaH, if (o.zona == Zona.ESTRELLA) 1f else 0f, .2f)
        for (x in floatArrayOf(34f, ancho - 34)) {
            val y = margenArriba + 40
            for (q in trazo("estrella").puntos) bola(x + q.first * (3f + estrellaH), y + q.second * (3f + estrellaH), 1.1f + estrellaH * .5f, t.canal("estrella", x, y, fluido), e * (.55f + estrellaH * .45f))
        }
        // El bolsillo: un hueco en el muro.
        bolsilloH = mix(bolsilloH, if (o.zona == Zona.BOLSILLO) 1f else 0f, .2f)
        val bx = ANCHO_BOLSILLO / 2
        val by = alto - margenAbajo - 76
        for (j in 0 until 26) {
            val a = j * TAU / 26 + seg * .25f
            val r = 34 + bolsilloH * 6
            bola(bx + cos(a) * r, by + sin(a) * r, 1.6f + bolsilloH * .6f, t.canal("bolsillo", bx, by, fluido), e * (.6f + bolsilloH * .4f))
        }
        for (q in trazo("bolsillo").puntos) bola(bx + q.first * 3.2f, by + q.second * 3.2f, 1.2f, if (q.third) t.vivo(fluido) else t.ico(bx, by, fluido), e * (.7f + bolsilloH * .3f))
        l.texto(palabras.bolsillo, bx, by + 50, 13f, conAlfa(t.claro, e * (.7f + bolsilloH * .3f)), false, true)
    }

    /** Lo que se lleva guardado, siempre a la vista. Se arrastra desde aquí para sacarlo. */
    private fun pintarBolsillo(seg: Float, apaga: Float) {
        val n = enBolsillo.size
        if (n == 0 || orbita != null || trago != null || archivo != null || arrancando || lista) return
        val c = t.canal("bolsillo", bolsilloX, bolsilloY, fluido)
        l.circulo(bolsilloX, bolsilloY, 25f, conAlfa(t.pieza, 1f))
        for (i in 0 until 22) { val a = i * TAU / 22 + seg * .2f; bola(bolsilloX + cos(a) * 25, bolsilloY + sin(a) * 25, 1.4f, c, apaga) }
        for (i in 0 until min(n, 14)) {
            val a = i * ORO + seg * .5f
            val r = min(5f, 16 / sqrt(min(n, 14).toFloat())) * sqrt(i + .3f)
            bola(bolsilloX + cos(a) * r, bolsilloY + sin(a) * r, 2.6f, t.ico(bolsilloX, bolsilloY, fluido), apaga)
        }
        l.texto(n.toString(), bolsilloX + 32, bolsilloY, 14f, conAlfa(t.claro, apaga), false, false)
    }

    private fun pintarNombres(et: MutableList<Punto>, h: List<Punto>?, col: Boolean, z: Float, apaga: Float) {
        val lz = cl((1.7f - z) / .5f) * (if (h != null || lista || arrancando) 0 else 1) * apaga
        if (lz > .01f) for (c in grupos) {
            val gx = pantX(c.x)
            val gy = pantY(c.y)
            if (c.clase == Clase.PAPELERA && !agujero) {
                val n = ceil(c.radio / 9).toInt()
                for (i in -n..n) for (j in -n..n) {
                    val d = hypot(i.toFloat(), j.toFloat()) / n
                    val v = azar(i + 40f, j + 40f, (fluido * 1.6f + azar(i.toFloat(), j.toFloat()) * 5).toInt().toFloat())
                    if (d > .95f + .2f * azar(j.toFloat(), if (i > 0) 1f else 0f) || d < .62f || v < .35f) continue
                    val w = if (v > .85f) 8f else 2.6f
                    l.cuadro(gx + i * 9 - w / 2, gy + j * 9 - 1.3f, w, 2.6f, conAlfa(if (v > .88f) t.ac(fluido) else t.ico(gx, gy, fluido), lz * if (v > .88f) .9f else .1f + v * .35f))
                }
            }
            if (c.clase == Clase.PC) {
                icono(c.dibujo, gx, gy, c.radio / 7.5f, c.radio / 19, lz)
                for (i in 0 until 40) { val a = i * TAU / 40 + c.giro * 3; bola(gx + cos(a) * c.radio * .92f, gy + sin(a) * c.radio * .92f, 1.2f, t.canal("pc", gx, gy, fluido), lz * .6f) }
            } else if (c.puntos.isEmpty()) for (i in 0 until 20) { val a = i * TAU / 20 + c.giro; bola(gx + cos(a) * c.radio * .5f, gy + sin(a) * c.radio * .5f, 1.4f, te(gx, gy).ico(gx, gy, fluido), lz * .55f) }
            val y = pantY(c.y + c.radio + 15)
            l.texto(corto(c.nombre, (ancho / (if (grupos.size > 10) 3 else 2) / 10.5f).toInt()), gx, y, 17f, conAlfa(te(gx, y).titulo(gx, y, fluido), lz), true, true)
        }
        // En el inicio solo llevan nombre los que se han dejado fuera de su carpeta.
        val fuera = camino.isEmpty() && h == null
        if (z <= 1.6f && h == null && !fuera) return
        // Las carpetas primero, y lo que no quepa sin pisar a otro se queda sin nombre.
        et.sortBy { if (h != null) it.iman else it.i }
        val cajas = ArrayList<FloatArray>()
        val visibles = et.filter { it.sy > arriba - 20 && it.sy < alto - abajo + 30 && it.sx > -10 && it.sx < ancho + 10 }.take(160)
        for (f in visibles) {
            if (col) {
                f.letra = mix(f.letra, 1f, .14f)
                l.texto(corto(f.e.nombre, ((ancho - 112) / 8.4f).toInt()), f.sx + 38, f.sy - 9, 16f, conAlfa(t.claro, f.letra * apaga), false, false)
                l.texto(detalle(f), f.sx + 38, f.sy + 12, 13f, conAlfa(t.suave, f.letra * apaga), false, false)
                continue
            }
            // Entero en dos líneas; si pisa a otro, más estrecho, y luego en una; y si ni así, sin nombre hasta acercarse.
            val arribaDe = f.sy + f.r + 4
            var cabido: Rotulo? = null
            for (i in 0..2) {
                val n = rotulo(f, i, if (i == 0) cl(f.r * 3.5f, 64f, 150f) else 58f)
                val x = cl(f.sx, n.medio + 5, ancho - n.medio - 5)
                val y1 = arribaDe + if (n.b == null) 15 else 30
                val si = f.r > 14 && abs(x - f.sx) < f.r + 8 && arribaDe > arriba - 8 && y1 < alto - abajo + 24 && cajas.none { x - n.medio < it[2] && x + n.medio > it[0] && arribaDe < it[3] && y1 > it[1] } &&
                    visibles.none { it !== f && it.sx + it.r > x - n.medio && it.sx - it.r < x + n.medio && it.sy + it.r > arribaDe && it.sy - it.r < y1 }
                if (si) { cabido = n; cajas += floatArrayOf(x - n.medio, arribaDe, x + n.medio, y1); break }
            }
            f.letra = mix(f.letra, if (cabido != null) 1f else 0f, if (calma) 1f else .16f)
            val n = cabido ?: f.nombres[2]
            if (f.letra > .02f && n != null) {
                val x = cl(f.sx, n.medio + 5, max(n.medio + 5, ancho - n.medio - 5))
                val color = conAlfa(t.claro, f.letra * apaga * despejado(f) * if (h != null || fuera) 1f else cl((z - 1.6f) * 2))
                l.texto(n.a, x, arribaDe + 8, 13f, color, false, true)
                if (n.b != null) l.texto(n.b, x, arribaDe + 23, 13f, color, false, true)
            }
        }
    }

    /** Parte el nombre una sola vez: medir texto en cada cuadro sale caro. */
    private fun rotulo(f: Punto, i: Int, cabe: Float): Rotulo {
        val s = f.e.sinExtension
        f.nombres[i]?.let { if (it.de == s && abs(it.cabe - cabe) < 6) return it }
        fun mide(t: String) = l.ancho(t, 13f, false)
        fun hasta(t: String, an: Float): Int { var n = 1; while (n < t.length && mide(t.take(n + 1)) <= an) n++; return n.coerceAtMost(t.length) }
        val largo = s.take(80)
        var a = largo
        var b: String? = null
        if (mide(largo) > cabe && i == 2) a = largo.take(hasta(largo, cabe - mide("…" + largo.takeLast(3)))).trimEnd() + "…" + largo.takeLast(3)
        else if (mide(largo) > cabe) {
            val n = hasta(largo, cabe)
            // Mejor partir por un espacio o un guion, si con eso cabe entero o si al menos no se queda corta.
            fun parte(i: Int) = i < largo.length && (largo[i] == ' ' || largo[i - 1] in " -_.")
            val corte = (n downTo 2).firstOrNull { parte(it) && mide(largo.drop(it).trim()) <= cabe } ?: n.takeIf { mide(largo.drop(it).trim()) <= cabe }
                ?: (n downTo max(n * 2 / 3, 1)).firstOrNull(::parte) ?: n
            a = largo.take(corte).trim()
            val resto = largo.drop(corte).trim()
            // Del final de un nombre largo suele depender cuál es: se quita de en medio.
            b = if (mide(resto) <= cabe) resto else {
                val fin = resto.takeLast(4)
                resto.take(hasta(resto, cabe - mide("…$fin"))).trimEnd() + "…" + fin
            }
        }
        return Rotulo(s, cabe, a, b?.ifEmpty { null }, max(mide(a), b?.let(::mide) ?: 0f) / 2 + 3).also { f.nombres[i] = it }
    }

    /** Dónde está, cuánto pesa y de cuándo es. Lo escribe la app. */
    var detalle: (Punto) -> String = { it.e.nombre }

    // Cruzar a la papelera: el muro sube, tapa todo y se abre por el centro.
    private fun pintarPaso(dt: Float) {
        val dentroDe = abierto?.clase == Clase.PAPELERA && !lista && iman == null
        paso = if (calma) (if (dentroDe) 1f else 0f) else cl(paso + if (dentroDe) dt / 1.15f else -dt / .8f)
        if (paso <= 0) return
        val sube = cl(paso / .42f)
        val abr = cl((paso - .5f) / .5f)
        val s = fluido
        if (agujero) {
            if (abr >= 1) return
            val d = hypot(ancho, alto) / 2
            val r1 = sale3(sube) * d * 1.05f
            val r0 = abr * abr * d * 1.1f
            l.anillo(cx, alto / 2, (r1 + r0) / 2, max(r1 - r0, 0f), 0xFF shl 24)
            for (q in floatArrayOf(r1, r0)) if (q > 4) for (j in 0 until 3) for (i in 0 until 90) {
                val a = i * TAU / 90 + s * (1 + j * .4f)
                val x = cx + cos(a) * (q + j * 9)
                val y = alto / 2 + sin(a) * (q + j * 9)
                bola(x, y, 2.2f - j * .4f, if (j > 0) t.ico(x, y, fluido) else t.ac(fluido), .9f - j * .25f)
            }
            return
        }
        val e = sale3(abr)
        val ax = ancho * .5f * e
        val ay = alto * .51f * e
        val fijo = cl((abr - .8f) * 5)
        var i = 0
        while (i * P < ancho + P) {
            val x = i * P
            val corte = alto - alto * 1.12f * sale3(sube) + azar(i.toFloat(), (s * 3).toInt().toFloat()) * 60 * (1 - sube)
            var j = max(0, (corte / P).toInt())
            while (j * P < alto + P) {
                val y = j * P
                val v = azar(i.toFloat(), j.toFloat(), (s * 2.4f + azar(i.toFloat(), j.toFloat()) * 5).toInt().toFloat())
                var borde = 9f
                var pinta = true
                if (e > 0) {
                    val qx = (x - ancho / 2) / ax
                    val qy = (y - alto / 2) / ay
                    val q = qx * qx * qx * qx + qy * qy * qy * qy
                    val c = 1 - .22f * azar((j shr 1).toFloat(), if (i > ancho / P / 2) 1f else 0f, (s * .8f).toInt().toFloat())
                    if (q < c) pinta = false
                    borde = q - c
                }
                if (pinta) {
                    if (fijo < 1) l.cuadro(x - P / 2 - .5f, y - P / 2 - .5f, P + 1, P + 1, 0xFF shl 24)
                    if (v >= .3f || borde <= .1f) {
                        val viva = v > .9f || borde < .1f
                        val tx = if (y < arriba + 4 || y > alto - abajo - 16) .3f else .8f
                        val w = if (v > .8f) P * .9f else 3.2f
                        val color = if (viva) t.ac(fluido) else t.ico(x, y, fluido).let { if (fijo < 1) sobreNegro(it) else it }
                        l.cuadro(x - w / 2 + if (v > .95f) (v - .97f) * 200 else 0f, y - 1.6f, w, 3.2f, conAlfa(color, (if (viva) .95f else .12f + v * .45f) * mix(1f, tx, fijo)))
                    }
                }
                j++
            }
            i++
        }
    }

    private fun pintarImagen(k: Float, seg: Float) {
        val f = sale ?: return
        if (k <= 0) return
        val la = lado
        val p = la / N
        val my = centroImagen
        val d = dedos.values.firstOrNull()
        for (y in 0 until N) for (x in 0 until N) {
            val b = imagen?.let { it[y * N + x] } ?: Tramas.brillo(f, x, y, seg)
            if (b <= 0) continue
            val di = hypot(x - 16f, y - 16f) / 23
            val az = ((x * 73 + y * 151) % 97) / 97f
            val e = sale3(cl(k * 1.9f - di * .5f - az * .4f))
            val x0 = (x + .5f) * p - la / 2
            val y0 = (y + .5f) * p - la / 2
            val ez = e * escala
            val gi = (1 - e) * 1.5f + gira
            val cs = cos(gi)
            val sn = sin(gi)
            var px = mix(f.sx, ancho / 2, e) + (x0 * cs - y0 * sn) * ez
            var py = mix(f.sy, my, e) + (x0 * sn + y0 * cs) * ez
            val rojo = b >= 2
            var r = (if (rojo) .86f else sqrt(b)) * p * .49f * mix(.5f, 1f, e)
            if (d != null) {
                val dis = hypot(px - d.x, py - d.y) + .1f
                val w = exp(-dis * dis / 2400)
                px += (px - d.x) / dis * w * 12
                py += (py - d.y) / dis * w * 12
                r *= 1 - w * .35f
            }
            if (rojo) bola(px, py, r, t.vivo(fluido), cl(k * 6))
            else {
                if (t.roto && azar(y.toFloat(), (fluido * 2).toInt().toFloat()) > .94f) px += (azar(y.toFloat(), (fluido * 5).toInt().toFloat()) - .5f) * 12
                bola(px, py, r, t.trama(x, y, b, fluido), cl(k * 6) * (.45f + .55f * b))
            }
        }
    }

    private fun pintarOrbita(seg: Float) {
        val o = orbita ?: return
        val e = (ahora - o.t) / 1000f
        val rx = if (ancho < 350) 104f else 116f
        o.destinos.forEachIndexed { i, q ->
            val k = if (calma) 1f else sale3(cl(e * 2.6f - i * .13f))
            q.h = mix(q.h, if (i == o.sel) 1f else 0f, if (calma) 1f else .2f)
            val a = q.angulo - (1 - k) * 2.2f
            val x = if (q.destino == null) q.x else o.x + cos(a) * rx * k
            val y = if (q.destino == null) mix(o.y, q.y, k) - 6 else o.y + sin(a) * 122 * k - 6
            icono(q.dibujo, x, y - 6, 4.4f + q.h * 1.5f, 1.75f + q.h * .6f, k * (.72f + q.h * .28f), o.f.sx, o.f.sy, k)
            if (q.h > .03f) circuloA(x, y + 6, 54f, q.h)
            l.texto(corto(q.nombre, 14), x, y + 27, 14f, conAlfa(if (i == o.sel) t.claro else t.media, k), false, true)
        }
        for (i in 0 until 48) { val a = i * TAU / 48 + seg * .12f; val x = o.x + cos(a) * 58; val y = o.y + sin(a) * 58; bola(x, y, 1.1f, t.ico(x, y, fluido), .35f * cl(e * 2)) }
        val que = (if (o.fs.size == 1) corto(o.f.e.nombre, 30) else "${o.fs.size}") + if (o.copia) " · ${palabras.copiar}" else if (o.deFuera) " · ${palabras.devolver}" else ""
        l.texto(que, ancho / 2, alto - margenAbajo - alturaMuro - 14, 15f, conAlfa(t.media, cl(e * 3)), false, true)
    }

    /** Un dedo fantasma hace el gesto una vez, para quien ha usado el botón. */
    private fun pintarMuestra() {
        val (cual, desde) = muestra ?: return
        val p = (ahora - desde) / 1800f
        if (p >= 1 || orbita != null || archivo != null) { muestra = null; return }
        val a = cl(p * 6) * cl((1 - p) * 5)
        val q = sale3(cl(p * 1.25f))
        fun dedo(x: Float, y: Float) { l.anillo(x, y, 17f, 2f, conAlfa(t.ac(fluido), a)); bola(x, y, 7f, t.ico(x, y, fluido), a * .7f) }
        val y0 = cy
        when (cual) {
            "mover", "copiar" -> dedo(mix(cx - 80, cx + 90, q), mix(y0 + 60, y0 - 70, q))
            "tirar" -> dedo(cx, mix(y0, alto - margenAbajo - 90, q))
            "bolsillo" -> dedo(mix(cx, ANCHO_BOLSILLO / 2, q), mix(y0, alto - margenAbajo - 80, q))
            "compartir" -> dedo(cx, mix(y0, margenArriba + 20, q))
            "fijar" -> dedo(mix(cx, ancho - 34, q), mix(y0, margenArriba + 40, q))
            "elegir", "crear" -> { for (i in 0 until (q * 40).toInt()) { val w = i * TAU / 40; bola(cx + cos(w) * 80, y0 + sin(w) * 70, 2.2f, t.ac(fluido), a) }; dedo(cx + cos(q * TAU) * 80, y0 + sin(q * TAU) * 70) }
            "comprimir" -> { val d = mix(110f, 22f, q); dedo(cx - d, y0 + d * .5f); dedo(cx + d, y0 - d * .5f) }
            "extraer" -> { val d = mix(22f, 110f, q); dedo(cx - d, y0 + d * .5f); dedo(cx + d, y0 - d * .5f) }
            "cifrar" -> { val w = q * 1.6f; dedo(cx + cos(w) * 70, y0 + sin(w) * 70); dedo(cx - cos(w) * 70, y0 - sin(w) * 70) }
            "deshacer" -> { val s = if (p in .3f..(.45f)) 1f else .5f; for (x in floatArrayOf(cx - 34, cx + 34)) l.anillo(x, y0, 17 * (1.4f - s * .4f), 2f, conAlfa(t.ac(fluido), a * s)) }
            "comparar" -> { bola(cx + 40, y0, 10f, t.ico(cx, y0, fluido), a); dedo(mix(cx - 100, cx + 30, q), y0) }
        }
    }

    private fun pintarPunto(dt: Float, seg: Float, ei: Float, u: Float, h: List<Punto>?, col: Boolean) {
        var x = casaX
        var y = casaY
        var r = 6f
        var a = 1f
        val pe = (ahora - piensa) / 1000f
        val o = orbita
        if (arrancando) { x = cx + (4 * 6 + 2 - 23.5f) * u; y = cy - 3 * u; r = u * .42f; a = cl(ei * 2 - .6f) }
        else if (o != null) { x = o.f.sx + cos(seg * 5) * 22; y = o.f.sy + sin(seg * 5) * 22; r = 4f }
        else if (archivo != null) { a = 0f; x = ancho / 2; y = centroImagen }
        else if (lista) a = 0f
        else if (h != null) {
            if (pe < .8f && !calma) { val q = 40 * (1 - pe / .8f) + 6; x = cx + cos(pe * 16) * q; y = cy + sin(pe * 16) * q; r = 8f }
            else if (h.isEmpty()) { x = cx + if (calma) 0f else sin(pe * 30) * 26 * exp(-(pe - .8f) * 3.5f); y = cy; r = 9f }
            else if (col) { x = 12f; y = cy - (h.size - 1) / 2f * min(66f, (alto - arriba - abajo) / h.size); r = 4f }
            else { x = cx + imX; y = cy + imY; r = 8 + sin(seg * 3) }
        } else if (escribiendo) r = 6 + sin(seg * 6) * 1.6f
        if (calma) { pX = x; pY = y } else {
            val k = if (arrancando) 400f else 130f
            val am = 2 * sqrt(k) * .7f
            pvx += ((x - pX) * k - pvx * am) * dt
            pvy += ((y - pY) * k - pvy * am) * dt
            pX += pvx * dt
            pY += pvy * dt
        }
        pR = mix(pR, r, .2f)
        pa = mix(pa, a, .18f)
        cola.addFirst(floatArrayOf(pX, pY))
        while (cola.size > 12) cola.removeLast()
        cola.forEachIndexed { i, q ->
            if (i == 0 || hypot(q[0] - pX, q[1] - pY) >= 3) bola(q[0], q[1], pR * (1 - i / 16f), t.ac(fluido - i * .09f), pa * if (i > 0) .4f * (1 - i / 12f) else 1f)
        }
    }

    /** Se está escribiendo en la barra de búsqueda. */
    var escribiendo = false
        set(v) { field = v; despertar() }

    companion object {
        const val N = 33
        const val CAP_INICIO = 60
        /** Lo que hay de un archivo a otro en una carpeta abierta: lo justo si así caben todos, y si no, holgados. */
        private const val JUNTOS = 45f
        private const val SEPARADOS = 57f
        const val ANCHO_BOLSILLO = 104f
        private const val PASO_MALLA = 15f
        private const val P = 11f
        private const val COS32 = .94924f
        private const val SEN32 = .31457f

        /** «Archivos» en 5 × 7. */
        private val LETRAS = mapOf(
            'A' to "01110 10001 10001 11111 10001 10001 10001", 'r' to "0 0 10110 11001 10000 10000 10000", 'c' to "0 0 01110 10000 10000 10001 01110",
            'h' to "10000 10000 10110 11001 10001 10001 10001", 'i' to "0 0 01100 00100 00100 00100 01110", 'v' to "0 0 10001 10001 10001 01010 00100",
            'o' to "0 0 01110 10001 10001 10001 01110", 's' to "0 0 01110 10000 01110 00001 11110",
        )
        private val LETRERO: List<FloatArray> = "Archivos".flatMapIndexed { i, l ->
            LETRAS.getValue(l).split(' ').flatMapIndexed { y, f -> f.indices.filter { f[it] == '1' }.map { floatArrayOf(i * 6 + it - 23.5f, y - 3f) } }
        }

        /** Si un punto cae dentro de lo que rodeó el dedo. */
        fun dentro(p: List<FloatArray>, x: Float, y: Float): Boolean {
            var d = false
            var j = p.size - 1
            for (i in p.indices) {
                val (a, b) = p[i]
                val (c, e) = p[j]
                if ((b > y) != (e > y) && x < (c - a) * (y - b) / (e - b) + a) d = !d
                j = i
            }
            return d
        }

        /** El día al que pertenece un momento. */
        fun diaDe(momento: Long): LongRange {
            val c = Calendar.getInstance().apply { timeInMillis = momento; set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0) }
            val desde = c.timeInMillis
            c.add(Calendar.DAY_OF_MONTH, 1)
            return desde until c.timeInMillis
        }
    }
}

/** Lo que se ve al abrir un archivo sin miniatura: un dibujo de trama según su tipo. De 0 a 1; 2 es el color de acento. */
object Tramas {
    fun brillo(f: Punto, x: Int, y: Int, t: Float): Float {
        val u = x / 32f
        val v = y / 32f
        val s = f.id
        when (f.e.tipo) {
            Tipo.CIFRADO -> {
                val o = if (x > 5 && y > 5) trazo("cifrado").en(((x - 6) / 2.4f).toInt() - 4, ((y - 6) / 2.4f).toInt() - 4) else null
                if (o != null) return if (o) 2f else 1f
                return .04f + .34f * azar(x.toFloat(), y.toFloat(), (t * 1.6f + azar(x.toFloat(), y.toFloat()) * 4).toInt().toFloat()).let { it * it }
            }
            Tipo.IMAGEN -> {
                val m1 = .62f - .24f * abs(sin(u * 4 + s))
                val m2 = .8f - .16f * abs(sin(u * 6.5f + s * 2))
                if (v > m2) return .95f - (v - m2) * 1.2f
                if (v > m1) return .42f + (u * 7 % 1) * .14f
                return if (hypot(u - .7f, v - .24f) < .1f) 2f else .1f + v * .22f
            }
            Tipo.VIDEO -> {
                val d = hypot(u - .5f, v - .5f)
                if (triangulo(x, y)) return 2f
                return cl(.45f + .45f * sin(d * 22 - t * 2.6f)) * if (d > .2f) 1f else .12f
            }
            Tipo.AUDIO -> {
                if (x % 2 == 1) return 0f
                val c = x / 2
                val a = (.25f + .6f * abs(sin(c * 1.7f + s) * sin(c * .6f + t * 2.1f))) * (1 - abs(u - .5f) * .7f)
                val cab = ((t * .12f) % 1 * 17).toInt()
                return if (abs(v - .5f) * 2 < a) (if (c == cab) 2f else if (c < cab) 1f else .45f) else 0f
            }
            Tipo.DOCUMENTO -> {
                if (u < .12f || u > .88f) return 0f
                if (y == 0 || y == 32 || x == 4 || x == 28) return .5f
                if (y == 4) return if (x in 7..17) 1f else 0f
                if (extension(f.e.nombre) in HOJAS) return if (y in 7..29 && x in 6..26) (if (y % 4 == 0 || x % 5 == 1) .3f else if (x > 21 && y > 25) 2f else if ((x * y + s) % 5 < 2) .8f else 0f) else 0f
                return if (y % 3 == 0 && y in 8..27 && x > 6 && x < 16 + (y * 7 + s * 3) % 11) .75f else 0f
            }
            else -> {
                val o = if (x in 3..29 && y in 3..29) trazo(f.tipo).en((x - 3) / 3 - 4, (y - 3) / 3 - 4) else null
                return if (o == null) 0f else if (o) 2f else .85f
            }
        }
    }

    fun triangulo(x: Int, y: Int) = x in 13..21 && abs(y - 16) <= (22 - x) * .62f
    private val HOJAS = setOf("xls", "xlsx", "ods", "csv", "tsv")

    /** Convierte una miniatura en brillo por punto: recorta al centro, reparte el contraste y deja en acento lo que ya era muy rojo. */
    fun deImagen(pixeles: IntArray, ancho: Int, alto: Int, conVideo: Boolean): FloatArray {
        val n = Campo.N
        val lado = min(ancho, alto)
        val x0 = (ancho - lado) / 2
        val y0 = (alto - lado) / 2
        val luz = FloatArray(n * n)
        val rojo = BooleanArray(n * n)
        for (y in 0 until n) for (x in 0 until n) {
            var r = 0; var g = 0; var b = 0; var c = 0
            val ax = x0 + x * lado / n; val bx = max(ax + 1, x0 + (x + 1) * lado / n)
            val ay = y0 + y * lado / n; val by = max(ay + 1, y0 + (y + 1) * lado / n)
            for (j in ay until min(by, alto)) for (i in ax until min(bx, ancho)) {
                val p = pixeles[j * ancho + i]
                val a = p ushr 24
                r += (p shr 16 and 255) * a / 255; g += (p shr 8 and 255) * a / 255; b += (p and 255) * a / 255; c++
            }
            if (c == 0) continue
            luz[y * n + x] = (r * .3f + g * .59f + b * .11f) / c / 255
            rojo[y * n + x] = r / c > 150 && r > max(g, b) * 1.9f
        }
        val orden = luz.sortedArray()
        val bajo = orden[(orden.size * .03f).toInt()]
        val alta = max(orden[(orden.size * .97f).toInt()], bajo + .12f)
        return FloatArray(n * n) { i ->
            if (conVideo && triangulo(i % n, i / n)) 2f
            else if (conVideo && hypot(i % n - 16f, i / n - 16f) < 8) .06f
            else if (rojo[i]) 2f
            else max(cl((luz[i] - bajo) / (alta - bajo)).pow(1.15f), .015f)
        }
    }
}
