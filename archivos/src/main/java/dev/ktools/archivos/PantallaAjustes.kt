package dev.ktools.archivos

import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import dev.ktools.core.Apariencia
import dev.ktools.core.Letra
import dev.ktools.core.Modo
import dev.ktools.core.Tema
import dev.ktools.core.colores

@Composable
fun PantallaAjustes(vm: ArchivosViewModel, apariencia: Apariencia, alVerLicencias: () -> Unit, alCerrar: () -> Unit) {
    val contexto = LocalContext.current
    val a = vm.ajustes
    // Tanto para activarlo como para quitarlo hay que demostrar que el teléfono es tuyo.
    val cambiarBloqueo = recordarAutenticacion(vm) { a.bloquear(!a.bloqueo) }
    val sinPin = stringResource(R.string.bloqueo_sin_pin)
    val oscura = apariencia.esOscura()
    BackHandler(onBack = alCerrar)
    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Column(Modifier.fillMaxSize().statusBarsPadding()) {
            Cabecera(stringResource(R.string.ajustes), izquierda = { BotonIcono(Icons.AutoMirrored.Filled.ArrowBack, R.string.atras, alTocar = alCerrar) })
            Column(
                Modifier.weight(1f).verticalScroll(rememberScrollState()).navigationBarsPadding().padding(bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                Etiqueta(R.string.estilo)
                ElegirEstilo(apariencia)
                Etiqueta(R.string.tema)
                Row(
                    Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 20.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    // «Del teléfono», a la vista junto a los dos de serie.
                    remember { Tema.disponibles.sortedBy { if (it == Tema.TELEFONO) 1.5f else it.ordinal.toFloat() } }.forEach { tema ->
                        TarjetaTema(tema, oscura, apariencia.negroPuro, apariencia.tema == tema) { apariencia.elegir(tema) }
                    }
                }
                Opciones(Modo.entries.map { stringResource(it.nombre) }, apariencia.modo.ordinal) { apariencia.elegir(Modo.entries[it]) }
                Interruptor(R.string.negro_puro, R.string.negro_puro_texto, apariencia.negroPuro, apariencia::usarNegroPuro)
                Etiqueta(R.string.letra)
                Opciones(Letra.entries.map { stringResource(it.nombre) }, apariencia.letra.ordinal) { apariencia.elegir(Letra.entries[it]) }
                Etiqueta(R.string.archivos)
                Interruptor(R.string.mostrar_ocultos, R.string.mostrar_ocultos_texto, a.ocultos) { a.mostrarOcultos(it); vm.releer() }
                Interruptor(R.string.dos_paneles, R.string.dos_paneles_texto, a.dosPaneles, a::usarDosPaneles)
                if (Privado.hayFalta) {
                    Interruptor(R.string.privado, R.string.privado_texto, a.privado, vm::usarPrivado)
                    if (a.privado) Fila("ubicacion", "Shizuku", stringResource(vm.estadoPrivado())) { Privado.avanzar(contexto) }
                }
                Etiqueta(R.string.papelera_vaciar)
                Opciones(PLAZOS.map { if (it == 0) stringResource(R.string.nunca) else stringResource(R.string.dias, it) }, PLAZOS.indexOf(a.diasPapelera)) {
                    a.caducarEn(PLAZOS[it])
                }
                Etiqueta(R.string.privacidad)
                Interruptor(R.string.sin_ubicacion, R.string.sin_ubicacion_texto, a.sinUbicacion, a::quitarUbicacion)
                Interruptor(R.string.bloqueo, R.string.bloqueo_texto, a.bloqueo) {
                    if (hayBloqueoDePantalla(contexto)) cambiarBloqueo() else Toast.makeText(contexto, sinPin, Toast.LENGTH_LONG).show()
                }
                Text(
                    stringResource(R.string.acerca), Modifier.padding(horizontal = 20.dp),
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Fila("documento", stringResource(R.string.licencias), stringResource(R.string.licencias_texto), alTocar = alVerLicencias)
            }
        }
    }
}

private val PLAZOS = listOf(7, 30, 90, 0)

/** La app en miniatura con los colores del tema. */
@Composable
private fun TarjetaTema(tema: Tema, oscura: Boolean, negroPuro: Boolean, elegida: Boolean, alElegir: () -> Unit) {
    val contexto = LocalContext.current
    val c = remember(tema, oscura, negroPuro) { colores(contexto, tema, oscura, negroPuro) }
    val borde by animateColorAsState(
        if (elegida) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.outlineVariant, label = "borde",
    )
    Column(
        Modifier.width(92.dp).selectable(elegida, role = Role.RadioButton, onClick = alElegir),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Column(
            Modifier.fillMaxWidth().height(116.dp).clip(RoundedCornerShape(20.dp)).background(c.background)
                .border(if (elegida) 3.dp else 1.dp, borde, RoundedCornerShape(20.dp)).padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            Box(Modifier.size(34.dp, 7.dp).clip(CircleShape).background(c.onBackground))
            repeat(2) { fila ->
                Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                    repeat(3) { i ->
                        val color = if (fila == 0 && i == 1) c.secondary else c.surfaceVariant
                        Box(Modifier.weight(1f).height(22.dp).clip(RoundedCornerShape(5.dp)).background(color))
                    }
                }
            }
            Box(
                Modifier.padding(top = 5.dp).fillMaxWidth().height(14.dp).clip(CircleShape).background(c.surfaceVariant),
                contentAlignment = Alignment.Center,
            ) { Box(Modifier.size(5.dp).clip(CircleShape).background(c.secondary)) }
        }
        Text(
            stringResource(tema.nombre),
            style = MaterialTheme.typography.labelMedium,
            textAlign = TextAlign.Center,
            color = if (elegida) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun Interruptor(titulo: Int, texto: Int?, valor: Boolean, alCambiar: (Boolean) -> Unit) {
    val nombre = stringResource(titulo)
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 20.dp),
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(nombre, style = MaterialTheme.typography.bodyLarge)
            if (texto != null) {
                Text(
                    stringResource(texto),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        Switch(valor, alCambiar, Modifier.semantics { contentDescription = nombre })
    }
}
