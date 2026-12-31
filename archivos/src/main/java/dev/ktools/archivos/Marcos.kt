package dev.ktools.archivos

import android.graphics.Bitmap
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffColorFilter
import android.graphics.Rect
import android.graphics.RectF
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.ktools.core.Paquete
import dev.ktools.core.TemaCampo
import kotlinx.coroutines.delay

/**
 * Los marcos de la interfaz: tarjeta, ancho, boton, barra, circulo, flecha y firma.
 * PROVISIONAL: mientras no lleguen los dibujos hechos a mano, cada marco es una línea discontinua. Para poner uno basta con añadir sus imágenes
 * a [dibujos], blancas y de una a tres versiones: no hay que tocar ninguna pantalla.
 */
class Marcos(val dibujos: Map<String, List<Bitmap>> = emptyMap())

val LocalMarcos = staticCompositionLocalOf { Marcos() }
val LocalCampo = staticCompositionLocalOf<TemaCampo> { error("Sin tema de campo") }

/** Lo que ocupa en pantalla la esquina de cada dibujo, que en el papel mide [Paquete.CORTE]. */
private val ESQUINAS = mapOf("tarjeta" to 34.dp, "ancho" to 18.dp, "boton" to 17.dp, "barra" to 20.dp)

/** Alterna entre las versiones de un dibujo para que el trazo tiemble. */
@Composable
private fun version(cuantas: Int): Int {
    val v by produceState(0, cuantas) {
        while (cuantas > 1) {
            delay(170)
            value = (value + 1) % cuantas
        }
    }
    return v
}

@Composable
fun Modifier.marco(pieza: String, redondo: Dp): Modifier {
    val linea = Color(LocalCampo.current.linea)
    val versiones = LocalMarcos.current.dibujos[pieza].orEmpty()
    if (versiones.isEmpty()) {
        return drawWithContent {
            drawContent()
            val g = 1.dp.toPx()
            drawRoundRect(
                linea, Offset(g / 2, g / 2), Size(size.width - g, size.height - g), CornerRadius(redondo.toPx()),
                Stroke(g, pathEffect = PathEffect.dashPathEffect(floatArrayOf(4.dp.toPx(), 3.dp.toPx()))),
            )
        }
    }
    val cual = version(versiones.size)
    val pincel = remember(linea) { Paint(Paint.FILTER_BITMAP_FLAG).apply { colorFilter = PorterDuffColorFilter(linea.toArgb(), PorterDuff.Mode.SRC_IN) } }
    return drawWithContent {
        drawContent()
        val b = versiones[cual.coerceIn(versiones.indices)]
        val c = Paquete.CORTE.coerceAtMost(minOf(b.width, b.height) / 2)
        val e = (ESQUINAS[pieza] ?: 18.dp).toPx().coerceAtMost(minOf(size.width, size.height) / 2)
        val ox = intArrayOf(0, c, b.width - c, b.width)
        val oy = intArrayOf(0, c, b.height - c, b.height)
        val dx = floatArrayOf(0f, e, size.width - e, size.width)
        val dy = floatArrayOf(0f, e, size.height - e, size.height)
        drawIntoCanvas { lienzo ->
            for (y in 0..2) for (x in 0..2) {
                if (x == 1 && y == 1) continue
                lienzo.nativeCanvas.drawBitmap(b, Rect(ox[x], oy[y], ox[x + 1], oy[y + 1]), RectF(dx[x], dy[y], dx[x + 1], dy[y + 1]), pincel)
            }
        }
    }
}
