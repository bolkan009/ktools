package dev.ktools.galeria

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Matrix
import android.graphics.Paint
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.systemGestureExclusion
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.roundToInt
import kotlin.math.sin

/** [recorte] va de 0 a 1 sobre la foto ya girada. */
class Edicion(
    val giros: Int, val espejo: Boolean, val recorte: Rect, val brillo: Float, val contraste: Float, val saturacion: Float,
    /** Grados para enderezar. La foto se amplía lo justo para que no queden esquinas vacías. */
    val inclinacion: Float = 0f,
    /** Zonas que se pintan de negro, en las mismas medidas que [recorte]. */
    val tapados: List<Rect> = emptyList(),
)

/** Cuánto hay que ampliar una foto inclinada para que siga llenando su marco. */
fun escalaParaLlenar(aspecto: Float, grados: Float): Float {
    val a = Math.toRadians(abs(grados).toDouble())
    return (cos(a) + max(aspecto, 1f / aspecto) * sin(a)).toFloat()
}

/** Un cuarto de vuelta a la derecha, igual que la foto. */
fun Rect.girado() = Rect(1f - bottom, left, 1f - top, right)

object Edicion2Bitmap {
    fun colores(brillo: Float, contraste: Float, saturacion: Float): FloatArray {
        val c = 1f + contraste * 0.6f
        val t = 127.5f * (1f - c) + brillo * 90f
        val m = ColorMatrix().apply { setSaturation(1f + saturacion) }
        m.postConcat(ColorMatrix(floatArrayOf(c, 0f, 0f, 0f, t, 0f, c, 0f, 0f, t, 0f, 0f, c, 0f, t, 0f, 0f, 0f, 1f, 0f)))
        return m.array
    }

    fun aplicar(foto: Bitmap, e: Edicion): Bitmap {
        val ancho = if (e.giros % 2 == 0) foto.width else foto.height
        val alto = if (e.giros % 2 == 0) foto.height else foto.width
        val x = (e.recorte.left * ancho).roundToInt().coerceIn(0, ancho - 1)
        val y = (e.recorte.top * alto).roundToInt().coerceIn(0, alto - 1)
        val w = (e.recorte.width * ancho).roundToInt().coerceIn(1, ancho - x)
        val h = (e.recorte.height * alto).roundToInt().coerceIn(1, alto - y)
        val m = Matrix().apply {
            postTranslate(-foto.width / 2f, -foto.height / 2f)
            if (e.espejo) postScale(-1f, 1f)
            postRotate(90f * e.giros)
            if (e.inclinacion != 0f) {
                postRotate(e.inclinacion)
                escalaParaLlenar(ancho.toFloat() / alto, e.inclinacion).let { postScale(it, it) }
            }
            postTranslate(ancho / 2f - x, alto / 2f - y)
        }
        val pincel = Paint(Paint.FILTER_BITMAP_FLAG)
        if (e.brillo != 0f || e.contraste != 0f || e.saturacion != 0f) {
            pincel.colorFilter = ColorMatrixColorFilter(colores(e.brillo, e.contraste, e.saturacion))
        }
        return Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).also { salida ->
            val lienzo = Canvas(salida)
            lienzo.drawBitmap(foto, m, pincel)
            // Negro sólido y no un difuminado, que a veces se puede revertir. Se redondea hacia fuera.
            val negro = Paint().apply { color = android.graphics.Color.BLACK }
            e.tapados.forEach { t ->
                lienzo.drawRect(floor(t.left * ancho) - x, floor(t.top * alto) - y, ceil(t.right * ancho) - x, ceil(t.bottom * alto) - y, negro)
            }
        }
    }

    /** Guarda una copia junto al original, con su fecha y sin ubicación. El original no se toca. */
    fun guardar(contexto: Context, medio: Medio, e: Edicion) {
        // Dos imágenes de 4 bytes por punto deben caber en algo más de la mitad de la memoria.
        val puntos = Runtime.getRuntime().maxMemory() * 0.55 / 8
        val lados = max(medio.ancho, medio.alto).coerceAtLeast(1)
        val escala = Math.sqrt(puntos / (medio.ancho.toDouble() * medio.alto).coerceAtLeast(1.0)).coerceAtMost(1.0)
        val lado = if (medio.ancho > 0) (lados * escala).toInt().coerceIn(1024, 12000) else 4096
        val foto = Imagenes.decodificar(contexto, medio, lado, porSoftware = true) ?: throw IOException("No se pudo abrir")
        val lista = aplicar(foto, e)
        foto.recycle()
        val png = medio.mime == "image/png"
        val nombre = medio.nombre.substringBeforeLast('.') + "_editada" + if (png) ".png" else ".jpg"
        val destino = Organizar.carpeta(medio) ?: "Pictures/Ktools/"
        if (png) {
            Organizar.crear(contexto, nombre, "image/png", destino) { if (!lista.compress(Bitmap.CompressFormat.PNG, 100, it)) throw IOException() }
        } else {
            val temporal = File.createTempFile("editar", ".jpg", contexto.cacheDir)
            try {
                temporal.outputStream().buffered().use { if (!lista.compress(Bitmap.CompressFormat.JPEG, 95, it)) throw IOException() }
                val fecha = Instant.ofEpochMilli(medio.fecha).atZone(ZoneId.systemDefault())
                    .format(DateTimeFormatter.ofPattern("yyyy:MM:dd HH:mm:ss"))
                Organizar.crear(contexto, nombre, "image/jpeg", destino) { s ->
                    val salida = s.buffered(64 * 1024)
                    temporal.inputStream().buffered(64 * 1024).use { LimpiadorMetadatos.limpiarJpeg(it, salida, 1, fecha) }
                    salida.flush()
                }
            } finally {
                temporal.delete()
            }
        }
        lista.recycle()
    }
}

