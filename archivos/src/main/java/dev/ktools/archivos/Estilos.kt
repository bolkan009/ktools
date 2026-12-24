package dev.ktools.archivos

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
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
import dev.ktools.core.LocalEstilo
import dev.ktools.core.Tema
import dev.ktools.core.TituloCon
import dev.ktools.core.colores

/** El Clásico estrena los colores del teléfono donde Android los ofrece. */
private fun temaDe(e: Estilo) = if (e == Estilo.CLASICO && Tema.TELEFONO in Tema.disponibles) Tema.TELEFONO else e.tema

/** Original o Clásico. Si los colores se eligieron a mano, no se tocan. */
@Composable
fun ElegirEstilo(apariencia: Apariencia) = Row(Modifier.padding(horizontal = 20.dp), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
    Estilo.entries.forEach { e ->
        TarjetaEstilo(e, apariencia.esOscura(), apariencia.estilo == e, Modifier.weight(1f)) {
            val deSerie = apariencia.tema == temaDe(apariencia.estilo) || apariencia.tema == apariencia.estilo.tema
            apariencia.elegir(e)
            if (deSerie) apariencia.elegir(temaDe(e))
        }
    }
}

/** La lista de archivos en pequeño, con los colores, la letra y las formas de ese estilo. */
@Composable
private fun TarjetaEstilo(estilo: Estilo, oscura: Boolean, elegido: Boolean, modifier: Modifier, alElegir: () -> Unit) {
    val contexto = LocalContext.current
    val c = remember(estilo, oscura) { colores(contexto, temaDe(estilo), oscura, negroPuro = false) }
    val borde by animateColorAsState(if (elegido) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.outlineVariant, label = "borde")
    Column(
        modifier.selectable(elegido, role = Role.RadioButton, onClick = alElegir),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Column(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(c.background)
                .border(if (elegido) 3.dp else 1.dp, borde, RoundedCornerShape(24.dp)).padding(14.dp).clearAndSetSemantics { },
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            CompositionLocalProvider(LocalContentColor provides c.onBackground, LocalEstilo provides estilo) {
                TituloCon(stringResource(R.string.app_name), estilo.letra, estilo, tamano = 20.sp)
                listOf("carpeta", "imagen", "audio").forEachIndexed { i, dibujo ->
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            Modifier.size(28.dp).clip(if (clasico) CircleShape else RoundedCornerShape(9.dp)).background(c.surfaceVariant),
                            contentAlignment = Alignment.Center,
                        ) { DibujoPuntos(dibujo, Modifier.size(16.dp), if (clasico) c.tertiary else c.onBackground) }
                        Box(Modifier.fillMaxWidth(.85f - i * .15f).height(7.dp).clip(CircleShape).background(c.surfaceVariant))
                    }
                }
            }
        }
        Text(
            stringResource(estilo.nombre), textAlign = TextAlign.Center, style = MaterialTheme.typography.labelLarge,
            color = if (elegido) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}
