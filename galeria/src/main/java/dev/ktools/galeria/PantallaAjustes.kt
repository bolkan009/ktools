package dev.ktools.galeria

import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import dev.ktools.core.Apariencia
import dev.ktools.core.Estilo
import dev.ktools.core.Letra
import dev.ktools.core.Modo
import dev.ktools.core.Tema
import dev.ktools.core.TituloPuntos
import dev.ktools.core.colores

@Composable
fun PantallaAjustes(vm: GaleriaViewModel, apariencia: Apariencia, alCerrar: () -> Unit) {
    val contexto = LocalContext.current
    // Tanto para activarlo como para quitarlo hay que demostrar que el teléfono es tuyo.
    val cambiarBloqueo = recordarAutenticacion(vm) { vm.cambiarBloqueo(!vm.bloqueoActivo) }
    val sinPin = stringResource(R.string.bloqueo_sin_pin)
    val oscura = apariencia.esOscura()
    fun avisar(texto: Int) = Toast.makeText(contexto, texto, Toast.LENGTH_LONG).show()
    val guardar = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri != null) {
            val bien = runCatching {
                contexto.contentResolver.openOutputStream(uri, "wt")!!.use { it.write(Respaldo.crear(contexto, apariencia, vm.marcas()).toByteArray()) }
            }.isSuccess
            avisar(if (bien) R.string.respaldo_guardado else R.string.respaldo_error)
        }
    }
    val abrir = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            val bien = runCatching {
                val texto = contexto.contentResolver.openInputStream(uri)!!.use { String(it.readBytes()) }
                vm.restaurarMarcas(Respaldo.leer(contexto, texto, apariencia))
            }.isSuccess
            avisar(if (bien) R.string.respaldo_restaurado else R.string.respaldo_error)
        }
    }
    var informe by remember { mutableStateOf<String?>(null) }
    informe?.let {
        DialogoFallos(it, { informe = null }) {
            Fallos.borrar(contexto)
            informe = null
        }
    }
    BackHandler(onBack = alCerrar)
    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Column(Modifier.fillMaxSize().statusBarsPadding()) {
            Row(
                Modifier.fillMaxWidth().heightIn(min = 64.dp).padding(horizontal = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                BotonIcono(Icons.AutoMirrored.Filled.ArrowBack, R.string.atras, alTocar = alCerrar)
                TituloPuntos(stringResource(R.string.ajustes), Modifier.padding(horizontal = 8.dp))
            }
            Column(
                Modifier.weight(1f).verticalScroll(rememberScrollState()).navigationBarsPadding().padding(bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(18.dp),
            ) {
                Etiqueta(R.string.estilo)
                Opciones(Estilo.entries.map { stringResource(it.nombre) }, apariencia.estilo.ordinal) {
                    apariencia.elegir(Estilo.entries[it])
                }
                Etiqueta(R.string.tema)
                // La app trae oscuro y claro; los demás temas llegan con la Edición K.
                vm.edicion?.let { edicion ->
                    Row(
                        Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 20.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        edicion.temas.forEach { t ->
                            TarjetaTema(t.nombre, Color(t.fondo), Color(t.tinta), Color(t.pieza), Color(t.muestra[2]), vm.temaEdicion == t.id) { vm.elegirTemaEdicion(t.id) }
                        }
                        Tema.disponibles.forEach { tema ->
                            val c = remember(tema, oscura, apariencia.negroPuro) { colores(contexto, tema, oscura, apariencia.negroPuro) }
                            TarjetaTema(stringResource(tema.nombre), c.background, c.onBackground, c.surfaceVariant, c.secondary, vm.temaEdicion == null && apariencia.tema == tema) {
                                vm.elegirTemaEdicion(null)
                                apariencia.elegir(tema)
                            }
                        }
                    }
                }
                Opciones(Modo.entries.map { stringResource(it.nombre) }, apariencia.modo.ordinal) {
                    apariencia.elegir(Modo.entries[it])
                }
                if (vm.edicion != null) Interruptor(R.string.negro_puro, R.string.negro_puro_texto, apariencia.negroPuro, apariencia::usarNegroPuro)
                Etiqueta(R.string.letra)
                Opciones(Letra.entries.map { stringResource(it.nombre) }, apariencia.letra.ordinal) {
                    apariencia.elegir(Letra.entries[it])
                }
                Etiqueta(R.string.por_fila)
                Opciones(COLUMNAS.map { it.toString() }, vm.columnas - COLUMNAS.first) { vm.cambiarColumnas(COLUMNAS.first + it) }
                Etiqueta(R.string.privacidad)
                Interruptor(R.string.bloqueo, R.string.bloqueo_texto, vm.bloqueoActivo) {
                    if (hayBloqueoDePantalla(contexto)) cambiarBloqueo()
                    else Toast.makeText(contexto, sinPin, Toast.LENGTH_LONG).show()
                }
                if (vm.ocultos.isNotEmpty()) {
                    Interruptor(R.string.mostrar_ocultos, null, vm.mostrarOcultos) { vm.mostrarOcultos = it }
                }
                Etiqueta(R.string.busqueda)
                if (vm.leerTexto) Interruptor(R.string.texto_titulo, R.string.texto_apagar, true) { vm.activarTexto(false) }
                else TarjetaTexto(vm, Modifier.padding(horizontal = 20.dp))
                if (vm.paqueteListo) Interruptor(R.string.descripcion_titulo, R.string.descripcion_apagar, true) { vm.borrarPaquete() }
                else TarjetaDescripcion(vm, Modifier.padding(horizontal = 20.dp))
                Etiqueta(R.string.respaldo)
                Text(
                    stringResource(R.string.respaldo_texto), Modifier.padding(horizontal = 20.dp),
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Row(Modifier.padding(horizontal = 12.dp)) {
                    TextButton(onClick = { guardar.launch("alkoba-ajustes.json") }) { Text(stringResource(R.string.guardar)) }
                    TextButton(onClick = { abrir.launch(arrayOf("application/json", "application/octet-stream")) }) { Text(stringResource(R.string.restaurar)) }
                }
                Etiqueta(R.string.fallos)
                Text(
                    stringResource(R.string.fallos_texto), Modifier.padding(horizontal = 20.dp),
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                TextButton(
                    onClick = {
                        informe = Fallos.informe(contexto)
                        if (informe == null) avisar(R.string.fallos_ninguno)
                    },
                    modifier = Modifier.padding(horizontal = 12.dp),
                ) { Text(stringResource(R.string.fallos_ver)) }
                Text(
                    stringResource(R.string.acerca), Modifier.padding(horizontal = 20.dp),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
internal fun Etiqueta(texto: Int) {
    Text(
        stringResource(texto), Modifier.padding(start = 20.dp, end = 20.dp, top = 6.dp),
        style = MaterialTheme.typography.titleMedium,
        color = MaterialTheme.colorScheme.tertiary,
    )
}

/** Una galería en miniatura con los colores del tema. */
@Composable
private fun TarjetaTema(nombre: String, fondo: Color, tinta: Color, pieza: Color, acento: Color, elegida: Boolean, alElegir: () -> Unit) {
    val borde by animateColorAsState(
        if (elegida) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.outlineVariant, label = "borde",
    )
    Column(
        Modifier.width(92.dp).selectable(elegida, role = Role.RadioButton, onClick = alElegir),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Column(
            Modifier.fillMaxWidth().height(116.dp).clip(RoundedCornerShape(20.dp)).background(fondo)
                .border(if (elegida) 3.dp else 1.dp, borde, RoundedCornerShape(20.dp)).padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            Box(Modifier.size(34.dp, 7.dp).clip(CircleShape).background(tinta))
            repeat(2) { fila ->
                Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                    repeat(3) { i ->
                        val color = if (fila == 0 && i == 1) acento else pieza
                        Box(Modifier.weight(1f).height(22.dp).clip(RoundedCornerShape(5.dp)).background(color))
                    }
                }
            }
            Box(
                Modifier.padding(top = 5.dp).fillMaxWidth().height(14.dp).clip(CircleShape).background(pieza),
                contentAlignment = Alignment.Center,
            ) { Box(Modifier.size(5.dp).clip(CircleShape).background(acento)) }
        }
        Text(
            nombre,
            style = MaterialTheme.typography.labelMedium,
            textAlign = TextAlign.Center,
            color = if (elegida) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
internal fun Opciones(textos: List<String>, elegida: Int, alElegir: (Int) -> Unit) {
    Row(
        Modifier.padding(horizontal = 20.dp).fillMaxWidth().clip(CircleShape)
            .background(MaterialTheme.colorScheme.surfaceVariant).padding(4.dp),
    ) {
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
                style = MaterialTheme.typography.labelLarge,
                color = if (activa) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun Interruptor(titulo: Int, texto: Int?, valor: Boolean, alCambiar: (Boolean) -> Unit) {
    Row(
        // Toda la fila sirve para cambiarlo, no solo el interruptor.
        Modifier.fillMaxWidth().toggleable(valor, role = Role.Switch, onValueChange = alCambiar).padding(horizontal = 20.dp),
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(stringResource(titulo), style = MaterialTheme.typography.bodyLarge)
            if (texto != null) {
                Text(
                    stringResource(texto),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        Switch(valor, null)
    }
}
