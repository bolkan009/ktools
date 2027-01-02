package dev.ktools.archivos

import android.content.Context
import android.text.format.DateUtils
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.DragInteraction
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.pulltorefresh.PullToRefreshDefaults
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import java.io.File
import kotlinx.coroutines.delay

@Composable
fun PantallaCarpetas(vm: ArchivosViewModel, alAbrir: (Entrada) -> Unit, alPedir: (Hoja) -> Unit, alAjustes: () -> Unit) {
    val p = vm.panel
    val recoger = recordarRecoger()
    val dos = vm.ajustes.dosPaneles && LocalConfiguration.current.screenWidthDp >= 600
    if (dos) SideEffect { vm.asegurarDos() }
    Column(Modifier.fillMaxSize()) {
        CabeceraCarpetas(vm, p, dos, alPedir, alAjustes)
        val b = p.origen as? Origen.Busqueda
        if (b != null) Filtros(b, vm::buscarEn)
        if (!dos && vm.paneles.size > 1) Pestanas(vm)
        if (dos && vm.paneles.size >= 2) {
            Row(Modifier.fillMaxSize()) {
                for (i in 0..1) {
                    val este = vm.paneles[i]
                    Box(
                        Modifier.weight(1f).fillMaxHeight().padding(horizontal = 4.dp).clip(RoundedCornerShape(20.dp))
                            .border(1.dp, if (i == vm.activo) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(20.dp))
                            .pointerInput(i) {
                                // Tocar en cualquier parte de un panel lo activa, antes de que la lista reciba el toque.
                                awaitPointerEventScope {
                                    while (true) if (awaitPointerEvent(PointerEventPass.Initial).type == PointerEventType.Press) vm.activar(i)
                                }
                            },
                    ) { ContenidoPanel(vm, este, alAbrir) }
                }
            }
        } else {
            ContenidoPanel(vm, p) {
                recoger() // cierra el teclado si se estaba buscando
                alAbrir(it)
            }
        }
    }
}

