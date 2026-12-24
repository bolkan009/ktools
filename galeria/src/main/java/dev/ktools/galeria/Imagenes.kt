package dev.ktools.galeria

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.graphics.Matrix
import android.graphics.Point
import android.graphics.drawable.Animatable
import android.graphics.drawable.Drawable
import android.hardware.display.DisplayManager
import android.os.Build
import android.provider.MediaStore
import android.util.LruCache
import android.util.Size
import android.view.Display
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.IOException

/**
 * El lado mayor con el que una foto llena la pantalla, vertical u horizontal, sin puntos de más:
 * pedir de más hace esperar al pasar de foto y gasta memoria.
 */
fun ladoEnPantalla(ancho: Int, alto: Int, corto: Int, largo: Int): Int {
    if (ancho <= 0 || alto <= 0) return largo
    val escala = min(corto.toDouble() / min(ancho, alto), largo.toDouble() / max(ancho, alto))
    return ceil(max(ancho, alto) * escala).toInt().coerceAtLeast(1)
}

/** Carga imágenes solo con las funciones de Android, sin librerías externas. */
object Imagenes {
    private const val LADO_MINIATURA = 384
    private const val LADO_VISOR = 4096

    @OptIn(ExperimentalCoroutinesApi::class)
    private val hilosMiniatura = Dispatchers.IO.limitedParallelism(4)

    private val memoria = object : LruCache<String, Bitmap>((Runtime.getRuntime().maxMemory() / 4).toInt()) {
        override fun sizeOf(key: String, value: Bitmap) = value.allocationByteCount
    }

    /** Las fotos abiertas hace poco y sus vecinas, para que pasar de una a otra sea inmediato. */
    private val visor = LruCache<String, Bitmap>(8)

    /** Android necesita memoria. [todo]: también las miniaturas. */
    fun liberar(todo: Boolean) {
        visor.evictAll()
        if (todo) memoria.evictAll()
    }

    fun enPantallaEnMemoria(medio: Medio): Bitmap? = visor.get(clave(medio))

    /** Con la resolución de la pantalla: carga antes que la completa y gasta mucha menos memoria. */
    suspend fun paraPantalla(contexto: Context, medio: Medio): Bitmap? = withContext(Dispatchers.IO) {
        enPantallaEnMemoria(medio) ?: intentar {
            val (corto, largo) = pantalla(contexto)
            decodificar(contexto, medio, { ancho, alto -> ladoEnPantalla(ancho, alto, corto, largo) }, exacta = true)
        }
            ?.also { visor.put(clave(medio), it) }
    }

    /** Lado corto y lado largo de la pantalla entera, también lo que queda bajo las barras del sistema. */
    private fun pantalla(contexto: Context): Pair<Int, Int> {
        val p = Point()
        @Suppress("DEPRECATION") // la alternativa pide una ventana, y aquí solo hace falta la medida
        contexto.getSystemService(DisplayManager::class.java).getDisplay(Display.DEFAULT_DISPLAY)?.getRealSize(p)
        return if (p.x > 0 && p.y > 0) min(p.x, p.y) to max(p.x, p.y) else 1080 to 2400
    }

    private fun clave(medio: Medio) = "${medio.uri}:${medio.modificado}"

    fun miniaturaEnMemoria(medio: Medio): Bitmap? = memoria.get(clave(medio))

    suspend fun miniatura(contexto: Context, medio: Medio): Bitmap? = withContext(hilosMiniatura) {
        ensureActive() // si ya salió de la pantalla, no se decodifica
        miniaturaEnMemoria(medio) ?: intentar { crearMiniatura(contexto, medio) }
            ?.also { memoria.put(clave(medio), it) }
    }

    /** Para ampliar: hasta 4096 puntos de lado. */
    suspend fun completa(contexto: Context, medio: Medio): Bitmap? = withContext(Dispatchers.IO) {
        intentar { decodificar(contexto, medio, LADO_VISOR) }
    }

