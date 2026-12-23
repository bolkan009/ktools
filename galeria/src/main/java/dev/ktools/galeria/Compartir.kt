package dev.ktools.galeria

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.io.RandomAccessFile

object Compartir {
    private const val UNA_HORA = 60 * 60 * 1000L

    /** Deja libre algo de espacio para que el teléfono siga funcionando. */
    private const val RESERVA = 200L * 1024 * 1024
    private val VIDEOS = setOf("video/mp4", "video/quicktime", "video/3gpp")

    /** Los demás videos se intentan, pero lo normal es que haya que avisar. */
    fun seLimpia(medio: Medio) = !medio.esVideo || medio.mime in VIDEOS

    /** Hay archivos que no se pudieron limpiar: la persona decide si los comparte así. */
    class SinLimpiar : IOException()

    fun borrarCopiasViejas(contexto: Context) {
        val limite = System.currentTimeMillis() - UNA_HORA
        carpeta(contexto).listFiles()?.filter { it.lastModified() < limite }?.forEach { it.deleteRecursively() }
    }

    /**
     * Prepara copias limpias. Si alguna no se puede limpiar no se comparte ninguna y se lanza [SinLimpiar],
     * salvo que [aunSinLimpiar] indique que la persona ya lo aceptó.
     */
    suspend fun preparar(
        contexto: Context,
        medios: List<Medio>,
        aunSinLimpiar: Boolean,
        alAvanzar: (Float) -> Unit,
    ): Intent = armarEnvio(medios, copias(contexto, medios, aunSinLimpiar, alAvanzar))

    suspend fun copias(
        contexto: Context,
        medios: List<Medio>,
        aunSinLimpiar: Boolean = false,
        alAvanzar: (Float) -> Unit = {},
    ): List<Uri> = withContext(Dispatchers.IO) {
        borrarCopiasViejas(contexto)
        val lote = File(carpeta(contexto), System.nanoTime().toString()).apply { mkdirs() }
        try {
            val total = medios.sumOf { it.bytes }.coerceAtLeast(1)
            var hechos = 0L
            val uris = medios.mapIndexed { i, medio ->
                ensureActive()
                val copia = try {
                    if (medio.esVideo) {
                        copiaDeVideo(contexto, medio, lote, i + 1) { alAvanzar((hechos + it).toFloat() / total) }
                    } else {
                        copiaLimpia(contexto, medio, lote, i + 1)
                    }
                } catch (e: IOException) {
                    if (!aunSinLimpiar) throw SinLimpiar()
                    null
                }
                hechos += medio.bytes
                alAvanzar(hechos.toFloat() / total)
                if (copia == null) medio.uri
                else FileProvider.getUriForFile(contexto, "${contexto.packageName}.compartir", copia)
            }
            uris
        } catch (e: Throwable) {
            lote.deleteRecursively() // también si se cancela a la mitad
            throw e
        }
    }

    private fun armarEnvio(medios: List<Medio>, uris: List<Uri>): Intent {
        val tipo = when {
            medios.all { it.esVideo } -> "video/*"
            medios.none { it.esVideo } -> "image/*"
            else -> "*/*"
        }
        val envio = if (uris.size == 1) {
            Intent(Intent.ACTION_SEND).putExtra(Intent.EXTRA_STREAM, uris[0])
        } else {
            Intent(Intent.ACTION_SEND_MULTIPLE).putParcelableArrayListExtra(Intent.EXTRA_STREAM, ArrayList(uris))
        }
        envio.type = tipo
        envio.clipData = ClipData.newRawUri(null, uris[0]).apply { uris.drop(1).forEach { addItem(ClipData.Item(it)) } }
        envio.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        return Intent.createChooser(envio, null)
    }

    private fun carpeta(contexto: Context) = File(contexto.cacheDir, "compartir").apply { mkdirs() }

    /** Copia el video tal cual y borra la ubicación de la copia. El original no se toca. */
    private suspend fun copiaDeVideo(
        contexto: Context, medio: Medio, lote: File, numero: Int, alCopiar: (Long) -> Unit,
    ): File {
        if (lote.usableSpace < medio.bytes + RESERVA) throw IOException("No hay espacio")
        val destino = File(lote, "video-$numero." + if (medio.mime == "video/quicktime") "mov" else "mp4")
        val entrada = medio.abrir(contexto) ?: throw IOException("No se pudo abrir")
        entrada.use { e ->
            destino.outputStream().use { s ->
                val bufer = ByteArray(1024 * 1024)
                var copiados = 0L
                while (true) {
                    currentCoroutineContext().ensureActive()
                    val n = e.read(bufer)
                    if (n < 0) break
                    s.write(bufer, 0, n)
                    copiados += n
                    alCopiar(copiados)
                }
            }
        }
        val parches = destino.inputStream().buffered().use { BorradorUbicacion.mp4(it) } ?: throw IOException("No se pudo limpiar")
        RandomAccessFile(destino, "rw").use { f ->
            parches.forEach {
                f.seek(it.pos)
                f.write(it.bytes)
            }
        }
        val limpio = destino.inputStream().buffered().use { RastroVideo.revisar(it) } == false
        return if (limpio) destino else throw IOException("Quedaron rastros")
    }

    // El nombre original suele llevar fecha y hora; por eso se usa uno neutro.
    private fun copiaLimpia(contexto: Context, medio: Medio, lote: File, numero: Int): File {
        fun abrir() = medio.abrir(contexto)?.buffered(64 * 1024)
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
            LimpiadorMetadatos.Formato.GIF -> File(lote, "imagen-$numero.gif").also { destino ->
                abrir().use { e ->
                    destino.outputStream().buffered(64 * 1024).use { s -> LimpiadorMetadatos.limpiarGif(e, s) }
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
