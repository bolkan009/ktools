package dev.ktools.archivos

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
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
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
import dev.ktools.core.esquema

@Composable
fun PantallaAjustes(vm: ArchivosViewModel, apariencia: Apariencia, paquete: PaqueteLeido?, alVerLicencias: () -> Unit, alVerGestos: () -> Unit, alCerrar: () -> Unit) {
    val contexto = LocalContext.current
    val a = vm.ajustes
    // Tanto para activarlo como para quitarlo hay que demostrar que el teléfono es tuyo.
    val cambiarBloqueo = recordarAutenticacion(vm) { a.bloquear(!a.bloqueo) }
    val sinPin = stringResource(R.string.bloqueo_sin_pin)
    val oscura = apariencia.esOscura()
    val alcance = rememberCoroutineScope()
    var leyendo by remember { mutableStateOf(false) }
    // Se abre esperando respuesta para que la extensión sepa quién la llama.
    val gestionar = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { }
    BackHandler(onBack = alCerrar)
    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Column(Modifier.fillMaxSize().statusBarsPadding()) {
            Cabecera(stringResource(R.string.ajustes), izquierda = { BotonIcono(Icons.AutoMirrored.Filled.ArrowBack, R.string.atras, alTocar = alCerrar) })
            Column(
                Modifier.weight(1f).verticalScroll(rememberScrollState()).navigationBarsPadding().padding(bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                Etiqueta(R.string.exploracion)
                ElegirExploracion(vm)
                if (a.exploracion != Exploracion.CLASICA) {
                    Fila("campo", stringResource(R.string.gestos), stringResource(R.string.gestos_texto), alTocar = alVerGestos)
                    Opciones(listOf(stringResource(R.string.muro), stringResource(R.string.agujero)), if (a.agujero) 1 else 0) { a.usarAgujero(it == 1) }
                    Interruptor(R.string.vibracion, R.string.vibracion_texto, a.vibracion, a::vibrar)
                }
                Etiqueta(R.string.estilo)
                ElegirEstilo(apariencia)
                Etiqueta(R.string.tema)
                Row(
                    Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 20.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    // «Del teléfono», a la vista junto a los dos de serie.
                    paquete?.temas.orEmpty().forEach { t ->
                        t.tonos?.let { TarjetaTema(t.nombre, esquema(it, TemaPropio.luz(t.fondo) < .5f), a.temaPaquete == t.id) { a.usarTemaPaquete(t.id) } }
                    }
                    remember { Tema.disponibles.sortedBy { if (it == Tema.TELEFONO) 1.5f else it.ordinal.toFloat() } }.forEach { tema ->
                        val c = remember(tema, oscura, apariencia.negroPuro) { colores(contexto, tema, oscura, apariencia.negroPuro) }
                        TarjetaTema(stringResource(tema.nombre), c, a.temaPaquete == null && apariencia.tema == tema) { a.usarTemaPaquete(null); apariencia.elegir(tema) }
                    }
                }
                Opciones(Modo.entries.map { stringResource(it.nombre) }, apariencia.modo.ordinal) { apariencia.elegir(Modo.entries[it]) }
                Interruptor(R.string.negro_puro, R.string.negro_puro_texto, apariencia.negroPuro, apariencia::usarNegroPuro)
                Etiqueta(R.string.letra)
                Opciones(Letra.entries.map { stringResource(it.nombre) }, apariencia.letra.ordinal) { apariencia.elegir(Letra.entries[it]) }
                Etiqueta(R.string.archivos)
                Interruptor(R.string.mostrar_ocultos, R.string.mostrar_ocultos_texto, a.ocultos) { a.mostrarOcultos(it); vm.releer() }
                Interruptor(R.string.dos_paneles, R.string.dos_paneles_texto, a.dosPaneles, a::usarDosPaneles)
                Etiqueta(R.string.complementos)
                if (Extension.activa) {
                    Fila("red", stringResource(R.string.red_nombre), stringResource(R.string.red_gestionar)) {
                        runCatching { gestionar.launch(Extension.para(contexto, "GESTIONAR")) }.onFailure { vm.avisar(Motivo.OTRO) }
                    }
                    if (Extension.hayNueva(contexto)) Fila("descargas", stringResource(R.string.red_actualizar), stringResource(R.string.red_actualizar_texto)) { activarRed(contexto, alcance, vm) }
                    Fila("papelera", stringResource(R.string.red_desactivar), stringResource(R.string.red_desactivar_texto)) { Extension.ficha(contexto) }
                } else {
                    Fila("red", stringResource(R.string.red_nombre), stringResource(if (Extension.instalando) R.string.activando else R.string.red_texto)) { activarRed(contexto, alcance, vm) }
                }
                if (Privado.hayFalta) {
                    Interruptor(R.string.privado, R.string.privado_texto, a.privado, vm::usarPrivado)
                    if (a.privado) Fila("ubicacion", "Shizuku", stringResource(vm.estadoPrivado())) { Privado.avanzar(contexto) }
                }
                Etiqueta(R.string.papelera_vaciar)
                Opciones(PLAZOS.map { if (it == 0) stringResource(R.string.nunca) else stringResource(R.string.dias, it) }, PLAZOS.indexOf(a.diasPapelera)) {
                    a.caducarEn(PLAZOS[it])
                }
                Etiqueta(R.string.privacidad)
                Interruptor(R.string.sin_rastro, R.string.sin_rastro_texto, a.sinRastro, a::borrarSinRastro)
                Interruptor(R.string.sin_ubicacion, R.string.sin_ubicacion_texto, a.sinUbicacion, a::quitarUbicacion)
                Interruptor(R.string.bloqueo, R.string.bloqueo_texto, a.bloqueo) {
                    if (hayBloqueoDePantalla(contexto)) cambiarBloqueo() else Toast.makeText(contexto, sinPin, Toast.LENGTH_LONG).show()
                }
                Text(
                    stringResource(R.string.acerca), Modifier.padding(horizontal = 20.dp),
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                paquete?.carta?.let { carta ->
                    Fila("estrella", stringResource(R.string.carta), stringResource(R.string.carta_texto)) { leyendo = true }
                    if (leyendo) {
                        AlertDialog(
                            onDismissRequest = { leyendo = false }, text = { Text(carta, Modifier.verticalScroll(rememberScrollState()), style = MaterialTheme.typography.bodyLarge) },
                            confirmButton = { TextButton(onClick = { leyendo = false }) { Text(stringResource(R.string.cerrar)) } },
                        )
                    }
                }
                Fila("documento", stringResource(R.string.licencias), stringResource(R.string.licencias_texto), alTocar = alVerLicencias)
            }
        }
    }
}

private val PLAZOS = listOf(7, 30, 90, 0)

/** La app en miniatura con los colores del tema. */
@Composable
private fun TarjetaTema(nombre: String, c: ColorScheme, elegida: Boolean, alElegir: () -> Unit) {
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
            nombre,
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
