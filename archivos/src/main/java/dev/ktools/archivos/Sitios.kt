package dev.ktools.archivos

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.LockOpen
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import java.io.File

/** Un lugar que no se recorre como las carpetas del teléfono. Se ve en lugar de la sección actual. */
sealed class Sitio {
    /** Rutas o identificadores de lo elegido. */
    var seleccion by mutableStateOf<Set<String>>(emptySet())
}

class SitioCifrado(val carpeta: File) : Sitio() {
    var boveda by mutableStateOf<Boveda?>(null)
    var abriendo by mutableStateOf(false)
    var error by mutableStateOf<Motivo?>(null)
    var todos by mutableStateOf<List<Boveda.Guardado>>(emptyList())
    var prefijo by mutableStateOf("")
    val visibles get() = Boveda.dentro(todos, prefijo)
    val elegidos get() = visibles.filter { it.ruta in seleccion }
}

class SitioAjeno(raiz: Documento) : Sitio() {
    /** El camino hasta la carpeta que se ve. */
    val pila = mutableStateListOf(raiz)
    var hijos by mutableStateOf<List<Documento>?>(null)
    var error by mutableStateOf<Motivo?>(null)

    /** El error con las palabras de la otra app, si las dio. */
    var explicacion by mutableStateOf<String?>(null)
    val actual get() = pila.last()
    val elegidos get() = hijos.orEmpty().filter { it.id in seleccion }
}

/** Una carpeta de otra app, tal como se enseña en Inicio. */
class Ubicacion(val arbol: Uri, val nombre: String, val app: String)

@Composable
fun PantallaCifrada(vm: ArchivosViewModel, s: SitioCifrado, alPedir: (Hoja) -> Unit) {
    if (s.boveda == null) return Puerta(vm, s)
    val contexto = LocalContext.current
    val visibles = remember(s.todos, s.prefijo) { s.visibles }
    Column(Modifier.fillMaxSize()) {
        CabeceraSitio(vm, s, s.prefijo.trimEnd('/').substringAfterLast('/').ifEmpty { s.carpeta.name }, { s.seleccion = visibles.mapTo(HashSet()) { it.ruta } }) {
            BotonIcono(Icons.Filled.Lock, R.string.cerrar_cifrada) { vm.cerrarCifrada() }
        }
        if (visibles.isEmpty()) {
            Vacio("cifrado", stringResource(R.string.cifrada_vacia))
        } else {
            LazyColumn(Modifier.fillMaxSize()) {
                items(visibles, key = { it.ruta }) { e ->
                    val g = e.guardado
                    val dentro = if (g == null) remember(s.todos, e) { Boveda.dentro(s.todos, e.ruta).size } else 0
                    FilaSitio(
                        s, e.ruta, if (e.esCarpeta) "carpeta" else dibujo(Tipo.de(e.nombre)), e.nombre,
                        if (g == null) contarElementos(dentro) else tamanoTexto(contexto, g.tamano) + " · " + fechaTexto(contexto, g.fecha),
                        g?.miniatura,
                    ) { if (g == null) s.prefijo = e.ruta else if (!vm.verCifrado(contexto, e)) alPedir(Hoja.Fallos(listOf(e.nombre to Motivo.OTRO))) }
                }
            }
        }
    }
}