    /** GIF o WebP con movimiento, o null si es una imagen fija. Requiere Android 9. */
    suspend fun animada(contexto: Context, medio: Medio): Drawable? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P || medio.mime !in setOf("image/gif", "image/webp")) return null
        return withContext(Dispatchers.IO) {
            try {
                val archivo = medio.archivo()
                val origen = if (archivo != null) ImageDecoder.createSource(archivo)
                else ImageDecoder.createSource(contexto.contentResolver, medio.uri)
                ImageDecoder.decodeDrawable(origen).takeIf { it is Animatable }
            } catch (e: IOException) {
                null
            }
        }
    }

    @Suppress("DEPRECATION")
    private fun crearMiniatura(contexto: Context, medio: Medio): Bitmap? {
        val cr = contexto.contentResolver
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val mini = cr.loadThumbnail(medio.uri, Size(LADO_MINIATURA, LADO_MINIATURA), null)
            // Se sube aquí a la memoria gráfica. Si no, Android lo haría al dibujarla y la lista daría tirones.
            return mini.copy(Bitmap.Config.HARDWARE, false) ?: mini
        }
        return if (medio.esVideo) {
            MediaStore.Video.Thumbnails.getThumbnail(cr, medio.id, MediaStore.Video.Thumbnails.MINI_KIND, null)
        } else {
            decodificar(contexto, medio, LADO_MINIATURA)
        }
    }

    /** Decodifica con la orientación ya aplicada y el lado mayor limitado a [ladoMaximo]. */
    fun decodificar(contexto: Context, medio: Medio, ladoMaximo: Int, porSoftware: Boolean = false): Bitmap? =
        decodificar(contexto, medio, { _, _ -> ladoMaximo }, porSoftware)

    /** [lado] recibe el ancho y el alto de la foto y devuelve el lado mayor que se quiere. [exacta]: en Android 8, no quedarse corto. */
    private fun decodificar(contexto: Context, medio: Medio, lado: (Int, Int) -> Int, porSoftware: Boolean = false, exacta: Boolean = false): Bitmap? {
        val cr = contexto.contentResolver
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            val archivo = medio.archivo()
            val origen = if (archivo != null) ImageDecoder.createSource(archivo) else ImageDecoder.createSource(cr, medio.uri)
            return ImageDecoder.decodeBitmap(origen) { decoder, info, _ ->
                val mayor = max(info.size.width, info.size.height)
                val ladoMaximo = lado(info.size.width, info.size.height)
                if (mayor > ladoMaximo) {
                    val escala = ladoMaximo.toFloat() / mayor
                    decoder.setTargetSize(
                        max(1, (info.size.width * escala).toInt()),
                        max(1, (info.size.height * escala).toInt()),
                    )
                }
                if (porSoftware) decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            }
        }
        val medidas = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        medio.abrir(contexto)?.use { BitmapFactory.decodeStream(it, null, medidas) }
        val mayor = max(medidas.outWidth, medidas.outHeight)
        if (mayor <= 0) return null
        val ladoMaximo = lado(medidas.outWidth, medidas.outHeight)
        var muestra = 1
        while (mayor / (if (exacta) muestra * 2 else muestra) > ladoMaximo) muestra *= 2
        val opciones = BitmapFactory.Options().apply {
            inSampleSize = muestra
            if (exacta && mayor / muestra > ladoMaximo) {
                inDensity = mayor / muestra
                inTargetDensity = ladoMaximo
            }
        }
        val mapa = medio.abrir(contexto)?.use { BitmapFactory.decodeStream(it, null, opciones) } ?: return null
        return enderezar(mapa, orientacion(contexto, medio))
    }

    fun enderezar(mapa: Bitmap, orientacion: Int): Bitmap {
        val giro = matrizOrientacion(orientacion) ?: return mapa
        return Bitmap.createBitmap(mapa, 0, 0, mapa.width, mapa.height, giro, true)
    }

    fun orientacion(contexto: Context, medio: Medio): Int = Exif.leer { medio.abrir(contexto) }?.orientacion ?: 1

    private fun matrizOrientacion(valor: Int): Matrix? {
        val m = Matrix()
        when (valor) {
            2 -> m.setScale(-1f, 1f)
            3 -> m.setRotate(180f)
            4 -> m.setScale(1f, -1f)
            5 -> { m.setRotate(90f); m.postScale(-1f, 1f) }
            6 -> m.setRotate(90f)
            7 -> { m.setRotate(-90f); m.postScale(-1f, 1f) }
            8 -> m.setRotate(-90f)
            else -> return null
        }
        return m
    }

    private inline fun intentar(bloque: () -> Bitmap?): Bitmap? = try {
        bloque()
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        null // archivo dañado o formato que el teléfono no soporta
    } catch (e: OutOfMemoryError) {
        liberar(todo = true)
        null
    }
}
