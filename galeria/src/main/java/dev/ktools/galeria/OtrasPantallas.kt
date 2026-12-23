package dev.ktools.galeria

import android.app.Activity
import android.content.ClipData
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.provider.OpenableColumns
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.clickable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

/** Muestra una foto o video que otra app nos pidió abrir. Solo ese archivo: nunca da paso a la galería. */
class VerActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val medio = intent.data?.let(::describir)
        if (medio == null) {
            finish()
            return
        }
        contenidoConTema {
            val alcance = rememberCoroutineScope()
            val nada: (List<Medio>) -> Unit = {}
            val acciones = remember {
                Acciones(
                    compartir = { lista ->
                        alcance.launch {
                            try {
                                startActivity(Compartir.preparar(this@VerActivity, lista, aunSinLimpiar = false) { })
                            } catch (e: CancellationException) {
                                throw e
                            } catch (e: Exception) {
                                Toast.makeText(this@VerActivity, R.string.error_compartir, Toast.LENGTH_LONG).show()
                            }
                        }
                    },
                    borrar = nada, restaurar = nada, borrarSiempre = nada, limpiar = nada, favorito = nada,
                )
            }
            Visor(listOf(medio), medio.id, enPapelera = false, favoritos = emptySet(), acciones = acciones, externo = true) { finish() }
        }
    }

    private fun describir(uri: Uri): Medio? {
        if (uri.scheme != "content") return null
        val mime = intent.type ?: contentResolver.getType(uri) ?: return null
        var nombre = uri.lastPathSegment.orEmpty()
        var bytes = 0L
        runCatching {
            contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)?.use { c ->
                if (c.moveToFirst()) {
                    nombre = c.getString(0) ?: nombre
                    bytes = c.getLong(1)
                }
            }
        }
        val ahora = System.currentTimeMillis()
        return Medio(
            id = 0, uri = uri, esVideo = mime.startsWith("video/"), mime = mime, fecha = Fechas.deNombre(nombre, ahora) ?: ahora, duracion = 0,
            albumId = 0, album = "", nombre = nombre, modificado = ahora, bytes = bytes, ancho = 0, alto = 0,
            fechaPendiente = false, ruta = null, rutaVisible = null,
        )
    }
}

/** La galería como selector: otra app pide una foto y recibe una copia sin ubicación ni datos de la cámara. */
class ElegirActivity : MainActivity() {
    override val eleccion = true

    override fun entregar(uris: List<Uri>) {
        val respuesta = Intent().setData(uris[0]).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        respuesta.clipData = ClipData.newRawUri(null, uris[0])
        setResult(Activity.RESULT_OK, respuesta)
        finish()
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun DialogoEtiquetas(vm: GaleriaViewModel, medios: List<Medio>, alCerrar: () -> Unit) {
    var nueva by remember { mutableStateOf("") }
    fun agregar() {
        val texto = nueva.trim().take(40)
        if (texto.isNotEmpty()) vm.etiquetar(medios, texto, true)
        nueva = ""
    }
    AlertDialog(
        onDismissRequest = alCerrar,
        title = { Text(stringResource(R.string.etiquetas)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(nueva, { nueva = it }, Modifier.fillMaxWidth(), label = { Text(stringResource(R.string.etiqueta_nueva)) }, singleLine = true)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    vm.todasLasEtiquetas.forEach { e ->
                        val puesta = medios.all { e in vm.etiquetas[it.id].orEmpty() }
                        FilterChip(puesta, { vm.etiquetar(medios, e, !puesta) }, { Text(e) })
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { agregar(); alCerrar() }) { Text(stringResource(R.string.listo)) }
        },
        dismissButton = { TextButton(onClick = ::agregar, enabled = nueva.isNotBlank()) { Text(stringResource(R.string.agregar)) } },
    )
}

@Composable
fun DialogoMover(vm: GaleriaViewModel, alCerrar: () -> Unit, alElegir: (String) -> Unit) {
    var nuevo by remember { mutableStateOf("") }
    val destinos = remember(vm.albumes) {
        vm.albumes.mapNotNull { a -> Organizar.carpeta(a.portadas.first())?.let { a.nombre to it } }.distinctBy { it.second }
    }
    AlertDialog(
        onDismissRequest = alCerrar,
        title = { Text(stringResource(R.string.mover)) },
        text = {
            Column {
                OutlinedTextField(nuevo, { nuevo = it }, Modifier.fillMaxWidth(), label = { Text(stringResource(R.string.album_nuevo)) }, singleLine = true)
                Column(Modifier.heightIn(max = 280.dp).verticalScroll(rememberScrollState()).padding(top = 8.dp)) {
                    destinos.forEach { (nombre, carpeta) ->
                        Text(
                            nombre, Modifier.fillMaxWidth().clickable { alElegir(carpeta) }.padding(vertical = 14.dp, horizontal = 4.dp),
                            style = MaterialTheme.typography.bodyLarge,
                        )
                    }
                }
            }
        },
        confirmButton = {
            val nombre = Organizar.nombreValido(nuevo)
            TextButton(onClick = { alElegir("Pictures/$nombre/") }, enabled = nombre != null) { Text(stringResource(R.string.crear_y_mover)) }
        },
        dismissButton = { TextButton(onClick = alCerrar) { Text(stringResource(R.string.cancelar)) } },
    )
}
