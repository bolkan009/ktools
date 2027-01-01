package dev.ktools.core

import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.sin

/*
 * Lector de paquetes de temas. Un paquete son datos, nunca código: colores fijos, ruedas de color y reglas con umbrales.
 * Lo que no se entiende se descarta sin fallar, porque el paquete viene de otra app. El formato está en docs/PAQUETES.md.
 */

/** Lo que un color puede mirar. Se reutiliza entre puntos para no crear objetos al dibujar. Medidas en dp y segundos. */
class Punto {
    @JvmField var x = 0f
    @JvmField var y = 0f
    @JvmField var t = 0f
    /** Fuerza de la onda que pasa por aquí, de 0 a 1 o algo más. */
    @JvmField var onda = 0f
    /** Distancia al frente de la onda: negativa por dentro, positiva por fuera. */
    @JvmField var fase = 0f
    /** Altura respecto al centro de la onda. */
    @JvmField var dy = 0f
    /** Brillo del punto en una imagen de trama, de 0 a 1. */
    @JvmField var brillo = 0f
    /** Puesto del archivo dentro de su carpeta, de 0 a 1. */
    @JvmField var parte = 0f
    /** imagen, video, audio, documento, comprimido, apk. */
    @JvmField var tipo = ""

    fun en(x: Float, y: Float, t: Float): Punto {
        this.x = x; this.y = y; this.t = t
        onda = 0f; fase = 0f; dy = 0f; brillo = 0f; parte = 0f; tipo = ""
        return this
    }
}

/** Número repetible entre 0 y 1 para cada terna: el mismo ruido que usa la trama. */
fun azar(a: Double, b: Double = 0.0, c: Double = 0.0): Double {
    val s = sin(a * 127.1 + b * 311.7 + c * 74.7) * 43758.5453
    return s - floor(s)
}

sealed interface Tinte {
    /** Color ARGB opaco. */
    fun en(p: Punto): Int

    class Fijo(private val color: Int) : Tinte {
        override fun en(p: Punto) = color
    }

    /** Recorre el arcoíris con la posición y el tiempo. La onda empuja el color a su paso. */
    class Rueda(
        private val x: Float, private val y: Float, private val t: Float,
        private val fase: Float, private val ondaT: Float, private val desde: Float,
    ) : Tinte {
        override fun en(p: Punto): Int {
            var h = p.x * x + p.y * y + p.t * t
            if (p.onda > desde) h += p.fase * fase + p.t * ondaT
            return tono(h)
        }
    }

    /** Gana la primera regla que se cumple; si no hay ninguna, el color final. */
    class Reglas internal constructor(private val reglas: Array<Regla>, private val resto: Tinte) : Tinte {
        override fun en(p: Punto): Int {
            for (r in reglas) if (r.vale(p)) return r.color.en(p)
            return resto.en(p)
        }
    }

    companion object {
        private val RUEDA = IntArray(72) { hsl(it * 5f, if (it in 43..53) .72f else .62f) }

        /** Color vivo de un ángulo, en pasos de 5 grados. Los azules van más claros para que se lean sobre negro. */
        fun tono(grados: Float): Int = RUEDA[(((grados / 5f).toInt() % 72) + 72) % 72]

        private fun hsl(h: Float, l: Float): Int {
            val a = minOf(l, 1 - l)
            fun canal(n: Int): Int {
                val k = (n + h / 30f) % 12f
                return ((l - a * maxOf(-1f, minOf(k - 3f, 9f - k, 1f))) * 255f + .5f).toInt()
            }
            return (0xFF shl 24) or (canal(0) shl 16) or (canal(8) shl 8) or canal(4)
        }
    }
}

internal class Regla(private val pruebas: Array<Prueba>, val color: Tinte) {
    fun vale(p: Punto): Boolean {
        for (q in pruebas) if (!q.vale(p)) return false
        return true
    }
}

