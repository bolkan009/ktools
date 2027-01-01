package dev.ktools.galeria

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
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
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.material3.LocalContentColor
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.ktools.core.Apariencia
import dev.ktools.core.Estilo
import dev.ktools.core.Letra
import dev.ktools.core.Modo
import dev.ktools.core.Tema
import dev.ktools.core.TituloCon
import dev.ktools.core.TituloPuntos
import dev.ktools.core.colores

/** Lo primero que se ve al instalar. Todo cambia al momento, así que la propia pantalla sirve de muestra. */
@Composable
fun PantallaBienvenida(apariencia: Apariencia, edicion: EdicionK?) {
    val oscura = apariencia.esOscura()
    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Column(Modifier.fillMaxSize().safeDrawingPadding()) {
            Column(
                Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(vertical = 24.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                TituloPuntos(stringResource(R.string.bienvenida), Modifier.padding(horizontal = 20.dp), 32.sp)
                Text(
                    stringResource(R.string.bienvenida_texto), Modifier.padding(horizontal = 20.dp),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Etiqueta(R.string.estilo)
                Row(Modifier.padding(horizontal = 20.dp), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    Estilo.entries.forEach { e ->
                        TarjetaEstilo(e, temaQueToca(e.tema, edicion), oscura, apariencia.estilo == e, Modifier.weight(1f)) { apariencia.elegir(e) }
                    }
                }
                Etiqueta(R.string.letra)
                Opciones(Letra.entries.map { stringResource(it.nombre) }, apariencia.letra.ordinal) { apariencia.elegir(Letra.entries[it]) }
                Etiqueta(R.string.tema)
                Opciones(Modo.entries.map { stringResource(it.nombre) }, apariencia.modo.ordinal) { apariencia.elegir(Modo.entries[it]) }
            }
            Button(
                onClick = apariencia::terminarBienvenida,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 12.dp).height(52.dp),
            ) { Text(stringResource(R.string.continuar), style = MaterialTheme.typography.titleMedium) }
        }
    }
}

/** La galería en pequeño, dibujada con los colores, la letra y las formas de ese estilo. */
@Composable
private fun TarjetaEstilo(estilo: Estilo, tema: Tema, oscura: Boolean, elegido: Boolean, modifier: Modifier, alElegir: () -> Unit) {
    val contexto = LocalContext.current
    val c = remember(tema, oscura) { colores(contexto, tema, oscura, negroPuro = false) }
    val borde by animateColorAsState(
        if (elegido) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.outlineVariant, label = "borde",
    )
    val clasico = estilo == Estilo.CLASICO
    val hueco = if (clasico) 2.dp else 4.dp
    val celda = RoundedCornerShape(if (clasico) 0.dp else 5.dp)
    Column(
        modifier.selectable(elegido, role = Role.RadioButton, onClick = alElegir),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Column(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(c.background)
                .border(if (elegido) 3.dp else 1.dp, borde, RoundedCornerShape(24.dp)).clearAndSetSemantics { },
        ) {
            CompositionLocalProvider(LocalContentColor provides c.onBackground) {
                TituloCon(stringResource(R.string.fotos), estilo.letra, estilo, Modifier.padding(start = 16.dp, end = 12.dp, top = 16.dp, bottom = 10.dp), 22.sp)
            }
            Column(Modifier.padding(horizontal = if (clasico) 3.dp else 10.dp), verticalArrangement = Arrangement.spacedBy(hueco)) {
                repeat(3) { fila ->
                    Row(horizontalArrangement = Arrangement.spacedBy(hueco)) {
                        repeat(3) { i ->
                            val color = if (fila == 1 && i == 1) c.secondary else c.surfaceVariant
                            Box(Modifier.weight(1f).height(34.dp).clip(celda).background(color))
                        }
                    }
                }
            }
            if (clasico) {
                Row(
                    Modifier.padding(top = 10.dp).fillMaxWidth().background(c.surfaceVariant).padding(vertical = 9.dp),
                    horizontalArrangement = Arrangement.SpaceEvenly,
                ) {
                    repeat(3) { i ->
                        Box(
                            Modifier.size(28.dp, 14.dp).clip(CircleShape)
                                .background(if (i == 0) c.secondary.copy(alpha = 0.3f) else c.surfaceVariant),
                            contentAlignment = Alignment.Center,
                        ) { Box(Modifier.size(8.dp).clip(RoundedCornerShape(2.dp)).background(if (i == 0) c.secondary else c.onSurfaceVariant)) }
                    }
                }
            } else {
                Box(
                    Modifier.padding(10.dp).fillMaxWidth().height(22.dp).clip(CircleShape).background(c.surfaceVariant),
                    contentAlignment = Alignment.Center,
                ) { Box(Modifier.size(6.dp).clip(CircleShape).background(c.secondary)) }
            }
        }
        Text(
            stringResource(estilo.nombre), textAlign = TextAlign.Center, style = MaterialTheme.typography.labelLarge,
            color = if (elegido) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}