@Composable
private fun CabeceraCarpetas(vm: ArchivosViewModel, p: Panel, dos: Boolean, alPedir: (Hoja) -> Unit, alAjustes: () -> Unit) {
    val contexto = LocalContext.current
    val origen = p.origen
    if (p.seleccion.isNotEmpty()) {
        val elegidas = p.elegidas
        val archivos = elegidas.map { it.archivo }
        Cabecera(
            p.seleccion.size.toString(),
            izquierda = { BotonIcono(Icons.Filled.Close, R.string.cerrar) { p.seleccion = emptySet() } },
        ) {
            if (elegidas.none { it.esCarpeta }) {
                BotonIcono(Icons.Filled.Share, R.string.compartir) {
                    vm.compartir(archivos.take(500))
                }
            }
            BotonIcono(Icons.Filled.Delete, R.string.a_papelera) { vm.tirar(archivos) }
            MenuMas {
                val una = elegidas.singleOrNull()
                Opcion(R.string.elegir_todo) { p.seleccion = p.entradas.mapTo(HashSet()) { it.ruta } }
                Opcion(R.string.detalles) { alPedir(Hoja.Detalles(elegidas)) }
                Opcion(if (elegidas.all { it.ruta in vm.ajustes.favoritos }) R.string.quitar_favorito else R.string.agregar_favorito) {
                    vm.alternarFavoritos(elegidas.map { it.ruta })
                }
                if (una != null && una.esCarpeta) {
                    Opcion(R.string.abrir_pestana) { vm.nuevaPestana(una.ruta) }
                    Opcion(R.string.ver_mapa) { p.seleccion = emptySet(); vm.abrirMapa(una.ruta) }
                    Opcion(R.string.comparar_con) { p.seleccion = emptySet(); vm.comparando = una.archivo }
                }
                if (elegidas.size == 2 && elegidas.all { it.esCarpeta }) Opcion(R.string.comparar) { vm.comparar(archivos[0], archivos[1]) }
                if (una != null && !una.esCarpeta) {
                    Opcion(R.string.abrir_con) { if (!Abrir.con(contexto, una.archivo, elegir = true)) alPedir(Hoja.AbrirComo(una.archivo)) }
                    if (una.nombre.endsWith(Cifrado.EXTENSION, ignoreCase = true)) Opcion(R.string.descifrar) { alPedir(Hoja.Clave(una.archivo, cifrar = false)) }
                    else Opcion(R.string.cifrar) { alPedir(Hoja.Clave(una.archivo, cifrar = true)) }
                }
                if (una != null && p.carpeta == null) Opcion(R.string.ir_a_carpeta) { vm.abrir(Origen.Carpeta(File(una.ruta).parent!!)) }
            }
        }
        return
    }
    val atras: @Composable () -> Unit = { BotonIcono(Icons.AutoMirrored.Filled.ArrowBack, R.string.atras) { vm.atras() } }
    if (origen is Origen.Busqueda) {
        Row(Modifier.fillMaxWidth().heightIn(min = 64.dp).padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            atras()
            CampoBusqueda(origen, vm::buscarEn)
        }
        return
    }
    val ruta = p.carpeta
    val volumen = vm.volumenes.firstOrNull { it.raiz == ruta }
    val titulo = when {
        volumen != null -> volumen.nombre
        ruta != null -> File(ruta).name
        origen is Origen.DeTipo -> stringResource(nombreDe(origen.tipo))
        origen == Origen.Recientes -> stringResource(R.string.recientes)
        origen == Origen.Grandes -> stringResource(R.string.grandes)
        origen == Origen.Duplicados -> stringResource(R.string.duplicados)
        else -> stringResource(R.string.vacias)
    }
    Cabecera(titulo, izquierda = atras) {
        if (ruta != null) BotonAPuntos()
        BotonIcono(Icons.Filled.Search, R.string.buscar) { vm.buscarEn(Origen.Busqueda("", ruta)) }
        if (ruta != null) {
            MenuMas(Icons.Filled.Add, R.string.crear) {
                Opcion(R.string.nueva_carpeta) { alPedir(Hoja.Nueva()) }
                Opcion(R.string.nueva_cifrada) { alPedir(Hoja.NuevaCifrada(File(ruta))) }
                Opcion(R.string.nuevo_archivo) { alPedir(Hoja.ArchivoNuevo) }
                if (!dos) Opcion(R.string.nueva_pestana) { vm.nuevaPestana() }
            }
        }
        MenuMas {
            if (ruta != null) {
                val (orden, alReves) = vm.ajustes.ordenDe(ruta)
                Orden.entries.forEach { o ->
                    Opcion(
                        when (o) {
                            Orden.NOMBRE -> R.string.por_nombre
                            Orden.FECHA -> R.string.por_fecha
                            Orden.TAMANO -> R.string.por_tamano
                            Orden.TIPO -> R.string.por_tipo
                        },
                        marcada = o == orden,
                    ) { vm.ajustes.ordenar(ruta, o, false); vm.releer() }
                }
                Opcion(R.string.al_reves, marcada = alReves) { vm.ajustes.ordenar(ruta, orden, !alReves); vm.releer() }
                Opcion(R.string.orden_propio, marcada = vm.ajustes.tieneOrdenPropio(ruta)) { vm.ajustes.alternarOrdenPropio(ruta) }
                HorizontalDivider()
            }
            Vista.entries.forEach { v ->
                Opcion(
                    when (v) {
                        Vista.LISTA -> R.string.vista_lista
                        Vista.COMPACTA -> R.string.vista_compacta
                        Vista.CUADRICULA -> R.string.vista_cuadricula
                    },
                    marcada = v == vm.ajustes.vista,
                ) { vm.ajustes.usar(v) }
            }
            HorizontalDivider()
            Opcion(R.string.mostrar_ocultos, marcada = vm.ajustes.ocultos) { vm.ajustes.mostrarOcultos(!vm.ajustes.ocultos); vm.releer() }
            Opcion(R.string.elegir_todo) { p.seleccion = p.entradas.mapTo(HashSet()) { it.ruta } }
            Opcion(R.string.ajustes, alTocar = alAjustes)
        }
    }
}

