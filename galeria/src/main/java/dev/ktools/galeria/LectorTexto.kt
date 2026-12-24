package dev.ktools.galeria

import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import java.nio.FloatBuffer
import kotlin.math.atan2
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

/** Una imagen como lista de colores ARGB. */
class Puntos(val color: IntArray, val ancho: Int, val alto: Int)

/**
 * Lee el texto de una imagen sin salir del teléfono. Usa dos redes de PaddleOCR (Apache 2.0): una señala dónde hay
 * renglones y la otra lee cada uno. No depende de Android para poder probarlo también en una computadora.
 */
class LectorTexto(zonas: ByteArray, letras: ByteArray, private val alfabeto: String, hilos: Int) : AutoCloseable {
    private val entorno = OrtEnvironment.getEnvironment()
    private val opciones = OrtSession.SessionOptions().apply {
        setIntraOpNumThreads(hilos)
        setMemoryPatternOptimization(false) // cada foto y cada renglón tienen otra medida
        setCPUArenaAllocator(false)
    }
    private val redZonas = entorno.createSession(zonas, opciones)
    private val redLetras = entorno.createSession(letras, opciones)

    /** Un renglón: su centro, el ángulo en radianes y sus medidas. */
    private class Zona(val x: Float, val y: Float, val angulo: Float, val ancho: Float, val alto: Float)

    /** Los renglones de arriba abajo. [seguir] permite dejarlo a medias. */
    fun leer(imagen: Puntos, seguir: () -> Boolean = { true }): List<String> {
        if (min(imagen.ancho, imagen.alto) < 16) return emptyList()
        return buscarZonas(imagen).sortedWith(compareBy({ (it.y / max(it.alto, 1f)).roundToInt() * it.alto }, { it.x }))
            .mapNotNull { if (seguir()) leerZona(imagen, it) else null }
    }

    private fun buscarZonas(imagen: Puntos): List<Zona> {
        val escala = min(1f, LADO_ZONAS.toFloat() / max(imagen.ancho, imagen.alto))
        // La red necesita medidas múltiplos de 32.
        val an = max(32, (imagen.ancho * escala / 32).roundToInt() * 32)
        val al = max(32, (imagen.alto * escala / 32).roundToInt() * 32)
        val datos = FloatArray(3 * an * al)
        val pasoX = imagen.ancho.toFloat() / an
        val pasoY = imagen.alto.toFloat() / al
        val color = FloatArray(3)
        for (y in 0 until al) for (x in 0 until an) {
            imagen.muestra((x + 0.5f) * pasoX - 0.5f, (y + 0.5f) * pasoY - 0.5f, color)
            for (c in 0..2) datos[c * an * al + y * an + x] = color[c]
        }
        val mapa = correr(redZonas, datos, longArrayOf(1, 3, al.toLong(), an.toLong()))
        return agrupar(mapa, an, al).map { z ->
            // De la imagen reducida a la original. Las dos escalas son casi iguales, así que el ángulo se conserva.
            Zona((z.x + 0.5f) * pasoX, (z.y + 0.5f) * pasoY, z.angulo, z.ancho * pasoX, z.alto * pasoY)
        }
    }

