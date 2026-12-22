package dev.ktools.galeria

import android.text.format.DateUtils
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

@Composable
fun PantallaPrincipal(
    vm: GaleriaViewModel,
    seccion: Int,
    alCambiarSeccion: (Int) -> Unit,
    albumAbierto: Long?,
    alAbrirAlbum: (Long?) -> Unit,
    visibles: List<Medio>,
    elegidos: List<Medio>,
    seleccion: Set<Long>,
    alSeleccionar: (Set<Long>) -> Unit,
    alAbrir: (Medio) -> Unit,
    acciones: Acciones,
    parcial: Boolean,
    alCambiarAcceso: () -> Unit,
) {
    val enPapelera = seccion == 2
    Column(Modifier.fillMaxSize().statusBarsPadding()) {
        Row(
            Modifier.fillMaxWidth().heightIn(min = 64.dp).padding(horizontal = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (elegidos.isNotEmpty()) {
                BotonIcono(Icons.Filled.Close, R.string.cerrar) { alSeleccionar(emptySet()) }
                dev.ktools.core.TituloPuntos(
                    stringResource(R.string.seleccion, elegidos.size), Modifier.weight(1f),
                )
                if (enPapelera) {
                    TextButton(onClick = { acciones.restaurar(elegidos) }) { Text(stringResource(R.string.restaurar)) }
                    BotonIcono(Icons.Filled.Delete, R.string.borrar_siempre) { acciones.borrarSiempre(elegidos) }
                } else {
                    BotonIcono(Icons.Filled.Share, R.string.compartir) { acciones.compartir(elegidos) }
                    BotonIcono(Icons.Filled.Delete, R.string.borrar) { acciones.borrar(elegidos) }
                }
            } else {
                if (albumAbierto != null) {
                    BotonIcono(Icons.AutoMirrored.Filled.ArrowBack, R.string.atras) { alAbrirAlbum(null) }
                }
                val titulo = when {
                    enPapelera -> stringResource(R.string.papelera)
                    albumAbierto != null -> visibles.firstOrNull()?.album.orEmpty()
                    seccion == 1 -> stringResource(R.string.albumes)
                    else -> stringResource(R.string.fotos)
                }
                dev.ktools.core.TituloPuntos(titulo, Modifier.padding(horizontal = 8.dp))
            }
        }
        if (parcial) {
            Text(
                stringResource(R.string.parcial),
                Modifier.fillMaxWidth().clickable(onClick = alCambiarAcceso)
                    .background(MaterialTheme.colorScheme.surfaceVariant).padding(16.dp),
                style = MaterialTheme.typography.bodyMedium,
            )
        }
        Box(Modifier.weight(1f).fillMaxWidth()) {
            when {
                vm.cargando -> Unit
                visibles.isEmpty() -> Text(
                    stringResource(if (enPapelera) R.string.papelera_vacia else R.string.vacio),
                    Modifier.align(Alignment.Center),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                seccion == 1 && albumAbierto == null -> CuadriculaAlbumes(vm.albumes) { alAbrirAlbum(it) }
                else -> CuadriculaFotos(visibles, seleccion, alSeleccionar, alAbrir, enPapelera)
            }
        }
        Row(Modifier.fillMaxWidth().navigationBarsPadding()) {
            Pestana(R.string.fotos, seccion == 0, Modifier.weight(1f)) { alCambiarSeccion(0) }
            Pestana(R.string.albumes, seccion == 1, Modifier.weight(1f)) { alCambiarSeccion(1) }
            if (hayPapelera) Pestana(R.string.papelera, enPapelera, Modifier.weight(1f)) { alCambiarSeccion(2) }
        }
    }
}

@Composable
private fun Pestana(texto: Int, activa: Boolean, modifier: Modifier, alTocar: () -> Unit) {
    Column(
        modifier.clickable(onClick = alTocar).semantics { selected = activa }.padding(vertical = 14.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        Text(
            stringResource(texto),
            style = MaterialTheme.typography.labelLarge,
            color = if (activa) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Box(
            Modifier.padding(horizontal = 1.dp).clip(RoundedCornerShape(50))
                .background(if (activa) MaterialTheme.colorScheme.secondary else Color.Transparent)
                .padding(3.dp),
        )
    }
}

@Composable
fun BotonIcono(icono: ImageVector, descripcion: Int, tinte: Color = MaterialTheme.colorScheme.onSurface, alTocar: () -> Unit) {
    IconButton(onClick = alTocar) { Icon(icono, stringResource(descripcion), tint = tinte) }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun CuadriculaFotos(
    medios: List<Medio>,
    seleccion: Set<Long>,
    alSeleccionar: (Set<Long>) -> Unit,
    alAbrir: (Medio) -> Unit,
    enPapelera: Boolean,
) {
    val zona = remember { ZoneId.systemDefault() }
    val porDia = remember(medios) {
        medios.groupBy { Instant.ofEpochMilli(it.fecha).atZone(zona).toLocalDate() }.toList()
    }
    LazyVerticalGrid(
        columns = GridCells.Adaptive(104.dp),
        modifier = Modifier.fillMaxSize(),
        horizontalArrangement = Arrangement.spacedBy(2.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        if (enPapelera) {
            item(key = "aviso", span = { GridItemSpan(maxLineSpan) }) {
                Text(
                    stringResource(R.string.papelera_aviso), Modifier.padding(16.dp),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        porDia.forEach { (dia, delDia) ->
            item(key = dia.toString(), span = { GridItemSpan(maxLineSpan) }, contentType = "dia") {
                Text(
                    textoDia(dia),
                    Modifier.padding(start = 16.dp, top = 20.dp, bottom = 8.dp),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                )
            }
            items(delDia, key = { it.id }, contentType = { "medio" }) { medio ->
                val elegida = medio.id in seleccion
                fun alternar() = alSeleccionar(if (elegida) seleccion - medio.id else seleccion + medio.id)
                val tipo = stringResource(if (medio.esVideo) R.string.video else R.string.foto)
                Box(
                    Modifier.aspectRatio(1f)
                        .semantics { contentDescription = "$tipo, $dia"; selected = elegida }
                        .combinedClickable(
                            onLongClick = { alternar() },
                            onClick = { if (seleccion.isEmpty()) alAbrir(medio) else alternar() },
                        ),
                ) {
                    Miniatura(medio, Modifier.fillMaxSize())
                    if (medio.esVideo) {
                        Text(
                            DateUtils.formatElapsedTime(medio.duracion / 1000),
                            Modifier.align(Alignment.BottomEnd).padding(4.dp)
                                .background(Color.Black.copy(alpha = 0.6f), RoundedCornerShape(4.dp))
                                .padding(horizontal = 5.dp, vertical = 1.dp),
                            color = Color.White,
                            style = MaterialTheme.typography.labelSmall,
                        )
                    }
                    if (elegida) {
                        Box(
                            Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.35f))
                                .border(4.dp, MaterialTheme.colorScheme.secondary),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun textoDia(dia: LocalDate): String {
    val hoy = LocalDate.now()
    return when (dia) {
        hoy -> stringResource(R.string.hoy)
        hoy.minusDays(1) -> stringResource(R.string.ayer)
        else -> remember(dia) { dia.format(DateTimeFormatter.ofLocalizedDate(FormatStyle.LONG)) }
    }
}

@Composable
private fun CuadriculaAlbumes(albumes: List<Album>, alAbrir: (Long) -> Unit) {
    LazyVerticalGrid(
        columns = GridCells.Adaptive(150.dp),
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        horizontalArrangement = Arrangement.spacedBy(14.dp),
        verticalArrangement = Arrangement.spacedBy(20.dp),
    ) {
        items(albumes, key = { it.id }) { album ->
            Column(Modifier.clickable { alAbrir(album.id) }) {
                Miniatura(album.portada, Modifier.fillMaxWidth().aspectRatio(1f).clip(RoundedCornerShape(18.dp)))
                Text(
                    album.nombre, Modifier.padding(top = 8.dp),
                    fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
                Text(
                    album.total.toString(),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
fun Miniatura(medio: Medio, modifier: Modifier = Modifier, escala: ContentScale = ContentScale.Crop) {
    val contexto = LocalContext.current
    val mapa by produceState(Imagenes.miniaturaEnMemoria(medio), medio.uri, medio.fecha) {
        value = Imagenes.miniatura(contexto, medio)
    }
    Box(modifier.background(MaterialTheme.colorScheme.surfaceVariant)) {
        mapa?.let {
            Image(remember(it) { it.asImageBitmap() }, null, Modifier.fillMaxSize(), contentScale = escala)
        }
    }
}
