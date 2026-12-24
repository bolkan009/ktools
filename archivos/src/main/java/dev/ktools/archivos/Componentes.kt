package dev.ktools.archivos

import android.content.Context
import android.text.format.DateUtils
import android.text.format.Formatter
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

fun tamanoTexto(contexto: Context, bytes: Long): String = Formatter.formatShortFileSize(contexto, bytes)

/** "85 MB/s · quedan 2 min", o lo que se sepa hasta ahora. */
fun ritmoTexto(contexto: Context, t: Tareas.Tarea): String = listOfNotNull(
    if (t.porSegundo > 0) "${tamanoTexto(contexto, t.porSegundo)}/s" else null,
    if (t.restan >= 0) contexto.getString(R.string.quedan, tiempoTexto(t.restan)) else null,
).joinToString(" · ")

private fun tiempoTexto(segundos: Long) = when {
    segundos < 60 -> "${segundos.coerceAtLeast(1)} s"
    segundos < 3600 -> "${(segundos + 30) / 60} min"
    else -> "${segundos / 3600} h ${segundos % 3600 / 60} min"
}

/** "12 dic", o "12 dic 2024" si no es de este año. */
fun fechaTexto(contexto: Context, fecha: Long): String =
    DateUtils.formatDateTime(contexto, fecha, DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_ABBREV_MONTH)

/** Dibujos de 9 × 9 puntos: `#` un punto, `o` el punto de acento. */
private val DIBUJOS = mapOf(
    "carpeta" to ".........|####.....|#########|#########|#########|#########|#######o#|#########|.........",
    "imagen" to ".........|.......o.|.........|..#......|.###..#..|####.###.|#########|#########|.........",
    "video" to ".........|..#......|..###....|..#####..|..######o|..#####..|..###....|..#......|.........",
    "audio" to "...######|...######|...#....#|...#....#|...#....#|.###..##o|####.####|.##...##.|.........",
    "documento" to ".#####...|.#...##..|.#....##.|.#.###.#.|.#.....#.|.#.###.#.|.#....o#.|.#######.|.........",
    "apk" to ".#.....#.|..#...#..|..#####..|.#######.|.#o###o#.|.#######.|.........|.#######.|.#######.",
    "comprimido" to ".#######.|.###.###.|.####.##.|.###.###.|.####.##.|.###.###.|.###o###.|.#######.|.........",
    "cifrado" to "..#####..|..#...#..|..#...#..|.#######.|.#######.|.###o###.|.#######.|.#######.|.........",
    "otro" to ".#####...|.#...##..|.#....##.|.#.....#.|.#..o..#.|.#.....#.|.#.....#.|.#######.|.........",
    "memoria" to ".#######.|.#.....#.|.#.....#.|.#.....#.|.#.....#.|.#.....#.|.#######.|.###o###.|.#######.",
    "tarjeta" to "...#####.|..##.#.#.|.###.#.#.|.#######.|.#######.|.#######.|.#####o#.|.#######.|.........",
    "descargas" to "....#....|....#....|....#....|.#..#..#.|..#.#.#..|...###...|....#....|.........|.#######o",
    "reciente" to "..#####..|.#.....#.|#...#...#|#...#...#|#...##o.#|#.......#|#.......#|.#.....#.|..#####..",
    "papelera" to "...###...|#########|.........|.#######.|.#.#.#.#.|.#.#.#.#.|.#.#.#.#.|.#######.|.........",
    "duplicado" to "#######..|#.....#..|#.######.|#.#....#.|#.#....#.|#.#....#.|###..o.#.|..######.|.........",
    "grande" to "#...#...#|.#..#..#.|..#.#.#..|.........|###.o.###|.........|..#.#.#..|.#..#..#.|#...#...#",
    "ubicacion" to "..#####..|.#..#..#.|#...#...#|#...#...#|####o####|#...#...#|#...#...#|.#..#..#.|..#####..",
    "red" to "...###...|...###...|...###...|....#....|.#######.|.#.....#.|###...o##|###...###|###...###",
    "agregar" to ".........|....#....|....#....|....#....|.###o###.|....#....|....#....|....#....|.........",
    "mapa" to ".........|#####.###|#####.###|#####.###|#####....|#####.o#.|#####.##.|#####....|.........",
    "vacia" to ".........|####.....|#...#####|#.......#|#.......#|#.......#|#......o#|#########|.........",
)

fun dibujo(t: Tipo) = t.name.lowercase()

@Composable
fun DibujoPuntos(cual: String, modifier: Modifier = Modifier, color: Color = MaterialTheme.colorScheme.onSurface) {
    val filas = remember(cual) { (DIBUJOS[cual] ?: DIBUJOS.getValue("otro")).split('|') }
    val acento = MaterialTheme.colorScheme.secondary
    Canvas(modifier) {
        val paso = size.minDimension / 9
        filas.forEachIndexed { y, fila ->
            fila.forEachIndexed { x, c ->
                if (c != '.') drawCircle(if (c == 'o') acento else color, paso * 0.39f, Offset((x + .5f) * paso, (y + .5f) * paso))
            }
        }
    }
}