private val PROPORCIONES = listOf(null, 1f, 4f / 3f, 3f / 4f, 16f / 9f, 9f / 16f)

@Composable
fun PantallaEditor(medio: Medio, alCerrar: () -> Unit, alGuardar: (Boolean) -> Unit) {
    val contexto = LocalContext.current
    val alcance = rememberCoroutineScope()
    var original by remember { mutableStateOf<Bitmap?>(null) }
    var giros by remember { mutableIntStateOf(0) }
    var espejo by remember { mutableStateOf(false) }
    var recorte by remember { mutableStateOf(ENTERO) }
    var proporcion by remember { mutableStateOf<Float?>(null) }
    var brillo by remember { mutableFloatStateOf(0f) }
    var contraste by remember { mutableFloatStateOf(0f) }
    var saturacion by remember { mutableFloatStateOf(0f) }
    var inclinacion by remember { mutableFloatStateOf(0f) }
    var tapados by remember { mutableStateOf<List<Rect>>(emptyList()) }
    var tapando by remember { mutableStateOf(false) }
    var guardando by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        original = withContext(Dispatchers.IO) { runCatching { Imagenes.decodificar(contexto, medio, 1600, porSoftware = true) }.getOrNull() }
        if (original == null) alGuardar(false)
    }
    BackHandler { if (!guardando) alCerrar() }

    val girada = remember(original, giros, espejo) {
        original?.let { Edicion2Bitmap.aplicar(it, Edicion(giros, espejo, ENTERO, 0f, 0f, 0f)) }
    }
    val aspecto = girada?.let { it.width.toFloat() / it.height } ?: 1f
    val sinCambios = giros == 0 && !espejo && recorte == ENTERO && brillo == 0f && contraste == 0f && saturacion == 0f && inclinacion == 0f && tapados.isEmpty()

    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()) {
            Row(Modifier.fillMaxWidth().padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
                BotonIcono(Icons.Filled.Close, R.string.cancelar) { if (!guardando) alCerrar() }
                Spacer(Modifier.weight(1f))
                TextButton(
                    enabled = !sinCambios && !guardando && girada != null,
                    onClick = {
                        guardando = true
                        val e = Edicion(giros, espejo, recorte, brillo, contraste, saturacion, inclinacion, tapados)
                        alcance.launch {
                            val bien = withContext(Dispatchers.IO) {
                                try {
                                    Edicion2Bitmap.guardar(contexto, medio, e)
                                    true
                                } catch (x: CancellationException) {
                                    throw x
                                } catch (x: Exception) {
                                    false
                                } catch (x: OutOfMemoryError) {
                                    false
                                }
                            }
                            guardando = false
                            alGuardar(bien)
                        }
                    },
                ) { Text(stringResource(R.string.guardar_copia)) }
            }
            Box(Modifier.weight(1f).fillMaxWidth().padding(20.dp), contentAlignment = Alignment.Center) {
                if (girada != null) {
                    val filtro = ColorFilter.colorMatrix(
                        androidx.compose.ui.graphics.ColorMatrix(Edicion2Bitmap.colores(brillo, contraste, saturacion)),
                    )
                    val imagen = remember(girada) { girada.asImageBitmap() }
                    val descripcion = stringResource(R.string.foto)
                    androidx.compose.foundation.Canvas(Modifier.fillMaxSize().semantics { contentDescription = descripcion }) {
                        val m = marco(IntSize(size.width.roundToInt(), size.height.roundToInt()), aspecto)
                        clipRect(m.left, m.top, m.right, m.bottom) {
                            val s = escalaParaLlenar(aspecto, inclinacion)
                            withTransform({
                                rotate(inclinacion, m.center)
                                scale(s, s, m.center)
                            }) {
                                drawImage(
                                    imagen, dstOffset = IntOffset(m.left.roundToInt(), m.top.roundToInt()),
                                    dstSize = IntSize(m.width.roundToInt(), m.height.roundToInt()), colorFilter = filtro,
                                )
                            }
                            tapados.forEach { drawRect(Color.Black, Offset(m.left + it.left * m.width, m.top + it.top * m.height), Size(it.width * m.width, it.height * m.height)) }
                        }
                    }
                    if (tapando) Tapador(aspecto) { tapados = tapados + it }
                    else Recortador(aspecto, recorte, proporcion?.let { it / aspecto }) { recorte = it }
                }
                if (guardando || girada == null) CircularProgressIndicator()
            }
            Row(
                Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                FilterChip(false, {
                    giros = (giros + 1) % 4
                    tapados = tapados.map { it.girado() }
                    recorte = ENTERO
                    proporcion = null
                }, { Text(stringResource(R.string.girar)) })
                FilterChip(espejo, {
                    espejo = !espejo
                    // El espejo va antes que el giro: con la foto acostada, en pantalla se ve de arriba abajo.
                    val vertical = giros % 2 == 1
                    fun Rect.reflejado() = if (vertical) Rect(left, 1f - bottom, right, 1f - top) else Rect(1f - right, top, 1f - left, bottom)
                    recorte = recorte.reflejado()
                    tapados = tapados.map { it.reflejado() }
                    inclinacion = -inclinacion
                }, { Text(stringResource(R.string.espejo)) })
                FilterChip(tapando, { tapando = !tapando }, { Text(stringResource(R.string.tapar)) })
                if (tapados.isNotEmpty()) FilterChip(false, { tapados = tapados.dropLast(1) }, { Text(stringResource(R.string.deshacer)) })
                if (!tapando) {
                    val nombres = listOf(stringResource(R.string.libre), "1:1", "4:3", "3:4", "16:9", "9:16")
                    PROPORCIONES.forEachIndexed { i, p ->
                        FilterChip(proporcion == p, {
                            proporcion = p
                            if (p != null) recorte = centrado(p / aspecto)
                        }, { Text(nombres[i]) })
                    }
                }
            }
            if (tapando) Text(
                stringResource(R.string.tapar_texto), Modifier.padding(horizontal = 20.dp, vertical = 6.dp),
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            // Con zonas tapadas no se inclina: la foto se movería debajo y dejaría a la vista lo que se quiso ocultar.
            Ajuste(R.string.enderezar, inclinacion / INCLINACION_MAXIMA, tapados.isEmpty()) { inclinacion = it * INCLINACION_MAXIMA }
            Ajuste(R.string.brillo, brillo) { brillo = it }
            Ajuste(R.string.contraste, contraste) { contraste = it }
            Ajuste(R.string.color, saturacion) { saturacion = it }
        }
    }
}

