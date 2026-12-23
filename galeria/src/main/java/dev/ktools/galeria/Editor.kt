package dev.ktools.galeria

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Matrix
import android.graphics.Paint
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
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
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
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
import kotlin.math.max
import kotlin.math.roundToInt

/** [recorte] va de 0 a 1 sobre la foto ya girada. */
class Edicion(
    val giros: Int, val espejo: Boolean, val recorte: Rect, val brillo: Float, val contraste: Float, val saturacion: Float,
)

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
            postTranslate(ancho / 2f - x, alto / 2f - y)
        }
        val pincel = Paint(Paint.FILTER_BITMAP_FLAG)
        if (e.brillo != 0f || e.contraste != 0f || e.saturacion != 0f) {
            pincel.colorFilter = ColorMatrixColorFilter(colores(e.brillo, e.contraste, e.saturacion))
        }
        return Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).also { Canvas(it).drawBitmap(foto, m, pincel) }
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
        val destino = Organizar.carpeta(medio) ?: "Pictures/Alkoba/"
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
    val sinCambios = giros == 0 && !espejo && recorte == ENTERO && brillo == 0f && contraste == 0f && saturacion == 0f

    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()) {
            Row(Modifier.fillMaxWidth().padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
                BotonIcono(Icons.Filled.Close, R.string.cancelar) { if (!guardando) alCerrar() }
                Spacer(Modifier.weight(1f))
                TextButton(
                    enabled = !sinCambios && !guardando && girada != null,
                    onClick = {
                        guardando = true
                        val e = Edicion(giros, espejo, recorte, brillo, contraste, saturacion)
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
                    Image(
                        remember(girada) { girada.asImageBitmap() }, stringResource(R.string.foto),
                        Modifier.fillMaxSize(), contentScale = ContentScale.Fit, colorFilter = filtro,
                    )
                    Recortador(aspecto, recorte, proporcion?.let { it / aspecto }) { recorte = it }
                }
                if (guardando || girada == null) CircularProgressIndicator()
            }
            Row(
                Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                FilterChip(false, {
                    giros = (giros + 1) % 4
                    recorte = ENTERO
                    proporcion = null
                }, { Text(stringResource(R.string.girar)) })
                FilterChip(espejo, {
                    espejo = !espejo
                    recorte = Rect(1f - recorte.right, recorte.top, 1f - recorte.left, recorte.bottom)
                }, { Text(stringResource(R.string.espejo)) })
                val nombres = listOf(stringResource(R.string.libre), "1:1", "4:3", "3:4", "16:9", "9:16")
                PROPORCIONES.forEachIndexed { i, p ->
                    FilterChip(proporcion == p, {
                        proporcion = p
                        if (p != null) recorte = centrado(p / aspecto)
                    }, { Text(nombres[i]) })
                }
            }
            Ajuste(R.string.brillo, brillo) { brillo = it }
            Ajuste(R.string.contraste, contraste) { contraste = it }
            Ajuste(R.string.color, saturacion) { saturacion = it }
        }
    }
}

private val ENTERO = Rect(0f, 0f, 1f, 1f)

/** [razon]: ancho entre alto, medido en fracciones de la foto. */
private fun centrado(razon: Float): Rect {
    val w = if (razon > 1f) 1f else razon
    val h = w / razon
    return Rect(Offset((1f - w) / 2, (1f - h) / 2), Size(w, h))
}

@Composable
private fun Ajuste(nombre: Int, valor: Float, alCambiar: (Float) -> Unit) {
    val texto = stringResource(nombre)
    Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(texto, Modifier.width(92.dp), style = MaterialTheme.typography.labelLarge)
        Slider(
            valor, { alCambiar(if (it in -0.04f..0.04f) 0f else it) }, // se imanta al centro
            Modifier.weight(1f).semantics { contentDescription = texto }, valueRange = -1f..1f,
            colors = SliderDefaults.colors(
                thumbColor = MaterialTheme.colorScheme.secondary,
                activeTrackColor = MaterialTheme.colorScheme.secondary,
                inactiveTrackColor = MaterialTheme.colorScheme.surfaceVariant,
            ),
        )
    }
}

@Composable
private fun Recortador(aspecto: Float, recorte: Rect, razon: Float?, alCambiar: (Rect) -> Unit) {
    var area by remember { mutableStateOf(IntSize.Zero) }
    // Dónde queda dibujada la foto dentro del espacio disponible.
    fun marco(t: IntSize): Rect {
        val w = minOf(t.width.toFloat(), t.height * aspecto)
        val h = w / aspecto
        return Rect(Offset((t.width - w) / 2, (t.height - h) / 2), Size(w, h))
    }
    val actual = androidx.compose.runtime.rememberUpdatedState(recorte)
    val cambiar = androidx.compose.runtime.rememberUpdatedState(alCambiar)
    val linea = MaterialTheme.colorScheme.secondary
    androidx.compose.foundation.Canvas(
        Modifier.fillMaxSize().onSizeChanged { area = it }.systemGestureExclusion().pointerInput(aspecto, razon) {
            var esquina = -1 // 0 a 3: esquinas; 4: mover todo
            var r = ENTERO
            detectDragGestures(
                onDragStart = { p ->
                    val m = marco(size)
                    r = actual.value
                    val puntos = listOf(r.topLeft, r.topRight, r.bottomLeft, r.bottomRight)
                        .map { Offset(m.left + it.x * m.width, m.top + it.y * m.height) }
                    val cerca = puntos.indices.minBy { (puntos[it] - p).getDistance() }
                    esquina = if ((puntos[cerca] - p).getDistance() < 44.dp.toPx()) cerca else 4
                },
            ) { cambio, paso ->
                cambio.consume()
                val m = marco(size)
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
        val m = marco(area)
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