    /** Junta los puntos vecinos que la red marcó como texto y envuelve cada grupo en el rectángulo más pequeño. */
    private fun agrupar(mapa: FloatArray, an: Int, al: Int): List<Zona> {
        val marcado = BooleanArray(an * al)
        // Cada punto marca también a sus vecinos de abajo y a la derecha: une letras separadas por un hilo.
        for (y in 0 until al) for (x in 0 until an) if (mapa[y * an + x] > UMBRAL_PUNTO) {
            marcado[y * an + x] = true
            if (x + 1 < an) marcado[y * an + x + 1] = true
            if (y + 1 < al) marcado[(y + 1) * an + x] = true
            if (x + 1 < an && y + 1 < al) marcado[(y + 1) * an + x + 1] = true
        }
        val pila = IntArray(an * al)
        val zonas = ArrayList<Zona>()
        for (inicio in marcado.indices) {
            if (!marcado[inicio]) continue
            var tope = 0
            pila[tope++] = inicio
            marcado[inicio] = false
            var suma = 0f
            var cuantos = 0
            val izquierda = HashMap<Int, Int>()
            val derecha = HashMap<Int, Int>()
            while (tope > 0) {
                val i = pila[--tope]
                val x = i % an
                val y = i / an
                suma += mapa[i]
                cuantos++
                izquierda[y] = min(izquierda[y] ?: x, x)
                derecha[y] = max(derecha[y] ?: x, x)
                for (dy in -1..1) for (dx in -1..1) {
                    val nx = x + dx
                    val ny = y + dy
                    if (nx in 0 until an && ny in 0 until al && marcado[ny * an + nx]) {
                        marcado[ny * an + nx] = false
                        pila[tope++] = ny * an + nx
                    }
                }
            }
            if (cuantos < 12 || suma / cuantos < UMBRAL_ZONA) continue
            val bordes = izquierda.map { floatArrayOf(it.value.toFloat(), it.key.toFloat()) } + derecha.map { floatArrayOf(it.value.toFloat(), it.key.toFloat()) }
            val z = rectangulo(bordes) ?: continue
            if (min(z.ancho, z.alto) < 3) continue
            // La red marca solo el corazón del renglón: se ensancha lo mismo que al entrenarla.
            val margen = z.ancho * z.alto * 1.6f / (2 * (z.ancho + z.alto))
            zonas += Zona(z.x, z.y, z.angulo, z.ancho + 2 * margen, z.alto + 2 * margen)
            if (zonas.size >= MAXIMO_ZONAS) break
        }
        return zonas
    }

    private fun rectangulo(puntos: List<FloatArray>): Zona? {
        val borde = envolvente(puntos)
        if (borde.size < 3) return null
        var mejor: Zona? = null
        var menor = Float.MAX_VALUE
        for (i in borde.indices) {
            val a = borde[i]
            val b = borde[(i + 1) % borde.size]
            val angulo = atan2(b[1] - a[1], b[0] - a[0])
            val c = cos(angulo)
            val s = sin(angulo)
            var u0 = Float.MAX_VALUE; var u1 = -Float.MAX_VALUE; var v0 = Float.MAX_VALUE; var v1 = -Float.MAX_VALUE
            for (p in borde) {
                val u = p[0] * c + p[1] * s
                val v = p[1] * c - p[0] * s
                u0 = min(u0, u); u1 = max(u1, u); v0 = min(v0, v); v1 = max(v1, v)
            }
            val area = (u1 - u0 + 1) * (v1 - v0 + 1)
            if (area < menor) {
                menor = area
                val u = (u0 + u1) / 2
                val v = (v0 + v1) / 2
                mejor = Zona(u * c - v * s, u * s + v * c, angulo, u1 - u0 + 1, v1 - v0 + 1)
            }
        }
        return mejor?.let(::horizontal)
    }

    /** Deja el ángulo entre -45° y 45°. Si aun así es una columna alta y estrecha, el texto va de lado. */
    private fun horizontal(z: Zona): Zona {
        var angulo = z.angulo
        var ancho = z.ancho
        var alto = z.alto
        while (angulo > CUARTO / 2) { angulo -= CUARTO; ancho = alto.also { alto = ancho } }
        while (angulo < -CUARTO / 2) { angulo += CUARTO; ancho = alto.also { alto = ancho } }
        if (alto > ancho * 1.5f) { angulo -= CUARTO; ancho = alto.also { alto = ancho } }
        return Zona(z.x, z.y, angulo, ancho, alto)
    }

    private fun envolvente(puntos: List<FloatArray>): List<FloatArray> {
        val p = puntos.sortedWith(compareBy({ it[0] }, { it[1] }))
        if (p.size < 3) return p
        fun mitad(lista: List<FloatArray>): List<FloatArray> {
            val h = ArrayList<FloatArray>()
            for (q in lista) {
                while (h.size > 1 && giro(h[h.size - 2], h[h.size - 1], q) <= 0) h.removeAt(h.size - 1)
                h += q
            }
            return h.dropLast(1)
        }
        return mitad(p) + mitad(p.reversed())
    }

    private fun giro(a: FloatArray, b: FloatArray, c: FloatArray) = (b[0] - a[0]) * (c[1] - a[1]) - (b[1] - a[1]) * (c[0] - a[0])

