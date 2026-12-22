package dev.ktools.galeria

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.media.MediaMetadataRetriever
import android.os.Build
import android.provider.MediaStore
import android.text.format.Formatter
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Locale

private sealed interface Lugar {
    data object Leyendo : Lugar
    data object Oculto : Lugar // Android no nos deja verlo sin otro permiso
    data object Ninguno : Lugar
    data object Desconocido : Lugar
    data class Punto(val texto: String) : Lugar
}

private class Revelado(val lugar: Lugar, val camara: String?)

// Si leemos el archivo directamente, Android no le quita nada.
private fun puedeVerUbicacion(contexto: Context, medio: Medio) = medio.archivo() != null ||
    Build.VERSION.SDK_INT < Build.VERSION_CODES.Q ||
    contexto.checkSelfPermission(Manifest.permission.ACCESS_MEDIA_LOCATION) == PackageManager.PERMISSION_GRANTED

private fun leer(contexto: Context, medio: Medio): Revelado {
    val permitido = puedeVerUbicacion(contexto, medio)
    val uri = if (permitido && Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) MediaStore.setRequireOriginal(medio.uri)
    else medio.uri
    var camara: String? = null
    val lugar = try {
        if (medio.esVideo) {
            val lector = MediaMetadataRetriever()
            try {
                val archivo = medio.archivo()
                if (archivo != null) lector.setDataSource(archivo.path)
                else contexto.contentResolver.openFileDescriptor(uri, "r")!!.use { lector.setDataSource(it.fileDescriptor) }
                lector.extractMetadata(MediaMetadataRetriever.METADATA_KEY_LOCATION)
                    ?.let { Lugar.Punto(it.trimEnd('/')) }
                    ?: (archivo?.inputStream() ?: contexto.contentResolver.openInputStream(uri))?.buffered()
                        ?.use { if (RastroVideo.revisar(it) == false) Lugar.Ninguno else Lugar.Desconocido }
                    ?: Lugar.Desconocido
            } finally {
                lector.release()
            }
        } else {
            val exif = Exif.leer { medio.archivo()?.inputStream() ?: contexto.contentResolver.openInputStream(uri) }
            camara = listOfNotNull(exif?.marca, exif?.modelo).joinToString(" ") { it.trim() }.ifBlank { null }
            val punto = exif?.lugar
            when {
                punto != null -> Lugar.Punto(String.format(Locale.ROOT, "%.4f, %.4f", punto[0], punto[1]))
                exif == null || exif.lugarIlegible -> Lugar.Desconocido
                else -> Lugar.Ninguno
            }
        }
    } catch (e: Exception) {
        Lugar.Desconocido
    }
    // Sin permiso, "no hay ubicación" no es de fiar: Android la borra de lo que leemos.
    return Revelado(if (!permitido) Lugar.Oculto else lugar, camara)
}

/** Muestra los datos del archivo y, sobre todo, qué revela sobre ti. */
@Composable
fun Detalles(medio: Medio, alCerrar: () -> Unit) {
    val contexto = LocalContext.current
    var intento by remember { mutableIntStateOf(0) }
    val pedir = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { intento++ }
    val datos by produceState(Revelado(Lugar.Leyendo, null), medio.uri, intento) {
        value = withContext(Dispatchers.IO) { leer(contexto, medio) }
    }
    val fecha = remember(medio) {
        Instant.ofEpochMilli(medio.fecha).atZone(ZoneId.systemDefault())
            .format(DateTimeFormatter.ofLocalizedDateTime(FormatStyle.LONG, FormatStyle.SHORT))
    }
    AlertDialog(
        onDismissRequest = alCerrar,
        confirmButton = { TextButton(onClick = alCerrar) { Text(stringResource(R.string.cerrar)) } },
        title = { Text(stringResource(R.string.que_revela)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                when (val lugar = datos.lugar) {
                    Lugar.Leyendo -> Dato(R.string.ubicacion, "…")
                    Lugar.Ninguno -> Dato(R.string.ubicacion, stringResource(R.string.ubicacion_no))
                    Lugar.Desconocido -> Dato(R.string.ubicacion, stringResource(R.string.ubicacion_desconocida))
                    Lugar.Oculto -> {
                        Dato(R.string.ubicacion, stringResource(R.string.ubicacion_oculta))
                        TextButton(onClick = { pedir.launch(Manifest.permission.ACCESS_MEDIA_LOCATION) }) {
                            Text(stringResource(R.string.comprobar))
                        }
                    }
                    is Lugar.Punto -> {
                        Dato(R.string.ubicacion, lugar.texto, alerta = true)
                        Text(
                            stringResource(
                                if (Compartir.seLimpia(medio)) R.string.ubicacion_se_quita else R.string.ubicacion_se_queda,
                            ),
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                }
                datos.camara?.let { Dato(R.string.camara, it) }
                Dato(R.string.fecha, fecha)
                Dato(R.string.archivo, medio.nombre)
                Dato(R.string.album, medio.album)
                val medida = if (medio.ancho > 0 && medio.alto > 0) "${medio.ancho} × ${medio.alto} · " else ""
                Dato(R.string.tamano, medida + Formatter.formatShortFileSize(contexto, medio.bytes))
            }
        },
    )
}

@Composable
private fun Dato(etiqueta: Int, valor: String, alerta: Boolean = false) {
    Column {
        Text(
            stringResource(etiqueta),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
            valor,
            style = MaterialTheme.typography.bodyLarge,
            color = if (alerta) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.onSurface,
        )
    }
}
