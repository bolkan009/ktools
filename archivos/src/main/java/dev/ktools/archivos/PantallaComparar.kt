package dev.ktools.archivos

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import java.io.File

/** Lo que falta en cada lado y lo que no es igual. */
@Composable
fun PantallaComparar(vm: ArchivosViewModel, d: Comparar.Diferencias, alPedir: (Hoja) -> Unit) {
    val contexto = LocalContext.current
    var parte by remember(d) { mutableIntStateOf(if (d.soloA.isNotEmpty()) 0 else if (d.distintos.isNotEmpty()) 1 else if (d.soloB.isNotEmpty()) 2 else 0) }
    var distinto by remember { mutableStateOf<Comparar.Distinto?>(null) }
    fun ver(f: File) { if (!Abrir.con(contexto, f)) alPedir(Hoja.AbrirComo(f)) }
    BackHandler { vm.comparacion = null }
    Column(Modifier.fillMaxSize()) {
        Cabecera(stringResource(R.string.comparar), izquierda = { BotonIcono(Icons.Filled.Close, R.string.cerrar) { vm.comparacion = null } })
        Lado("A", d.a, vm)
        Lado("B", d.b, vm)
        Opciones(
            listOf(
                stringResource(R.string.solo_en, "A") + " · ${d.soloA.size}", stringResource(R.string.distintos) + " · ${d.distintos.size}",
                stringResource(R.string.solo_en, "B") + " · ${d.soloB.size}",
            ),
            parte, Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
        ) { parte = it }
        LazyColumn(Modifier.fillMaxSize()) {
            if (parte == 1) {
                items(d.distintos, key = { it.ruta }) { x ->
                    fun lado(e: Entrada) = tamanoTexto(contexto, e.tamano) + ", " + fechaTexto(contexto, e.fecha)
                    Fila(dibujo(x.a.tipo), x.ruta, "A: ${lado(x.a)} · B: ${lado(x.b)}") { distinto = x }
                }
            } else {
                val aB = parte == 0
                val lista = if (aB) d.soloA else d.soloB
                if (lista.isNotEmpty()) {
                    item {
                        Button(onClick = { vm.completar(d, aB) }, Modifier.padding(horizontal = 20.dp, vertical = 6.dp)) {
                            Text(stringResource(R.string.copiar_lo_que_falta, if (aB) "B" else "A"))
                        }
                    }
                }
                items(lista, key = { it.ruta }) { x ->
                    val f = File(if (aB) d.a else d.b, x.ruta)
                    Fila(
                        if (x.esCarpeta) "carpeta" else dibujo(Tipo.de(x.ruta)), x.ruta,
                        (if (x.esCarpeta) contarElementos(x.archivos) + " · " else "") + tamanoTexto(contexto, x.bytes),
                    ) { if (x.esCarpeta) vm.abrir(Origen.Carpeta(f.path)) else ver(f) }
                }
            }
            item {
                val vacia = if (parte == 1) d.distintos.isEmpty() else (if (parte == 0) d.soloA else d.soloB).isEmpty()
                Column(Modifier.padding(horizontal = 20.dp, vertical = 14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (vacia) Text(stringResource(R.string.nada), color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(stringResource(R.string.iguales, d.iguales), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    if (d.ilegibles.isNotEmpty()) {
                        Text(
                            stringResource(R.string.comparar_ilegibles) + "\n" + d.ilegibles.take(20).joinToString("\n"),
                            style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.tertiary,
                        )
                    }
                }
            }
        }
    }
    distinto?.let { x ->
        AlertDialog(
            onDismissRequest = { distinto = null },
            title = { Text(x.ruta.substringAfterLast('/')) },
            text = { Text(stringResource(R.string.distinto_texto)) },
            confirmButton = {
                Row {
                    listOf("A" to x.a, "B" to x.b).forEach { (nombre, e) ->
                        if (!e.esCarpeta) TextButton(onClick = { distinto = null; ver(e.archivo) }) { Text(stringResource(R.string.abrir) + " " + nombre) }
                    }
                }
            },
            dismissButton = { TextButton(onClick = { distinto = null }) { Text(stringResource(R.string.cerrar)) } },
        )
    }
}

@Composable
private fun Lado(letra: String, f: File, vm: ArchivosViewModel) = Row(
    Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 3.dp), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically,
) {
    Text(letra, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.tertiary)
    val volumen = vm.volumenes.filter { f.path == it.raiz || f.path.startsWith(it.raiz + "/") }.maxByOrNull { it.raiz.length }
    Text(
        if (volumen == null) f.path else volumen.nombre + f.path.removePrefix(volumen.raiz),
        style = MaterialTheme.typography.bodyMedium, maxLines = 2, overflow = TextOverflow.Ellipsis,
    )
}
