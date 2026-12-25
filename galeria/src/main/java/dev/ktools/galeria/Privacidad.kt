package dev.ktools.galeria

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import android.os.ParcelFileDescriptor
import android.provider.MediaStore
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.InputStream
import java.util.Locale

sealed interface Lugar {
    data object Leyendo : Lugar
    data object Oculto : Lugar // Android no nos deja verlo sin otro permiso
    data object Ninguno : Lugar
    data object Desconocido : Lugar
    data class Punto(val texto: String) : Lugar
}

class Revelado(val lugar: Lugar, val camara: String? = null, val movimiento: Boolean = false)

/** Cómo quedó un archivo en la revisión. El código se guarda en la base de datos: no cambiar. */
enum class Estado(val codigo: Int) { SIN(0), CON(1), NO_SE(2) }

object Privacidad {
    fun tienePermiso(contexto: Context) = Build.VERSION.SDK_INT < Build.VERSION_CODES.Q ||
        contexto.checkSelfPermission(Manifest.permission.ACCESS_MEDIA_LOCATION) == PackageManager.PERMISSION_GRANTED

    /** En Android 10 y anteriores leemos el archivo directamente, y ahí Android no le quita nada. */
    fun hayQuePedirPermiso(contexto: Context) = hayPapelera && !tienePermiso(contexto)

    private fun uriOriginal(contexto: Context, medio: Medio): Uri =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && tienePermiso(contexto)) {
            MediaStore.setRequireOriginal(medio.uri)
        } else medio.uri

    /** El archivo tal cual, con su ubicación si tenemos permiso para verla. */
    fun abrir(contexto: Context, medio: Medio): InputStream? =
        medio.archivo()?.inputStream() ?: contexto.contentResolver.openInputStream(uriOriginal(contexto, medio))

    fun leer(contexto: Context, medio: Medio): Revelado {
        val permitido = medio.archivo() != null || tienePermiso(contexto)
        val leido = try {
            if (medio.esVideo) Revelado(lugarDeVideo(contexto, medio)) else leerFoto(contexto, medio)
        } catch (e: Exception) {
            Revelado(Lugar.Desconocido)
        } catch (e: OutOfMemoryError) {
            Revelado(Lugar.Desconocido)
        }
        // Sin permiso, "no hay ubicación" no es de fiar: Android la borra de lo que leemos.
        return if (permitido) leido else Revelado(Lugar.Oculto, leido.camara, leido.movimiento)
    }

    private fun leerFoto(contexto: Context, medio: Medio): Revelado {
        val exif = Exif.leer { abrir(contexto, medio) } ?: return Revelado(Lugar.Desconocido)
        val punto = exif.lugar
        return Revelado(
            when {
                punto != null -> Lugar.Punto(String.format(Locale.ROOT, "%.4f, %.4f", punto[0], punto[1]))
                exif.lugarIlegible -> Lugar.Desconocido
                else -> Lugar.Ninguno
            },
            listOfNotNull(exif.marca, exif.modelo).joinToString(" ") { it.trim() }.ifBlank { null },
            exif.movimiento,
        )
    }

    private fun lugarDeVideo(contexto: Context, medio: Medio): Lugar {
        val archivo = medio.archivo()
        val lector = MediaMetadataRetriever()
        val texto = try {
            if (archivo != null) lector.setDataSource(archivo.path)
            else contexto.contentResolver.openFileDescriptor(uriOriginal(contexto, medio), "r")!!
                .use { lector.setDataSource(it.fileDescriptor) }
            lector.extractMetadata(MediaMetadataRetriever.METADATA_KEY_LOCATION)
        } catch (e: RuntimeException) {
            null
        } finally {
            lector.release()
        }
        if (texto != null) return Lugar.Punto(texto.trimEnd('/'))
        return if (rastroDeVideo(contexto, medio) == false) Lugar.Ninguno else Lugar.Desconocido
    }

    private fun rastroDeVideo(contexto: Context, medio: Medio) =
        abrir(contexto, medio)?.buffered()?.use { RastroVideo.revisar(it) }

    /** Versión rápida para revisar la galería entera. */
    fun revisar(contexto: Context, medio: Medio): Estado = try {
        if (medio.archivo() == null && !tienePermiso(contexto)) Estado.NO_SE
        else if (medio.esVideo) {
            when (rastroDeVideo(contexto, medio)) {
                true -> Estado.CON
                false -> Estado.SIN
                null -> Estado.NO_SE
            }
        } else {
            val exif = Exif.leer { abrir(contexto, medio) }
            when {
                exif == null -> Estado.NO_SE
                exif.lugar != null || exif.lugarIlegible -> Estado.CON
                exif.movimiento -> Estado.NO_SE // el video que lleva dentro no se revisa
                else -> Estado.SIN
            }
        }
    } catch (e: Exception) {
        Estado.NO_SE
    } catch (e: OutOfMemoryError) {
        Estado.NO_SE
    }

    /** Borra la ubicación del original. Devuelve true solo si al volver a leerlo ya no está. */
    fun limpiar(contexto: Context, medio: Medio): Boolean = try {
        val parches = if (medio.mime in setOf("image/heic", "image/heif", "image/avif")) {
            BorradorUbicacion.heif { abrir(contexto, medio) }
        } else abrir(contexto, medio)?.buffered()?.use {
            if (medio.esVideo) BorradorUbicacion.mp4(it) else BorradorUbicacion.jpeg(it)
        }
        if (parches.isNullOrEmpty()) false
        else {
            val archivo = medio.archivo()
            val fd = if (archivo != null) ParcelFileDescriptor.open(archivo, ParcelFileDescriptor.MODE_READ_WRITE)
            // El permiso de escritura es para esta dirección exacta, no para la de "original".
            else contexto.contentResolver.openFileDescriptor(medio.uri, "rw")!!
            fd.use { escribir(it, parches) }
            // Sin esto, otras galerías podrían mover la foto a "hoy". Si Android no lo permite, no es grave.
            medio.rutaVisible?.let { ruta -> runCatching { File(ruta).setLastModified(medio.modificado) } }
            val despues = leer(contexto, medio)
            despues.lugar == Lugar.Ninguno
        }
    } catch (e: Exception) {
        false
    } catch (e: OutOfMemoryError) {
        false
    }

    private fun escribir(fd: ParcelFileDescriptor, parches: List<Parche>) {
        val tamano = FileInputStream(fd.fileDescriptor).channel.size()
        require(parches.all { it.pos + it.bytes.size <= tamano }) { "El archivo cambió" }
        val canal = FileOutputStream(fd.fileDescriptor).channel
        parches.forEach { p ->
            val datos = java.nio.ByteBuffer.wrap(p.bytes)
            while (datos.hasRemaining()) canal.write(datos, p.pos + datos.position())
        }
        fd.fileDescriptor.sync()
    }
}

