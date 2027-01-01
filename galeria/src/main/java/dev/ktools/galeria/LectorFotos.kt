package dev.ktools.galeria

import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import java.io.File
import java.nio.FloatBuffer
import java.nio.LongBuffer
import java.util.Locale
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.roundToInt
import kotlin.math.sqrt

private const val LADO = 256
private const val LARGO = 64

private fun abrirRed(archivo: File, hilos: Int): OrtSession = OrtSession.SessionOptions().use {
    it.setIntraOpNumThreads(hilos)
    it.setCPUArenaAllocator(false)
    OrtEnvironment.getEnvironment().createSession(archivo.path, it)
}

private fun OrtSession.primera(entrada: OnnxTensor): FloatArray = entrada.use {
    run(mapOf(inputNames.first() to it)).use { r ->
        val b = (r[0] as OnnxTensor).floatBuffer
        FloatArray(b.remaining()).also(b::get)
    }
}

/**
 * Resume lo que se ve en una foto en 768 números con SigLIP 2 (Google, Apache 2.0). Una frase que describe la foto da
 * números parecidos: por eso se puede buscar "perro en la playa". No reconoce de quién es una cara.
 */
class LectorFotos(modelo: File, hilos: Int) : AutoCloseable {
    private val red = abrirRed(modelo, hilos)

    fun leer(imagen: Puntos): ByteArray {
        val datos = FloatArray(3 * LADO * LADO)
        val pasoX = imagen.ancho.toFloat() / LADO
        val pasoY = imagen.alto.toFloat() / LADO
        // Al achicar se promedian varios puntos, como al entrenarla.
        val nx = ceil(pasoX).toInt().coerceIn(1, 8)
        val ny = ceil(pasoY).toInt().coerceIn(1, 8)
        val color = FloatArray(3)
        for (y in 0 until LADO) for (x in 0 until LADO) {
            var r = 0f; var g = 0f; var b = 0f
            for (j in 0 until ny) for (i in 0 until nx) {
                imagen.muestra((x + (i + 0.5f) / nx) * pasoX - 0.5f, (y + (j + 0.5f) / ny) * pasoY - 0.5f, color)
                b += color[0]; g += color[1]; r += color[2]
            }
            val n = nx * ny
            val i = y * LADO + x
            datos[i] = r / n
            datos[LADO * LADO + i] = g / n
            datos[2 * LADO * LADO + i] = b / n
        }
        val v = red.primera(OnnxTensor.createTensor(OrtEnvironment.getEnvironment(), FloatBuffer.wrap(datos), longArrayOf(1, 3, LADO.toLong(), LADO.toLong())))
        // Cada número cabe en un byte: 10 000 fotos ocupan menos de 8 MB.
        val mayor = v.maxOf { abs(it) }.coerceAtLeast(1e-9f)
        return ByteArray(v.size) { (v[it] / mayor * 127).roundToInt().toByte() }
    }

    override fun close() = red.close()
}

class LectorFrases(modelo: File, vocabulario: File) : AutoCloseable {
    private val red = abrirRed(modelo, 4)
    private val piezas = Vocabulario(vocabulario.readText().split("\n"))

    fun leer(frase: String): FloatArray =
        red.primera(OnnxTensor.createTensor(OrtEnvironment.getEnvironment(), LongBuffer.wrap(piezas.numeros(frase)), longArrayOf(1, LARGO.toLong())))

    override fun close() = red.close()
}

/** Parte una frase en las piezas que conoce el modelo. Las dos primeras son el relleno y el final. */
class Vocabulario(piezas: List<String>) {
    private val orden = HashMap<String, Int>(piezas.size * 2).apply { piezas.forEachIndexed { i, p -> put(p, i) } }

    fun numeros(frase: String): LongArray {
        val p = ArrayList<String>()
        frase.lowercase(Locale.ROOT).replace(' ', '▁').codePoints().forEach { c ->
            val letra = String(Character.toChars(c))
            if (letra in orden) p += letra else letra.toByteArray().forEach { p += "<0x%02X>".format(it) }
        }
        // Une una y otra vez la pareja vecina cuya unión aparece antes en la lista.
        while (p.size > 1) {
            var mejor = Int.MAX_VALUE
            var donde = 0
            for (i in 0 until p.size - 1) {
                val lugar = orden[p[i] + p[i + 1]] ?: continue
                if (lugar < mejor) { mejor = lugar; donde = i }
            }
            if (mejor == Int.MAX_VALUE) break
            p[donde] += p.removeAt(donde + 1)
        }
        val salida = LongArray(LARGO)
        val n = minOf(p.size, LARGO - 1)
        for (i in 0 until n) salida[i] = orden.getValue(p[i]).toLong()
        salida[n] = 1
        return salida
    }
}

/** Los resúmenes de todas las fotos, seguidos en memoria para compararlos de una pasada. */
class Resumenes(private val ids: LongArray, private val datos: ByteArray) {
    /** Las [cuantas] fotos más parecidas a una de ellas. */
    fun comoEsta(id: Long, cuantas: Int): List<Long> {
        val k = ids.indexOf(id)
        if (k < 0) return emptyList()
        val largo = datos.size / ids.size
        return parecidas(FloatArray(largo) { datos[k * largo + it].toFloat() }, desde = 0f).filter { it != id }.take(cuantas)
    }

    /** De la más a la menos parecida, solo las que pasan de [desde]. */
    fun parecidas(frase: FloatArray, desde: Float): List<Long> {
        val largo = frase.size
        if (datos.size != ids.size * largo) return emptyList()
        return ids.indices.mapNotNull { i ->
            var producto = 0f
            var suma = 0
            for (k in 0 until largo) {
                val b = datos[i * largo + k].toInt()
                producto += b * frase[k]
                suma += b * b
            }
            val parecido = if (suma == 0) 0f else producto / sqrt(suma.toFloat())
            if (parecido > desde) ids[i] to parecido else null
        }.sortedByDescending { it.second }.map { it.first }
    }
}
