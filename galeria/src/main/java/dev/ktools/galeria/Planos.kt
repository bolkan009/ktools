package dev.ktools.galeria

import java.time.LocalDate
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/*
 * Dónde va cada foto en cada nivel del campo: nubes de álbumes, nubes de años, meses y días.
 * Aquí no hay nada de Android, para poder probarlo. Las medidas van en dp.
 */

/** Una foto del campo: dónde está ahora mismo y de qué color es su punto. */
class Pieza(val id: Long) {
    @JvmField var i = 0
    @JvmField var dia = 0L
    @JvmField var fecha = 0L
    @JvmField var album = 0L
    /** Ancho entre alto. */
    @JvmField var proporcion = 1f
    @JvmField var x = 0f
    @JvmField var y = 0f
    @JvmField var w = 0f
    @JvmField var h = 0f
    @JvmField var a = 0f
    /** De 0 a 1: cuánto se nota que está elegida. */
    @JvmField var marca = 0f
    @JvmField var activa = false
    @JvmField var vista = 0
    @JvmField var vuelo: Vuelo? = null
}

/** Una foto lanzada, camino de su destino. */
class Vuelo(@JvmField val x: Float, @JvmField val y: Float, @JvmField val s: Float, @JvmField val t: Long, @JvmField val dura: Long)

class AlbumCampo(val id: Long, val nombre: String)

/** Un rótulo con sus fotos. Las nubes enseñan solo una [muestra]; las cuadrículas, todas: de [desde] a [hasta] en la lista del plano. */
class Tramo(
    val titulo: String, val detalle: String, val x: Float, val y: Float, val clase: Clase, val total: Int, val album: Long,
    val desde: Int, val hasta: Int, val muestra: IntArray?,
    val izq: Float, val arriba: Float, val ancho: Float, val abajo: Float, val derecha: Boolean = false, val columnas: Int = 1, val primeraFila: Float = 0f, val paso: Float = 1f,
) {
    enum class Clase { ALBUM, ANIO, FECHA }
}

/** El sitio de cada foto en un nivel. [x], [y] y [s] van por el número de la foto; [lista] son las que salen, en orden. */
class Plano(val x: FloatArray, val y: FloatArray, val s: FloatArray, val en: BooleanArray, val tramos: List<Tramo>, val lista: IntArray, val alto: Float) {
    /** Llama a [ver] con cada foto que cae entre las alturas [de] y [a]. */
    inline fun entre(de: Float, a: Float, ver: (Int) -> Unit) {
        for (t in tramos) {
            if (t.abajo < de) continue
            if (t.arriba > a) break
            val m = t.muestra
            if (m != null) { for (i in m) ver(i); continue }
            val f0 = max(0, floor((de - t.primeraFila) / t.paso).toInt())
            val f1 = ceil((a - t.primeraFila) / t.paso).toInt()
            for (k in min(t.hasta.toLong(), t.desde + f0.toLong() * t.columnas).toInt() until min(t.hasta.toLong(), t.desde + max(0, f1).toLong() * t.columnas).toInt()) ver(lista[k])
        }
    }
}

/** El hueco de arriba y de abajo lo ocupan los mandos. [columnas]: las que se eligieron en los ajustes. */
class Medidas(val w: Float, val h: Float, val arriba: Float, val abajo: Float, val columnas: Int = 3)

/** Cómo se escriben los rótulos en el idioma del teléfono. */
class Rotulos(val cuantas: (Int) -> String, val mes: (LocalDate) -> String, val dia: (LocalDate) -> String, val parecidas: String)

object Planos {
    const val TAU = (Math.PI * 2).toFloat()
    const val ORO = 2.39996f
    /** Puntos por nube. Más no se distinguen, y con miles de fotos el teléfono se cansaría. */
    const val POR_ALBUM = 200
    const val POR_ANIO = 300

    private fun repartir(l: IntArray, desde: Int, hasta: Int, tope: Int): IntArray {
        val n = hasta - desde
        return if (n <= tope) l.copyOfRange(desde, hasta) else IntArray(tope) { l[desde + (it.toLong() * n / tope).toInt()] }
    }

    private class Obra(n: Int) {
        val x = FloatArray(n); val y = FloatArray(n); val s = FloatArray(n); val en = BooleanArray(n)
        fun nube(g: IntArray, cx: Float, cy: Float, paso: Float, tam: Float) = g.forEachIndexed { k, i ->
            val r = paso * sqrt(k + .4f); val a = k * ORO
            x[i] = cx + cos(a) * r; y[i] = cy + sin(a) * r; s[i] = tam; en[i] = true
        }
    }

