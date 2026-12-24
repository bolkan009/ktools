package dev.ktools.archivos

import android.content.Context
import android.text.format.DateUtils
import android.text.format.Formatter
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.InsertDriveFile
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Android
import androidx.compose.material.icons.outlined.Dashboard
import androidx.compose.material.icons.outlined.DataUsage
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.FileCopy
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.FolderZip
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.Lan
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.Movie
import androidx.compose.material.icons.outlined.MusicNote
import androidx.compose.material.icons.outlined.Public
import androidx.compose.material.icons.outlined.SdCard
import androidx.compose.material.icons.outlined.Smartphone
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PointMode
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.ktools.core.Estilo
import dev.ktools.core.LocalEstilo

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

/** El estilo Clásico cambia los dibujos de puntos, las barras y las esquinas por los habituales de Android. */
val clasico: Boolean @Composable @ReadOnlyComposable get() = LocalEstilo.current == Estilo.CLASICO

private val ICONOS = mapOf(
    "carpeta" to Icons.Filled.Folder,
    "imagen" to Icons.Outlined.Image,
    "video" to Icons.Outlined.Movie,
    "audio" to Icons.Outlined.MusicNote,
    "documento" to Icons.Outlined.Description,
    "apk" to Icons.Outlined.Android,
    "comprimido" to Icons.Outlined.FolderZip,
    "cifrado" to Icons.Outlined.Lock,
    "otro" to Icons.AutoMirrored.Outlined.InsertDriveFile,
    "memoria" to Icons.Outlined.Smartphone,
    "tarjeta" to Icons.Outlined.SdCard,
    "descargas" to Icons.Outlined.Download,
    "papelera" to Icons.Outlined.Delete,
    "duplicado" to Icons.Outlined.FileCopy,
    "grande" to Icons.Outlined.DataUsage,
    "ubicacion" to Icons.Outlined.Public,
    "red" to Icons.Outlined.Lan,
    "agregar" to Icons.Outlined.Add,
    "mapa" to Icons.Outlined.Dashboard,
    "vacia" to Icons.Outlined.FolderOpen,
)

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
fun DibujoPuntos(cual: String, modifier: Modifier = Modifier, color: Color? = null) {
    if (clasico) return Icon(ICONOS[cual] ?: ICONOS.getValue("otro"), null, modifier, color ?: MaterialTheme.colorScheme.tertiary)
    val tinta = color ?: MaterialTheme.colorScheme.onSurface
    val filas = remember(cual) { (DIBUJOS[cual] ?: DIBUJOS.getValue("otro")).split('|') }
    val acento = MaterialTheme.colorScheme.secondary
    // Dos trazos por dibujo en vez de uno por punto: en una lista se nota al desplazarse.
    Spacer(
        modifier.drawWithCache {
            val paso = size.minDimension / 9
            fun puntos(vale: (Char) -> Boolean) = filas.flatMapIndexed { y, fila ->
                fila.indices.filter { vale(fila[it]) }.map { x -> Offset((x + .5f) * paso, (y + .5f) * paso) }
            }
            val normales = puntos { it != '.' && it != 'o' }
            val vivos = puntos { it == 'o' }
            onDrawBehind {
                drawPoints(normales, PointMode.Points, tinta, paso * .78f, StrokeCap.Round)
                drawPoints(vivos, PointMode.Points, acento, paso * .78f, StrokeCap.Round)
            }
        },
    )
}