private const val INCLINACION_MAXIMA = 15f
private val ENTERO = Rect(0f, 0f, 1f, 1f)

/** [razon]: ancho entre alto, medido en fracciones de la foto. */
private fun centrado(razon: Float): Rect {
    val w = if (razon > 1f) 1f else razon
    val h = w / razon
    return Rect(Offset((1f - w) / 2, (1f - h) / 2), Size(w, h))
}

@Composable
private fun Ajuste(nombre: Int, valor: Float, activo: Boolean = true, alCambiar: (Float) -> Unit) {
    val texto = stringResource(nombre)
    Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(texto, Modifier.width(92.dp), style = MaterialTheme.typography.labelLarge)
        Slider(
            valor, { alCambiar(if (it in -0.04f..0.04f) 0f else it) }, // se imanta al centro
            Modifier.weight(1f).semantics { contentDescription = texto }, enabled = activo, valueRange = -1f..1f,
            colors = SliderDefaults.colors(
                thumbColor = MaterialTheme.colorScheme.secondary,
                activeTrackColor = MaterialTheme.colorScheme.secondary,
                inactiveTrackColor = MaterialTheme.colorScheme.surfaceVariant,
            ),
        )
    }
}

/** Dónde queda dibujada la foto dentro del espacio disponible. */
private fun marco(t: IntSize, aspecto: Float): Rect {
    val w = minOf(t.width.toFloat(), t.height * aspecto)
    val h = w / aspecto
    return Rect(Offset((t.width - w) / 2, (t.height - h) / 2), Size(w, h))
}

