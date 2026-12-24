package dev.ktools.galeria

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitHorizontalTouchSlopOrCancellation
import androidx.compose.foundation.gestures.calculateZoom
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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.input.pointer.util.addPointerInputChange
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import kotlin.math.abs
import kotlin.math.roundToInt
import java.time.LocalDate
import java.time.format.DateTimeFormatter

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

/**
 * Deslizar hacia un lado. Mide dónde está el dedo, también al levantarlo: en un teléfono lento el último tramo
 * de un gesto rápido solo llega en ese momento. [alSoltar] recibe -1, 1 o, si no fue suficiente, 0.
 */
fun Modifier.arrastrarDeLado(clave: Any, alMover: (Float) -> Unit, alSoltar: (Int) -> Unit) = pointerInput(clave) {
    awaitEachGesture {
        val toque = awaitFirstDown(requireUnconsumed = false)
        val inicio = awaitHorizontalTouchSlopOrCancellation(toque.id) { cambio, _ -> cambio.consume() } ?: return@awaitEachGesture
        val velocimetro = VelocityTracker()
        velocimetro.addPointerInputChange(toque)
        velocimetro.addPointerInputChange(inicio)
        alMover(inicio.position.x - toque.position.x)
        while (true) {
            val dedo = awaitPointerEvent().changes.firstOrNull { it.id == toque.id }
            if (dedo == null || dedo.isConsumed) {
                alSoltar(0)
                break
            }
            dedo.consume()
            velocimetro.addPointerInputChange(dedo)
            val total = dedo.position.x - toque.position.x
            alMover(total)
            if (!dedo.pressed) {
                val velocidad = velocimetro.calculateVelocity().x
                val lanzado = abs(velocidad) > 900.dp.toPx() && velocidad * total > 0 && abs(total) > 32.dp.toPx()
                alSoltar(if (lanzado || abs(total) > size.width * 0.28f) (if (total < 0) -1 else 1) else 0)
                break
            }
        }
    }
}

/** Estado del asa lateral que recorre años de fotos de un tirón. */
class ControlDeslizador(private val lista: LazyGridState) {
    var total by mutableIntStateOf(0)
    var arrastrando by mutableStateOf(false)
    var elegido by mutableFloatStateOf(0f)

    private val visibles get() = lista.layoutInfo.visibleItemsInfo.size
    val largo by derivedStateOf { total > 20 && total > visibles * 1.5f }
    private val avance by derivedStateOf {
        (lista.firstVisibleItemIndex.toFloat() / (total - visibles).coerceAtLeast(1)).coerceIn(0f, 1f)
    }
    val lugar get() = if (arrastrando) elegido else avance
    val indice get() = (elegido * (total - 1)).roundToInt().coerceAtLeast(0)
}

private val ALTO_ASA = 56.dp

/**
 * Va en el contenedor, que no se mueve, y no en el asa: medir el dedo sobre algo que se desplaza con él da saltos.
 * Solo actúa si el toque empieza sobre el asa y luego se arrastra: un toque simple sigue abriendo la foto de abajo.
 */
fun Modifier.asirDeslizador(control: ControlDeslizador, alMover: (Int) -> Unit) = pointerInput(control) {
    awaitEachGesture {
        val toque = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
        val recorrido = (size.height - ALTO_ASA.toPx()).coerceAtLeast(1f)
        val arriba = control.lugar * recorrido
        val margen = 10.dp.toPx()
        val encima = control.largo && toque.position.x > size.width - 44.dp.toPx() &&
            toque.position.y in (arriba - margen)..(arriba + ALTO_ASA.toPx() + margen)
        if (!encima) return@awaitEachGesture
        val agarre = toque.position.y - arriba
        try {
            while (true) {
                val evento = awaitPointerEvent(PointerEventPass.Initial)
                val dedo = evento.changes.firstOrNull { it.id == toque.id } ?: break
                if (!control.arrastrando) {
                    val paso = dedo.position - toque.position
                    // Menos de lo que necesita la cuadrícula para empezar a moverse, así el asa gana.
                    if (abs(paso.y) < viewConfiguration.touchSlop / 2) {
                        if (!dedo.pressed) break
                        continue
                    }
                    control.elegido = control.lugar
                    control.arrastrando = true
                }
                evento.changes.forEach { it.consume() }
                control.elegido = ((dedo.position.y - agarre) / recorrido).coerceIn(0f, 1f)
                alMover(control.indice)
                if (!dedo.pressed) break
            }
        } finally {
            control.arrastrando = false
        }
    }
}

/** Dibuja el asa y, al arrastrarla, el mes por el que va. */
@Composable
fun Deslizador(control: ControlDeslizador, lista: LazyGridState, dias: List<Pair<Int, LocalDate>>) {
    val densidad = LocalDensity.current
    val asa = with(densidad) { ALTO_ASA.toPx() }
    val separacion = with(densidad) { 52.dp.roundToPx() }
    var alto by remember { mutableIntStateOf(0) }
    val activo = control.largo && (control.arrastrando || lista.isScrollInProgress)
    val opacidad by animateFloatAsState(
        if (activo) 1f else 0.4f, if (activo) tween(120) else tween(500, delayMillis = 1200), label = "asa",
    )
    val formato = remember { DateTimeFormatter.ofPattern("MMM yyyy") }

    Box(Modifier.fillMaxSize().onSizeChanged { alto = it.height }) {
        if (!control.largo) return@Box
        // Se lee al colocar el asa, no al componer: así mover la lista no obliga a rehacer nada.
        fun y() = (control.lugar * (alto - asa).coerceAtLeast(0f)).roundToInt()
        if (control.arrastrando) {
            dias.lastOrNull { it.first <= control.indice }?.let { (_, dia) ->
                Text(
                    dia.format(formato),
                    Modifier.align(Alignment.TopEnd).offset { IntOffset(-separacion, y() + 8.dp.roundToPx()) }
                        .clip(CircleShape).background(MaterialTheme.colorScheme.primary)
                        .padding(horizontal = 16.dp, vertical = 9.dp),
                    color = MaterialTheme.colorScheme.onPrimary,
                    style = MaterialTheme.typography.labelLarge,
                )
            }
        }
        Box(
            Modifier.align(Alignment.TopEnd).offset { IntOffset(0, y()) }.size(36.dp, ALTO_ASA)
                .systemGestureExclusion() // que el borde no se confunda con el gesto "atrás"
                .graphicsLayer { alpha = opacidad },
            contentAlignment = Alignment.Center,
        ) {
            Box(Modifier.size(6.dp, 44.dp).clip(CircleShape).background(MaterialTheme.colorScheme.secondary))
        }
    }
}
