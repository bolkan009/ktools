package dev.ktools.galeria

import android.app.Activity
import android.graphics.Bitmap
import android.graphics.drawable.Animatable2
import android.graphics.drawable.Drawable
import android.widget.ImageView
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationState
import androidx.compose.animation.core.VectorConverter
import androidx.compose.animation.core.animateDecay
import androidx.compose.animation.core.exponentialDecay
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.input.pointer.util.addPointerInputChange
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun Visor(
    medios: List<Medio>, inicial: Long, enPapelera: Boolean, favoritos: Set<Long>, acciones: Acciones,
    externo: Boolean = false,
    presentacion: Boolean = false,
    /** Sin botones que cambien o compartan la foto. */
    soloVer: Boolean = false,
    /** El teléfono lo tiene otra persona: ni datos ni salida sin permiso. */
    prestado: Boolean = false,
    /** Dónde está la foto en la lista: de ahí sale al abrir y ahí vuelve al cerrar. */
    lugar: (Long) -> Rect? = { null },
    /** Con el campo de puntos, los botones de la foto van abajo y hacen lo mismo que los gestos. Recibe cuál se tocó. */
    campo: ((Medio, String) -> Unit)? = null,
    alVer: (Medio) -> Unit = {},
    alCerrar: () -> Unit,
) {
    val paginas = rememberPagerState(
        initialPage = remember { medios.indexOfFirst { it.id == inicial }.coerceAtLeast(0) },
    ) { medios.size }
    var detalles by remember { mutableStateOf(false) }
    var barras by remember { mutableStateOf(!presentacion) }
    var pasando by remember { mutableStateOf(presentacion) }
    var menu by remember { mutableStateOf(false) }
    var codigo by remember { mutableStateOf(false) }
    var texto by remember { mutableStateOf(false) }
    val actual = medios.getOrNull(paginas.currentPage) ?: return

    LaunchedEffect(paginas.settledPage) { medios.getOrNull(paginas.settledPage)?.let(alVer) }

    // El visor siempre es negro: iconos claros en las barras del sistema mientras está abierto.
    val vista = LocalView.current
    DisposableEffect(vista) {
        val ventana = (vista.context as? Activity)?.window
        val barra = ventana?.let { WindowCompat.getInsetsController(it, vista) }
        val antes = barra?.isAppearanceLightStatusBars
        val antesAbajo = barra?.isAppearanceLightNavigationBars
        @Suppress("DEPRECATION") // en Android 15+ no hace nada: allí la barra ya es transparente
        val colorAntes = ventana?.navigationBarColor
        barra?.isAppearanceLightStatusBars = false
        barra?.isAppearanceLightNavigationBars = false
        @Suppress("DEPRECATION")
        ventana?.navigationBarColor = android.graphics.Color.TRANSPARENT
        onDispose {
            barra?.show(WindowInsetsCompat.Type.systemBars())
            if (antes != null) barra?.isAppearanceLightStatusBars = antes
            if (antesAbajo != null) barra?.isAppearanceLightNavigationBars = antesAbajo
            @Suppress("DEPRECATION")
            if (colorAntes != null) ventana?.navigationBarColor = colorAntes
        }
    }

    // Presentación: cambia sola cada 4 segundos y se detiene al tocar la pantalla.
    DisposableEffect(pasando) {
        vista.keepScreenOn = pasando
        onDispose { vista.keepScreenOn = false }
    }
    LaunchedEffect(pasando, paginas.settledPage) {
        if (!pasando || medios.size < 2) return@LaunchedEffect
        delay(4000)
        paginas.animateScrollToPage((paginas.settledPage + 1) % medios.size, animationSpec = tween(700))
    }

    // Sin botones a la vista, también se esconden las barras del teléfono.
    val conBotones = barras || (actual.esVideo && !pasando)
    LaunchedEffect(conBotones) {
        val ventana = (vista.context as? Activity)?.window ?: return@LaunchedEffect
        val barra = WindowCompat.getInsetsController(ventana, vista)
        barra.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        if (conBotones) barra.show(WindowInsetsCompat.Type.systemBars()) else barra.hide(WindowInsetsCompat.Type.systemBars())
    }

    val alcance = rememberCoroutineScope()
    val entrada = remember { Animatable(0f) }
    val bajada = remember { Animatable(0f) }
    val limite = with(LocalDensity.current) { 110.dp.toPx() }
    var origen by remember { mutableStateOf(lugar(inicial)) }
    var cerrando by remember { mutableStateOf(false) }
    var listo by remember { mutableStateOf(false) }
    val quieta by remember { derivedStateOf { bajada.value == 0f } }
    LaunchedEffect(Unit) {
        entrada.animateTo(1f, tween(240))
        listo = true
    }
    fun cerrar() {
        if (prestado) {
            alcance.launch { bajada.animateTo(0f) }
            alCerrar()
            return
        }
        if (cerrando) return
        cerrando = true
        origen = lugar(actual.id)
        alcance.launch {
            entrada.animateTo(0f, tween(if (origen == null) 150 else 220))
            alCerrar()
        }
    }
    BackHandler { cerrar() }

    Box(
        Modifier.fillMaxSize()
            .drawBehind { drawRect(Color.Black, alpha = entrada.value * (1f - bajada.value / size.height).coerceIn(0f, 1f)) }
            .arrastrarAbajo(
                alMover = { paso -> alcance.launch { bajada.snapTo((bajada.value + paso).coerceAtLeast(0f)) } },
                alSoltar = { if (bajada.value > limite) cerrar() else alcance.launch { bajada.animateTo(0f) } },
            )
            // Evita que los toques lleguen a la cuadrícula de abajo.
            .pointerInput(Unit) { detectTapGestures { } },
    ) {
        HorizontalPager(
            state = paginas,
            modifier = Modifier.fillMaxSize().graphicsLayer {
                val p = entrada.value
                val encogida = 1f - 0.35f * (bajada.value / size.height).coerceIn(0f, 1f)
                val celda = origen
                val enCelda = celda?.let { tamanoEnCelda(it, actual, size) }
                if (celda == null || enCelda == null) {
                    alpha = p
                    scaleX = (0.92f + 0.08f * p) * encogida
                    translationX = 0f
                    translationY = bajada.value
                } else {
                    alpha = 1f
                    scaleX = entre(enCelda, encogida, p)
                    translationX = entre(celda.center.x - size.width / 2, 0f, p)
                    translationY = entre(celda.center.y - size.height / 2, bajada.value, p)
                }
                scaleY = scaleX
            }.drawWithContent {
                val p = entrada.value
                val celda = origen
                val enCelda = if (p < 1f) celda?.let { tamanoEnCelda(it, actual, size) } else null
                if (celda == null || enCelda == null) {
                    drawContent()
                } else { // empieza cuadrada, como en la lista, y se abre hasta mostrar la foto entera
                    val x = entre(celda.width / enCelda / 2, size.width / 2, p)
                    val y = entre(celda.height / enCelda / 2, size.height / 2, p)
                    clipRect(center.x - x, center.y - y, center.x + x, center.y + y) { this@drawWithContent.drawContent() }
                }
            },
            pageSpacing = 16.dp,
            // La anterior y la siguiente ya están listas, pero sin estorbar mientras se abre esta.
            beyondViewportPageCount = if (listo) 1 else 0,
            key = { medios.getOrNull(it)?.id ?: -it.toLong() },
        ) { pagina ->
            val medio = medios.getOrNull(pagina) ?: return@HorizontalPager
            val visible = paginas.settledPage == pagina
            if (medio.esVideo) PaginaVideo(medio, visible) else PaginaFoto(medio, visible, conBotones && !prestado, if (campo != null) ({ cerrar() }) else null) {
                barras = !barras
                pasando = false
            }
        }
        AnimatedVisibility(conBotones && quieta && !cerrando, enter = fadeIn(tween(150)), exit = fadeOut(tween(150))) {
            Row(
                Modifier.fillMaxWidth().background(Color.Black.copy(alpha = 0.45f)).statusBarsPadding().padding(4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (prestado) {
                    TextButton(onClick = { cerrar() }) { Text(stringResource(R.string.prestar_terminar), color = Color.White) }
                } else BotonIcono(Icons.AutoMirrored.Filled.ArrowBack, R.string.atras, Color.White) { cerrar() }
                Spacer(Modifier.weight(1f))
                if (!prestado) BotonIcono(Icons.Filled.Info, R.string.que_revela, Color.White) { detalles = true }
                if (prestado || soloVer) {
                    Unit
                } else if (enPapelera) {
                    TextButton(onClick = { acciones.restaurar(listOf(actual)) }) {
                        Text(stringResource(R.string.restaurar), color = Color.White)
                    }
                    BotonIcono(Icons.Filled.Delete, R.string.borrar_siempre, Color.White) {
                        acciones.borrarSiempre(listOf(actual))
                    }
                } else if (externo) {
                    BotonIcono(Icons.Filled.Share, R.string.compartir, Color.White) { acciones.compartir(listOf(actual)) }
                } else {
                    if (campo == null) {
                        BotonFavorito(actual.id in favoritos, Color.White) { acciones.favorito(listOf(actual)) }
                        BotonIcono(Icons.Filled.Share, R.string.compartir, Color.White) { acciones.compartir(listOf(actual)) }
                        BotonIcono(Icons.Filled.Delete, R.string.borrar, Color.White) { acciones.borrar(listOf(actual)) }
                    }
                    Box {
                        BotonIcono(Icons.Filled.MoreVert, R.string.mas, Color.White) { menu = true }
                        DropdownMenu(menu, { menu = false }) {
                            @Composable
                            fun opcion(texto: Int, accion: () -> Unit) = DropdownMenuItem({ Text(stringResource(texto)) }, {
                                menu = false
                                accion()
                            })
                            if (!actual.esVideo) {
                                opcion(R.string.editar) { acciones.editar(actual) }
                                opcion(R.string.usar_como) { acciones.usarComo(actual) }
                                opcion(R.string.leer_texto) { texto = true }
                                opcion(R.string.leer_codigo) { codigo = true }
                            }
                            opcion(R.string.etiquetas) { acciones.etiquetar(listOf(actual)) }
                            if (campo == null) opcion(R.string.mover) { acciones.mover(listOf(actual)) }
                            opcion(R.string.boveda_meter) { acciones.boveda(listOf(actual)) }
                            opcion(R.string.prestar) { acciones.prestar(listOf(actual)) }
                        }
                    }
                }
            }
        }
        if (campo != null) AnimatedVisibility(conBotones && quieta && !cerrando, Modifier.align(Alignment.BottomCenter), enter = fadeIn(tween(150)), exit = fadeOut(tween(150))) {
            // Los mandos de un video en marcha van debajo.
            BotonesDeFoto(actual.id in favoritos, Modifier.background(Color.Black.copy(alpha = .55f)).navigationBarsPadding().padding(start = 6.dp, end = 6.dp, top = 4.dp, bottom = if (actual.esVideo) 56.dp else 8.dp)) { campo(actual, it) }
        }
    }
    if (texto) DialogoTexto(actual) { texto = false }
    if (codigo) DialogoCodigo(actual) { codigo = false }
    if (detalles) Detalles(actual) { detalles = false }
}

private fun entre(a: Float, b: Float, avance: Float) = a + (b - a) * avance

/** Cuánto hay que encoger el visor para que la foto llene su celda, o null si aún no se sabe su forma. */
private fun tamanoEnCelda(celda: Rect, medio: Medio, pantalla: Size): Float? {
    val mapa = Imagenes.enPantallaEnMemoria(medio) ?: Imagenes.miniaturaEnMemoria(medio) ?: return null
    if (pantalla.minDimension <= 0f) return null
    val proporcion = mapa.width.toFloat() / mapa.height
    val ancho = minOf(pantalla.width, pantalla.height * proporcion)
    return maxOf(celda.width / ancho, celda.height * proporcion / ancho)
}

@Composable
private fun PaginaFoto(medio: Medio, visible: Boolean, botones: Boolean, alJuntar: (() -> Unit)?, alTocar: () -> Unit) {
    val contexto = LocalContext.current
    var mapa by remember(medio.uri) { mutableStateOf(Imagenes.enPantallaEnMemoria(medio) ?: Imagenes.miniaturaEnMemoria(medio)) }
    var fallo by remember(medio.uri) { mutableStateOf(false) }
    LaunchedEffect(medio.uri) {
        val buena = Imagenes.paraPantalla(contexto, medio)
        if (buena != null) mapa = buena else fallo = true
    }
    var video by remember(medio.uri) { mutableStateOf<Movimiento.Video?>(null) }
    var moviendo by remember(medio.uri) { mutableStateOf(false) }
    LaunchedEffect(medio.uri, visible) {
        if (!visible) moviendo = false
        else if (video == null) video = withContext(Dispatchers.IO) { Movimiento.buscar(contexto, medio) }
    }

    var animada by remember(medio.uri) { mutableStateOf<Drawable?>(null) }
    LaunchedEffect(medio.uri) { animada = Imagenes.animada(contexto, medio) }
    LaunchedEffect(animada, visible) { (animada as? Animatable2)?.let { if (visible) it.start() else it.stop() } }

    var escala by remember(medio.uri) { mutableFloatStateOf(1f) }
    var mover by remember(medio.uri) { mutableStateOf(Offset.Zero) }
    LaunchedEffect(visible) {
        if (!visible) {
            escala = 1f
            mover = Offset.Zero
        }
    }
    // La versión con todo el detalle solo se carga al ampliar, y se suelta al pasar a otra foto.
    var detallada by remember(medio.uri) { mutableStateOf<Bitmap?>(null) }
    val ampliada by remember(medio.uri) { derivedStateOf { escala > 1.15f } }
    LaunchedEffect(medio.uri, ampliada, visible) {
        if (!visible) detallada = null
        else if (ampliada && detallada == null) detallada = Imagenes.completa(contexto, medio)
    }

    fun dentro(punto: Offset, zoom: Float, area: IntSize): Offset {
        val limiteX = area.width * (zoom - 1f) / 2f
        val limiteY = area.height * (zoom - 1f) / 2f
        return Offset(punto.x.coerceIn(-limiteX, limiteX), punto.y.coerceIn(-limiteY, limiteY))
    }

    // Amplía alrededor de los dedos sin dejar que la foto se salga de la pantalla.
    fun transformar(zoom: Float, desplazo: Offset, centro: Offset, area: IntSize) {
        val nueva = (escala * zoom).coerceIn(1f, 8f)
        val foco = centro - Offset(area.width / 2f, area.height / 2f)
        val movido = foco - (foco - mover) * (nueva / escala) + desplazo
        escala = nueva
        mover = dentro(movido, nueva, area)
    }

    val alcance = rememberCoroutineScope()
    val animacion = remember(medio.uri) { arrayOfNulls<Job>(1) } // un toque la detiene
    fun ampliarSuave(meta: Float, centro: Offset, area: IntSize) {
        animacion[0]?.cancel()
        animacion[0] = alcance.launch {
            Animatable(escala).animateTo(meta, tween(240)) { transformar(value / escala, Offset.Zero, centro, area) }
        }
    }
    fun soltarConImpulso(velocidad: Offset, area: IntSize) {
        animacion[0]?.cancel()
        animacion[0] = alcance.launch {
            AnimationState(Offset.VectorConverter, mover, velocidad).animateDecay(exponentialDecay(frictionMultiplier = 1.6f)) {
                mover = dentro(value, escala, area)
                if (mover != value && mover.x != value.x && mover.y != value.y) cancelAnimation() // topó en una esquina
            }
        }
    }

    Box(
        Modifier.fillMaxSize().clipToBounds()
            .pointerInput(medio.uri) {
                detectTapGestures(
                    onTap = { alTocar() },
                    onDoubleTap = { punto ->
                        ampliarSuave(if (escala > 1f) 1f else 3f, punto, size)
                    },
                )
            }
            .pointerInput(medio.uri) {
                awaitEachGesture {
                    val toque = awaitFirstDown(requireUnconsumed = false)
                    animacion[0]?.cancel()
                    val velocimetro = VelocityTracker()
                    var unDedo = true
                    var junta = if (escala == 1f) 1f else Float.NaN // sin ampliar, juntar los dedos devuelve la foto a su sitio
                    velocimetro.addPointerInputChange(toque)
                    do {
                        val evento = awaitPointerEvent()
                        val dedos = evento.changes.count { it.pressed }
                        if (dedos > 1) unDedo = false
                        evento.changes.firstOrNull { it.id == toque.id }?.let(velocimetro::addPointerInputChange)
                        // Con un dedo y sin zoom, el gesto queda libre para pasar de foto.
                        if (dedos > 1 || (dedos == 1 && escala > 1f)) {
                            val centro = evento.calculateCentroid(useCurrent = false)
                            if (centro != Offset.Unspecified) {
                                junta *= evento.calculateZoom()
                                transformar(evento.calculateZoom(), evento.calculatePan(), centro, size)
                            }
                            evento.changes.forEach { if (it.positionChanged()) it.consume() }
                        }
                    } while (evento.changes.any { it.pressed })
                    if (!unDedo && junta < .8f && escala == 1f) alJuntar?.invoke()
                    if (unDedo && escala > 1f) {
                        val v = velocimetro.calculateVelocity()
                        val velocidad = Offset(v.x, v.y)
                        if (velocidad.getDistance() > 200.dp.toPx()) soltarConImpulso(velocidad, size)
                    }
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        val zoom = Modifier.fillMaxSize().graphicsLayer {
            scaleX = escala
            scaleY = escala
            translationX = mover.x
            translationY = mover.y
        }
        val movil = animada
        val fija = detallada ?: mapa
        if (movil != null) {
            AndroidView({ ImageView(it).apply { scaleType = ImageView.ScaleType.FIT_CENTER } }, zoom) { it.setImageDrawable(movil) }
        } else if (fija != null) {
            Image(
                remember(fija) { fija.asImageBitmap() }, stringResource(R.string.foto), zoom,
                contentScale = ContentScale.Fit,
            )
        }
        if (fallo) Text(stringResource(R.string.error_abrir), color = Color.White)
        video?.let { v ->
            if (moviendo) {
                Box(Modifier.fillMaxSize().background(Color.Black)) {
                    Reproductor(medio.uri, { Movimiento.preparar(contexto, medio, v, it) }) {
                        moviendo = false
                        video = null
                    }
                }
            }
            if (botones || moviendo) TextButton(
                onClick = { moviendo = !moviendo },
                modifier = Modifier.align(Alignment.TopCenter).statusBarsPadding().padding(top = 68.dp)
                    .background(Color.Black.copy(alpha = 0.55f), CircleShape),
            ) { Text(stringResource(if (moviendo) R.string.ver_foto else R.string.ver_movimiento), color = Color.White) }
        }
    }
}

@Composable
private fun PaginaVideo(medio: Medio, visible: Boolean) {
    val contexto = LocalContext.current
    var reproducir by remember(medio.uri) { mutableStateOf(false) }
    var fallo by remember(medio.uri) { mutableStateOf(false) }
    LaunchedEffect(visible) { if (!visible) reproducir = false }

    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        if (reproducir) {
            Reproductor(medio.uri, { it.setDataSource(contexto, medio.uri) }) {
                fallo = true
                reproducir = false
            }
        } else {
            Miniatura(medio, Modifier.fillMaxSize(), ContentScale.Fit, fondo = Color.Transparent)
            if (fallo) {
                Text(stringResource(R.string.error_abrir), color = Color.White)
            } else {
                IconButton(
                    onClick = { reproducir = true },
                    modifier = Modifier.size(72.dp).background(Color.Black.copy(alpha = 0.55f), CircleShape),
                ) {
                    Icon(Icons.Filled.PlayArrow, stringResource(R.string.reproducir), Modifier.size(40.dp), Color.White)
                }
            }
        }
    }
}
