package dev.ktools.galeria

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.graphics.Matrix
import androidx.exifinterface.media.ExifInterface
import android.os.Build
import android.provider.MediaStore
import android.util.LruCache
import android.util.Size
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.IOException
import kotlin.math.max

/** Carga imágenes solo con las funciones de Android, sin librerías externas. */
object Imagenes {
    private const val LADO_MINIATURA = 384
    private const val LADO_VISOR = 4096

    @OptIn(ExperimentalCoroutinesApi::class)
    private val hilosMiniatura = Dispatchers.IO.limitedParallelism(4)

    private val memoria = object : LruCache<String, Bitmap>((Runtime.getRuntime().maxMemory() / 6).toInt()) {
        override fun sizeOf(key: String, value: Bitmap) = value.allocationByteCount
    }

    private fun clave(medio: Medio) = "${medio.uri}:${medio.modificado}"

    fun miniaturaEnMemoria(medio: Medio): Bitmap? = memoria.get(clave(medio))

    suspend fun miniatura(contexto: Context, medio: Medio): Bitmap? = withContext(hilosMiniatura) {
        ensureActive() // si ya salió de la pantalla, no se decodifica
        miniaturaEnMemoria(medio) ?: intentar { crearMiniatura(contexto, medio) }
            ?.also { memoria.put(clave(medio), it) }
    }

    suspend fun completa(contexto: Context, medio: Medio): Bitmap? = withContext(Dispatchers.IO) {
        intentar { decodificar(contexto, medio, LADO_VISOR) }
    }

    @Suppress("DEPRECATION")
    private fun crearMiniatura(contexto: Context, medio: Medio): Bitmap? {
        val cr = contexto.contentResolver
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            return cr.loadThumbnail(medio.uri, Size(LADO_MINIATURA, LADO_MINIATURA), null)
        }
        return if (medio.esVideo) {
            MediaStore.Video.Thumbnails.getThumbnail(cr, medio.id, MediaStore.Video.Thumbnails.MINI_KIND, null)
        } else {
            decodificar(contexto, medio, LADO_MINIATURA)
        }
    }

    /** Decodifica con la orientación ya aplicada y el lado mayor limitado a [ladoMaximo]. */
    fun decodificar(contexto: Context, medio: Medio, ladoMaximo: Int, porSoftware: Boolean = false): Bitmap? {
        val cr = contexto.contentResolver
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            return ImageDecoder.decodeBitmap(ImageDecoder.createSource(cr, medio.uri)) { decoder, info, _ ->
                val mayor = max(info.size.width, info.size.height)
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
        cr.openInputStream(medio.uri)?.use { BitmapFactory.decodeStream(it, null, medidas) }
        val mayor = max(medidas.outWidth, medidas.outHeight)
        if (mayor <= 0) return null
        var muestra = 1
        while (mayor / muestra > ladoMaximo) muestra *= 2
        val opciones = BitmapFactory.Options().apply { inSampleSize = muestra }
        val mapa = cr.openInputStream(medio.uri)?.use { BitmapFactory.decodeStream(it, null, opciones) } ?: return null
        val giro = matrizOrientacion(orientacion(contexto, medio)) ?: return mapa
        return Bitmap.createBitmap(mapa, 0, 0, mapa.width, mapa.height, giro, true)
    }

    fun orientacion(contexto: Context, medio: Medio): Int = try {
        contexto.contentResolver.openInputStream(medio.uri)?.use {
            ExifInterface(it).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)
        } ?: ExifInterface.ORIENTATION_NORMAL
    } catch (e: IOException) {
        ExifInterface.ORIENTATION_NORMAL
    }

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
        memoria.evictAll()
        null
    }
}
