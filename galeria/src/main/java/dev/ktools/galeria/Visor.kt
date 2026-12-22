package dev.ktools.galeria

import android.app.Activity
import android.graphics.Bitmap
import android.widget.MediaController
import android.widget.VideoView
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
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.WindowCompat

@Composable
fun Visor(medios: List<Medio>, inicial: Long, enPapelera: Boolean, acciones: Acciones, alCerrar: () -> Unit) {
    val paginas = rememberPagerState(
        initialPage = remember { medios.indexOfFirst { it.id == inicial }.coerceAtLeast(0) },
    ) { medios.size }
    var barras by remember { mutableStateOf(true) }
    val actual = medios.getOrNull(paginas.currentPage) ?: return

    // El visor siempre es negro: iconos claros en la barra de estado mientras está abierto.
    val vista = LocalView.current
    DisposableEffect(vista) {
        val ventana = (vista.context as? Activity)?.window
        val barra = ventana?.let { WindowCompat.getInsetsController(it, vista) }
        val antes = barra?.isAppearanceLightStatusBars
        barra?.isAppearanceLightStatusBars = false
        onDispose { if (antes != null) barra?.isAppearanceLightStatusBars = antes }
    }

    Box(
        Modifier.fillMaxSize().background(Color.Black)
            // Evita que los toques lleguen a la cuadrícula de abajo.
            .pointerInput(Unit) { detectTapGestures { } },
    ) {
        HorizontalPager(
            state = paginas,
            modifier = Modifier.fillMaxSize(),
            pageSpacing = 16.dp,
            key = { medios.getOrNull(it)?.id ?: -it.toLong() },
        ) { pagina ->
            val medio = medios.getOrNull(pagina) ?: return@HorizontalPager
            val visible = paginas.settledPage == pagina
            if (medio.esVideo) PaginaVideo(medio, visible) else PaginaFoto(medio, visible) { barras = !barras }
        }
        if (barras || actual.esVideo) {
            Row(
                Modifier.fillMaxWidth().background(Color.Black.copy(alpha = 0.45f)).statusBarsPadding().padding(4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                BotonIcono(Icons.AutoMirrored.Filled.ArrowBack, R.string.atras, Color.White, alCerrar)
                Spacer(Modifier.weight(1f))
                if (enPapelera) {
                    TextButton(onClick = { acciones.restaurar(listOf(actual)) }) {
                        Text(stringResource(R.string.restaurar), color = Color.White)
                    }
                    BotonIcono(Icons.Filled.Delete, R.string.borrar_siempre, Color.White) {
                        acciones.borrarSiempre(listOf(actual))
                    }
                } else {
                    BotonIcono(Icons.Filled.Share, R.string.compartir, Color.White) {
                        acciones.compartir(listOf(actual))
                    }
                    BotonIcono(Icons.Filled.Delete, R.string.borrar, Color.White) { acciones.borrar(listOf(actual)) }
                }
            }
        }
    }
}

@Composable
private fun PaginaFoto(medio: Medio, visible: Boolean, alTocar: () -> Unit) {
    val contexto = LocalContext.current
    var mapa by remember(medio.uri) { mutableStateOf<Bitmap?>(Imagenes.miniaturaEnMemoria(medio)) }
    var fallo by remember(medio.uri) { mutableStateOf(false) }
    LaunchedEffect(medio.uri) {
        val completa = Imagenes.completa(contexto, medio)
        if (completa != null) mapa = completa else fallo = true
    }

    var escala by remember(medio.uri) { mutableFloatStateOf(1f) }
    var mover by remember(medio.uri) { mutableStateOf(Offset.Zero) }
    LaunchedEffect(visible) {
        if (!visible) {
            escala = 1f
            mover = Offset.Zero
        }
    }

    // Amplía alrededor de los dedos sin dejar que la foto se salga de la pantalla.
    fun transformar(zoom: Float, desplazo: Offset, centro: Offset, area: IntSize) {
        val nueva = (escala * zoom).coerceIn(1f, 8f)
        val foco = centro - Offset(area.width / 2f, area.height / 2f)
        val movido = foco - (foco - mover) * (nueva / escala) + desplazo
        val limiteX = area.width * (nueva - 1f) / 2f
        val limiteY = area.height * (nueva - 1f) / 2f
        escala = nueva
        mover = Offset(movido.x.coerceIn(-limiteX, limiteX), movido.y.coerceIn(-limiteY, limiteY))
    }

    Box(
        Modifier.fillMaxSize().clipToBounds()
            .pointerInput(medio.uri) {
                detectTapGestures(
                    onTap = { alTocar() },
                    onDoubleTap = { punto ->
                        transformar(if (escala > 1f) 0f else 3f, Offset.Zero, punto, size)
                    },
                )
            }
            .pointerInput(medio.uri) {
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false)
                    do {
                        val evento = awaitPointerEvent()
                        val dedos = evento.changes.count { it.pressed }
                        // Con un dedo y sin zoom, el gesto queda libre para pasar de foto.
                        if (dedos > 1 || (dedos == 1 && escala > 1f)) {
                            val centro = evento.calculateCentroid(useCurrent = false)
                            if (centro != Offset.Unspecified) {
                                transformar(evento.calculateZoom(), evento.calculatePan(), centro, size)
                            }
                            evento.changes.forEach { if (it.positionChanged()) it.consume() }
                        }
                    } while (evento.changes.any { it.pressed })
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        mapa?.let {
            Image(
                remember(it) { it.asImageBitmap() },
                stringResource(R.string.foto),
                Modifier.fillMaxSize().graphicsLayer {
                    scaleX = escala
                    scaleY = escala
                    translationX = mover.x
                    translationY = mover.y
                },
                contentScale = ContentScale.Fit,
            )
        }
        if (fallo) Text(stringResource(R.string.error_abrir), color = Color.White)
    }
}

@Composable
private fun PaginaVideo(medio: Medio, visible: Boolean) {
    var reproducir by remember(medio.uri) { mutableStateOf(false) }
    var fallo by remember(medio.uri) { mutableStateOf(false) }
    LaunchedEffect(visible) { if (!visible) reproducir = false }

    Box(Modifier.fillMaxSize().navigationBarsPadding(), contentAlignment = Alignment.Center) {
        if (reproducir) {
            AndroidView(
                modifier = Modifier.fillMaxWidth(),
                factory = { contexto ->
                    VideoView(contexto).apply {
                        val controles = MediaController(contexto)
                        controles.setAnchorView(this)
                        setMediaController(controles)
                        setOnPreparedListener { start() }
                        setOnCompletionListener { reproducir = false }
                        setOnErrorListener { _, _, _ ->
                            fallo = true
                            reproducir = false
                            true
                        }
                        setVideoURI(medio.uri)
                    }
                },
                onRelease = { it.stopPlayback() },
            )
        } else {
            Miniatura(medio, Modifier.fillMaxSize(), ContentScale.Fit)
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