@Composable
private fun RowScope.CampoBusqueda(b: Origen.Busqueda, alBuscar: (Origen.Busqueda) -> Unit) {
    val foco = remember { FocusRequester() }
    val recoger = recordarRecoger()
    AtrasBajaElTeclado()
    LaunchedEffect(Unit) { if (b.texto.isEmpty()) foco.requestFocus() }
    TextField(
        value = b.texto,
        onValueChange = { alBuscar(b.copy(texto = it)) },
        modifier = Modifier.weight(1f).focusRequester(foco),
        placeholder = {
            Text(if (b.raiz == null) stringResource(R.string.buscar_todo) else stringResource(R.string.buscar_en, File(b.raiz).name), maxLines = 1, overflow = TextOverflow.Ellipsis)
        },
        singleLine = true,
        keyboardOptions = KeyboardOptions(autoCorrectEnabled = false, imeAction = ImeAction.Search),
        keyboardActions = KeyboardActions(onSearch = { recoger() }),
        colors = TextFieldDefaults.colors(
            focusedContainerColor = Color.Transparent,
            unfocusedContainerColor = Color.Transparent,
            focusedIndicatorColor = MaterialTheme.colorScheme.secondary,
            cursorColor = MaterialTheme.colorScheme.secondary,
        ),
    )
}

