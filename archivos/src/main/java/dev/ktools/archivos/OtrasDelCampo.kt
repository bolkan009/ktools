package dev.ktools.archivos

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.AlertDialog
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.ktools.core.Apariencia
import dev.ktools.core.Tema
import dev.ktools.core.colores

/** Los gestos, con lo que hace cada uno. Los que tienen nombre se pueden ver: al tocarlos, el campo hace una demostración. */
val GESTOS = listOf(
    Triple("abrir", R.string.abrir, R.string.gesto_abrir),
    Triple("mover", R.string.mover, R.string.gesto_mover),
    Triple("copiar", R.string.copiar, R.string.gesto_copiar),
    Triple("elegir", R.string.elegir_varios, R.string.gesto_elegir),
    Triple("comprimir", R.string.comprimir, R.string.gesto_comprimir),
    Triple("extraer", R.string.extraer, R.string.gesto_extraer),
    Triple("renombrar", R.string.renombrar, R.string.gesto_renombrar),
    Triple("compartir", R.string.compartir, R.string.gesto_compartir),
    Triple("cifrar", R.string.cifrar, R.string.gesto_cifrar),
    Triple("crear", R.string.nueva_carpeta, R.string.gesto_crear),
    Triple("tirar", R.string.tirar, R.string.gesto_tirar),
    Triple("bolsillo", R.string.bolsillo, R.string.gesto_bolsillo),
    Triple("deshacer", R.string.deshacer, R.string.gesto_deshacer),
    Triple("comparar", R.string.comparar, R.string.gesto_comparar),
    Triple("fijar", R.string.fijar, R.string.gesto_fijar),
    Triple("marea", R.string.por_dia, R.string.gesto_marea),
    Triple("pc", R.string.enviar_pc, R.string.gesto_pc),
    Triple("papelera", R.string.papelera, R.string.gesto_papelera),
)
private val SE_VEN = setOf("mover", "copiar", "elegir", "comprimir", "extraer", "compartir", "cifrar", "crear", "tirar", "bolsillo", "deshacer", "comparar", "fijar")

@Composable
fun PantallaGestos(alVer: (String) -> Unit, alCerrar: () -> Unit) {
    val tema = LocalCampo.current
    BackHandler(onBack = alCerrar)
    Column(Modifier.fillMaxSize().background(Color(tema.fondo)).statusBarsPadding()) {
        Row(Modifier.padding(start = 8.dp, end = 20.dp, top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            BotonPuntos("equis", R.string.cerrar, alTocar = alCerrar)
            TituloCampo(stringResource(R.string.gestos), Modifier.padding(start = 6.dp))
        }
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).navigationBarsPadding().padding(horizontal = 20.dp, vertical = 10.dp)) {
            GESTOS.forEach { (id, titulo, texto) ->
                val seVe = id in SE_VEN
                Row(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).clickable(enabled = seVe) { alVer(id) }.padding(vertical = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(stringResource(titulo), color = Color(tema.tinta), fontSize = 16.sp, fontWeight = FontWeight.Medium)
                        Text(stringResource(texto), color = Color(tema.media), fontSize = 15.sp)
                    }
                    if (seVe) Dibujo("abrir", Modifier.size(18.dp))
                }
            }
        }
    }
}

/** El aspecto del campo: temas y forma de la papelera. Se abre con el lápiz. */
@Composable
fun PantallaAspecto(vm: ArchivosViewModel, apariencia: Apariencia, paquete: PaqueteLeido?, alCerrar: () -> Unit) {
    val tema = LocalCampo.current
    BackHandler(onBack = alCerrar)
    Column(Modifier.fillMaxSize().background(Color(tema.fondo)).statusBarsPadding()) {
        Row(Modifier.padding(start = 8.dp, end = 20.dp, top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            BotonPuntos("equis", R.string.cerrar, alTocar = alCerrar)
            TituloCampo(stringResource(R.string.aspecto), Modifier.padding(start = 6.dp))
        }
        Column(
            Modifier.weight(1f).verticalScroll(rememberScrollState()).navigationBarsPadding().padding(horizontal = 20.dp, vertical = 14.dp), verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Text(stringResource(R.string.tema), color = Color(tema.tinta), fontSize = 17.sp, fontWeight = FontWeight.Medium)
            TemasDelPaquete(vm, paquete, alCerrar)
            val contexto = LocalContext.current
            val oscura = apariencia.esOscura()
            Tema.disponibles.chunked(2).forEach { par ->
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    par.forEach { t ->
                        val c = remember(t, oscura, apariencia.negroPuro) { colores(contexto, t, oscura, apariencia.negroPuro) }
                        TarjetaCampo(stringResource(t.nombre), c.background.toArgb(), c.onBackground.toArgb(), c.secondary.toArgb(), c.onSurfaceVariant.toArgb(), vm.ajustes.temaPaquete == null && apariencia.tema == t, Modifier.weight(1f)) {
                            vm.ajustes.usarTemaPaquete(null)
                            apariencia.elegir(t)
                            alCerrar()
                        }
                    }
                    if (par.size == 1) Box(Modifier.weight(1f))
                }
            }
            Text(stringResource(R.string.papelera), Modifier.padding(top = 8.dp), color = Color(tema.tinta), fontSize = 17.sp, fontWeight = FontWeight.Medium)
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Boton(R.string.muro, Modifier.weight(1f), fuerte = !vm.ajustes.agujero, alto = 48.dp) { vm.ajustes.usarAgujero(false) }
                Boton(R.string.agujero, Modifier.weight(1f), fuerte = vm.ajustes.agujero, alto = 48.dp) { vm.ajustes.usarAgujero(true) }
            }
        }
    }
}