/** Pide la contraseña. */
@Composable
private fun Puerta(vm: ArchivosViewModel, s: SitioCifrado) {
    var clave by remember(s) { mutableStateOf("") }
    fun abrir() {
        if (clave.isEmpty() || s.abriendo) return
        vm.abrirCifrada(s, clave.toCharArray())
        clave = ""
    }
    Column(Modifier.fillMaxSize()) {
        Cabecera(s.carpeta.name, izquierda = { BotonIcono(Icons.AutoMirrored.Filled.ArrowBack, R.string.atras) { vm.atras() } })
        Column(
            Modifier.fillMaxSize().padding(horizontal = 28.dp, vertical = 20.dp), verticalArrangement = Arrangement.spacedBy(18.dp), horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            DibujoPuntos("cifrado", Modifier.size(64.dp))
            Text(stringResource(R.string.cifrada_pide), color = MaterialTheme.colorScheme.onSurfaceVariant)
            // Si se desactivara al abrir, el foco saltaría a "Atrás" y el mismo Enter de un teclado físico lo pulsaría.
            OutlinedTextField(
                clave, { clave = it; s.error = null }, Modifier.fillMaxWidth(), readOnly = s.abriendo, singleLine = true, isError = s.error != null,
                label = { Text(stringResource(R.string.contrasena)) }, visualTransformation = PasswordVisualTransformation(),
                supportingText = s.error?.let { { Text(vm.explicar(it)) } },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, autoCorrectEnabled = false, imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { abrir() }),
            )
            Button(onClick = ::abrir, enabled = clave.isNotEmpty() && !s.abriendo) { Text(stringResource(R.string.abrir)) }
            if (s.abriendo) Avanzando()
        }
    }
}

@Composable
fun PantallaAjena(vm: ArchivosViewModel, s: SitioAjeno, alPedir: (Hoja) -> Unit) {
    val contexto = LocalContext.current
    val hijos = s.hijos
    Column(Modifier.fillMaxSize()) {
        CabeceraSitio(vm, s, s.actual.nombre, { s.seleccion = hijos.orEmpty().mapTo(HashSet()) { it.id } }) {
            if (s.actual.aceptaNuevos) BotonIcono(Icons.Filled.Add, R.string.nueva_carpeta) { alPedir(Hoja.NuevaAjena(s)) }
            MenuMas {
                Opcion(R.string.actualizar) { vm.leerAjeno(s) }
                if (!Privado.es(s.actual.arbol)) Opcion(R.string.quitar_ubicacion) { vm.quitarUbicacion(s.pila.first().arbol) }
            }
        }
        val error = s.error
        when {
            error != null -> Vacio("vacia", s.explicacion ?: stringResource(vm.noResponde(s.actual.arbol)))
            hijos == null -> Column(Modifier.padding(20.dp)) { Avanzando() }
            hijos.isEmpty() -> Vacio("vacia", stringResource(R.string.carpeta_vacia))
            else -> LazyColumn(Modifier.fillMaxSize()) {
                items(hijos, key = { it.id }) { d ->
                    val partes = listOfNotNull(
                        if (d.esCarpeta) stringResource(R.string.carpeta) else if (d.tamano >= 0) tamanoTexto(contexto, d.tamano) else null,
                        if (d.fecha > 0) fechaTexto(contexto, d.fecha) else null,
                    )
                    FilaSitio(s, d.id, if (d.esCarpeta) "carpeta" else dibujo(Tipo.de(d.nombre)), d.nombre, partes.joinToString(" · "), null) {
                        if (d.esCarpeta) vm.entrarAjeno(s, d) else if (!Abrir.documento(contexto, d.uri, d.mime)) alPedir(Hoja.Fallos(listOf(d.nombre to Motivo.OTRO)))
                    }
                }
            }
        }
    }
}

@Composable
private fun CabeceraSitio(vm: ArchivosViewModel, s: Sitio, titulo: String, alElegirTodo: () -> Unit, derecha: @Composable () -> Unit) {
    if (s.seleccion.isEmpty()) {
        Cabecera(titulo, izquierda = { BotonIcono(Icons.AutoMirrored.Filled.ArrowBack, R.string.atras) { vm.atras() } }, derecha = derecha)
    } else {
        Cabecera(s.seleccion.size.toString(), izquierda = { BotonIcono(Icons.Filled.Close, R.string.cerrar) { s.seleccion = emptySet() } }) {
            MenuMas { Opcion(R.string.elegir_todo, alTocar = alElegirTodo) }
        }
    }
}

@Composable
private fun Avanzando() =
    LinearProgressIndicator(Modifier.fillMaxWidth(), color = MaterialTheme.colorScheme.secondary, trackColor = MaterialTheme.colorScheme.outlineVariant)

