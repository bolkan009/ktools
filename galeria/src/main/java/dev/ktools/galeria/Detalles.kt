package dev.ktools.galeria

import android.Manifest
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

/** Muestra los datos del archivo y, sobre todo, qué revela sobre ti. */
@Composable
fun Detalles(medio: Medio, alCerrar: () -> Unit) {
    val contexto = LocalContext.current
    var intento by remember { mutableIntStateOf(0) }
    val pedir = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { intento++ }
    val datos by produceState(Revelado(Lugar.Leyendo), medio.uri, intento) {
        value = withContext(Dispatchers.IO) { Privacidad.leer(contexto, medio) }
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
                if (datos.movimiento) {
                    Text(stringResource(R.string.movimiento), style = MaterialTheme.typography.bodySmall)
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
