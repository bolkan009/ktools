package dev.ktools.archivos

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/** Lo que ocupa cada cosa, en rectángulos a escala. Tocar una carpeta entra en ella. */
@Composable
fun PantallaMapa(vm: ArchivosViewModel, m: MapaAbierto) {
    val contexto = LocalContext.current
    val ruta = m.ruta
    val ix = vm.indice
    val volumen = vm.volumenes.firstOrNull { it.raiz == ruta }
    val leido by produceState<Pair<String, List<Mapa.Parte>?>?>(null, ruta, ix) {
        if (ix != null) value = ruta to withContext(Dispatchers.IO) { Mapa.de(File(ruta), ix.tamanos) }
    }
    BackHandler { vm.subirMapa(m) }
    Column(Modifier.fillMaxSize()) {
        Cabecera(volumen?.nombre ?: File(ruta).name, izquierda = { BotonIcono(Icons.AutoMirrored.Filled.ArrowBack, R.string.atras) { vm.subirMapa(m) } }) {
            TextButton(onClick = { vm.abrir(Origen.Carpeta(ruta)) }) { Text(stringResource(R.string.ver_carpeta)) }
        }
        val (deQuien, partes) = leido ?: return@Column Revisando(vm)
        if (deQuien != ruta) return@Column // aún se está leyendo la nueva
        if (partes.isNullOrEmpty()) {
            Text(
                stringResource(if (partes == null) R.string.ilegible else R.string.carpeta_vacia), Modifier.padding(28.dp),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            return@Column
        }
        val suma = remember(partes) { partes.sumOf { it.bytes } }
        val sistema = volumen?.let { it.total - it.libre - suma } ?: 0
        Text(
            stringResource(R.string.mapa_total, tamanoTexto(contexto, suma)) +
                if (sistema > 0) " · " + stringResource(R.string.mapa_sistema, tamanoTexto(contexto, sistema)) else "",
            Modifier.padding(horizontal = 20.dp, vertical = 6.dp), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        val n = remember(partes) { Mapa.visibles(partes) }
        BoxWithConstraints(Modifier.weight(1f).fillMaxWidth().padding(horizontal = 10.dp, vertical = 6.dp)) {
            val cajas = remember(partes, n, maxWidth, maxHeight) { Mapa.repartir(partes.take(n).map { it.bytes }, maxWidth.value, maxHeight.value) }
            cajas.forEach { c -> Casilla(partes[c.indice], c, c.indice == 0) { vm.tocarMapa(m, partes[c.indice].entrada) } }
        }
        if (n < partes.size) {
            Text(
                stringResource(R.string.mapa_resto, contarElementos(partes.size - n), tamanoTexto(contexto, partes.drop(n).sumOf { it.bytes })),
                Modifier.fillMaxWidth().clickable { vm.abrir(Origen.Carpeta(ruta)) }.padding(horizontal = 20.dp, vertical = 12.dp),
                style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun Casilla(p: Mapa.Parte, c: Mapa.Caja, mayor: Boolean, alTocar: () -> Unit) {
    val tamano = tamanoTexto(LocalContext.current, p.bytes)
    val colores = MaterialTheme.colorScheme
    val forma = RoundedCornerShape(minOf(16f, c.ancho / 4, c.alto / 4).dp)
    // La mayor lleva el color de acento; las carpetas, fondo; los archivos sueltos, solo borde.
    val texto = if (mayor) colores.onSecondary else colores.onSurface
    val pintado = when {
        mayor -> Modifier.background(colores.secondary)
        p.entrada.esCarpeta -> Modifier.background(colores.surfaceVariant)
        else -> Modifier.border(1.dp, colores.outline, forma)
    }
    Box(
        Modifier.offset(c.x.dp, c.y.dp).size(c.ancho.dp, c.alto.dp).padding(minOf(2f, c.ancho / 6, c.alto / 6).dp).clip(forma).then(pintado).clickable(onClick = alTocar)
            .clearAndSetSemantics {
                contentDescription = "${p.entrada.nombre}, $tamano"
                onClick { alTocar(); true }
            },
    ) {
        if (c.ancho < 64 || c.alto < 44) return@Box
        Column(Modifier.padding(horizontal = 10.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            if (c.ancho > 110 && c.alto > 120) DibujoPuntos(dibujo(p.entrada.tipo), Modifier.padding(bottom = 6.dp).size(30.dp), texto)
            Text(p.entrada.nombre, style = MaterialTheme.typography.labelLarge, color = texto, maxLines = if (c.alto > 90) 2 else 1, overflow = TextOverflow.Ellipsis)
            Text(tamano, style = MaterialTheme.typography.bodySmall, color = texto, maxLines = 1)
        }
    }
}