/** El espacio de una memoria en 120 puntos: encendidos los ocupados, y el último en color de acento. */
@Composable
fun MedidorPuntos(ocupado: Float, modifier: Modifier = Modifier) {
    val lleno = MaterialTheme.colorScheme.onSurface
    val vacio = MaterialTheme.colorScheme.outline.copy(alpha = .35f)
    val acento = MaterialTheme.colorScheme.secondary
    Canvas(modifier.fillMaxWidth().aspectRatio(COLUMNAS_MEDIDOR / FILAS_MEDIDOR.toFloat())) {
        val paso = size.width / COLUMNAS_MEDIDOR
        val total = COLUMNAS_MEDIDOR * FILAS_MEDIDOR
        val hasta = (ocupado * total).toInt().coerceIn(1, total)
        for (i in 0 until total) {
            // Se llena de izquierda a derecha, columna a columna.
            val centro = Offset((i / FILAS_MEDIDOR + .5f) * paso, (i % FILAS_MEDIDOR + .5f) * paso)
            drawCircle(if (i == hasta - 1) acento else if (i < hasta) lleno else vacio, paso * 0.34f, centro)
        }
    }
}

private const val COLUMNAS_MEDIDOR = 24
private const val FILAS_MEDIDOR = 5

@Composable
fun BotonIcono(icono: ImageVector, descripcion: Int, tinte: Color = MaterialTheme.colorScheme.onSurface, alTocar: () -> Unit) {
    IconButton(onClick = alTocar) { Icon(icono, stringResource(descripcion), tint = tinte) }
}

/** Botón de tres puntos. Las opciones cierran el menú al tocarlas. */
@Composable
fun MenuMas(icono: ImageVector = Icons.Filled.MoreVert, descripcion: Int = R.string.mas, opciones: @Composable MenuAbierto.() -> Unit) {
    var abierto by remember { mutableStateOf(false) }
    val menu = remember { MenuAbierto { abierto = false } }
    Box {
        BotonIcono(icono, descripcion) { abierto = true }
        DropdownMenu(abierto, { abierto = false }, shape = RoundedCornerShape(20.dp)) { menu.opciones() }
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

/** La barra redondeada de abajo, igual que en la Galería. */
@Composable
fun BarraInferior(contenido: @Composable RowScope.() -> Unit) = Row(
    Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 12.dp, vertical = 8.dp)
        .clip(RoundedCornerShape(26.dp)).background(MaterialTheme.colorScheme.surfaceVariant),
    verticalAlignment = Alignment.CenterVertically,
    content = contenido,
)

@Composable
fun Pestana(texto: Int, activa: Boolean, modifier: Modifier, alTocar: () -> Unit) {
    val color by animateColorAsState(
        if (activa) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant, label = "pestana",
    )
    val punto by animateDpAsState(if (activa) 6.dp else 0.dp, label = "punto")
    Column(
        modifier.clickable(onClick = alTocar).semantics { selected = activa }.padding(vertical = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Text(stringResource(texto), style = MaterialTheme.typography.labelLarge, color = color, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Box(Modifier.size(6.dp), contentAlignment = Alignment.Center) {
            Box(Modifier.size(punto).clip(CircleShape).background(MaterialTheme.colorScheme.secondary))
        }
    }
}

/** Acción de texto dentro de la barra de abajo. */
@Composable
fun RowScope.AccionBarra(texto: Int, activa: Boolean = true, alTocar: () -> Unit) = Text(
    stringResource(texto),
    Modifier.weight(1f).clickable(enabled = activa, onClick = alTocar).padding(vertical = 19.dp, horizontal = 2.dp),
    style = MaterialTheme.typography.labelLarge,
    color = if (activa) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.outline,
    textAlign = TextAlign.Center,
    maxLines = 1,
    overflow = TextOverflow.Ellipsis,
)

@Composable
fun Etiqueta(texto: Int, modifier: Modifier = Modifier) = Text(
    stringResource(texto), modifier.padding(horizontal = 20.dp, vertical = 6.dp),
    style = MaterialTheme.typography.titleMedium,
    color = MaterialTheme.colorScheme.tertiary,
)

/** Cuadro redondeado con un dibujo de puntos. */
@Composable
fun Baldosa(cual: String, lado: Dp, modifier: Modifier = Modifier) = Box(
    modifier.size(lado).clip(RoundedCornerShape(lado * .3f)).background(MaterialTheme.colorScheme.surfaceVariant)
        .clearAndSetSemantics { },
    contentAlignment = Alignment.Center,
) { DibujoPuntos(cual, Modifier.size(lado * .52f)) }

/** Fila con dibujo, título y detalle. */
@Composable
fun Fila(cual: String, titulo: String, detalle: String, modifier: Modifier = Modifier, alTocar: () -> Unit) = Row(
    modifier.fillMaxWidth().clickable(onClick = alTocar).heightIn(min = 64.dp).padding(horizontal = 20.dp, vertical = 8.dp),
    horizontalArrangement = Arrangement.spacedBy(16.dp),
    verticalAlignment = Alignment.CenterVertically,
) {
    Baldosa(cual, 46.dp)
    Column(Modifier.weight(1f)) {
        Text(titulo, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(detalle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** Selector en forma de píldora. */
@Composable
fun Opciones(textos: List<String>, elegida: Int, modifier: Modifier = Modifier.padding(horizontal = 20.dp), alElegir: (Int) -> Unit) {
    Row(modifier.fillMaxWidth().clip(CircleShape).background(MaterialTheme.colorScheme.surfaceVariant).padding(4.dp)) {
        textos.forEachIndexed { i, texto ->
            val activa = i == elegida
            val fondo by animateColorAsState(
                if (activa) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant, label = "opcion",
            )
            Text(
                texto,
                Modifier.weight(1f).clip(CircleShape).background(fondo)
                    .selectable(activa, role = Role.RadioButton) { alElegir(i) }.padding(vertical = 13.dp),
                textAlign = TextAlign.Center,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                style = MaterialTheme.typography.labelLarge,
                color = if (activa) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}
