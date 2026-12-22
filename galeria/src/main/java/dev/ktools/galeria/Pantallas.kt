package dev.ktools.galeria

import android.Manifest
import android.text.format.DateUtils
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.layout.RowScope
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
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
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
import androidx.compose.ui.text.input.ImeAction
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
    consulta: String?,
    alBuscar: (String?) -> Unit,
    alAbrirAjustes: () -> Unit,
) {
    val enPapelera = seccion == 2
    val contexto = LocalContext.current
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
                } else if (seccion == PRIVACIDAD) {
                    TextButton(onClick = { acciones.limpiar(elegidos) }) { Text(stringResource(R.string.limpiar)) }
                } else {
                    BotonIcono(Icons.Filled.Share, R.string.compartir) { acciones.compartir(elegidos) }
                    BotonIcono(Icons.Filled.Delete, R.string.borrar) { acciones.borrar(elegidos) }
                }
            } else if (consulta != null) {
                CampoBusqueda(consulta, alBuscar)
            } else {
                if (albumAbierto != null) {
                    BotonIcono(Icons.AutoMirrored.Filled.ArrowBack, R.string.atras) { alAbrirAlbum(null) }
                }
                val titulo = when {
                    enPapelera -> stringResource(R.string.papelera)
                    seccion == PRIVACIDAD -> stringResource(R.string.privacidad)
                    albumAbierto != null -> visibles.firstOrNull()?.album.orEmpty()
                    seccion == 1 -> stringResource(R.string.albumes)
                    else -> stringResource(R.string.fotos)
                }
                dev.ktools.core.TituloPuntos(titulo, Modifier.weight(1f).padding(horizontal = 8.dp))
                if (seccion < 2 && albumAbierto == null) {
                    BotonIcono(Icons.Filled.Search, R.string.buscar) { alBuscar("") }
                }
                BotonIcono(Icons.Filled.Settings, R.string.ajustes, alTocar = alAbrirAjustes)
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
        if (seccion == PRIVACIDAD && !vm.cargando) {
            var falta by remember { mutableStateOf(Privacidad.hayQuePedirPermiso(contexto)) }
            val pedir = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
                falta = Privacidad.hayQuePedirPermiso(contexto)
                if (!falta) vm.revisarPrivacidad()
            }
            ResumenPrivacidad(
                vm, falta, visibles.size,
                alPedirPermiso = { pedir.launch(Manifest.permission.ACCESS_MEDIA_LOCATION) },
                alLimpiarTodas = { acciones.limpiar(visibles) },
            )
        }
        Box(Modifier.weight(1f).fillMaxWidth()) {
            when {
                vm.cargando || (seccion == PRIVACIDAD && visibles.isEmpty()) -> Unit
                visibles.isEmpty() -> Text(
                    stringResource(
                        when {
                            consulta != null && consulta.isBlank() -> R.string.buscar_ayuda
                            consulta != null -> R.string.sin_resultados
                            enPapelera -> R.string.papelera_vacia
                            else -> R.string.vacio
                        },
                    ),
                    Modifier.align(if (consulta != null) Alignment.TopCenter else Alignment.Center).padding(28.dp),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                seccion == 1 && albumAbierto == null && consulta == null -> CuadriculaAlbumes(vm.albumes) { alAbrirAlbum(it) }
                else -> CuadriculaFotos(visibles, seleccion, alSeleccionar, alAbrir, enPapelera)
            }
        }
        Row(Modifier.fillMaxWidth().navigationBarsPadding()) {
            Pestana(R.string.fotos, seccion == 0, Modifier.weight(1f)) { alCambiarSeccion(0) }
            Pestana(R.string.albumes, seccion == 1, Modifier.weight(1f)) { alCambiarSeccion(1) }
            if (hayPapelera) Pestana(R.string.papelera, enPapelera, Modifier.weight(1f)) { alCambiarSeccion(2) }
            Pestana(R.string.privacidad, seccion == PRIVACIDAD, Modifier.weight(1f)) { alCambiarSeccion(PRIVACIDAD) }
        }
    }
}

@Composable
private fun RowScope.CampoBusqueda(consulta: String, alBuscar: (String?) -> Unit) {
    val foco = remember { FocusRequester() }
    LaunchedEffect(Unit) { foco.requestFocus() }
    BotonIcono(Icons.AutoMirrored.Filled.ArrowBack, R.string.atras) { alBuscar(null) }
    TextField(
        value = consulta,
        onValueChange = alBuscar,
        modifier = Modifier.weight(1f).focusRequester(foco),
        placeholder = { Text(stringResource(R.string.buscar)) },
        singleLine = true,
        keyboardOptions = KeyboardOptions(autoCorrectEnabled = false, imeAction = ImeAction.Search),
        colors = TextFieldDefaults.colors(
            focusedContainerColor = Color.Transparent,
            unfocusedContainerColor = Color.Transparent,
            focusedIndicatorColor = MaterialTheme.colorScheme.secondary,
            cursorColor = MaterialTheme.colorScheme.secondary,
        ),
    )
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
                Portada(album, Modifier.fillMaxWidth().aspectRatio(1f).clip(RoundedCornerShape(18.dp)))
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

/** Usa la primera foto del álbum que se pueda abrir. */
@Composable
private fun Portada(album: Album, modifier: Modifier) {
    var cual by remember(album.id, album.portadas) { mutableIntStateOf(0) }
    Miniatura(album.portadas[cual], modifier, alFallar = { if (cual < album.portadas.lastIndex) cual++ })
}

@Composable
fun Miniatura(
    medio: Medio,
    modifier: Modifier = Modifier,
    escala: ContentScale = ContentScale.Crop,
    alFallar: () -> Unit = {},
) {
    val contexto = LocalContext.current
    var mapa by remember(medio.uri, medio.modificado) { mutableStateOf(Imagenes.miniaturaEnMemoria(medio)) }
    var fallo by remember(medio.uri, medio.modificado) { mutableStateOf(false) }
    LaunchedEffect(medio.uri, medio.modificado) {
        if (mapa != null) return@LaunchedEffect
        val nueva = Imagenes.miniatura(contexto, medio)
        mapa = nueva
        if (nueva == null) {
            fallo = true
            alFallar()
        }
    }
    Box(modifier.background(MaterialTheme.colorScheme.surfaceVariant), contentAlignment = Alignment.Center) {
        mapa?.let {
            Image(remember(it) { it.asImageBitmap() }, null, Modifier.fillMaxSize(), contentScale = escala)
        }
        if (fallo) {
            Icon(Icons.Filled.Warning, stringResource(R.string.danada), tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}