/** El espacio de una memoria en 120 puntos: encendidos los ocupados, y el último en color de acento. */
@Composable
fun MedidorPuntos(ocupado: Float, modifier: Modifier = Modifier) {
    // Se llena al aparecer: se entiende antes qué parte está ocupada.
    val lleno01 = remember { Animatable(0f) }
    LaunchedEffect(ocupado) { lleno01.animateTo(ocupado, tween(700, easing = FastOutSlowInEasing)) }
    if (clasico) {
        return LinearProgressIndicator(
            progress = { lleno01.value }, modifier = modifier.fillMaxWidth().height(8.dp), color = MaterialTheme.colorScheme.secondary,
            trackColor = MaterialTheme.colorScheme.outlineVariant, strokeCap = StrokeCap.Round, gapSize = 0.dp, drawStopIndicator = {},
        )
    }
    val lleno = MaterialTheme.colorScheme.onSurface
    val vacio = MaterialTheme.colorScheme.outline.copy(alpha = .35f)
    val acento = MaterialTheme.colorScheme.secondary
    Canvas(modifier.fillMaxWidth().aspectRatio(COLUMNAS_MEDIDOR / FILAS_MEDIDOR.toFloat())) {
        val paso = size.width / COLUMNAS_MEDIDOR
        val total = COLUMNAS_MEDIDOR * FILAS_MEDIDOR
        val hasta = (lleno01.value * total).toInt().coerceIn(1, total)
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

/** La barra redondeada de abajo, igual que en la Galería. En el estilo Clásico va de lado a lado. */
@Composable
fun BarraInferior(contenido: @Composable RowScope.() -> Unit) {
    val fondo = MaterialTheme.colorScheme.surfaceVariant
    Row(
        if (clasico) Modifier.padding(top = 8.dp).fillMaxWidth().background(fondo).navigationBarsPadding()
        else Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 12.dp, vertical = 8.dp).clip(RoundedCornerShape(26.dp)).background(fondo),
        verticalAlignment = Alignment.CenterVertically,
        content = contenido,
    )
}

@Composable
fun RowScope.Pestana(texto: Int, icono: ImageVector, activa: Boolean, alTocar: () -> Unit) {
    if (clasico) {
        return NavigationBarItem(
            selected = activa, onClick = alTocar, icon = { Icon(icono, null) }, label = { Text(stringResource(texto), maxLines = 1, overflow = TextOverflow.Ellipsis) },
            colors = NavigationBarItemDefaults.colors(
                selectedIconColor = MaterialTheme.colorScheme.onSecondary, indicatorColor = MaterialTheme.colorScheme.secondary,
                selectedTextColor = MaterialTheme.colorScheme.onSurface,
            ),
        )
    }
    val color by animateColorAsState(
        if (activa) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant, label = "pestana",
    )
    val punto by animateDpAsState(if (activa) 6.dp else 0.dp, label = "punto")
    Column(
        Modifier.weight(1f).selectable(activa, role = Role.Tab, onClick = alTocar).padding(vertical = 12.dp),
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
fun RowScope.AccionBarra(texto: Int, icono: ImageVector, activa: Boolean = true, alTocar: () -> Unit) {
    val color = if (activa) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.outline
    Column(
        Modifier.weight(1f).clickable(enabled = activa, role = Role.Button, onClick = alTocar).padding(vertical = if (clasico) 12.dp else 19.dp, horizontal = 2.dp),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        if (clasico) Icon(icono, null, tint = color)
        Text(
            stringResource(texto), style = if (clasico) MaterialTheme.typography.labelMedium else MaterialTheme.typography.labelLarge, color = color,
            textAlign = TextAlign.Center, maxLines = 1, overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
fun Etiqueta(texto: Int, modifier: Modifier = Modifier) = Text(
    stringResource(texto), modifier.padding(horizontal = 20.dp, vertical = 6.dp),
    style = MaterialTheme.typography.titleMedium,
    color = MaterialTheme.colorScheme.tertiary,
)

/** Cuadro redondeado con un dibujo de puntos. */
@Composable
fun Baldosa(cual: String, lado: Dp, modifier: Modifier = Modifier) = Box(
    modifier.size(lado).clip(if (clasico) CircleShape else RoundedCornerShape(lado * .3f)).background(MaterialTheme.colorScheme.surfaceVariant)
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