@Composable
private fun Ficha(texto: String, activa: Boolean, alTocar: () -> Unit) {
    val fondo by animateColorAsState(if (activa) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant, label = "ficha")
    Text(
        texto,
        Modifier.clip(CircleShape).background(fondo).clickable(onClick = alTocar).semantics { selected = activa }.padding(horizontal = 16.dp, vertical = 11.dp),
        style = MaterialTheme.typography.labelLarge, maxLines = 1,
        color = if (activa) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

/** Tocar un filtro encendido lo quita. */
@Composable
private fun Filtros(b: Origen.Busqueda, alBuscar: (Origen.Busqueda) -> Unit) = Row(
    Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 8.dp),
    horizontalArrangement = Arrangement.spacedBy(8.dp),
) {
    listOf(R.string.hoy to 1, R.string.semana to 7, R.string.mes to 30).forEach { (texto, dias) ->
        Ficha(stringResource(texto), b.dias == dias) { alBuscar(b.copy(dias = if (b.dias == dias) 0 else dias)) }
    }
    listOf("> 10 MB" to 10_000_000L, "> 100 MB" to 100_000_000L).forEach { (texto, tamano) ->
        Ficha(texto, b.tamano == tamano) { alBuscar(b.copy(tamano = if (b.tamano == tamano) 0 else tamano)) }
    }
    listOf(Tipo.CARPETA, Tipo.IMAGEN, Tipo.VIDEO, Tipo.AUDIO, Tipo.DOCUMENTO, Tipo.COMPRIMIDO, Tipo.APK).forEach { t ->
        Ficha(stringResource(nombreDe(t)), b.tipo == t) { alBuscar(b.copy(tipo = if (b.tipo == t) null else t)) }
    }
}

@Composable
private fun Pestanas(vm: ArchivosViewModel) = Row(
    Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 4.dp),
    horizontalArrangement = Arrangement.spacedBy(8.dp),
) {
    vm.paneles.forEachIndexed { i, p ->
        val activa = i == vm.activo
        Row(
            Modifier.clip(CircleShape).background(if (activa) MaterialTheme.colorScheme.surfaceVariant else Color.Transparent)
                .border(1.dp, MaterialTheme.colorScheme.outlineVariant, CircleShape).clickable { vm.activar(i) }.semantics { selected = activa }
                .padding(start = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            val ruta = p.carpeta
            val nombre = vm.volumenes.firstOrNull { it.raiz == ruta }?.nombre ?: ruta?.let { File(it).name } ?: stringResource(R.string.lista)
            Text(nombre, style = MaterialTheme.typography.labelLarge, maxLines = 1)
            Box(Modifier.size(40.dp).clip(CircleShape).clickable { vm.cerrarPestana(i) }, contentAlignment = Alignment.Center) {
                Icon(Icons.Filled.Close, stringResource(R.string.cerrar_pestana), Modifier.size(16.dp))
            }
        }
    }
}

/** Dónde estás. Cada tramo lleva a esa carpeta. */
@Composable
private fun Camino(vm: ArchivosViewModel, p: Panel, ruta: String) {
    val volumen = vm.volumenes.filter { ruta == it.raiz || ruta.startsWith(it.raiz + "/") }.maxByOrNull { it.raiz.length } ?: return
    val tramos = ruta.removePrefix(volumen.raiz).split('/').filter { it.isNotEmpty() }
    if (tramos.isEmpty()) return
    val desplazamiento = rememberScrollState()
    LaunchedEffect(ruta, desplazamiento.maxValue) { desplazamiento.scrollTo(desplazamiento.maxValue) }
    Row(Modifier.fillMaxWidth().horizontalScroll(desplazamiento).padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        (listOf(volumen.nombre) + tramos).forEachIndexed { i, nombre ->
            if (i > 0) Box(Modifier.size(4.dp).clip(CircleShape).background(MaterialTheme.colorScheme.secondary))
            Text(
                nombre,
                Modifier.clip(CircleShape).clickable { vm.abrir(Origen.Carpeta((listOf(volumen.raiz) + tramos.take(i)).joinToString("/")), p) }
                    .padding(horizontal = 10.dp, vertical = 12.dp),
                style = MaterialTheme.typography.labelLarge, maxLines = 1,
                color = if (i == tramos.size) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun ContenidoPanel(vm: ArchivosViewModel, p: Panel, alAbrir: (Entrada) -> Unit) = Column(Modifier.fillMaxSize()) {
    p.carpeta?.let { Camino(vm, p, it) }
    val contexto = LocalContext.current
    val vista = vm.ajustes.vista
    val origen = p.origen
    if (origen is Origen.Busqueda) {
        // Al recorrer los resultados con el dedo, el teclado deja de tapar.
        val recoger = recordarRecoger()
        LaunchedEffect(p.posicion) { p.posicion.interactionSource.interactions.collect { if (it is DragInteraction.Start) recoger() } }
    }
    val orden = p.carpeta?.let { vm.ajustes.ordenDe(it).first }
    fun alternar(e: Entrada) { p.seleccion = if (e.ruta in p.seleccion) p.seleccion - e.ruta else p.seleccion + e.ruta }
    when {
        p.cargando && p.entradas.isEmpty() -> if (origen !is Origen.Carpeta && origen !is Origen.Busqueda) Revisando(vm) else EsperaLarga()
        p.entradas.isEmpty() -> Column(
            Modifier.fillMaxSize().padding(28.dp),
            verticalArrangement = Arrangement.spacedBy(18.dp, if (origen is Origen.Busqueda) Alignment.Top else Alignment.CenterVertically),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            if (origen !is Origen.Busqueda) DibujoPuntos("vacia", Modifier.size(64.dp), MaterialTheme.colorScheme.outline)
            Text(
                stringResource(
                    when {
                        p.ilegible -> R.string.ilegible
                        origen is Origen.Busqueda && origen.copy(raiz = null) == Origen.Busqueda("", null) -> R.string.buscar_ayuda
                        origen is Origen.Busqueda -> R.string.sin_resultados
                        origen == Origen.Duplicados -> R.string.sin_duplicados
                        origen is Origen.Carpeta -> R.string.carpeta_vacia
                        else -> R.string.nada
                    },
                ),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            val privada = Privado.RAICES.firstOrNull { p.ilegible && Privado.hayFalta && p.carpeta == "${vm.volumenes[0].raiz}/$it" }
            if (privada != null) {
                val listo = Privado.estado == Privado.Estado.LISTO
                if (vm.ajustes.privado && !listo) Text("Shizuku: " + stringResource(vm.estadoPrivado()), color = MaterialTheme.colorScheme.onSurfaceVariant)
                Button(onClick = {
                    if (!vm.ajustes.privado) vm.usarPrivado(true) else if (!listo) Privado.avanzar(contexto)
                    if (Privado.estado == Privado.Estado.LISTO) vm.entrarPrivado(privada)
                }) { Text(stringResource(R.string.shizuku_entrar)) }
            }
        }
        else -> Refrescable(vm, p) {
            // Cada carpeta estrena lista: animateItem es para lo que cambia dentro de una, no al pasar a otra.
            key(if (origen is Origen.Busqueda) "busqueda" else origen) {
                LazyVerticalGrid(
                    columns = if (vista == Vista.CUADRICULA) GridCells.Adaptive(104.dp) else GridCells.Fixed(1),
                    state = p.posicion,
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(horizontal = if (vista == Vista.CUADRICULA) 12.dp else 0.dp, vertical = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(if (vista == Vista.CUADRICULA) 12.dp else 0.dp),
                ) {
                    val conDetalle = origen !is Origen.Carpeta
                    fun carpetaDe(e: Entrada) = if (conDetalle) File(e.ruta).parentFile?.name else null
                    if (origen == Origen.Duplicados) {
                        item(span = { GridItemSpan(maxLineSpan) }) { ResumenDuplicados(p) }
                        p.grupos.forEach { grupo ->
                            item(key = "g" + grupo[0].ruta, span = { GridItemSpan(maxLineSpan) }) {
                                Text(
                                    stringResource(R.string.grupo, grupo.size, tamanoTexto(LocalContext.current, grupo[0].tamano)),
                                    Modifier.padding(start = 20.dp, top = 14.dp, bottom = 4.dp),
                                    style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.tertiary,
                                )
                            }
                            items(grupo, key = { it.ruta }) { e ->
                                FilaEntrada(e, e.ruta in p.seleccion, p.seleccion.isNotEmpty(), vista, carpetaDe(e), { if (p.seleccion.isEmpty()) alAbrir(e) else alternar(e) }, { alternar(e) })
                            }
                        }
                    } else {
                        items(p.entradas, key = { it.ruta }, contentType = { it.esCarpeta }) { e ->
                            FilaEntrada(
                                e, e.ruta in p.seleccion, p.seleccion.isNotEmpty(), vista, carpetaDe(e),
                                { if (p.seleccion.isEmpty()) alAbrir(e) else alternar(e) }, { alternar(e) }, Modifier.animateItem(), vm.indice?.tamanos?.get(e.ruta),
                            )
                        }
                    }
                }
                if (origen != Origen.Duplicados) Asa(p.posicion, p.entradas.size) { i -> p.entradas.getOrNull(i)?.let { etiquetaDe(contexto, it, orden) }.orEmpty() }
            }
        }
    }
}

/** Lo que dice el asa: la letra, el mes o el tamaño, según cómo esté ordenada la lista. */
private fun etiquetaDe(contexto: Context, e: Entrada, orden: Orden?): String = when (orden) {
    Orden.NOMBRE -> e.nombre.take(1).uppercase()
    Orden.TAMANO -> if (e.esCarpeta) e.nombre else tamanoTexto(contexto, e.tamano)
    Orden.TIPO -> extension(e.nombre).ifEmpty { e.nombre }
    else -> DateUtils.formatDateTime(contexto, e.fecha, DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_NO_MONTH_DAY or DateUtils.FORMAT_SHOW_YEAR or DateUtils.FORMAT_ABBREV_MONTH)
}

/** Tirar hacia abajo vuelve a leer la carpeta. En las listas que salen del índice no hace falta. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun Refrescable(vm: ArchivosViewModel, p: Panel, contenido: @Composable BoxScope.() -> Unit) {
    if (p.carpeta == null) return Box(Modifier.fillMaxSize(), content = contenido)
    var girando by remember(p) { mutableStateOf(false) }
    val estado = rememberPullToRefreshState()
    LaunchedEffect(girando) {
        if (!girando) return@LaunchedEffect
        vm.releer()
        delay(500) // leer es casi instantáneo: que se vea que pasó algo
        girando = false
    }
    PullToRefreshBox(
        girando, { girando = true }, Modifier.fillMaxSize(), estado, content = contenido,
        indicator = {
            PullToRefreshDefaults.Indicator(
                estado, girando, Modifier.align(Alignment.TopCenter), containerColor = MaterialTheme.colorScheme.surfaceVariant, color = MaterialTheme.colorScheme.secondary,
            )
        },
    )
}

@Composable
private fun ResumenDuplicados(p: Panel) {
    val sobra = remember(p.grupos) { p.grupos.sumOf { it[0].tamano * (it.size - 1) } }
    Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(stringResource(R.string.duplicados_texto, tamanoTexto(LocalContext.current, sobra)), style = MaterialTheme.typography.bodyMedium)
        Button(onClick = { p.seleccion = p.grupos.flatMapTo(HashSet()) { g -> g.drop(1).map { it.ruta } } }) {
            Text(stringResource(R.string.elegir_copias))
        }
    }
}

/** Miniatura si la hay; si no, el dibujo de puntos de su tipo. */
@Composable
fun Imagen(e: Entrada, modifier: Modifier, redondeo: Dp) {
    val contexto = LocalContext.current
    val mapa by produceState(Miniaturas.guardada(e), e) { if (value == null && Miniaturas.tiene(e)) value = Miniaturas.cargar(contexto, e) }
    val cifrada by produceState(Interiores.guardado(e)?.cifrada ?: false, e) { if (e.esCarpeta) value = Interiores.leer(e).cifrada }
    Box(modifier.clip(if (clasico && mapa == null && redondeo < 20.dp) CircleShape else RoundedCornerShape(redondeo)).background(MaterialTheme.colorScheme.surfaceVariant), contentAlignment = Alignment.Center) {
        val m = mapa
        if (m != null) Image(m.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = if (e.tipo == Tipo.APK) ContentScale.Fit else ContentScale.Crop)
        else DibujoPuntos(if (cifrada) "cifrado" else dibujoDe(e), Modifier.fillMaxSize(.52f))
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun FilaEntrada(
    e: Entrada, elegida: Boolean, eligiendo: Boolean, vista: Vista, carpeta: String?,
    alTocar: () -> Unit, alMantener: () -> Unit, modifier: Modifier = Modifier, ocupa: Long? = null,
) {
    val contexto = LocalContext.current
    val hijos by produceState(Interiores.guardado(e)?.hijos, e) { if (e.esCarpeta) value = Interiores.leer(e).hijos }
    val partes = listOfNotNull(
        if (e.esCarpeta) hijos?.let { pluralStringResource(R.plurals.elementos, it, it) } else tamanoTexto(contexto, e.tamano),
        if (e.esCarpeta && ocupa != null && ocupa > 0) tamanoTexto(contexto, ocupa) else null,
        carpeta,
        if (vista == Vista.CUADRICULA) null else remember(e.fecha) { fechaTexto(contexto, e.fecha) },
    ).joinToString(" · ")
    val fondo by animateColorAsState(if (elegida) MaterialTheme.colorScheme.surfaceVariant else Color.Transparent, label = "elegida")
    val vibrar = LocalHapticFeedback.current
    val gesto = modifier.combinedClickable(onLongClick = { vibrar.performHapticFeedback(HapticFeedbackType.LongPress); alMantener() }, onClick = alTocar)
        .semantics { selected = elegida }
    if (vista == Vista.CUADRICULA) {
        Column(gesto, verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Box {
                val margen by animateDpAsState(if (elegida) 8.dp else 0.dp, label = "margen")
                Imagen(e, Modifier.fillMaxWidth().aspectRatio(1f).padding(margen), if (clasico) 12.dp else 24.dp)
                MarcaElegida(elegida)
            }
            Text(e.nombre, Modifier.padding(horizontal = 6.dp), style = MaterialTheme.typography.labelLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(partes, Modifier.padding(horizontal = 6.dp), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        return
    }
    val compacta = vista == Vista.COMPACTA
    Row(
        gesto.fillMaxWidth().padding(horizontal = if (clasico) 0.dp else 8.dp).clip(RoundedCornerShape(if (clasico) 0.dp else 20.dp)).background(fondo)
            .heightIn(min = if (compacta) 48.dp else 64.dp).padding(horizontal = if (clasico) 20.dp else 12.dp, vertical = if (compacta) 4.dp else 8.dp),
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box {
            Imagen(e, Modifier.size(if (compacta) 32.dp else 46.dp), if (compacta) 10.dp else 14.dp)
            MarcaElegida(elegida)
        }
        if (compacta) {
            Text(e.nombre, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(if (e.esCarpeta) hijos?.toString().orEmpty() else tamanoTexto(contexto, e.tamano), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        } else {
            Column(Modifier.weight(1f)) {
                Text(e.nombre, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(partes, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

@Composable
fun Marca(modifier: Modifier) = Box(
    modifier.size(22.dp).clip(CircleShape).background(MaterialTheme.colorScheme.background).padding(2.dp).clip(CircleShape).background(MaterialTheme.colorScheme.secondary),
    contentAlignment = Alignment.Center,
) { Icon(Icons.Filled.Check, stringResource(R.string.elegido), Modifier.size(14.dp), tint = MaterialTheme.colorScheme.onSecondary) }
