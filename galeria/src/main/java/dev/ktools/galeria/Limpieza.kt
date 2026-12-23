package dev.ktools.galeria

import android.text.format.DateUtils
import android.text.format.Formatter
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import dev.ktools.core.TituloPuntos
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.abs

private class Mes(val mes: YearMonth, val medios: List<Medio>, val pendientes: List<Medio>)

/** Repasar un mes foto por foto: a la izquierda se marca para borrar, a la derecha se conserva. Nada se borra hasta el final. */
@Composable
fun PantallaLimpieza(vm: GaleriaViewModel, alBorrar: (List<Medio>) -> Unit, alCerrar: () -> Unit) {
    val contexto = LocalContext.current
    var abierto by rememberSaveable { mutableStateOf<String?>(null) }
    var viendo by remember { mutableStateOf<Medio?>(null) }
    val meses = remember(vm.medios, vm.conservadas) {
        vm.medios.groupBy { YearMonth.from(LocalDate.ofEpochDay(it.dia)) }.map { (mes, lista) -> Mes(mes, lista, lista.filter { it.id !in vm.conservadas }) }
    }
    val actual = meses.firstOrNull { it.mes.toString() == abierto }
    val marcadas = remember(vm.medios, vm.paraBorrar) { vm.medios.filter { it.id in vm.paraBorrar } }
    BackHandler { if (abierto != null) abierto = null else alCerrar() }

    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()) {
            Row(Modifier.fillMaxWidth().heightIn(min = 64.dp).padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                BotonIcono(Icons.AutoMirrored.Filled.ArrowBack, R.string.atras) { if (abierto != null) abierto = null else alCerrar() }
                TituloPuntos(if (actual != null) nombreMes(actual.mes) else stringResource(R.string.limpieza), Modifier.weight(1f).padding(horizontal = 8.dp))
            }
            Box(Modifier.weight(1f).fillMaxWidth()) {
                if (actual == null) {
                    LazyColumn(Modifier.fillMaxSize()) {
                        item {
                            Text(
                                stringResource(R.string.limpieza_texto), Modifier.padding(horizontal = 20.dp, vertical = 8.dp),
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        items(meses, key = { it.mes.toString() }) { m ->
                            val peso = remember(m.medios) { Formatter.formatShortFileSize(contexto, m.medios.sumOf { it.bytes }) }
                            Row(
                                Modifier.fillMaxWidth().clickable { abierto = m.mes.toString() }.padding(horizontal = 20.dp, vertical = 10.dp),
                                horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Miniatura(m.medios.first(), Modifier.size(64.dp).clip(RoundedCornerShape(16.dp)))
                                Column(Modifier.weight(1f)) {
                                    Text(nombreMes(m.mes), style = MaterialTheme.typography.titleMedium)
                                    Text(
                                        if (m.pendientes.isEmpty()) stringResource(R.string.limpieza_revisado)
                                        else stringResource(R.string.limpieza_faltan, m.pendientes.size, m.medios.size) + " · " + peso,
                                        style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                        }
                    }
                } else {
                    val cola = remember(actual, vm.paraBorrar) { actual.pendientes.filter { it.id !in vm.paraBorrar } }
                    Repaso(vm, cola, actual.pendientes.isEmpty() && actual.medios.isNotEmpty(), actual.medios) { viendo = it }
                }
            }
            if (marcadas.isNotEmpty()) {
                Row(
                    Modifier.fillMaxWidth().padding(12.dp).clip(RoundedCornerShape(26.dp)).background(MaterialTheme.colorScheme.surfaceVariant).padding(start = 20.dp, end = 8.dp, top = 6.dp, bottom = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    val peso = remember(marcadas) { Formatter.formatShortFileSize(contexto, marcadas.sumOf { it.bytes }) }
                    Text(pluralStringResource(R.plurals.limpieza_marcadas, marcadas.size, marcadas.size, peso), Modifier.weight(1f))
                    TextButton(onClick = { alBorrar(marcadas) }) {
                        Text(stringResource(if (hayPapelera) R.string.limpieza_papelera else R.string.borrar_siempre), color = MaterialTheme.colorScheme.tertiary)
                    }
                }
            }
        }
    }
    viendo?.let { m ->
        val nada: (List<Medio>) -> Unit = {}
        Visor(listOf(m), m.id, false, emptySet(), Acciones(nada, nada, nada, nada, nada, nada), soloVer = true) { viendo = null }
    }
}

@Composable
private fun Repaso(vm: GaleriaViewModel, cola: List<Medio>, yaRevisado: Boolean, todas: List<Medio>, alVer: (Medio) -> Unit) {
    val alcance = rememberCoroutineScope()
    val contexto = LocalContext.current
    val primera = cola.firstOrNull()
    Column(Modifier.fillMaxSize().padding(horizontal = 16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
            if (primera == null) {
                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(stringResource(R.string.limpieza_listo), style = MaterialTheme.typography.titleLarge)
                    if (yaRevisado) TextButton(onClick = { vm.repasarDeNuevo(todas) }) { Text(stringResource(R.string.limpieza_otra_vez)) }
                }
            } else {
                // La siguiente ya está cargada debajo: al soltar una, no hay espera.
                cola.getOrNull(1)?.let { key(it.id) { Miniatura(it, Modifier.fillMaxSize().padding(14.dp).clip(RoundedCornerShape(24.dp)), ContentScale.Fit, grande = true) } }
                key(primera.id) {
                    val lado = remember { Animatable(0f) }
                    var ancho by remember { mutableStateOf(1) }
                    val decidir by rememberUpdatedState { borrar: Boolean -> vm.decidir(primera, borrar) }
                    fun lanzar(borrar: Boolean) {
                        alcance.launch {
                            lado.animateTo(if (borrar) -ancho * 1.3f else ancho * 1.3f, tween(170))
                            decidir(borrar)
                        }
                    }
                    Box(
                        Modifier.fillMaxSize().pointerInput(primera.id) {
                            ancho = size.width
                            var total = 0f // lo dibujado puede ir un cuadro por detrás del dedo; esto no
                            detectHorizontalDragGestures(
                                onDragStart = { total = lado.value },
                                onDragEnd = { if (abs(total) > size.width * 0.28f) lanzar(total < 0) else alcance.launch { lado.animateTo(0f, spring()) } },
                                onDragCancel = { alcance.launch { lado.animateTo(0f, spring()) } },
                            ) { cambio, paso ->
                                cambio.consume()
                                total += paso
                                val destino = total
                                alcance.launch { lado.snapTo(destino) }
                            }
                        }.graphicsLayer {
                            translationX = lado.value
                            rotationZ = lado.value / size.width * 9f
                        }.clip(RoundedCornerShape(24.dp)).background(MaterialTheme.colorScheme.surfaceVariant).clickable { alVer(primera) },
                    ) {
                        Miniatura(primera, Modifier.fillMaxSize(), ContentScale.Fit, grande = true)
                        Sello(R.string.borrar, MaterialTheme.colorScheme.error, MaterialTheme.colorScheme.onError, Modifier.align(Alignment.TopEnd)) { (-lado.value / (ancho * 0.28f)).coerceIn(0f, 1f) }
                        Sello(R.string.conservar, MaterialTheme.colorScheme.primary, MaterialTheme.colorScheme.onPrimary, Modifier.align(Alignment.TopStart)) { (lado.value / (ancho * 0.28f)).coerceIn(0f, 1f) }
                        val datos = LocalDate.ofEpochDay(primera.dia).format(remember { DateTimeFormatter.ofPattern("d MMM yyyy") }) + " · " +
                            Formatter.formatShortFileSize(contexto, primera.bytes) +
                            if (primera.esVideo) " · " + stringResource(R.string.video) + " " + DateUtils.formatElapsedTime(primera.duracion / 1000) else ""
                        Text(
                            datos, Modifier.align(Alignment.BottomCenter).padding(12.dp).background(Color.Black.copy(alpha = 0.6f), CircleShape).padding(horizontal = 14.dp, vertical = 6.dp),
                            color = Color.White, style = MaterialTheme.typography.labelLarge,
                        )
                    }
                }
            }
        }
        if (primera != null) {
            Text(
                pluralStringResource(R.plurals.limpieza_quedan, cola.size, cola.size), Modifier.padding(top = 10.dp),
                style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Row(Modifier.fillMaxWidth().padding(vertical = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally)) {
            if (primera != null) OutlinedButton(onClick = { vm.decidir(primera, true) }) { Text(stringResource(R.string.borrar)) }
            TextButton(onClick = vm::deshacerDecision, enabled = vm.hayDecisiones) { Text(stringResource(R.string.deshacer)) }
            if (primera != null) Button(onClick = { vm.decidir(primera, false) }) { Text(stringResource(R.string.conservar)) }
        }
    }
}

@Composable
private fun Sello(texto: Int, fondo: Color, letra: Color, modifier: Modifier, fuerza: () -> Float) {
    Text(
        stringResource(texto),
        modifier.padding(18.dp).graphicsLayer { alpha = fuerza() }.background(fondo, CircleShape).padding(horizontal = 18.dp, vertical = 8.dp),
        color = letra, style = MaterialTheme.typography.titleMedium,
    )
}

@Composable
private fun nombreMes(mes: YearMonth): String = remember(mes) {
    mes.format(DateTimeFormatter.ofPattern("LLLL yyyy")).replaceFirstChar { it.titlecase(Locale.getDefault()) }
}

/** Para dejarle el teléfono a alguien: solo se ven las fotos elegidas y salir pide huella o PIN. */
@Composable
fun PantallaPrestar(vm: GaleriaViewModel, medios: List<Medio>) {
    val contexto = LocalContext.current
    val pedir = recordarAutenticacion(vm, vm::desbloquear)
    LaunchedEffect(Unit) {
        // Android fija la app en la pantalla. La persona ve el aviso del sistema y puede no aceptarlo.
        runCatching { (contexto as? android.app.Activity)?.startLockTask() }
    }
    val nada: (List<Medio>) -> Unit = {}
    Box(Modifier.fillMaxSize().background(Color.Black)) {
        Visor(medios, medios.first().id, false, emptySet(), Acciones(nada, nada, nada, nada, nada, nada), prestado = true, alCerrar = { vm.terminarPrestamo(contexto as? android.app.Activity, pedir) })
    }
}
