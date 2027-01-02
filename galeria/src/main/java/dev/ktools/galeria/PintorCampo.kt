package dev.ktools.galeria

import android.content.Context
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import androidx.core.content.res.ResourcesCompat
import dev.ktools.core.Letra
import dev.ktools.core.TemaCampo
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

/** Pinta el campo. Todo llega en dp; la escala la pone quien lo llama. No crea objetos en cada cuadro más que lo imprescindible. */
class PintorCampo(contexto: Context, private val campo: Campo, private val fotos: FotosDelCampo, var tema: TemaCampo) {
    private lateinit var c: Canvas
    var letra = Letra.PUNTOS
    var favoritas: Set<Long> = emptySet()
    var videos: Set<Long> = emptySet()
    var textos = Textos("", "", "")
    /** Sin lo que tapan los mandos, para que no se pierda debajo. */
    var conMandos = true

    class Textos(val compartir: String, val bolsillo: String, val borrar: String)

    private val relleno = Paint(Paint.ANTI_ALIAS_FLAG)
    private val granos = Paint().apply { strokeCap = Paint.Cap.SQUARE }
    private val imagen = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val borde = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = 2.5f }
    private val velo = Paint()
    private val doto = runCatching { ResourcesCompat.getFont(contexto, dev.ktools.core.R.font.doto) }.getOrNull() ?: Typeface.MONOSPACE
    private val deTitulo = Paint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG)
    private val deTexto = Paint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG).apply { typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL) }
    private val caja = RectF()
    private val giro = Matrix()
    private val escalaLetra = contexto.resources.configuration.fontScale.coerceIn(.9f, 1.25f)
    private var densidad = 1f
    private val negro = 0xFF000000.toInt()

    private fun Int.con(a: Float) = (this and 0xFFFFFF) or ((a.coerceIn(0f, 1f) * 255).toInt() shl 24)
    private fun bola(x: Float, y: Float, r: Float, color: Int, a: Float = 1f) { if (a <= .01f || r <= 0) return; relleno.color = color.con(a); c.drawCircle(x, y, r, relleno) }

    private fun texto(t: String, x: Float, y: Float, tamano: Float, color: Int, a: Float, alinea: Paint.Align = Paint.Align.LEFT, titulo: Boolean = false, ancho: Float = 0f) {
        if (a <= .01f) return
        val p = if (titulo) deTitulo else deTexto
        if (titulo) {
            val quiere = if (letra == Letra.PUNTOS) doto else Typeface.DEFAULT_BOLD
            if (p.typeface !== quiere) { p.typeface = quiere; if (quiere === doto) p.fontVariationSettings = "'wght' 900" }
        }
        p.textSize = tamano * escalaLetra
        p.color = color.con(a)
        p.textAlign = alinea
        var s = t
        if (ancho > 0 && p.measureText(s) > ancho) s = s.take(max(1, p.breakText(s, true, ancho - p.measureText("…"), null))).trimEnd() + "…"
        c.drawText(s, x, y - (p.ascent() + p.descent()) / 2, p)
    }

    private fun icono(cual: String, x: Float, y: Float, paso: Float, r: Float, a: Float, color: Int = 0) {
        val t = trazo(cual)
        for (i in t.acento.indices) bola(x + t.xy[i * 2] * paso, y + t.xy[i * 2 + 1] * paso, r, if (color != 0) color else if (t.acento[i]) tema.ac(0f) else tema.ico(x, y, 0f), a)
    }

    fun pintar(lienzo: Canvas, densidad: Float) {
        c = lienzo
        this.densidad = densidad
        fotos.empezarCuadro()
        c.drawColor(tema.fondo)
        val w = campo.w; val h = campo.h
        if (w <= 0) return
        malla()
        val iman = campo.iman
        val lleva = campo.lleva
        if (iman == null) rotulos(if (lleva != null) .25f else 1f)
        val apagado = if (lleva != null) .28f else 1f
        val suelta = campo.abierta
        for (p in campo.activas) {
            if (p === suelta || p.vuelo != null || p === iman?.fotos?.get(0) || lleva != null && p in lleva.fotos) continue
            foto(p, apagado)
        }
        if (iman == null && lleva == null && conMandos) velos()
        if (campo.muroAbre > 0) muro()
        if (lleva != null) destinos(lleva)
        if (suelta != null && suelta.activa) foto(suelta, 1f)
        iman?.fotos?.get(0)?.let { if (it.activa && lleva?.fotos?.contains(it) != true) foto(it, 1f) }
        for (p in campo.activas) if (p.vuelo != null) foto(p, 1f)
        if (lleva != null) { for (i in lleva.fotos.indices.reversed()) foto(lleva.fotos[i], 1f); carga(lleva) }
        fotos.terminarCuadro()
    }

    // ---- La trama

    private class Tanda(val color: Int, val lado: Float) { val xy = FloatArray(1024); var n = 0 }
    private val tandas = HashMap<Long, Tanda>()

    private fun grano(x: Float, y: Float, lado: Float, color: Int) {
        val t = tandas.getOrPut(color.toLong() shl 32 or lado.toRawBits().toLong()) { Tanda(color, lado) }
        t.xy[t.n++] = x; t.xy[t.n++] = y
        if (t.n == t.xy.size) vaciar(t)
    }
    private fun vaciar(t: Tanda) { if (t.n == 0) return; granos.color = t.color; granos.strokeWidth = t.lado; c.drawPoints(t.xy, 0, t.n, granos); t.n = 0 }

    private fun malla() {
        val paso = 17f
        val w = campo.w; val h = campo.h
        val dedo = campo.dedos.values.firstOrNull()
        val seg = (campo.ahora % 1_000_000) / 1000f
        if (tandas.size > 600) tandas.clear()
        var y = paso / 2
        while (y < h) {
            var x = w % paso / 2
            while (x <= w) {
                var px = x; var py = y; var b = 0f; var fase = 99f; var oy = 0f
                for (i in campo.ondas.indices) {
                    val o = campo.ondas[i]
                    val e = (campo.ahora - o.t) / 1000f
                    val dis = hypot(x - o.x, y - o.y)
                    val q = (dis - e * 480) / 34
                    if (q > -3 && q < 3) {
                        val f = exp(-q * q) * o.f * (1 - e / 1.3f).coerceIn(0f, 1f)
                        b += f
                        if (abs(q * 34) < abs(fase)) { fase = q * 34; oy = o.y }
                        if (dis > 1) { px += (x - o.x) / dis * f * 5; py += (y - o.y) / dis * f * 5 }
                    }
                }
                if (dedo != null) {
                    val dis = hypot(x - dedo.x, y - dedo.y) + .1f
                    if (dis < 200) { val f = exp(-dis * dis / 5000); px += (x - dedo.x) / dis * f * 8; py += (y - dedo.y) / dis * f * 8; b += f * .5f }
                }
                // En escalones, para pintar de una vez todos los que van iguales.
                val fuerza = (min(b, 1.2f) * 8).roundToInt() / 8f
                grano(px, py, 1.5f + fuerza * 1.9f, tema.malla(x, y, seg, b, fase, oy).con(min(.9f, tema.base + fuerza * .5f)))
                x += paso
            }
            y += paso
        }
        for (t in tandas.values) vaciar(t)
    }

    // ---- Rótulos y fotos

    private fun rotulos(fuerza: Float) {
        val w = campo.w; val h = campo.h
        for (n in 0..3) {
            val a = (1 - abs(campo.z - n) * 2.4f).coerceIn(0f, 1f) * fuerza
            if (a <= 0) continue
            for (t in campo.plano(n).tramos) {
                val y = t.y - campo.rueda[n]
                if (y > h + 60) break
                if (y < -30) continue
                when (t.clase) {
                    Tramo.Clase.ALBUM -> texto(t.titulo, t.x, y, 18f, tema.titulo(t.x, y, 0f), a, Paint.Align.CENTER, titulo = true, ancho = t.ancho - 16)
                    Tramo.Clase.ANIO -> {
                        val lado = if (t.derecha) Paint.Align.RIGHT else Paint.Align.LEFT
                        texto(t.titulo, t.x, y, if (t.titulo.length > 5) 20f else 38f, tema.titulo(t.x, y, 0f), a, lado, titulo = true)
                        texto(t.detalle, t.x, y + 30, 15f, tema.suave, a, lado)
                    }
                    Tramo.Clase.FECHA -> texto(t.titulo, t.x, y, 15.5f, tema.tinta, a, ancho = w - 28)
                }
            }
        }
    }

    private fun foto(p: Pieza, fuerza: Float) {
        val a = p.a * fuerza
        if (a < .012f || p.w < .5f || p.x + p.w / 2 < 0 || p.x - p.w / 2 > campo.w || p.y + p.h / 2 < 0 || p.y - p.h / 2 > campo.h) return
        val s = 1 - .13f * p.marca // las elegidas encogen un poco
        val lado = min(p.w, p.h)
        val f = ((lado - 9) / 9).coerceIn(0f, 1f) // de punto de color a foto
        val im = if (f > 0) fotos.imagen(p.id, max(p.w, p.h) * densidad) else null
        if (f < 1 || im == null) {
            val sabido = fotos.color(p.id)
            val color = if (sabido != 0) sabido else mezclar(tema.fondo, tema.suave, .35f + (p.id % 7) * .06f)
            if (f < 1) bola(p.x, p.y, lado / 2 * .88f, color, a * (1 - if (im != null) f * .6f else 0f))
            if (im == null) {
                if (f > 0) { relleno.color = mezclar(tema.fondo, color, .45f).con(a * f); caja(p); c.drawRoundRect(caja, redondo(p), redondo(p), relleno) }
                if (f <= 0) return
            }
        }
        if (im != null) {
            p.proporcion = im.mapa.width.toFloat() / im.mapa.height // la de verdad: Android no siempre cuenta el giro
            caja(p)
            val k = max(p.w / im.mapa.width, p.h / im.mapa.height) * s
            giro.setScale(k, k)
            giro.postTranslate(p.x - im.mapa.width * k / 2, p.y - im.mapa.height * k / 2)
            im.pincel.setLocalMatrix(giro)
            imagen.shader = im.pincel
            imagen.alpha = (a * f * 255).toInt()
            c.drawRoundRect(caja, redondo(p), redondo(p), imagen)
        }
        if (p.marca > .01f && lado > 24) {
            caja(p)
            borde.color = tema.ac(0f).con(a * p.marca)
            c.drawRoundRect(caja, redondo(p), redondo(p), borde)
            val r = if (lado > 60) 12f else 7f
            val x = caja.right - r - 3; val y = caja.top + r + 3
            bola(x, y, r * p.marca, tema.ac(0f), a)
            icono("hecho", x, y, r * .155f, r * .075f, a * p.marca, if (luz(tema.ac(0f)) > .5f) negro else -1)
        }
        if (p.w > 60 && p.w < campo.w * .5f) {
            if (p.id in favoritas) { val x = p.x - p.w / 2 + 17; val y = p.y + p.h / 2 - 17; bola(x, y, 12f, negro, a * .6f); icono("estrella", x, y, 1.9f, .85f, a, -1) }
            if (p.id in videos) { val x = p.x + p.w / 2 - 17; val y = p.y + p.h / 2 - 17; bola(x, y, 12f, negro, a * .6f); icono("video", x + .5f, y, 1.7f, .85f, a, -1) }
        }
    }
    private fun caja(p: Pieza) { val s = .5f - .065f * p.marca; caja.set(p.x - p.w * s, p.y - p.h * s, p.x + p.w * s, p.y + p.h * s) }
    private fun redondo(p: Pieza) = if (min(p.w, p.h) > campo.w * .6f) 6f else min(12f, p.w * .1f)

    private var firma = ""
    private var veloArriba: Shader? = null
    private var veloAbajo: Shader? = null

    /** Las listas pasan por debajo de los mandos sin estorbar. */
    private fun velos() {
        val w = campo.w; val h = campo.h; val y0 = campo.arriba; val y1 = h - campo.abajo - 14
        val f = "${tema.fondo} $h $y0 $y1"
        if (f != firma) {
            firma = f
            val sitios = floatArrayOf(0f, .78f, 1f)
            veloArriba = LinearGradient(0f, 0f, 0f, y0 + 4, intArrayOf(tema.fondo, tema.fondo, tema.fondo.con(0f)), sitios, Shader.TileMode.CLAMP)
            veloAbajo = LinearGradient(0f, h, 0f, y1, intArrayOf(tema.fondo, tema.fondo, tema.fondo.con(0f)), sitios, Shader.TileMode.CLAMP)
        }
        velo.alpha = ((4 - campo.z).coerceIn(0f, 1f) * 255).toInt()
        if (campo.rueda[campo.z.roundToInt().coerceIn(0, 3)] > 1 || campo.z > 1.4f) { velo.shader = veloArriba; c.drawRect(0f, 0f, w, y0 + 4, velo) }
        velo.shader = veloAbajo
        c.drawRect(0f, y1, w, h, velo)
    }

    // ---- Los destinos

    private fun ruido(a: Int, b: Int = 0, d: Int = 0): Float { val s = sin(a * 127.1 + b * 311.7 + d * 74.7) * 43758.5453; return (s - floor(s)).toFloat() }

    private fun muro() {
        val w = campo.w; val h = campo.h; val paso = 9f
        val e = 1 - (1 - campo.muroAbre).pow(3)
        val seg = (campo.ahora % 1_000_000) / 1000f
        val cerca = campo.muroCerca
        val alto = (128 + campo.bordeAbajo) * e
        val boca = (16 + cerca * 42) * e
        val desde = if (campo.lleva != null) 96f else 0f
        val acento = if (luz(tema.fondo) > .5f) mezclar(tema.ac(0f), -1, .35f) else tema.ac(0f)
        for (i in 0..(w / paso).toInt() + 1) {
            val x = i * paso
            if (x < desde) continue
            val alt = alto * (.84f + .2f * ruido(i, floor(seg * 2.2f).toInt()) * ruido(i, 3)) - max(0f, 1 - abs(x - campo.muroX) / 90) * cerca * 30
            relleno.color = negro
            c.drawRect(x - paso / 2 - .5f, h - alt, x + paso / 2 + .5f, h + 1, relleno)
            var y = h - alt + 4
            var j = 0
            while (y < h) {
                val q = ruido(i, j, floor(seg * 2.6f + ruido(i, j) * 5).toInt())
                val ry = (y - (h - alto * .5f)) / (alto * .5f + 1)
                val h2 = 1 - ry * ry
                val lim = if (h2 > 0) boca * sqrt(h2) * (.8f + .4f * ruido(j, floor(seg * 4).toInt())) else 0f
                val dx = abs(x - campo.muroX)
                val borde = abs(dx - lim) < paso * .7f && lim > 4
                if (dx >= lim - paso * .7f && (borde || q > .34f)) {
                    val ancho = if (q > .8f && !borde) paso * .9f else 3.2f
                    relleno.color = (if (borde || q > .9f) acento else -1).con((if (borde) 1f else if (q > .9f) .95f else .12f + q * .45f) * e)
                    c.drawRect(x - ancho / 2, y - 1.6f, x + ancho / 2, y + 1.6f, relleno)
                }
                y += paso; j++
            }
        }
        if (campo.lleva != null) {
            val x = w / 2 + 48; val y = h - campo.bordeAbajo - 23
            relleno.color = negro.con(.85f * e)
            c.drawRoundRect(x - 40, y - 14, x + 40, y + 14, 14f, 14f, relleno)
            texto(textos.borrar, x, y, 15f, -1, e, Paint.Align.CENTER)
        }
    }

    private fun destinos(o: Campo.Lleva) {
        val w = campo.w; val fondo = campo.h - campo.bordeAbajo; val techo = campo.bordeArriba
        val e = ((campo.ahora - o.t) / 260f).coerceIn(0f, 1f)
        val seg = if (campo.calma) 0f else (campo.ahora % 1_000_000) / 1000f
        relleno.color = tema.fondo.con(.82f * e)
        c.drawRect(0f, 0f, w, techo + 62, relleno)
        val arriba = o.zona === Destino.Compartir
        for (i in 0..(w / 11).toInt()) { val x = i * 11 + 5f; bola(x, techo + 12 + sin(i * .5f + seg * 2) * if (arriba) 5 else 2, if (arriba) 2.6f else 1.6f, tema.ico(x, 0f, seg), e * (1 - abs(x - w / 2) / w)) }
        texto(textos.compartir, w / 2, techo + 38, if (arriba) 18f else 15f, tema.tinta, e, Paint.Align.CENTER)
        val si = o.zona === Destino.Estrella
        for (k in 0..1) icono("estrella", if (k == 0) 34f else w - 34, techo + 42, if (si) 4f else 3.1f, if (si) 1.7f else 1.2f, e, tema.canal("estrella", 0f, 0f, seg))
        val b = o.zona === Destino.Bolsillo
        val by = fondo - 70
        bola(48f, by + 8, 62f, tema.fondo, e * .75f)
        for (j in 0 until 26) { val a = j * Planos.TAU / 26 + seg * .25f; val r = if (b) 41 else 34; bola(48 + cos(a) * r, by + sin(a) * r, if (b) 2.2f else 1.6f, tema.canal("bolsillo", 0f, 0f, seg), e) }
        icono("bolsillo", 48f, by, 3.2f, 1.25f, e)
        texto(textos.bolsillo, 48f, fondo - 18, 14f, tema.tinta, e, Paint.Align.CENTER)
        for (q in o.satelites) {
            val en = o.zona === q
            q.foco += ((if (en) 1f else 0f) - q.foco) * .2f
            val r = 29 + q.foco * 9
            bola(q.x, q.y, r + 9, tema.fondo, e * .8f)
            for (i in q.colores.indices) {
                val d = r / 5.2f * sqrt(i + .4f); val a = i * Planos.ORO + seg * q.foco
                val color = fotos.color(q.colores[i])
                bola(q.x + cos(a) * d, q.y + sin(a) * d, 2.5f + q.foco, if (color != 0) color else tema.suave, e)
            }
            texto(q.nombre, q.x, q.y + r + 15, if (en) 16f else 14f, if (en) tema.rotulo else tema.tinta, e, Paint.Align.CENTER, ancho = w / 3 - 8)
        }
    }

    /** El círculo que se cierra al mantener, y cuántas se llevan. */
    private fun carga(o: Campo.Lleva) {
        if (!o.movida && !o.atrae) {
            val k = ((campo.ahora - o.t) / Campo.CIRCULO.toFloat()).coerceIn(0f, 1f)
            for (i in 0 until 40) {
                val a = i * Planos.TAU / 40 - PI.toFloat() / 2
                val ya = i / 40f < k
                bola(o.x + cos(a) * 82, o.y + sin(a) * 82, if (ya) 2.3f else 1.2f, if (ya) tema.ac(0f) else tema.tinta, if (ya) 1f else .4f)
            }
        }
        val cuantas = o.fotos.size + o.resto.size
        if (cuantas > 1) {
            val x = o.x + 46; val y = o.y - 50
            relleno.color = tema.ac(0f)
            c.drawRoundRect(x - 19, y - 14, x + 19, y + 14, 14f, 14f, relleno)
            texto(cuantas.toString(), x, y + 1, 16f, if (luz(tema.ac(0f)) > .5f) negro else -1, 1f, Paint.Align.CENTER)
        }
    }
}
