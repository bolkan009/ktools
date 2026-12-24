package dev.ktools.archivos

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.produceState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.ktools.core.TituloPuntos
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.text.NumberFormat

@Composable
fun contarElementos(n: Int) = pluralStringResource(R.plurals.elementos, n, n)

fun nombreDe(t: Tipo) = when (t) {
    Tipo.CARPETA -> R.string.carpetas
    Tipo.IMAGEN -> R.string.imagenes
    Tipo.VIDEO -> R.string.videos
    Tipo.AUDIO -> R.string.audio
    Tipo.DOCUMENTO -> R.string.documentos
    Tipo.APK -> R.string.apks
    Tipo.COMPRIMIDO -> R.string.comprimidos
    Tipo.CIFRADO -> R.string.cifrados
    Tipo.OTRO -> R.string.otros
}

private val CATEGORIAS = listOf(Tipo.IMAGEN, Tipo.VIDEO, Tipo.AUDIO, Tipo.DOCUMENTO, Tipo.COMPRIMIDO, Tipo.APK)

@Composable
fun PantallaInicio(vm: ArchivosViewModel, alAjustes: () -> Unit, alPedir: (Hoja) -> Unit, alAbrir: (Entrada) -> Unit) {
    val contexto = LocalContext.current
    val ancha = LocalConfiguration.current.screenWidthDp >= 600
    val favoritos by produceState(emptyList<Entrada>(), vm.ajustes.favoritos, vm.indice) {
        value = withContext(Dispatchers.IO) { vm.ajustes.favoritos.map(::File).filter { it.exists() }.map(Entrada::de).sortedWith { a, b -> compararNombres(a.nombre, b.nombre) } }
    }
    val cifradas by produceState(emptyList<File>(), vm.ajustes.cifradas, vm.indice) {
        value = withContext(Dispatchers.IO) { vm.ajustes.cifradas.map(::File).filter(Boveda::es).sortedWith { a, b -> compararNombres(a.name, b.name) } }
    }
    val agregar = recordarAgregarUbicacion(vm)
    val conectar = recordarConectar(vm)
    val traer = recordarTraer(vm)
    Column(Modifier.fillMaxSize()) {
        Cabecera(stringResource(R.string.app_name)) { BotonesInicio(vm, alAjustes) }
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 16.dp)) {
            items(vm.volumenes, key = { "v" + it.raiz }) { v -> TarjetaMemoria(v) { vm.abrir(Origen.Carpeta(v.raiz)) } }
            item {
                val porFila = if (ancha) 6 else 3
                val todas = CATEGORIAS
                Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    todas.chunked(porFila).forEach { fila ->
                        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            fila.forEach { t ->
                                Column(
                                    Modifier.weight(1f).clip(RoundedCornerShape(if (clasico) 16.dp else 24.dp)).background(MaterialTheme.colorScheme.surfaceVariant)
                                        .clickable { vm.abrir(Origen.DeTipo(t)) }.padding(14.dp),
                                    verticalArrangement = Arrangement.spacedBy(2.dp),
                                ) {
                                    DibujoPuntos(dibujo(t), Modifier.padding(bottom = 10.dp).size(34.dp))
                                    Text(stringResource(nombreDe(t)), style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    val ix = vm.indice
                                    Text(
                                        if (ix == null) "…" else tamanoTexto(contexto, remember(ix, t) { ix.suma(t) }),
                                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1,
                                    )
                                }
                            }
                        }
                    }
                }
            }
            item {
                Fila("descargas", stringResource(R.string.descargas), stringResource(R.string.descargas_texto)) {
                    vm.abrir(Origen.Carpeta(File(vm.volumenes[0].raiz, "Download").path))
                }
            }
            if (favoritos.isNotEmpty()) {
                item { Etiqueta(R.string.favoritos, Modifier.padding(top = 10.dp)) }
                items(favoritos, key = { "f" + it.ruta }) { e ->
                    Fila(dibujo(e.tipo), e.nombre, File(e.ruta).parent.orEmpty().removePrefix(vm.volumenes[0].raiz).ifEmpty { "/" }) { alAbrir(e) }
                }
            }
            val ix = vm.indice
            if (ix == null) {
                item { Revisando(vm) }
            } else if (ix.recientes.isNotEmpty()) {
                item {
                    Row(Modifier.fillMaxWidth().padding(top = 10.dp, end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Etiqueta(R.string.recientes, Modifier.weight(1f))
                        TextButton(onClick = { vm.abrir(Origen.Recientes) }) { Text(stringResource(R.string.ver_todo)) }
                    }
                }
                items(ix.recientes.take(6), key = { "r" + it.ruta }) { e ->
                    FilaEntrada(e, false, false, Vista.LISTA, null, { alAbrir(e) }, { vm.abrir(Origen.Recientes) }, Modifier.animateItem())
                }
            }
            sitiosEnInicio(vm, cifradas, agregar, conectar, traer, alPedir)
        }
    }
}

/** Mientras se revisa el teléfono por primera vez. */
@Composable
fun Revisando(vm: ArchivosViewModel) = Column(Modifier.fillMaxWidth().padding(20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
    Text(
        stringResource(R.string.revisando, NumberFormat.getIntegerInstance().format(vm.revisados ?: 0)),
        style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    LinearProgressIndicator(Modifier.fillMaxWidth(), color = MaterialTheme.colorScheme.secondary, trackColor = MaterialTheme.colorScheme.outlineVariant)
}

@Composable
fun TarjetaMemoria(v: Volumen, alTocar: (() -> Unit)?) {
    val contexto = LocalContext.current
    val ocupado = v.total - v.libre
    Box(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp), contentAlignment = Alignment.Center) {
        Column(
            Modifier.widthIn(max = 640.dp).clip(RoundedCornerShape(if (clasico) 16.dp else 28.dp)).background(MaterialTheme.colorScheme.surfaceVariant)
                .then(if (alTocar != null) Modifier.clickable(onClick = alTocar) else Modifier).padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(v.nombre, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    TituloPuntos(stringResource(R.string.libres, tamanoTexto(contexto, v.libre)), tamano = 24.sp)
                }
                DibujoPuntos(if (v.extraible) "tarjeta" else "memoria", Modifier.size(36.dp))
            }
            MedidorPuntos(if (v.total > 0) ocupado.toFloat() / v.total else 0f)
            Text(
                stringResource(R.string.ocupado_de, tamanoTexto(contexto, ocupado), tamanoTexto(contexto, v.total)),
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}
