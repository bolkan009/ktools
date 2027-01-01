package dev.ktools.galeria

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Shader
import android.os.Build
import android.provider.MediaStore
import android.util.LruCache
import android.util.Size
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import kotlin.math.max

/**
 * Las imágenes y los colores de los puntos. Se pide lo que se ve en cada cuadro y llega después: mientras tanto, el punto sigue siendo un punto.
 * El color de cada foto se calcula una vez y se guarda en el teléfono. Todo se usa desde el hilo principal, menos la lectura.
 */
class FotosDelCampo(contexto: Context, private val alcance: CoroutineScope, private val alLlegar: () -> Unit) {
    class Imagen(val mapa: Bitmap) { val pincel = BitmapShader(mapa, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP) }
    private class Hallazgo(val mapa: Bitmap?, val color: Int)

    private val app = contexto.applicationContext
    private val archivo = File(app.cacheDir, "colores-1")
    private var medios: Map<Long, Medio> = emptyMap()
    private val chicas = object : LruCache<Long, Imagen>(40 * 1024 * 1024) { override fun sizeOf(key: Long, value: Imagen) = value.mapa.allocationByteCount }
    private val grandes = object : LruCache<Long, Imagen>(48 * 1024 * 1024) { override fun sizeOf(key: Long, value: Imagen) = value.mapa.allocationByteCount }
    private val colores = HashMap<Long, Long>() // modificado en los 32 bits altos, color en los bajos
    private val fallidas = HashSet<Long>()
    private val leyendo = HashSet<Long>()
    private var nuevos = 0

    // Lo que falta en el cuadro que se está pintando.
    private val porGrandes = LinkedHashSet<Long>()
    private val porChicas = LinkedHashSet<Long>()
    private val porColores = LinkedHashSet<Long>()
    private var aviso = CompletableDeferred<Unit>()

    init {
        alcance.launch {
            val leidos = withContext(Dispatchers.IO) { runCatching { leerColores() }.getOrDefault(emptyMap()) }
            leidos.forEach { (id, v) -> colores.putIfAbsent(id, v) }
            alLlegar()
            repeat(4) { launch { trabajar() } }
            launch { while (true) { delay(5000); if (nuevos > 0) guardarColores() } }
        }
    }

    fun poner(lista: List<Medio>) {
        val antes = medios
        medios = lista.associateBy { it.id }
        // Una foto que cambió, por ejemplo al limpiar su ubicación, se vuelve a leer.
        for ((id, m) in medios) if (antes[id].let { it != null && it.modificado != m.modificado }) { chicas.remove(id); grandes.remove(id); fallidas -= id }
    }

    fun liberar() { chicas.evictAll(); grandes.evictAll() }

    fun empezarCuadro() { porGrandes.clear(); porChicas.clear(); porColores.clear() }
    fun terminarCuadro() { if (porGrandes.isNotEmpty() || porChicas.isNotEmpty() || porColores.isNotEmpty()) aviso.complete(Unit) }

    /** La imagen para pintarla con [lado] píxeles, o la mejor que haya. */
    fun imagen(id: Long, lado: Float): Imagen? {
        val quiereGrande = lado > LADO_CHICA * 1.25f
        if (quiereGrande) {
            grandes.get(id)?.let { return it }
            medios[id]?.let(Imagenes::miniaturaEnMemoria)?.let { m -> return Imagen(m).also { grandes.put(id, it) } }
            if (id !in fallidas) porGrandes += id
        }
        chicas.get(id)?.let { return it }
        if (!quiereGrande && id !in fallidas) porChicas += id
        return null
    }

    /** 0 si todavía no se sabe. */
    fun color(id: Long): Int {
        val m = medios[id] ?: return 0
        val v = colores[id]
        if (v != null && (v ushr 32).toInt() == (m.modificado / 1000).toInt()) return v.toInt()
        if (id !in fallidas) porColores += id
        return 0
    }

    private fun siguiente(): Pair<Long, Int>? {
        for ((que, l) in listOf(porGrandes, porChicas, porColores).withIndex()) {
            val i = l.iterator()
            while (i.hasNext()) { val id = i.next(); i.remove(); if (id !in leyendo) return id to que }
        }
        return null
    }

    private suspend fun trabajar() {
        while (true) {
            val (id, que) = siguiente() ?: run { aviso.await(); if (aviso.isCompleted) aviso = CompletableDeferred(); null } ?: continue
            val m = medios[id] ?: continue
            leyendo += id
            if (que == 0) {
                val mapa = Imagenes.miniatura(app, m)
                if (mapa == null) fallidas += id else grandes.put(id, Imagen(mapa))
            } else {
                val h = withContext(Dispatchers.IO) { leerChica(m) }
                if (h == null) fallidas += id else {
                    h.mapa?.let { chicas.put(id, Imagen(it)) }
                    colores[id] = (m.modificado / 1000 shl 32) or (h.color.toLong() and 0xFFFFFFFFL)
                    nuevos++
                }
            }
            leyendo -= id
            alLlegar()
        }
    }

    @Suppress("DEPRECATION")
    private fun leerChica(m: Medio): Hallazgo? = try {
        val mapa = when {
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q -> app.contentResolver.loadThumbnail(m.uri, Size(LADO_CHICA, LADO_CHICA), null)
            m.esVideo -> MediaStore.Video.Thumbnails.getThumbnail(app.contentResolver, m.id, MediaStore.Video.Thumbnails.MINI_KIND, null)
            else -> Imagenes.decodificar(app, m, LADO_CHICA, porSoftware = true)
        }
        mapa?.let {
            val legible = if (Build.VERSION.SDK_INT >= 26 && it.config == Bitmap.Config.HARDWARE) it.copy(Bitmap.Config.ARGB_8888, false) else it
            val w = legible.width; val h = legible.height; val salto = max(1, max(w, h) / 16)
            val px = ArrayList<Int>(300)
            for (y in 0 until h step salto) for (x in 0 until w step salto) px += legible.getPixel(x, y)
            Hallazgo(legible.copy(Bitmap.Config.HARDWARE, false) ?: legible, colorDe(px.toIntArray()))
        }
    } catch (e: Exception) {
        null
    } catch (e: OutOfMemoryError) {
        null
    }

    private fun leerColores(): Map<Long, Long> = DataInputStream(archivo.inputStream().buffered()).use { e ->
        val n = e.readInt()
        HashMap<Long, Long>(n * 2).apply { repeat(n) { put(e.readLong(), e.readLong()) } }
    }

    private suspend fun guardarColores() {
        nuevos = 0
        val copia = colores.filterKeys { it in medios }
        if (copia.isEmpty()) return
        withContext(Dispatchers.IO) {
            runCatching {
                val otro = File(archivo.path + ".nuevo")
                DataOutputStream(otro.outputStream().buffered()).use { s -> s.writeInt(copia.size); copia.forEach { (id, v) -> s.writeLong(id); s.writeLong(v) } }
                otro.renameTo(archivo)
            }
        }
    }

    private companion object { const val LADO_CHICA = 160 }
}