internal class Prueba(
    private val que: Int, private val mayor: Float, private val menor: Float, private val ritmo: Float, private val tipo: String,
) {
    fun vale(p: Punto): Boolean {
        val v = when (que) {
            0 -> p.onda
            1 -> p.fase
            2 -> p.dy
            3 -> abs(p.dy)
            4 -> p.brillo
            5 -> p.parte
            6 -> azar(p.x.toInt().toDouble(), p.y.toInt().toDouble(), (p.t * ritmo).toInt().toDouble()).toFloat()
            else -> return p.tipo == tipo
        }
        return v > mayor && v < menor
    }

    companion object {
        val NOMBRES = listOf("onda", "fase", "dy", "lejos", "brillo", "parte", "azar")
    }
}

/**
 * Un tema del campo de puntos. Colores ARGB, x e y en dp, t en segundos. Se llama miles de veces por cuadro: no crea objetos, y por eso
 * solo puede usarse desde un hilo a la vez.
 */
interface TemaCampo {
    val id: String
    val nombre: String
    val fondo: Int
    val tinta: Int
    val sobreTinta: Int
    val pieza: Int
    val suave: Int
    val media: Int
    val claro: Int
    val linea: Int
    val rotulo: Int
    /** Opacidad de la trama en reposo. */
    val base: Float
    /** Fallos de imagen: la onda desplaza franjas y los puntos dejan dos sombras, [sombraA] a la derecha y [sombraB] a la izquierda. */
    val roto: Boolean
    /** Una luz lenta que recorre el fondo. */
    val aurora: Boolean

    fun titulo(x: Float, y: Float, t: Float): Int
    fun ac(t: Float): Int
    fun vivo(t: Float): Int
    fun ico(x: Float, y: Float, t: Float): Int
    /** Trama de fondo. [w] es la fuerza de la onda, [q] la distancia a su frente y [oy] la altura de su centro. */
    fun malla(x: Float, y: Float, t: Float, w: Float, q: Float, oy: Float): Int
    /** El archivo [i] de los [n] de su carpeta. */
    fun archivo(tipo: String, i: Int, n: Int, x: Float, y: Float, t: Float): Int
    /** Punto de una imagen abierta, con brillo [b] de 0 a 1. */
    fun trama(x: Int, y: Int, b: Float, t: Float): Int
    /** bolsillo, choque, estrella, marea, pc, y linea para los marcos que cambian de color. */
    fun canal(cual: String, x: Float, y: Float, t: Float): Int

    val sombraA: Int get() = tinta
    val sombraB: Int get() = tinta
    /** Colores para fundir en títulos y botones principales. Vacío: van lisos. */
    val franja: IntArray get() = SIN_FRANJA
    /** Tres colores para enseñar el tema en el selector. */
    val muestra: IntArray get() = intArrayOf(tinta, tinta, ac(0f))
    /** Colores de las pantallas clásicas. null: las del tema elegido en la app. */
    val tonos: Tonos? get() = null
}

internal val SIN_FRANJA = IntArray(0)

