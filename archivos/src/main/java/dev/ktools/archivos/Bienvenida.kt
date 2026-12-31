package dev.ktools.archivos

import android.content.Context
import android.os.Build
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.ktools.core.Apariencia
import dev.ktools.core.TituloPuntos
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

private const val PASOS = 4

/**
 * Lo primero que se ve al instalar: cómo explorar, qué estilo, qué complementos y el permiso. Todo se puede saltar y cambiar después en Ajustes.
 * Cada elección se aplica al momento, así que la propia pantalla sirve de muestra.
 */
@Composable
fun Bienvenida(vm: ArchivosViewModel, apariencia: Apariencia, acceso: Boolean, alPedir: () -> Unit, alTerminar: () -> Unit) {
    var paso by rememberSaveable { mutableIntStateOf(0) }
    BackHandler(enabled = paso > 0) { paso-- }
    val ultimo = paso == PASOS - 1
    Column(Modifier.fillMaxSize().safeDrawingPadding(), horizontalAlignment = Alignment.CenterHorizontally) {
        Row(Modifier.fillMaxWidth().heightIn(min = 56.dp).padding(start = 24.dp, end = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            val donde = stringResource(R.string.paso_de, paso + 1, PASOS)
            Row(Modifier.weight(1f).clearAndSetSemantics { contentDescription = donde }, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                repeat(PASOS) { i ->
                    val c by animateColorAsState(if (i == paso) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.outlineVariant, label = "paso")
                    Box(Modifier.size(8.dp).clip(CircleShape).background(c))
                }
            }
            if (!ultimo) TextButton(onClick = { paso = PASOS - 1 }) { Text(stringResource(R.string.saltar_todo)) }
        }
        AnimatedContent(
            paso, Modifier.weight(1f), label = "bienvenida",
            transitionSpec = {
                val lado = if (targetState > initialState) 1 else -1
                (fadeIn(tween(220)) + slideInHorizontally(tween(260)) { lado * it / 6 }) togetherWith fadeOut(tween(110))
            },
        ) { p ->
            Column(
                Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(vertical = 20.dp), verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically),
            ) {
                when (p) {
                    0 -> { Encabezado(R.string.explorar_titulo, R.string.explorar_texto); ElegirExploracion(vm) }
                    1 -> { Encabezado(R.string.elige_estilo, R.string.estilo_texto); ElegirEstilo(apariencia) }
                    2 -> { Encabezado(R.string.complementos, R.string.complementos_texto); Complementos(vm) }
                    else -> {
                        TituloPuntos(stringResource(R.string.marca), Modifier.padding(horizontal = 24.dp), 40.sp)
                        Encabezado(R.string.permiso_titulo, if (acceso) R.string.permiso_listo else if (Build.VERSION.SDK_INT >= 30) R.string.permiso_texto else R.string.permiso_texto_viejo)
                    }
                }
            }
        }
        Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 12.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            if (paso > 0) OutlinedButton(onClick = { paso-- }, Modifier.heightIn(min = 52.dp)) { Text(stringResource(R.string.atras)) }
            Button(
                onClick = { if (!ultimo) paso++ else { alTerminar(); if (!acceso) alPedir() } }, Modifier.weight(1f).heightIn(min = 52.dp),
            ) { Text(stringResource(if (!ultimo) R.string.siguiente else if (acceso) R.string.empezar else R.string.permitir), style = MaterialTheme.typography.titleMedium) }
        }
    }
}