/** Arrastrar dibuja una zona negra. */
@Composable
private fun Tapador(aspecto: Float, alTapar: (Rect) -> Unit) {
    var desde by remember { mutableStateOf(Offset.Zero) }
    var hasta by remember { mutableStateOf<Offset?>(null) }
    val tapar = androidx.compose.runtime.rememberUpdatedState(alTapar)
    fun zona(a: Offset, b: Offset, m: Rect) = Rect(minOf(a.x, b.x), minOf(a.y, b.y), maxOf(a.x, b.x), maxOf(a.y, b.y)).intersect(m)
    androidx.compose.foundation.Canvas(
        Modifier.fillMaxSize().systemGestureExclusion().pointerInput(aspecto) {
            detectDragGestures(
                onDragStart = {
                    desde = it
                    hasta = it
                },
                onDragCancel = { hasta = null },
                onDragEnd = {
                    val m = marco(size, aspecto)
                    val z = hasta?.let { zona(desde, it, m) }
                    hasta = null
                    if (z != null && z.width > 4 && z.height > 4) {
                        tapar.value(Rect((z.left - m.left) / m.width, (z.top - m.top) / m.height, (z.right - m.left) / m.width, (z.bottom - m.top) / m.height))
                    }
                },
            ) { cambio, _ ->
                cambio.consume()
                hasta = cambio.position
            }
        },
    ) {
        hasta?.let {
            val z = zona(desde, it, marco(IntSize(size.width.roundToInt(), size.height.roundToInt()), aspecto))
            if (z.width > 0 && z.height > 0) {
                drawRect(Color.Black, z.topLeft, z.size)
                drawRect(Color.White, z.topLeft, z.size, style = Stroke(1.5.dp.toPx()))
            }
        }
    }
}