    private fun leerZona(imagen: Puntos, z: Zona): String? {
        val ancho = ceil(ALTO_LETRA * z.ancho / z.alto).toInt().coerceIn(8, 3200)
        val total = max(ancho, 320) // más corto que lo visto al entrenarla lee peor: se rellena
        val datos = FloatArray(3 * ALTO_LETRA * total)
        val c = cos(z.angulo)
        val s = sin(z.angulo)
        val paso = z.alto / ALTO_LETRA
        val veces = ceil(paso).toInt().coerceIn(1, 4) // con letras grandes se promedian varios puntos
        val color = FloatArray(3)
        for (y in 0 until ALTO_LETRA) for (x in 0 until ancho) {
            var r = 0f; var g = 0f; var b = 0f
            for (j in 0 until veces) for (i in 0 until veces) {
                val u = (x + (i + 0.5f) / veces) * z.ancho / ancho - z.ancho / 2
                val v = (y + (j + 0.5f) / veces) * paso - z.alto / 2
                imagen.muestra(z.x + u * c - v * s - 0.5f, z.y + u * s + v * c - 0.5f, color)
                r += color[0]; g += color[1]; b += color[2]
            }
            val n = veces * veces
            val i = y * total + x
            datos[i] = r / n
            datos[ALTO_LETRA * total + i] = g / n
            datos[2 * ALTO_LETRA * total + i] = b / n
        }
        val salida = correr(redLetras, datos, longArrayOf(1, 3, ALTO_LETRA.toLong(), total.toLong()))
        val clases = alfabeto.length + 1
        val texto = StringBuilder()
        var confianza = 0f
        var antes = 0
        for (t in 0 until salida.size / clases) {
            var mejor = 0
            for (k in 1 until clases) if (salida[t * clases + k] > salida[t * clases + mejor]) mejor = k
            if (mejor != 0 && mejor != antes) { // 0 es "nada"; dos iguales seguidas son la misma letra
                texto.append(alfabeto[mejor - 1])
                confianza += salida[t * clases + mejor]
            }
            antes = mejor
        }
        if (texto.isBlank() || confianza / texto.length < CONFIANZA) return null
        return texto.trim().toString()
    }

    private fun correr(red: OrtSession, datos: FloatArray, forma: LongArray): FloatArray =
        OnnxTensor.createTensor(entorno, FloatBuffer.wrap(datos), forma).use { entrada ->
            red.run(mapOf(red.inputNames.first() to entrada)).use { r ->
                val b = (r[0] as OnnxTensor).floatBuffer
                FloatArray(b.remaining()).also(b::get)
            }
        }

    /** Color entre cuatro puntos, de -1 a 1 y en el orden azul, verde, rojo que usan las dos redes. */
    private fun Puntos.muestra(x: Float, y: Float, destino: FloatArray) {
        val cx = x.coerceIn(0f, ancho - 1f)
        val cy = y.coerceIn(0f, alto - 1f)
        val x0 = cx.toInt()
        val y0 = cy.toInt()
        val x1 = min(x0 + 1, ancho - 1)
        val y1 = min(y0 + 1, alto - 1)
        val fx = cx - x0
        val fy = cy - y0
        val a = color[y0 * ancho + x0]
        val b = color[y0 * ancho + x1]
        val c = color[y1 * ancho + x0]
        val d = color[y1 * ancho + x1]
        for (k in 0..2) {
            val m = 8 * k
            val arriba = (a shr m and 255) * (1 - fx) + (b shr m and 255) * fx
            val abajo = (c shr m and 255) * (1 - fx) + (d shr m and 255) * fx
            destino[k] = (arriba * (1 - fy) + abajo * fy) / 127.5f - 1f
        }
    }

    override fun close() {
        redZonas.close()
        redLetras.close()
        opciones.close()
    }

    private companion object {
        const val LADO_ZONAS = 1280
        const val ALTO_LETRA = 48
        const val MAXIMO_ZONAS = 400
        const val UMBRAL_PUNTO = 0.3f
        const val UMBRAL_ZONA = 0.5f
        const val CONFIANZA = 0.6f
        const val CUARTO = (Math.PI / 2).toFloat()
    }
}