@Composable
private fun Encabezado(titulo: Int, texto: Int) = Column(Modifier.padding(horizontal = 24.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
    Text(stringResource(titulo), style = MaterialTheme.typography.headlineSmall)
    Text(stringResource(texto), style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

/** Las dos interfaces con un botón para cambiar, solo puntos o solo la clásica. */
@Composable
fun ElegirExploracion(vm: ArchivosViewModel) = Column(Modifier.padding(horizontal = 20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
    listOf(
        Triple(Exploracion.MIXTA, R.string.explorar_mixta, R.string.explorar_mixta_texto),
        Triple(Exploracion.PUNTOS, R.string.explorar_puntos, R.string.explorar_puntos_texto),
        Triple(Exploracion.CLASICA, R.string.explorar_clasica, R.string.explorar_clasica_texto),
    ).forEach { (e, titulo, texto) ->
        val elegida = vm.ajustes.exploracion == e
        val borde by animateColorAsState(if (elegida) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.outlineVariant, label = "borde")
        Row(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(22.dp)).border(if (elegida) 3.dp else 1.dp, borde, RoundedCornerShape(22.dp))
                .selectable(elegida, role = Role.RadioButton) { vm.ajustes.explorar(e); vm.releerCampo() }.padding(16.dp),
            horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically,
        ) {
            Muestra(e)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(stringResource(titulo), style = MaterialTheme.typography.titleMedium)
                Text(stringResource(texto), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

/** Un girasol de puntos, una lista, o las dos cosas. */
@Composable
private fun Muestra(e: Exploracion) {
    val tinta = MaterialTheme.colorScheme.onSurface
    val acento = MaterialTheme.colorScheme.secondary
    val suave = MaterialTheme.colorScheme.outline
    Canvas(Modifier.size(64.dp).clearAndSetSemantics { }) {
        fun girasol(cx: Float, cy: Float, r: Float, n: Int) = repeat(n) { i ->
            val d = r * sqrt((i + .5f) / n)
            drawCircle(if (i == n / 2) acento else tinta, r * .1f, Offset(cx + cos(i * 2.399963f) * d, cy + sin(i * 2.399963f) * d))
        }
        fun lista(x: Float, y: Float, ancho: Float, filas: Int, paso: Float) = repeat(filas) { i ->
            drawCircle(if (i == 0) acento else tinta, paso * .2f, Offset(x + paso * .2f, y + paso * (i + .5f)))
            drawLine(suave, Offset(x + paso * .8f, y + paso * (i + .5f)), Offset(x + ancho, y + paso * (i + .5f)), paso * .16f, androidx.compose.ui.graphics.StrokeCap.Round)
        }
        val l = size.width
        when (e) {
            Exploracion.PUNTOS -> girasol(l / 2, l / 2, l * .42f, 30)
            Exploracion.CLASICA -> lista(l * .1f, l * .08f, l * .8f, 4, l * .21f)
            Exploracion.MIXTA -> { girasol(l * .3f, l * .3f, l * .26f, 18); lista(l * .46f, l * .5f, l * .5f, 3, l * .16f) }
        }
    }
}

/** Activa la extensión de red y cuenta cómo fue. */
fun activarRed(contexto: Context, alcance: CoroutineScope, vm: ArchivosViewModel, alLograrlo: () -> Unit = {}) {
    if (!Extension.incluida(contexto)) {
        vm.aviso = Aviso(contexto.getString(R.string.red_no_incluida))
        Toast.makeText(contexto, R.string.red_no_incluida, Toast.LENGTH_LONG).show()
        return
    }
    alcance.launch {
        Extension.instalar(contexto) { bien ->
            Toast.makeText(contexto, if (bien) R.string.red_activada else R.string.red_no_activada, Toast.LENGTH_LONG).show()
            if (bien) alLograrlo()
        }
    }
}

/** Lo que se puede añadir a la app. Sirve en la bienvenida y en Ajustes. */
@Composable
fun Complementos(vm: ArchivosViewModel) {
    val contexto = LocalContext.current
    val alcance = rememberCoroutineScope()
    val a = vm.ajustes
    val cambiarBloqueo = recordarAutenticacion(vm) { a.bloquear(!a.bloqueo) }
    val sinPin = stringResource(R.string.bloqueo_sin_pin)
    Column(Modifier.padding(horizontal = 20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        val nueva = Extension.hayNueva(contexto)
        Complemento(
            "red", R.string.red_nombre, R.string.red_texto,
            when { Extension.instalando -> R.string.activando; nueva -> R.string.actualizar; Extension.activa -> R.string.activada; else -> R.string.activar }, Extension.activa && !nueva,
        ) { if (Extension.activa && !nueva) Extension.ficha(contexto) else activarRed(contexto, alcance, vm) }
        Complemento("cifrado", R.string.bloqueo, R.string.bloqueo_texto, if (a.bloqueo) R.string.activada else R.string.activar, a.bloqueo) {
            if (hayBloqueoDePantalla(contexto)) cambiarBloqueo() else Toast.makeText(contexto, sinPin, Toast.LENGTH_LONG).show()
        }
        if (Privado.hayFalta) {
            Complemento("ubicacion", R.string.privado, R.string.privado_texto, if (a.privado) R.string.activada else R.string.activar, a.privado) { vm.usarPrivado(!a.privado) }
        }
    }
}

@Composable
private fun Complemento(cual: String, titulo: Int, texto: Int, boton: Int, activo: Boolean, alTocar: () -> Unit) = Row(
    Modifier.fillMaxWidth().clip(RoundedCornerShape(22.dp)).background(MaterialTheme.colorScheme.surfaceVariant).padding(16.dp),
    horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically,
) {
    DibujoPuntos(cual, Modifier.size(30.dp))
    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(stringResource(titulo), style = MaterialTheme.typography.titleSmall)
        Text(stringResource(texto), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
    val nombre = stringResource(titulo) + ": " + stringResource(boton)
    val m = Modifier.clearAndSetSemantics { contentDescription = nombre; role = Role.Button; onClick { alTocar(); true } }
    if (activo) OutlinedButton(onClick = alTocar, m) { Text(stringResource(boton)) } else Button(onClick = alTocar, m) { Text(stringResource(boton)) }
}