@Composable
private fun TemasDelPaquete(vm: ArchivosViewModel, paquete: PaqueteLeido?, alElegir: () -> Unit) = paquete?.temas.orEmpty().chunked(2).forEach { par ->
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        par.forEach { t ->
            TarjetaCampo(t.nombre, t.fondo, t.muestra[0], t.muestra[2], t.muestra[1], vm.ajustes.temaPaquete == t.id, Modifier.weight(1f)) { vm.ajustes.usarTemaPaquete(t.id); alElegir() }
        }
        if (par.size == 1) Box(Modifier.weight(1f))
    }
}

/** Un trozo de campo con los tres colores del tema. */
@Composable
private fun TarjetaCampo(nombre: String, fondo: Int, a: Int, b: Int, c: Int, elegida: Boolean, modifier: Modifier, alElegir: () -> Unit) {
    val tema = LocalCampo.current
    Row(
        modifier.height(64.dp).clip(RoundedCornerShape(20.dp)).background(Color(fondo)).marco("ancho", 20.dp).selectable(elegida, role = Role.RadioButton, onClick = alElegir).padding(horizontal = 14.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
            listOf(listOf(a, b, c), listOf(b, a, c), listOf(a, c, b)).forEach { f -> Row(horizontalArrangement = Arrangement.spacedBy(3.dp)) { f.forEach { Box(Modifier.size(7.dp).clip(CircleShape).background(Color(it))) } } }
        }
        Text(nombre, Modifier.weight(1f), color = Color(a), fontSize = 14.sp, maxLines = 1)
        if (elegida) Box(Modifier.size(9.dp).clip(CircleShape).background(Color(if (b == fondo) tema.ac(0f) else b)))
    }
}

/** El resultado de hacer chocar dos archivos. Si son iguales, ofrece fundirlos. */
@Composable
fun DialogoCotejo(vm: ArchivosViewModel, c: Cotejo) {
    val contexto = LocalContext.current
    fun cerrar() { vm.cotejo = null }
    // Se queda el más antiguo, que suele ser el original.
    val (queda, sobra) = if (c.a.fecha <= c.b.fecha && c.a.ruta != c.b.ruta) c.a to c.b else c.b to c.a
    AlertDialog(
        onDismissRequest = ::cerrar,
        title = { Text(stringResource(if (c.iguales) R.string.son_iguales else R.string.son_distintos)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                if (c.iguales) Text(stringResource(R.string.fundir_texto, queda.nombre, sobra.nombre))
                else {
                    listOf(c.a, c.b).forEach { e ->
                        Column {
                            Text(e.nombre, color = MaterialTheme.colorScheme.onSurface, style = MaterialTheme.typography.bodyLarge)
                            Text(tamanoTexto(contexto, e.tamano) + " · " + fechaTexto(contexto, e.fecha))
                        }
                    }
                    val mayor = if (c.a.tamano >= c.b.tamano) c.a else c.b
                    val nuevo = if (c.a.fecha >= c.b.fecha) c.a else c.b
                    if (c.a.tamano != c.b.tamano) Text(stringResource(R.string.pesa_mas, mayor.nombre, tamanoTexto(contexto, kotlin.math.abs(c.a.tamano - c.b.tamano))))
                    else Text(stringResource(R.string.mismo_peso))
                    if (c.a.fecha != c.b.fecha) Text(stringResource(R.string.mas_nuevo, nuevo.nombre))
                }
            }
        },
        confirmButton = {
            if (c.iguales) TextButton(onClick = { cerrar(); vm.tirar(listOf(sobra.archivo)) }) { Text(stringResource(R.string.fundir), color = MaterialTheme.colorScheme.tertiary) }
        },
        dismissButton = { TextButton(onClick = ::cerrar) { Text(stringResource(if (c.iguales) R.string.conservar else R.string.cerrar)) } },
    )
}
