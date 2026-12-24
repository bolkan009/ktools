package dev.ktools.archivos

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

// Todo esto se apaga solo si la persona quitó las animaciones en los ajustes de Android.

/**
 * Lo nuevo entra con un desplazamiento corto desde [lado] (1 si se avanza, −1 si se vuelve, 0 si no hay dirección).
 * Solo se dibuja una pantalla, así que no cuesta más que no animarla.
 */
@Composable
fun Modifier.aparecer(clave: Any?, lado: Int): Modifier {
    val estrenada = remember { booleanArrayOf(false) } // al abrir la app no se anima: lo primero es enseñarla
    val avance = remember(clave) { Animatable(if (estrenada[0]) 0f else 1f).also { estrenada[0] = true } }
    LaunchedEffect(clave) { avance.animateTo(1f, tween(220, easing = LinearOutSlowInEasing)) }
    return graphicsLayer {
        compositingStrategy = CompositingStrategy.ModulateAlpha
        alpha = avance.value
        translationX = (1 - avance.value) * lado * 28.dp.toPx()
    }
}

/** Una barra que asoma mientras hay [valor] y se recoge, sin vaciarse, cuando deja de haberlo. */
@Composable
fun <T : Any> Asoma(valor: T?, contenido: @Composable (T) -> Unit) {
    var ultimo by remember { mutableStateOf(valor) }
    LaunchedEffect(valor) { if (valor != null) ultimo = valor }
    AnimatedVisibility(valor != null, enter = fadeIn() + expandVertically(), exit = fadeOut() + shrinkVertically()) { (valor ?: ultimo)?.let { contenido(it) } }
}

/** Una pantalla que se abre encima de las demás. */
@Composable
fun <T : Any> Encima(valor: T?, contenido: @Composable (T) -> Unit) {
    var ultimo by remember { mutableStateOf(valor) }
    LaunchedEffect(valor) { if (valor != null) ultimo = valor }
    AnimatedVisibility(
        valor != null,
        enter = fadeIn(tween(200)) + slideInHorizontally(tween(260)) { it / 6 },
        exit = fadeOut(tween(160)) + slideOutHorizontally(tween(200)) { it / 6 },
    ) { (valor ?: ultimo)?.let { contenido(it) } }
}

/** La marca de elegido, que salta un poco al aparecer. */
@Composable
fun BoxScope.MarcaElegida(elegida: Boolean) {
    val escala by animateFloatAsState(if (elegida) 1f else 0f, spring(Spring.DampingRatioMediumBouncy, Spring.StiffnessMedium), label = "marca")
    if (escala > 0.01f) Marca(Modifier.align(Alignment.TopStart).graphicsLayer { scaleX = escala; scaleY = escala })
}

/** Lo que tarda poco no enseña nada: así no hay un parpadeo en cada carpeta. */
@Composable
fun EsperaLarga() {
    var tarda by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        delay(400)
        tarda = true
    }
    if (tarda) {
        LinearProgressIndicator(
            Modifier.fillMaxWidth().padding(20.dp), color = MaterialTheme.colorScheme.secondary, trackColor = MaterialTheme.colorScheme.outlineVariant,
        )
    }
}

/** Asa para recorrer listas largas de una vez. Aparece al desplazarse, y al arrastrarla dice por dónde se va. */
@Composable
fun BoxScope.Asa(posicion: LazyGridState, cuantos: Int, etiqueta: (Int) -> String) {
    if (cuantos < 60) return
    val alcance = rememberCoroutineScope()
    var arrastrando by remember { mutableStateOf(false) }
    var parte by remember { mutableFloatStateOf(0f) }
    var visible by remember { mutableStateOf(false) }
    LaunchedEffect(posicion.isScrollInProgress, arrastrando) {
        if (posicion.isScrollInProgress || arrastrando) {
            visible = true
        } else {
            delay(1200)
            visible = false
        }
    }
    val opacidad by animateFloatAsState(if (visible) 1f else 0f, tween(180), label = "asa")
    if (opacidad == 0f) return
    val porDonde by remember(posicion, cuantos) {
        derivedStateOf {
            val vistos = posicion.layoutInfo.visibleItemsInfo.size
            if (cuantos <= vistos) 0f else (posicion.firstVisibleItemIndex.toFloat() / (cuantos - vistos)).coerceIn(0f, 1f)
        }
    }
    BoxWithConstraints(Modifier.align(Alignment.CenterEnd).fillMaxHeight().width(220.dp).graphicsLayer { alpha = opacidad }) {
        val recorrido = with(LocalDensity.current) { (maxHeight - ALTO_ASA).toPx() }.coerceAtLeast(1f)
        fun aqui() = if (arrastrando) parte else porDonde
        Box(
            Modifier.align(Alignment.TopEnd).offset { IntOffset(0, (aqui() * recorrido).roundToInt()) }.size(32.dp, ALTO_ASA)
                .pointerInput(cuantos, recorrido) {
                    detectVerticalDragGestures(
                        onDragStart = { parte = porDonde; arrastrando = true },
                        onDragEnd = { arrastrando = false },
                        onDragCancel = { arrastrando = false },
                    ) { cambio, cuanto ->
                        cambio.consume()
                        parte = (parte + cuanto / recorrido).coerceIn(0f, 1f)
                        alcance.launch { posicion.scrollToItem((parte * (cuantos - 1)).roundToInt()) }
                    }
                },
            contentAlignment = Alignment.CenterEnd,
        ) {
            Box(Modifier.padding(end = 4.dp).size(if (arrastrando) 8.dp else 5.dp, ALTO_ASA).clip(CircleShape).background(MaterialTheme.colorScheme.secondary))
        }
        if (arrastrando) {
            Text(
                etiqueta((parte * (cuantos - 1)).roundToInt()),
                Modifier.align(Alignment.TopEnd).offset { IntOffset(0, (parte * recorrido).roundToInt()) }.padding(end = 40.dp)
                    .clip(RoundedCornerShape(18.dp)).background(MaterialTheme.colorScheme.primary).padding(horizontal = 16.dp, vertical = 12.dp),
                style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

private val ALTO_ASA = 52.dp