@Composable
private fun Recortador(aspecto: Float, recorte: Rect, razon: Float?, alCambiar: (Rect) -> Unit) {
    var area by remember { mutableStateOf(IntSize.Zero) }
    val actual = androidx.compose.runtime.rememberUpdatedState(recorte)
    val cambiar = androidx.compose.runtime.rememberUpdatedState(alCambiar)
    val linea = MaterialTheme.colorScheme.secondary
    androidx.compose.foundation.Canvas(
        Modifier.fillMaxSize().onSizeChanged { area = it }.systemGestureExclusion().pointerInput(aspecto, razon) {
            var esquina = -1 // 0 a 3: esquinas; 4: mover todo
            var r = ENTERO
            detectDragGestures(
                onDragStart = { p ->
                    val m = marco(size, aspecto)
                    r = actual.value
                    val puntos = listOf(r.topLeft, r.topRight, r.bottomLeft, r.bottomRight)
                        .map { Offset(m.left + it.x * m.width, m.top + it.y * m.height) }
                    val cerca = puntos.indices.minBy { (puntos[it] - p).getDistance() }
                    esquina = if ((puntos[cerca] - p).getDistance() < 44.dp.toPx()) cerca else 4
                },
            ) { cambio, paso ->
                cambio.consume()
                val m = marco(size, aspecto)
                val dx = paso.x / m.width
                val dy = paso.y / m.height
                r = if (esquina == 4) {
                    r.translate(dx.coerceIn(-r.left, 1f - r.right), dy.coerceIn(-r.top, 1f - r.bottom))
                } else moverEsquina(r, esquina, dx, dy, razon)
                cambiar.value(r)
            }
        },
    ) {
        if (area == IntSize.Zero) return@Canvas
        val m = marco(area, aspecto)
        val c = Rect(m.left + recorte.left * m.width, m.top + recorte.top * m.height, m.left + recorte.right * m.width, m.top + recorte.bottom * m.height)
        val sombra = Color.Black.copy(alpha = 0.55f)
        drawRect(sombra, m.topLeft, Size(m.width, c.top - m.top))
        drawRect(sombra, Offset(m.left, c.bottom), Size(m.width, m.bottom - c.bottom))
        drawRect(sombra, Offset(m.left, c.top), Size(c.left - m.left, c.height))
        drawRect(sombra, Offset(c.right, c.top), Size(m.right - c.right, c.height))
        drawRect(Color.White, c.topLeft, c.size, style = Stroke(1.5.dp.toPx()))
        for (i in 1..2) {
            val tenue = Color.White.copy(alpha = 0.4f)
            drawLine(tenue, Offset(c.left + c.width * i / 3, c.top), Offset(c.left + c.width * i / 3, c.bottom), 1.dp.toPx())
            drawLine(tenue, Offset(c.left, c.top + c.height * i / 3), Offset(c.right, c.top + c.height * i / 3), 1.dp.toPx())
        }
        listOf(c.topLeft, c.topRight, c.bottomLeft, c.bottomRight).forEach {
            drawCircle(Color.White, 9.dp.toPx(), it)
            drawCircle(linea, 7.dp.toPx(), it)
        }
    }
}

private const val MINIMO = 0.06f

private fun moverEsquina(r: Rect, cual: Int, dx: Float, dy: Float, razon: Float?): Rect {
    val izquierda = cual % 2 == 0
    val arriba = cual < 2
    var w = (if (izquierda) r.width - dx else r.width + dx).coerceIn(MINIMO, if (izquierda) r.right else 1f - r.left)
    var h = (if (arriba) r.height - dy else r.height + dy).coerceIn(MINIMO, if (arriba) r.bottom else 1f - r.top)
    if (razon != null) {
        h = w / razon
        val tope = if (arriba) r.bottom else 1f - r.top
        if (h > tope) {
            h = tope
            w = h * razon
        }
    }
    val x = if (izquierda) r.right - w else r.left
    val y = if (arriba) r.bottom - h else r.top
    return Rect(x, y, x + w, y + h)
}