    fun albumes(piezas: List<Pieza>, viva: BooleanArray, albumes: List<AlbumCampo>, m: Medidas, r: Rotulos): Plano {
        val o = Obra(piezas.size)
        val por = HashMap<Long, IntArray>()
        val cuantas = HashMap<Long, Int>()
        for (p in piezas) if (viva[p.i]) cuantas[p.album] = (cuantas[p.album] ?: 0) + 1
        val puesto = HashMap<Long, Int>()
        for (p in piezas) if (viva[p.i]) {
            val l = por.getOrPut(p.album) { IntArray(cuantas.getValue(p.album)) }
            val k = puesto[p.album] ?: 0
            l[k] = p.i
            puesto[p.album] = k + 1
        }
        val g = albumes.mapNotNull { a -> por[a.id]?.let { a to it } }
        val columnas = max(2, (m.w / 210).toInt())
        val filas = ceil(g.size / columnas.toFloat()).toInt()
        val ch = max(138f, (m.h - m.arriba - m.abajo) / max(filas, 1))
        val cw = m.w / columnas
        val mayor = max(1, g.maxOfOrNull { min(it.second.size, POR_ALBUM) } ?: 1)
        val paso = min(cw * .42f, (ch - 50) / 2) / sqrt(mayor.toFloat())
        val tramos = g.mapIndexed { i, (a, l) ->
            val muestra = repartir(l, 0, l.size, POR_ALBUM)
            val x = cw * (i % columnas + .5f)
            val y = m.arriba + ch * (i / columnas + .5f) - 16
            val k = paso * (mayor.toFloat() / max(muestra.size, 6)).pow(.22f)
            o.nube(muestra, x, y, k, max(3.4f, k * .95f))
            Tramo(a.nombre, r.cuantas(l.size), x, y + (ch - 50) / 2 + 13, Tramo.Clase.ALBUM, l.size, a.id, 0, 0, muestra, x - cw / 2, y - ch / 2 + 16, cw, y + ch / 2 + 16)
        }
        return Plano(o.x, o.y, o.s, o.en, tramos, IntArray(0), m.arriba + ch * filas)
    }

    /** Trozos seguidos de [lista] con la misma clave. A partir de [corte] van las que solo se parecen a lo buscado, todas juntas. */
    private inline fun trozos(piezas: List<Pieza>, lista: IntArray, corte: Int, clave: (Pieza) -> Long, ver: (Int, Int) -> Unit) {
        var ini = 0
        while (ini < lista.size) {
            var fin = ini + 1
            if (ini >= corte) fin = lista.size
            else {
                val k = clave(piezas[lista[ini]])
                while (fin < corte && fin < lista.size && clave(piezas[lista[fin]]) == k) fin++
            }
            ver(ini, fin)
            ini = fin
        }
    }

    private class Calendario {
        private var de = Long.MIN_VALUE
        private var fecha = LocalDate.MIN
        fun en(dia: Long): LocalDate { if (dia != de) { de = dia; fecha = LocalDate.ofEpochDay(dia) }; return fecha }
    }

    fun anios(piezas: List<Pieza>, lista: IntArray, corte: Int, m: Medidas, r: Rotulos): Plano {
        val o = Obra(piezas.size)
        val c = Calendario()
        val g = ArrayList<IntArray>()
        trozos(piezas, lista, corte, { c.en(it.dia).year.toLong() }) { a, b -> g += intArrayOf(a, b) }
        val ch = max(112f, (m.h - m.arriba - m.abajo) / max(g.size, 1))
        val mayor = max(1, g.maxOfOrNull { min(it[1] - it[0], POR_ANIO) } ?: 1)
        val paso = min(min(ch * .46f, m.w * .27f) / sqrt(mayor.toFloat()), 15f)
        val tramos = g.mapIndexed { i, (a, b) ->
            val lado = i % 2 == 1
            val muestra = repartir(lista, a, b, POR_ANIO)
            val y = m.arriba + ch * (i + .5f)
            o.nube(muestra, m.w * if (lado) .67f else .33f, y, paso, paso * 1.08f)
            Tramo(
                if (a >= corte) r.parecidas else c.en(piezas[lista[a]].dia).year.toString(), r.cuantas(b - a), if (lado) 18f else m.w - 18, y - 4, Tramo.Clase.ANIO, b - a, 0, a, b, muestra,
                0f, y - ch / 2, m.w, y + ch / 2, derecha = !lado,
            )
        }
        return Plano(o.x, o.y, o.s, o.en, tramos, lista, m.arriba + ch * g.size)
    }

    fun fechas(piezas: List<Pieza>, lista: IntArray, corte: Int, meses: Boolean, m: Medidas, r: Rotulos): Plano {
        val o = Obra(piezas.size)
        val c = Calendario()
        val ancha = m.w / 390
        val dias = max(m.columnas, (m.columnas * ancha).toInt())
        val col = if (meses) max(max(8, (m.w / 46).toInt()), dias + 2) else dias
        val hueco = if (meses) 3f else 4f
        val borde = 10f
        val s = (m.w - borde * 2 - hueco * (col - 1)) / col
        var y = m.arriba
        val tramos = ArrayList<Tramo>()
        trozos(piezas, lista, corte, { p -> if (meses) c.en(p.dia).let { it.year * 12L + it.monthValue } else p.dia }) { a, b ->
            val dia = c.en(piezas[lista[a]].dia)
            val desde = y
            val fila = y + 38
            for (k in a until b) {
                val i = lista[k]; val n = k - a
                o.x[i] = borde + s / 2 + n % col * (s + hueco); o.y[i] = fila + s / 2 + n / col * (s + hueco); o.s[i] = s; o.en[i] = true
            }
            y = fila + ceil((b - a) / col.toFloat()) * (s + hueco) + 10
            tramos += Tramo(
                if (a >= corte) r.parecidas else if (meses) r.mes(dia) else r.dia(dia), r.cuantas(b - a), borde + 4, desde + 20, Tramo.Clase.FECHA, b - a, 0, a, b, null,
                0f, desde, m.w, y, columnas = col, primeraFila = fila, paso = s + hueco,
            )
        }
        return Plano(o.x, o.y, o.s, o.en, tramos, lista, y)
    }
}
