package dev.ktools.galeria

import android.Manifest
import android.text.format.DateUtils
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SuggestionChip
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.ktools.core.TituloPuntos
import kotlin.math.roundToInt
import kotlinx.coroutines.launch
import java.time.LocalDate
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
    alPresentar: () -> Unit,
    alAbrirBoveda: () -> Unit,
    alMantenerAlbum: (Album) -> Unit,
    eligiendo: Boolean,
    alLimpiezaRapida: () -> Unit,
    soloFavoritos: Boolean,
    alFiltrarFavoritos: (Boolean) -> Unit,
    ultimaVista: Long?,
) {
    val enPapelera = seccion == 2
    // En la lista de álbumes no hay fotos sueltas que filtrar.
    val filtrable = seccion == 0 || (seccion == 1 && albumAbierto != null && albumAbierto != FAVORITOS && albumAbierto != DUPLICADOS)
    val contexto = LocalContext.current
    // Cada lista recuerda por dónde iba.
    val posiciones = remember { HashMap<String, LazyGridState>() }
    val posicion = posiciones.getOrPut(if (consulta != null) "buscar" else "$seccion/$albumAbierto") { LazyGridState() }
    val aparecer = remember(seccion, albumAbierto) { Animatable(0f) }
    LaunchedEffect(aparecer) { aparecer.animateTo(1f, tween(260)) }
    Column(Modifier.fillMaxSize().statusBarsPadding()) {
        Row(
            Modifier.fillMaxWidth().heightIn(min = 64.dp).padding(horizontal = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (elegidos.isNotEmpty()) {
                BotonIcono(Icons.Filled.Close, R.string.cerrar) { alSeleccionar(emptySet()) }
                TituloPuntos(
                    stringResource(R.string.seleccion, elegidos.size), Modifier.weight(1f),
                )
                if (enPapelera) {
                    TextButton(onClick = { acciones.restaurar(elegidos) }) { Text(stringResource(R.string.restaurar)) }
                    BotonIcono(Icons.Filled.Delete, R.string.borrar_siempre) { acciones.borrarSiempre(elegidos) }
                } else if (seccion == PRIVACIDAD) {
                    TextButton(onClick = { acciones.limpiar(elegidos) }) { Text(stringResource(R.string.limpiar)) }
                } else {
                    BotonFavorito(elegidos.all { it.id in vm.favoritos }) { acciones.favorito(elegidos) }
                    BotonIcono(Icons.Filled.Share, R.string.compartir) { acciones.compartir(elegidos) }
                    BotonIcono(Icons.Filled.Delete, R.string.borrar) { acciones.borrar(elegidos) }
                    MenuMas {
                        Opcion(R.string.etiquetas) { acciones.etiquetar(elegidos) }
                        Opcion(R.string.mover) { acciones.mover(elegidos) }
                        Opcion(R.string.boveda_meter) { acciones.boveda(elegidos) }
                        Opcion(R.string.prestar) { acciones.prestar(elegidos) }
                    }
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
                    eligiendo && albumAbierto == null -> stringResource(R.string.elige)
                    albumAbierto == DUPLICADOS -> stringResource(R.string.duplicados)
                    albumAbierto == FAVORITOS -> stringResource(R.string.favoritos)
                    albumAbierto != null -> vm.albumes.firstOrNull { it.id == albumAbierto }?.nombre.orEmpty()
                    seccion == 1 -> stringResource(R.string.albumes)
                    else -> stringResource(R.string.fotos)
                }
                TituloPuntos(titulo, Modifier.weight(1f).padding(horizontal = 8.dp))
                if (seccion < 2 && albumAbierto == null) {
                    BotonIcono(Icons.Filled.Search, R.string.buscar) { alBuscar("") }
                }
                if (soloFavoritos && filtrable) {
                    BotonIcono(Icons.Filled.Favorite, R.string.quitar_filtro, MaterialTheme.colorScheme.tertiary) { alFiltrarFavoritos(false) }
                }
                if (!eligiendo) {
                    BotonIcono(Icons.Filled.Settings, R.string.ajustes, alTocar = alAbrirAjustes)
                    MenuMas {
                        Orden.entries.forEach { o -> Opcion(o.nombre, marcada = vm.orden == o) { vm.cambiarOrden(o) } }
                        HorizontalDivider()
                        if (filtrable) Opcion(R.string.solo_favoritos, marcada = soloFavoritos) { alFiltrarFavoritos(!soloFavoritos) }
                        Opcion(R.string.limpieza) { alLimpiezaRapida() }
                        if (visibles.size > 1) Opcion(R.string.presentacion) { alPresentar() }
                        Opcion(R.string.duplicados) {
                            alCambiarSeccion(1)
                            alAbrirAlbum(DUPLICADOS)
                            vm.buscarDuplicados()
                        }
                        Opcion(R.string.boveda) { alAbrirBoveda() }
                    }
                }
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
        if (albumAbierto == DUPLICADOS) {
            Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                val buscando = vm.buscandoDuplicados
                if (buscando != null) {
                    Text(stringResource(R.string.duplicados_buscando) + " " + buscando)
                } else if (visibles.isEmpty()) {
                    Text(stringResource(R.string.duplicados_no), style = MaterialTheme.typography.titleLarge)
                } else {
                    Text(stringResource(R.string.duplicados_texto, visibles.size))
                    Button(onClick = { acciones.borrar(visibles) }) { Text(stringResource(R.string.duplicados_borrar)) }
                }
            }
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
        Box(
            Modifier.weight(1f).fillMaxWidth().graphicsLayer {
                alpha = aparecer.value
                translationY = (1f - aparecer.value) * 18.dp.toPx()
            },
        ) {
            when {
                vm.cargando || ((seccion == PRIVACIDAD || albumAbierto == DUPLICADOS) && visibles.isEmpty()) -> Unit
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
                seccion == 1 && albumAbierto == null && consulta == null -> {
                    val nombre = stringResource(R.string.favoritos)
                    val albumes = remember(vm.albumes, vm.medios, vm.favoritos) {
                        val f = vm.medios.filter { it.id in vm.favoritos }
                        if (f.isEmpty()) vm.albumes else listOf(Album(FAVORITOS, nombre, f.take(6), f.size)) + vm.albumes
                    }
                    CuadriculaAlbumes(albumes, vm.todasLasEtiquetas, posicion, { alBuscar(it) }, alMantenerAlbum) { alAbrirAlbum(it) }
                }
                else -> CuadriculaFotos(visibles, seleccion, alSeleccionar, alAbrir, enPapelera, vm.favoritos, vm.orden == Orden.FECHA, vm.columnas, posicion, ultimaVista) {
                    vm.cambiarColumnas(vm.columnas + it)
                }
            }
        }
        Row(
            Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 12.dp, vertical = 8.dp)
                .clip(RoundedCornerShape(26.dp)).background(MaterialTheme.colorScheme.surfaceVariant),
        ) {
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
    val enfoque = LocalFocusManager.current
    LaunchedEffect(Unit) { if (consulta.isEmpty()) foco.requestFocus() }
    BotonIcono(Icons.AutoMirrored.Filled.ArrowBack, R.string.atras) { alBuscar(null) }
    TextField(
        value = consulta,
        onValueChange = alBuscar,
        modifier = Modifier.weight(1f).focusRequester(foco),
        placeholder = { Text(stringResource(R.string.buscar)) },
        singleLine = true,
        keyboardOptions = KeyboardOptions(autoCorrectEnabled = false, imeAction = ImeAction.Search),
        keyboardActions = KeyboardActions(onSearch = { enfoque.clearFocus() }),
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
    val color by animateColorAsState(
        if (activa) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant, label = "pestana",
    )
    val punto by animateDpAsState(if (activa) 6.dp else 0.dp, label = "punto")
    Column(
        modifier.clickable(onClick = alTocar).semantics { selected = activa }.padding(vertical = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Text(
            stringResource(texto),
            style = MaterialTheme.typography.labelLarge,
            color = color,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Box(Modifier.size(6.dp), contentAlignment = Alignment.Center) {
            Box(Modifier.size(punto).clip(CircleShape).background(MaterialTheme.colorScheme.secondary))
        }
    }
}

@Composable
fun BotonIcono(icono: ImageVector, descripcion: Int, tinte: Color = MaterialTheme.colorScheme.onSurface, alTocar: () -> Unit) {
    IconButton(onClick = alTocar) { Icon(icono, stringResource(descripcion), tint = tinte) }
}

/** Botón de tres puntos. Las opciones cierran el menú al tocarlas. */
@Composable
fun MenuMas(opciones: @Composable MenuAbierto.() -> Unit) {
    var abierto by remember { mutableStateOf(false) }
    val menu = remember { MenuAbierto { abierto = false } }
    Box {
        BotonIcono(Icons.Filled.MoreVert, R.string.mas) { abierto = true }
        DropdownMenu(abierto, { abierto = false }) { menu.opciones() }
    }
}

class MenuAbierto(private val cerrar: () -> Unit) {
    @Composable
    fun Opcion(texto: Int, marcada: Boolean = false, alTocar: () -> Unit) = DropdownMenuItem(
        text = { Text(stringResource(texto)) },
        onClick = {
            cerrar()
            alTocar()
        },
        trailingIcon = if (marcada) ({ Icon(Icons.Filled.Check, stringResource(R.string.elegido)) }) else null,
    )
}

@Composable
fun BotonFavorito(activo: Boolean, tinte: Color = MaterialTheme.colorScheme.onSurface, alTocar: () -> Unit) {
    val tamano by animateFloatAsState(if (activo) 1.12f else 1f, spring(Spring.DampingRatioMediumBouncy), label = "corazon")
    IconButton(onClick = alTocar) {
        Icon(
            if (activo) Icons.Filled.Favorite else Icons.Filled.FavoriteBorder,
            stringResource(if (activo) R.string.quitar_favorito else R.string.agregar_favorito),
            Modifier.graphicsLayer {
                scaleX = tamano
                scaleY = tamano
            },
            tint = if (activo) MaterialTheme.colorScheme.tertiary else tinte,
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun CuadriculaFotos(
    medios: List<Medio>,
    seleccion: Set<Long>,
    alSeleccionar: (Set<Long>) -> Unit,
    alAbrir: (Medio) -> Unit,
    enPapelera: Boolean,
    favoritos: Set<Long>,
    porFecha: Boolean,
    columnas: Int,
    posicion: LazyGridState,
    ultimaVista: Long?,
    alPellizcar: (Int) -> Unit,
) {
    // Sin orden por fecha no hay separadores: todo va en un solo grupo sin día.
    val porDia: List<Pair<LocalDate?, List<Medio>>> = remember(medios, porFecha) {
        if (porFecha) medios.groupBy { it.dia }.map { (dia, lista) -> LocalDate.ofEpochDay(dia) to lista }
        else listOf(null to medios)
    }
    val extra = if (enPapelera) 1 else 0
    val inicios = remember(porDia, extra) {
        var indice = extra
        porDia.mapNotNull { (dia, lista) -> dia?.let { indice to it }.also { indice += lista.size + 1 } }
    }
    // Al pasar fotos en el visor, la cuadrícula lo sigue por detrás: al cerrar, estás en la foto que viste.
    LaunchedEffect(ultimaVista) {
        if (ultimaVista == null) return@LaunchedEffect
        var indice = extra
        for ((dia, lista) in porDia) {
            if (dia != null) indice++
            val i = lista.indexOfFirst { it.id == ultimaVista }
            if (i >= 0) {
                val vista = posicion.layoutInfo
                val celda = vista.visibleItemsInfo.firstOrNull { it.index == indice + i }
                val entera = celda != null && celda.offset.y >= vista.viewportStartOffset && celda.offset.y + celda.size.height <= vista.viewportEndOffset
                if (!entera) posicion.scrollToItem(indice + i, -vista.viewportSize.height / 3)
                break
            }
            indice += lista.size
        }
    }
    val ancho = LocalConfiguration.current.screenWidthDp
    val alcance = rememberCoroutineScope()
    val control = remember(posicion) { ControlDeslizador(posicion) }
    val total = extra + medios.size + porDia.count { it.first != null }
    SideEffect { control.total = total }
    val saltar: (Int) -> Unit = { indice -> alcance.launch { posicion.scrollToItem(indice) } }
    Box(Modifier.fillMaxSize().asirDeslizador(control, saltar).pellizcar(alPellizcar)) {
        LazyVerticalGrid(
            // En horizontal y en tabletas caben más con el mismo tamaño.
            columns = GridCells.Fixed((columnas * ancho / 400f).roundToInt().coerceAtLeast(columnas)),
            state = posicion,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(horizontal = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(3.dp),
            verticalArrangement = Arrangement.spacedBy(3.dp),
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
                if (dia != null) item(key = dia.toString(), span = { GridItemSpan(maxLineSpan) }, contentType = "dia") {
                    Text(
                        textoDia(dia),
                        Modifier.animateItem().padding(start = 12.dp, top = 22.dp, bottom = 8.dp),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
                items(delDia, key = { it.id }, contentType = { "medio" }) { medio ->
                    val elegida = medio.id in seleccion
                    fun alternar() = alSeleccionar(if (elegida) seleccion - medio.id else seleccion + medio.id)
                    val tipo = stringResource(if (medio.esVideo) R.string.video else R.string.foto)
                    val encogida by animateFloatAsState(if (elegida) 0.86f else 1f, label = "elegida")
                    Box(
                        Modifier.animateItem().aspectRatio(1f)
                            .semantics { contentDescription = "$tipo, ${LocalDate.ofEpochDay(medio.dia)}"; selected = elegida }
                            .combinedClickable(
                                onLongClick = { alternar() },
                                onClick = { if (seleccion.isEmpty()) alAbrir(medio) else alternar() },
                            ),
                    ) {
                        Miniatura(
                            medio,
                            Modifier.fillMaxSize().graphicsLayer {
                                scaleX = encogida
                                scaleY = encogida
                                shape = RoundedCornerShape(if (elegida) 14.dp else 5.dp)
                                clip = true
                            },
                        )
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
                        if (medio.id in favoritos) {
                            Icon(
                                Icons.Filled.Favorite, stringResource(R.string.favorito),
                                Modifier.align(Alignment.BottomStart).padding(5.dp).size(22.dp)
                                    .background(Color.Black.copy(alpha = 0.55f), CircleShape).padding(4.dp),
                                tint = Color.White,
                            )
                        }
                        if (elegida) {
                            Icon(
                                Icons.Filled.Check, null,
                                Modifier.padding(5.dp).size(26.dp).clip(CircleShape)
                                    .background(MaterialTheme.colorScheme.secondary)
                                    .border(2.dp, MaterialTheme.colorScheme.background, CircleShape).padding(5.dp),
                                tint = MaterialTheme.colorScheme.onSecondary,
                            )
                        }
                    }
                }
            }
        }
        Deslizador(control, posicion.isScrollInProgress, inicios)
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

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun CuadriculaAlbumes(
    albumes: List<Album>,
    etiquetas: List<String>,
    posicion: LazyGridState,
    alBuscar: (String) -> Unit,
    alMantener: (Album) -> Unit,
    alAbrir: (Long) -> Unit,
) {
    LazyVerticalGrid(
        columns = GridCells.Adaptive(150.dp),
        state = posicion,
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        horizontalArrangement = Arrangement.spacedBy(14.dp),
        verticalArrangement = Arrangement.spacedBy(20.dp),
    ) {
        if (etiquetas.isNotEmpty()) {
            item(key = "etiquetas", span = { GridItemSpan(maxLineSpan) }) {
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    etiquetas.forEach { SuggestionChip({ alBuscar(it) }, { Text(it) }) }
                }
            }
        }
        items(albumes, key = { it.id }) { album ->
            Column(
                Modifier.animateItem().clip(RoundedCornerShape(24.dp)).combinedClickable(
                    onLongClick = { if (album.id != FAVORITOS) alMantener(album) },
                    onClick = { alAbrir(album.id) },
                ),
            ) {
                Portada(album, Modifier.fillMaxWidth().aspectRatio(1f).clip(RoundedCornerShape(24.dp)))
                Text(
                    album.nombre, Modifier.padding(start = 12.dp, end = 12.dp, top = 8.dp),
                    fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
                Text(
                    album.total.toString(), Modifier.padding(start = 12.dp, bottom = 10.dp),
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
    grande: Boolean = false,
    fondo: Color = MaterialTheme.colorScheme.surfaceVariant,
    alFallar: () -> Unit = {},
) {
    val contexto = LocalContext.current
    var mapa by remember(medio.uri, medio.modificado) { mutableStateOf((if (grande) Imagenes.enPantallaEnMemoria(medio) else null) ?: Imagenes.miniaturaEnMemoria(medio)) }
    var fallo by remember(medio.uri, medio.modificado) { mutableStateOf(false) }
    // Lo que ya estaba en memoria aparece al instante; lo demás, con un fundido corto.
    val opacidad = remember(medio.uri, medio.modificado) { Animatable(if (mapa != null) 1f else 0f) }
    LaunchedEffect(medio.uri, medio.modificado) {
        if (mapa != null) return@LaunchedEffect
        val nueva = Imagenes.miniatura(contexto, medio)
        if (mapa == null) mapa = nueva // la grande pudo llegar antes
        if (nueva == null) {
            fallo = true
            alFallar()
        }
        opacidad.animateTo(1f, tween(180))
    }
    if (grande && !medio.esVideo) {
        LaunchedEffect(medio.uri, medio.modificado) { Imagenes.paraPantalla(contexto, medio)?.let { mapa = it; fallo = false } }
    }
    Box(modifier.background(fondo), contentAlignment = Alignment.Center) {
        mapa?.let {
            Image(remember(it) { it.asImageBitmap() }, null, Modifier.fillMaxSize().graphicsLayer { alpha = opacidad.value }, contentScale = escala)
        }
        if (fallo) {
            Icon(Icons.Filled.Warning, stringResource(R.string.danada), tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}