/** Encabezado de la pestaña Privacidad. Las fotos con ubicación se muestran debajo. */
@Composable
fun ResumenPrivacidad(
    vm: GaleriaViewModel,
    faltaPermiso: Boolean,
    conUbicacion: Int,
    alPedirPermiso: () -> Unit,
    alLimpiarTodas: () -> Unit,
) {
    Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        val avance = vm.avance
        when {
            faltaPermiso -> {
                Text(stringResource(R.string.privacidad_permiso))
                Button(onClick = alPedirPermiso) { Text(stringResource(R.string.permitir)) }
            }
            avance != null -> {
                Text(stringResource(if (avance.limpiando) R.string.limpiando else R.string.revisando, avance.hechas, avance.total))
                LinearProgressIndicator(
                    progress = { avance.hechas.toFloat() / avance.total.coerceAtLeast(1) },
                    modifier = Modifier.fillMaxWidth(),
                    color = MaterialTheme.colorScheme.secondary,
                    trackColor = MaterialTheme.colorScheme.surfaceVariant,
                )
            }
            vm.sinRevisar > 0 -> {
                Text(stringResource(R.string.privacidad_intro))
                Button(onClick = vm::revisarPrivacidad) { Text(stringResource(R.string.revisar)) }
            }
            else -> {
                Text(
                    if (conUbicacion == 0) stringResource(R.string.privacidad_bien)
                    else pluralStringResource(R.plurals.con_ubicacion, conUbicacion, conUbicacion),
                    style = MaterialTheme.typography.titleLarge,
                )
                if (vm.noComprobables > 0) {
                    Text(
                        pluralStringResource(R.plurals.no_comprobables, vm.noComprobables, vm.noComprobables),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                if (conUbicacion > 0) {
                    Button(onClick = alLimpiarTodas) { Text(stringResource(R.string.limpiar_todas)) }
                }
            }
        }
    }
}