private class TemaPaquete(
    override val id: String, override val nombre: String, private val fijos: Map<String, Int>, override val base: Float,
    sombras: IntArray?, override val aurora: Boolean, override val franja: IntArray, override val muestra: IntArray,
    override val tonos: Tonos?, private val canales: Map<String, Tinte>,
) : TemaCampo {
    override val fondo = fijo("fondo")
    override val tinta = fijo("tinta")
    override val sobreTinta = fijo("sobreTinta")
    override val pieza = fijo("pieza")
    override val suave = fijo("suave")
    override val media = fijo("media")
    override val claro = fijo("claro")
    override val linea = fijo("linea")
    override val rotulo = fijo("rotulo")
    override val roto = sombras != null
    override val sombraA = sombras?.get(0) ?: tinta
    override val sombraB = sombras?.get(1) ?: tinta

    private val deTitulo = de("titulo")
    private val deAc = de("ac")
    private val deVivo = de("vivo")
    private val deIco = de("ico")
    private val deMalla = de("malla")
    private val deArchivo = de("archivo")
    private val deTrama = de("trama")
    private val otros = OTROS.associateWith(::de)
    private val p = Punto()

    override fun titulo(x: Float, y: Float, t: Float) = deTitulo.en(p.en(x, y, t))
    override fun ac(t: Float) = deAc.en(p.en(0f, 0f, t))
    override fun vivo(t: Float) = deVivo.en(p.en(0f, 0f, t))
    override fun ico(x: Float, y: Float, t: Float) = deIco.en(p.en(x, y, t))
    override fun malla(x: Float, y: Float, t: Float, w: Float, q: Float, oy: Float): Int {
        p.en(x, y, t)
        p.onda = w
        p.fase = q
        p.dy = y - oy
        return deMalla.en(p)
    }
    override fun archivo(tipo: String, i: Int, n: Int, x: Float, y: Float, t: Float): Int {
        p.en(x, y, t)
        p.tipo = tipo
        p.parte = if (n > 0) i.toFloat() / n else 0f
        return deArchivo.en(p)
    }
    override fun trama(x: Int, y: Int, b: Float, t: Float): Int {
        p.en(x.toFloat(), y.toFloat(), t)
        p.brillo = b
        return deTrama.en(p)
    }
    override fun canal(cual: String, x: Float, y: Float, t: Float) = (otros[cual] ?: deIco).en(p.en(x, y, t))

    private fun fijo(k: String) = fijos[k] ?: fijos.getValue("tinta")

    private fun de(canal: String): Tinte {
        var c: String? = canal
        while (c != null) {
            canales[c]?.let { return it }
            c = HEREDA[c]
        }
        return Tinte.Fijo(if (canal == "linea") linea else tinta)
    }

    companion object {
        val FIJOS = listOf("fondo", "tinta", "sobreTinta", "pieza", "suave", "media", "claro", "linea", "rotulo")
        val OTROS = listOf("bolsillo", "choque", "estrella", "marea", "pc", "linea")
        /** Un tema antiguo no conoce los canales nuevos: cada uno toma el color del más parecido. */
        val HEREDA = mapOf(
            "vivo" to "ac", "malla" to "ico", "archivo" to "ico", "trama" to "ico",
            "bolsillo" to "ico", "choque" to "ac", "estrella" to "titulo", "marea" to "ac", "pc" to "vivo",
        )
        val CANALES = listOf("titulo", "ac", "ico") + HEREDA.keys + "linea"
    }
}

/** Contenido de un paquete. Los dibujos y la carta se piden aparte, por su ruta, y pueden faltar. */
class Paquete internal constructor(val id: String, val temas: List<TemaCampo>) {
    companion object {
        const val VERSION = 1
        const val MAX_JSON = 256 * 1024
        const val MAX_PNG = 2 * 1024 * 1024
        const val MAX_LADO = 2048
        const val MAX_CARTA = 16 * 1024
        /** Esquina que no se estira al enmarcar, en píxeles del dibujo. */
        const val CORTE = 58
        const val VERSIONES = 3
        const val CARTA = "carta.txt"
        val PIEZAS = listOf("tarjeta", "ancho", "boton", "barra", "circulo", "flecha", "firma")

        /** Cada pieza tiene de una a tres versiones, que se alternan para que el trazo tiemble. Son blancas: las tiñe el tema. */
        fun dibujo(pieza: String, version: Int) = "marcos/$pieza-$version.png"

        /** Los únicos archivos que un paquete puede ofrecer. */
        fun admite(ruta: String): Boolean =
            ruta == "paquete.json" || ruta == CARTA || PIEZAS.any { p -> (1..VERSIONES).any { dibujo(p, it) == ruta } }
    }
}

/** null si no es un paquete o es de una versión más nueva. Un tema mal escrito se salta y los demás siguen. Nunca lanza. */
fun leerPaquete(json: String, idioma: String = "es"): Paquete? = try {
    if (json.length > Paquete.MAX_JSON) null else Lector.paquete(JSONObject(json), idioma)
} catch (_: Exception) {
    null
} catch (_: StackOverflowError) { // corchetes anidados a miles
    null
}