@Composable
private fun Vacio(cual: String, texto: String) = Column(
    Modifier.fillMaxSize().padding(28.dp),
    verticalArrangement = Arrangement.spacedBy(18.dp, Alignment.CenterVertically), horizontalAlignment = Alignment.CenterHorizontally,
) {
    DibujoPuntos(cual, Modifier.size(64.dp), MaterialTheme.colorScheme.outline)
    Text(texto, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun FilaSitio(s: Sitio, clave: String, cual: String, nombre: String, detalle: String, miniatura: ByteArray?, alAbrir: () -> Unit) {
    val foco = LocalFocusManager.current
    val vibrar = LocalHapticFeedback.current
    val elegida = clave in s.seleccion
    fun alternar() { s.seleccion = if (elegida) s.seleccion - clave else s.seleccion + clave }
    val mapa = remember(miniatura) {
        miniatura?.takeIf { it.isNotEmpty() }?.let { android.graphics.BitmapFactory.decodeByteArray(it, 0, it.size) }?.asImageBitmap()
    }
    Row(
        Modifier.combinedClickable(onLongClick = { vibrar.performHapticFeedback(HapticFeedbackType.LongPress); alternar() }) {
            foco.clearFocus()
            if (s.seleccion.isEmpty()) alAbrir() else alternar()
        }.semantics { selected = elegida }.fillMaxWidth().padding(horizontal = if (clasico) 0.dp else 8.dp).clip(RoundedCornerShape(if (clasico) 0.dp else 20.dp))
            .background(if (elegida) MaterialTheme.colorScheme.surfaceVariant else Color.Transparent)
            .heightIn(min = 64.dp).padding(horizontal = if (clasico) 20.dp else 12.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically,
    ) {
        Box {
            if (mapa != null) Image(mapa, null, Modifier.size(46.dp).clip(RoundedCornerShape(14.dp)), contentScale = ContentScale.Crop)
            else Baldosa(cual, 46.dp)
            MarcaElegida(elegida)
        }
        Column(Modifier.weight(1f)) {
            Text(nombre, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(detalle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

/** Las acciones de la barra de abajo cuando hay algo elegido. */
@Composable
fun BarraSitio(vm: ArchivosViewModel, s: Sitio, alPedir: (Hoja) -> Unit) {
    var confirmar by remember(s) { mutableStateOf<Pair<Int, () -> Unit>?>(null) }
    BarraInferior {
        when (s) {
            is SitioCifrado -> {
                AccionBarra(R.string.sacar, Icons.Outlined.LockOpen) { alPedir(Hoja.Sacar(s)) }
                AccionBarra(R.string.borrar, Icons.Outlined.Delete) { s.elegidos.let { l -> confirmar = l.size to { vm.borrarCifrados(s, l) } } }
            }
            is SitioAjeno -> {
                AccionBarra(R.string.copiar, Icons.Outlined.ContentCopy) { vm.tomarAjenos(s) }
                AccionBarra(R.string.renombrar, Icons.Outlined.Edit, s.elegidos.singleOrNull()?.seRenombra == true) { s.elegidos.singleOrNull()?.let { alPedir(Hoja.RenombrarAjeno(s, it)) } }
                AccionBarra(R.string.borrar, Icons.Outlined.Delete, s.elegidos.all { it.seBorra }) { s.elegidos.let { l -> confirmar = l.size to { vm.borrarAjenos(l) } } }
            }
        }
    }
    confirmar?.let { (n, accion) ->
        Dialogo(stringResource(R.string.borrar_siempre), pluralStringResource(R.plurals.borrar_aviso, n, n), R.string.borrar, { confirmar = null }) {
            confirmar = null
            accion()
        }
    }
}

/** Carpetas cifradas y ubicaciones de otras apps, en Inicio. */
fun LazyListScope.sitiosEnInicio(vm: ArchivosViewModel, cifradas: List<File>, alAgregar: () -> Unit, alConectar: () -> Unit, alTraer: () -> Unit, alPedir: (Hoja) -> Unit) {
    item { Etiqueta(R.string.cifradas, Modifier.padding(top = 10.dp)) }
    items(cifradas, key = { "c" + it.path }) { f ->
        Fila("cifrado", f.name, f.parent.orEmpty().removePrefix(vm.volumenes[0].raiz).ifEmpty { "/" }) { vm.entrarCifrada(f) }
    }
    if (cifradas.isEmpty()) {
        item { Fila("cifrado", stringResource(R.string.nueva_cifrada), stringResource(R.string.nueva_cifrada_detalle)) { alPedir(Hoja.NuevaCifrada(File(vm.volumenes[0].raiz))) } }
    }
    item { Etiqueta(R.string.ubicaciones, Modifier.padding(top = 10.dp)) }
    items(vm.ubicaciones, key = { "u" + it.arbol }) { u -> Fila("ubicacion", u.nombre, u.app) { vm.entrarUbicacion(u) } }
    if (vm.ajustes.privado && Privado.hayFalta) {
        items(Privado.RAICES, key = { "p$it" }) { r ->
            val contexto = LocalContext.current
            val listo = Privado.estado == Privado.Estado.LISTO
            Fila("ubicacion", r, if (listo) "Shizuku" else stringResource(vm.estadoPrivado())) { if (listo) vm.entrarPrivado(r) else Privado.avanzar(contexto) }
        }
    }
    item { Fila("red", stringResource(R.string.pc_o_nas), stringResource(R.string.pc_o_nas_detalle), alTocar = alConectar) }
    item { Fila("agregar", stringResource(R.string.agregar_ubicacion), stringResource(R.string.agregar_ubicacion_detalle), alTocar = alAgregar) }
    item { Fila("descargas", stringResource(R.string.traer), stringResource(R.string.traer_detalle), alTocar = alTraer) }
}

/** Android 10 y anteriores esconden la memoria interna y las tarjetas en el selector si no se pide verlas. */
private class ElegirCarpeta : ActivityResultContracts.OpenDocumentTree() {
    override fun createIntent(context: Context, input: Uri?): Intent = super.createIntent(context, input).putExtra("android.content.extra.SHOW_ADVANCED", true)
}

/** Abre el selector de carpetas de Android. */
@Composable
fun recordarAgregarUbicacion(vm: ArchivosViewModel): () -> Unit {
    val selector = rememberLauncherForActivityResult(ElegirCarpeta()) { if (it != null) vm.agregarUbicacion(it) }
    return { runCatching { selector.launch(null) }.onFailure { vm.avisar(Motivo.OTRO) } }
}

/** Elige un PC o NAS en Alkoba Red, que es quien se conecta. Si no está activada, ofrece activarla. */
@Composable
fun recordarConectar(vm: ArchivosViewModel): () -> Unit {
    val contexto = LocalContext.current
    var falta by remember { mutableStateOf(false) }
    val selector = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { r -> r.data?.data?.let(vm::agregarUbicacion) }
    val alcance = rememberCoroutineScope()
    fun elegir() { runCatching { selector.launch(Extension.para(contexto, "ELEGIR")) }.onFailure { vm.avisar(Motivo.OTRO) } }
    if (falta) {
        AlertDialog(
            onDismissRequest = { falta = false }, title = { Text(stringResource(R.string.pc_o_nas)) }, text = { Text(stringResource(R.string.red_falta)) },
            confirmButton = { TextButton(onClick = { falta = false; activarRed(contexto, alcance, vm, ::elegir) }) { Text(stringResource(R.string.activar)) } },
            dismissButton = { TextButton(onClick = { falta = false }) { Text(stringResource(R.string.cancelar)) } },
        )
    }
    return {
        Extension.revisar(contexto)
        if (Extension.activa) elegir() else falta = true
    }
}

/** Abre el selector de archivos de Android, para las nubes que solo dejan elegir archivos sueltos. */
@Composable
fun recordarTraer(vm: ArchivosViewModel): () -> Unit {
    val selector = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { if (it.isNotEmpty()) vm.recibir(it.take(500)) }
    return { runCatching { selector.launch(arrayOf("*/*")) }.onFailure { vm.avisar(Motivo.OTRO) } }
}
