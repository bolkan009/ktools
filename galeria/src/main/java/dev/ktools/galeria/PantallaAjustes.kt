package dev.ktools.galeria

import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp

@Composable
fun PantallaAjustes(vm: GaleriaViewModel, alCerrar: () -> Unit) {
    val contexto = LocalContext.current
    // Tanto para activarlo como para quitarlo hay que demostrar que el teléfono es tuyo.
    val cambiar = recordarAutenticacion(vm) { vm.cambiarBloqueo(!vm.bloqueoActivo) }
    val sinPin = stringResource(R.string.bloqueo_sin_pin)
    val nombreBloqueo = stringResource(R.string.bloqueo)
    AlertDialog(
        onDismissRequest = alCerrar,
        confirmButton = { TextButton(onClick = alCerrar) { Text(stringResource(R.string.cerrar)) } },
        title = { Text(stringResource(R.string.ajustes)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(20.dp)) {
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(nombreBloqueo, style = MaterialTheme.typography.bodyLarge)
                        Text(stringResource(R.string.bloqueo_texto), style = MaterialTheme.typography.bodySmall)
                    }
                    Switch(
                        checked = vm.bloqueoActivo,
                        onCheckedChange = {
                            if (hayBloqueoDePantalla(contexto)) cambiar()
                            else Toast.makeText(contexto, sinPin, Toast.LENGTH_LONG).show()
                        },
                        modifier = Modifier.semantics { contentDescription = nombreBloqueo },
                    )
                }
                Text(stringResource(R.string.acerca), style = MaterialTheme.typography.bodySmall)
            }
        },
    )
}
