package dev.ktools.galeria

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException

object Compartir {
    private const val UNA_HORA = 60 * 60 * 1000L

    /** Videos y GIF se comparten tal cual, así que hay que avisar antes. */
    fun seLimpia(medio: Medio) = !medio.esVideo && medio.mime != "image/gif"

    fun borrarCopiasViejas(contexto: Context) {
        val limite = System.currentTimeMillis() - UNA_HORA
        carpeta(contexto).listFiles()?.filter { it.lastModified() < limite }?.forEach { it.deleteRecursively() }
    }

    /** Si una sola foto no se puede limpiar, lanza [IOException] y no se comparte ninguna. */
    suspend fun preparar(contexto: Context, medios: List<Medio>): Intent = withContext(Dispatchers.IO) {
        borrarCopiasViejas(contexto)
        val lote = File(carpeta(contexto), System.nanoTime().toString()).apply { mkdirs() }
        val uris = ArrayList<Uri>(medios.size)
        medios.forEachIndexed { i, medio ->
            uris += if (seLimpia(medio)) {
                val copia = copiaLimpia(contexto, medio, lote, i + 1)
                FileProvider.getUriForFile(contexto, "${contexto.packageName}.compartir", copia)
            } else {
                medio.uri
            }
        }
        val tipo = when {
            medios.all { it.esVideo } -> "video/*"
            medios.none { it.esVideo } -> "image/*"
            else -> "*/*"
        }
        val envio = if (uris.size == 1) {
            Intent(Intent.ACTION_SEND).putExtra(Intent.EXTRA_STREAM, uris[0])
        } else {
            Intent(Intent.ACTION_SEND_MULTIPLE).putParcelableArrayListExtra(Intent.EXTRA_STREAM, uris)
        }
        envio.type = tipo
        envio.clipData = ClipData.newRawUri(null, uris[0]).apply { uris.drop(1).forEach { addItem(ClipData.Item(it)) } }
        envio.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        Intent.createChooser(envio, null)
    }

    private fun carpeta(contexto: Context) = File(contexto.cacheDir, "compartir").apply { mkdirs() }

    // El nombre original suele llevar fecha y hora; por eso se usa uno neutro.
    private fun copiaLimpia(contexto: Context, medio: Medio, lote: File, numero: Int): File {
        fun abrir() = contexto.contentResolver.openInputStream(medio.uri)?.buffered(64 * 1024)
            ?: throw IOException("No se pudo abrir")

        val inicio = ByteArray(8)
        abrir().use { it.read(inicio) }
        return when (LimpiadorMetadatos.detectar(inicio)) {
            LimpiadorMetadatos.Formato.JPEG -> File(lote, "foto-$numero.jpg").also { destino ->
                val orientacion = Imagenes.orientacion(contexto, medio)
                abrir().use { e ->
                    destino.outputStream().buffered(64 * 1024).use { s ->
                        LimpiadorMetadatos.limpiarJpeg(e, s, orientacion)
                    }
                }
            }
            LimpiadorMetadatos.Formato.PNG -> File(lote, "foto-$numero.png").also { destino ->
                abrir().use { e ->
                    destino.outputStream().buffered(64 * 1024).use { s -> LimpiadorMetadatos.limpiarPng(e, s) }
                }
            }
            // HEIC, WebP, etc.: se vuelve a codificar, así solo sobreviven los píxeles.
            LimpiadorMetadatos.Formato.OTRO -> File(lote, "foto-$numero.jpg").also { destino ->
                val mapa = Imagenes.decodificar(contexto, medio, 4096, porSoftware = true)
                    ?: throw IOException("Formato no soportado")
                val guardada = destino.outputStream().buffered().use { mapa.compress(Bitmap.CompressFormat.JPEG, 95, it) }
                mapa.recycle()
                if (!guardada) throw IOException("No se pudo guardar")
            }
        }
    }
}