private object Lector {
    fun paquete(o: JSONObject, idioma: String): Paquete? {
        if (o.getInt("version") != Paquete.VERSION) return null
        val lista = o.getJSONArray("temas")
        val temas = (0 until minOf(lista.length(), 40)).mapNotNull { i ->
            try { tema(lista.getJSONObject(i), idioma) } catch (_: Exception) { null }
        }
        val id = o.getString("id")
        require(ID.matches(id))
        return Paquete(id, temas.distinctBy { it.id })
    }

    private fun tema(o: JSONObject, idioma: String): TemaCampo {
        val id = o.getString("id")
        require(ID.matches(id))
        val n = o.getJSONObject("nombre")
        val f = o.getJSONObject("interfaz")
        val fijos = TemaPaquete.FIJOS.associateWith { color(f.getString(it)) }
        val c = o.getJSONObject("canales")
        val canales = TemaPaquete.CANALES.filter { c.has(it) }.associateWith { tinte(c.get(it), 0) }
        require("titulo" in canales && "ac" in canales && "ico" in canales)
        val t = o.optJSONArray("clasica")?.let(::colores)?.also { require(it.size == 9) }
        fun l(i: Int) = t!![i].toLong() and 0xFFFFFFFFL
        return TemaPaquete(
            id, (if (n.has(idioma)) n else n.put(idioma, n.getString("es"))).getString(idioma).take(30), fijos,
            numero(o, "base", .13f, 0f, 1f),
            o.optJSONArray("sombras")?.let(::colores)?.also { require(it.size == 2) },
            o.optBoolean("aurora"),
            o.optJSONArray("franja")?.let(::colores) ?: IntArray(0),
            colores(o.getJSONArray("muestra")).also { require(it.size == 3) },
            if (t == null) null else Tonos(l(0), l(1), l(2), l(3), l(4), l(5), l(6), l(7), l(8)),
            canales,
        )
    }

    private val ID = Regex("[a-z0-9_]{1,24}")
    private val COLOR = Regex("#[0-9a-fA-F]{6}")

    private fun color(s: String): Int {
        require(COLOR.matches(s))
        return s.drop(1).toInt(16) or (0xFF shl 24)
    }

    private fun colores(a: JSONArray): IntArray {
        require(a.length() <= 12)
        return IntArray(a.length()) { color(a.getString(it)) }
    }

    private fun numero(o: JSONObject, k: String, defecto: Float, min: Float, max: Float): Float {
        if (!o.has(k)) return defecto
        val v = o.getDouble(k).toFloat()
        require(v.isFinite())
        return v.coerceIn(min, max)
    }

    private fun tinte(v: Any, hondo: Int): Tinte {
        require(hondo < 4)
        return when (v) {
            is String -> Tinte.Fijo(color(v))
            is JSONObject -> {
                val r = v.getJSONObject("rueda")
                fun n(k: String) = numero(r, k, 0f, -2000f, 2000f)
                Tinte.Rueda(n("x"), n("y"), n("t"), n("fase"), n("ondaT"), numero(r, "desde", .05f, 0f, 9f))
            }
            is JSONArray -> {
                require(v.length() in 1..12)
                val u = v.length() - 1
                Tinte.Reglas(Array(u) { regla(v.getJSONObject(it), hondo) }, tinte(v.get(u), hondo + 1))
            }
            else -> throw IllegalArgumentException()
        }
    }

    private fun regla(o: JSONObject, hondo: Int): Regla {
        val si = o.getJSONObject("si")
        val pruebas = si.keys().asSequence().map { k ->
            if (k == "tipo") Prueba(-1, 0f, 0f, 0f, si.getString(k))
            else {
                val q = si.getJSONObject(k)
                val que = Prueba.NOMBRES.indexOf(k)
                require(que >= 0 && (q.has("mayor") || q.has("menor")))
                Prueba(que, numero(q, "mayor", -1e9f, -1e9f, 1e9f), numero(q, "menor", 1e9f, -1e9f, 1e9f), numero(q, "ritmo", 1f, 0f, 60f), "")
            }
        }.toList()
        require(pruebas.isNotEmpty())
        return Regla(pruebas.toTypedArray(), tinte(o.get("color"), hondo + 1))
    }
}
