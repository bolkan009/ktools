package dev.ktools.galeria

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.systemGestureExclusion
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import kotlin.math.abs
import kotlin.math.roundToInt

/** Avisa con -1 al separar dos dedos (fotos más grandes) y con +1 al juntarlos. */
fun Modifier.pellizcar(alCambiar: (Int) -> Unit) = pointerInput(Unit) {
    awaitEachGesture {
        awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
        var zoom = 1f
        do {
            val evento = awaitPointerEvent(PointerEventPass.Initial)
            if (evento.changes.count { it.pressed } > 1) {
                zoom *= evento.calculateZoom()
                if (zoom > 1.3f) { alCambiar(-1); zoom = 1f }
                if (zoom < 0.77f) { alCambiar(1); zoom = 1f }
                evento.changes.forEach { it.consume() }
            }
        } while (evento.changes.any { it.pressed })
    }
}

/** Deslizar hacia abajo con un dedo. Cede el gesto si otro lo usa: pasar de foto, mover con zoom, etc. */
fun Modifier.arrastrarAbajo(alMover: (Float) -> Unit, alSoltar: () -> Unit) = pointerInput(Unit) {
    awaitEachGesture {
        awaitFirstDown(requireUnconsumed = false)
        var total = Offset.Zero
        var arrastrando = false
        var descartado = false
        do {
            val evento = awaitPointerEvent()
            val dedo = evento.changes.first()
            if (evento.changes.size > 1 || (dedo.isConsumed && !arrastrando)) descartado = true
            if (!descartado) {
                val paso = dedo.positionChange()
                total += paso
                if (!arrastrando && total.getDistance() > viewConfiguration.touchSlop) {
                    if (total.y > abs(total.x) * 1.5f) arrastrando = true else descartado = true
                }
                if (arrastrando) {
                    dedo.consume()
                    alMover(paso.y)
                }
            }
        } while (evento.changes.any { it.pressed })
        if (arrastrando) alSoltar()
    }
}

/** Asa lateral para recorrer años de fotos de un tirón, con el mes a la vista. */
@Composable
fun Deslizador(estado: LazyGridState, dias: List<Pair<Int, LocalDate>>, total: Int) {
    val alcance = rememberCoroutineScope()
    val asa = with(LocalDensity.current) { 56.dp.toPx() }
    val separacion = with(LocalDensity.current) { 52.dp.roundToPx() }
    var alto by remember { mutableIntStateOf(0) }
    var arrastrando by remember { mutableStateOf(false) }
    var elegido by remember { mutableFloatStateOf(0f) }
    val totalActual by rememberUpdatedState(total)
    val largo by remember(estado) {
        derivedStateOf { totalActual > estado.layoutInfo.visibleItemsInfo.size * 1.5f && totalActual > 20 }
    }
    val avance by remember(estado) {
        derivedStateOf {
            val ultimos = (totalActual - estado.layoutInfo.visibleItemsInfo.size).coerceAtLeast(1)
            (estado.firstVisibleItemIndex.toFloat() / ultimos).coerceIn(0f, 1f)
        }
    }
    val activo = largo && (arrastrando || estado.isScrollInProgress)
    val opacidad by animateFloatAsState(
        if (activo) 1f else 0f, if (activo) tween(120) else tween(500, delayMillis = 1000), label = "asa",
    )
    val formato = remember { DateTimeFormatter.ofPattern("MMM yyyy") }

    Box(Modifier.fillMaxSize().onSizeChanged { alto = it.height }) {
        if (opacidad < 0.02f) return@Box
        val recorrido = (alto - asa).coerceAtLeast(1f)
        val y = ((if (arrastrando) elegido else avance) * recorrido).roundToInt()
        if (arrastrando) {
            val indice = (elegido * (total - 1)).roundToInt()
            dias.lastOrNull { it.first <= indice }?.let { (_, dia) ->
                Text(
                    dia.format(formato),
                    Modifier.align(Alignment.TopEnd).offset { IntOffset(-separacion, y + 8.dp.roundToPx()) }
                        .clip(CircleShape).background(MaterialTheme.colorScheme.primary)
                        .padding(horizontal = 16.dp, vertical = 9.dp),
                    color = MaterialTheme.colorScheme.onPrimary,
                    style = MaterialTheme.typography.labelLarge,
                )
            }
        }
        Box(
            Modifier.align(Alignment.TopEnd).offset { IntOffset(0, y) }.size(36.dp, 56.dp).systemGestureExclusion()
                .draggable(
                    rememberDraggableState { paso ->
                        elegido = (elegido + paso / recorrido).coerceIn(0f, 1f)
                        alcance.launch { estado.scrollToItem((elegido * (total - 1)).roundToInt()) }
                    },
                    Orientation.Vertical,
                    startDragImmediately = true,
                    onDragStarted = {
                        elegido = avance
                        arrastrando = true
                    },
                    onDragStopped = { arrastrando = false },
                )
                .graphicsLayer { alpha = opacidad },
            contentAlignment = Alignment.Center,
        ) {
            Box(Modifier.size(6.dp, 44.dp).clip(CircleShape).background(MaterialTheme.colorScheme.secondary))
        }
    }
}
