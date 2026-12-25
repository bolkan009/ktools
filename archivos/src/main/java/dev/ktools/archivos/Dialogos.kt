package dev.ktools.archivos

import android.content.ClipData
import android.content.ClipboardManager
import android.view.Window
import android.view.WindowManager
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import java.io.File
import java.text.DateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun Dialogo(titulo: String, texto: String, aceptar: Int, alCerrar: () -> Unit, alAceptar: () -> Unit) = AlertDialog(
    onDismissRequest = alCerrar,
    title = { Text(titulo) },
    text = { Text(texto) },
    confirmButton = { TextButton(onClick = alAceptar) { Text(stringResource(aceptar), color = MaterialTheme.colorScheme.tertiary) } },
    dismissButton = { TextButton(onClick = alCerrar) { Text(stringResource(R.string.cancelar)) } },
)

@Composable
fun DialogoConflicto(cuantos: Int, alCerrar: () -> Unit, alElegir: (Conflicto) -> Unit) = AlertDialog(
    onDismissRequest = alCerrar,
    title = { Text(pluralStringResource(R.plurals.conflicto, cuantos, cuantos)) },
    text = {
        Column {
            OpcionLarga(R.string.conservar, R.string.conservar_texto) { alElegir(Conflicto.CONSERVAR) }
            OpcionLarga(R.string.reemplazar, R.string.reemplazar_texto) { alElegir(Conflicto.REEMPLAZAR) }
            OpcionLarga(R.string.saltar, R.string.saltar_texto) { alElegir(Conflicto.SALTAR) }
        }
    },
    confirmButton = { TextButton(onClick = alCerrar) { Text(stringResource(R.string.cancelar)) } },
)

@Composable
private fun OpcionLarga(titulo: Int, texto: Int, alTocar: () -> Unit) =
    Column(Modifier.fillMaxWidth().clickable(onClick = alTocar).padding(vertical = 12.dp)) {
        Text(stringResource(titulo), style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurface)
        Text(stringResource(texto), style = MaterialTheme.typography.bodySmall)
    }

@Composable
fun Hojas(vm: ArchivosViewModel, hoja: Hoja, alCerrar: () -> Unit) {
    when (hoja) {
        Hoja.Nueva -> DialogoNombre(vm, R.string.nueva_carpeta, "", R.string.crear, alCerrar) { n, fin -> vm.crear(n, true, fin) }
        Hoja.ArchivoNuevo -> DialogoNombre(vm, R.string.nuevo_archivo, stringResource(R.string.nombre_nuevo), R.string.crear, alCerrar) { n, fin -> vm.crear(n, false, fin) }
        is Hoja.Renombrar -> {
            val lista = hoja.lista
            if (lista.size == 1) {
                DialogoNombre(vm, R.string.renombrar, lista[0].nombre, R.string.renombrar, alCerrar) { n, fin -> vm.renombrar(listOf(lista[0].archivo), listOf(n), fin) }
            } else {
                val nombres = lista.map { it.nombre }
                DialogoNombre(vm, R.string.renombrar_varios, "", R.string.renombrar, alCerrar, ayuda = { base ->
                    if (base.isBlank()) stringResource(R.string.renombrar_ayuda) else Motor.numerar(nombres, base.trim()).let { "${it.first()} … ${it.last()}" }
                }) { n, fin -> vm.renombrar(lista.map { it.archivo }, Motor.numerar(nombres, n), fin) }
            }
        }
        is Hoja.Comprimir -> DialogoComprimir(vm, hoja.lista, alCerrar)
        Hoja.Licencias -> DialogoLicencias(alCerrar)
        is Hoja.NuevaCifrada -> DialogoNuevaCifrada(vm, hoja.padre, alCerrar)
        is Hoja.Sacar -> hoja.s.carpeta.parentFile!!.let { destino ->
            Dialogo(stringResource(R.string.sacar), stringResource(R.string.sacar_texto, destino.path.removePrefix(vm.volumenes[0].raiz).ifEmpty { vm.volumenes[0].nombre }), R.string.sacar, alCerrar) {
                alCerrar()
                vm.sacarCifrados(hoja.s, destino)
            }
        }
        is Hoja.NuevaAjena -> DialogoNombre(vm, R.string.nueva_carpeta, "", R.string.crear, alCerrar) { n, fin -> vm.crearAjena(hoja.s, n, fin) }
        is Hoja.RenombrarAjeno -> DialogoNombre(vm, R.string.renombrar, hoja.d.nombre, R.string.renombrar, alCerrar) { n, fin -> vm.renombrarAjeno(hoja.s, hoja.d, n, fin) }
        is Hoja.Detalles -> DialogoDetalles(vm, hoja.lista, alCerrar)
        is Hoja.Clave -> DialogoClave(vm, hoja, alCerrar)
        is Hoja.AbrirComo -> DialogoAbrirComo(hoja.f, alCerrar)
        is Hoja.Fallos -> AlertDialog(
            onDismissRequest = alCerrar,
            title = { Text(stringResource(R.string.no_se_pudo)) },
            text = {
                Column(Modifier.heightIn(max = 360.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    hoja.lista.take(100).forEach { (nombre, motivo) ->
                        Column {
                            Text(nombre, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurface)
                            Text(vm.explicar(motivo), style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = alCerrar) { Text(stringResource(R.string.cerrar)) } },
        )
    }
}

/** Tocar fuera sin querer no debe borrar lo que se estaba escribiendo. */
private val SIN_CIERRE_ACCIDENTAL = DialogProperties(dismissOnClickOutside = false)

/**
 * Para los diálogos en los que se escribe: el teclado nunca tapa los botones. Sin pedirlo, Android decide solo si encoge la ventana o la desplaza,
 * y al desplazarla los puede tapar. Compose vuelve a dejarlo sin pedir cada vez que redibuja el diálogo, así que se pide otra vez justo después.
 */
@Composable
private fun DialogoConTeclado(
    onDismissRequest: () -> Unit, title: @Composable () -> Unit, text: @Composable () -> Unit,
    confirmButton: @Composable () -> Unit, dismissButton: @Composable () -> Unit,
) {
    val ventana = remember { arrayOfNulls<Window>(1) }
    AlertDialog(
        onDismissRequest = onDismissRequest,
        properties = SIN_CIERRE_ACCIDENTAL,
        title = title,
        text = {
            val suya = (LocalView.current.parent as? DialogWindowProvider)?.window
            SideEffect { ventana[0] = suya; suya.encogerConTeclado() }
            text()
        },
        confirmButton = confirmButton,
        dismissButton = dismissButton,
    )
    SideEffect { ventana[0].encogerConTeclado() } // va después de AlertDialog para que se ejecute después de lo suyo
}

@Suppress("DEPRECATION") // para la ventana de un diálogo no hay otra forma
private fun Window?.encogerConTeclado() { this?.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE) }

/** Pide un nombre y solo se cierra si sirvió. */
@Composable
private fun DialogoNombre(
    vm: ArchivosViewModel, titulo: Int, inicial: String, aceptar: Int, alCerrar: () -> Unit,
    ayuda: (@Composable (String) -> String)? = null, alAceptar: (String, (Motivo?) -> Unit) -> Unit,
) {
    // Deja marcado el nombre sin la extensión, listo para escribir encima.
    var valor by remember {
        val fin = if (inicial.lastIndexOf('.') > 0) inicial.lastIndexOf('.') else inicial.length
        mutableStateOf(TextFieldValue(inicial, TextRange(0, fin)))
    }
    var error by remember { mutableStateOf<Motivo?>(null) }
    var ocupado by remember { mutableStateOf(false) }
    val foco = remember { FocusRequester() }
    LaunchedEffect(Unit) { foco.requestFocus() }
    fun aceptarlo() {
        if (ocupado) return
        ocupado = true
        alAceptar(valor.text.trim()) {
            ocupado = false
            error = it
            if (it == null) alCerrar()
        }
    }
    DialogoConTeclado(
        onDismissRequest = alCerrar,
        title = { Text(stringResource(titulo)) },
        text = {
            OutlinedTextField(
                valor, { valor = it; error = null }, Modifier.fillMaxWidth().focusRequester(foco),
                singleLine = true, isError = error != null, label = { Text(stringResource(R.string.nombre)) },
                supportingText = error?.let { { Text(vm.explicar(it)) } } ?: ayuda?.let { { Text(it(valor.text)) } },
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done), keyboardActions = KeyboardActions(onDone = { aceptarlo() }),
            )
        },
        confirmButton = { TextButton(onClick = ::aceptarlo, enabled = valor.text.isNotBlank()) { Text(stringResource(aceptar), color = MaterialTheme.colorScheme.tertiary) } },
        dismissButton = { TextButton(onClick = alCerrar) { Text(stringResource(R.string.cancelar)) } },
    )
}

@Composable
private fun DialogoComprimir(vm: ArchivosViewModel, lista: List<Entrada>, alCerrar: () -> Unit) {
    var nombre by remember {
        val base = lista.first().let { if (it.esCarpeta) it.nombre else File(it.ruta).nameWithoutExtension }.ifEmpty { "archivos" }
        mutableStateOf(TextFieldValue("$base.zip", TextRange(0, base.length)))
    }
    var clave by remember { mutableStateOf("") }
    var otra by remember { mutableStateOf("") }
    val foco = remember { FocusRequester() }
    LaunchedEffect(Unit) { foco.requestFocus() }
    val malo = nombre.text.isNotBlank() && !Motor.nombreValido(nombre.text.trim())
    DialogoConTeclado(
        onDismissRequest = alCerrar,
        title = { Text(stringResource(R.string.comprimir)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(
                    nombre, { nombre = it }, Modifier.fillMaxWidth().focusRequester(foco), singleLine = true, isError = malo, label = { Text(stringResource(R.string.nombre)) },
                    supportingText = if (malo) ({ Text(vm.explicar(Motivo.NOMBRE)) }) else null,
                )
                val opciones = KeyboardOptions(keyboardType = KeyboardType.Password, autoCorrectEnabled = false)
                OutlinedTextField(
                    clave, { clave = it }, Modifier.fillMaxWidth(), singleLine = true, label = { Text(stringResource(R.string.contrasena_opcional)) },
                    visualTransformation = PasswordVisualTransformation(), keyboardOptions = opciones,
                )
                if (clave.isNotEmpty()) {
                    OutlinedTextField(
                        otra, { otra = it }, Modifier.fillMaxWidth(), singleLine = true, label = { Text(stringResource(R.string.contrasena_otra)) },
                        visualTransformation = PasswordVisualTransformation(), keyboardOptions = opciones, isError = otra.isNotEmpty() && otra != clave,
                    )
                    Text(stringResource(R.string.zip_clave_texto), style = MaterialTheme.typography.bodySmall)
                }
            }
        },
        confirmButton = {
            TextButton(enabled = nombre.text.isNotBlank() && !malo && (clave.isEmpty() || clave == otra), onClick = {
                alCerrar()
                vm.comprimir(lista.map { it.archivo }, nombre.text.trim(), clave.takeIf { it.isNotEmpty() }?.toCharArray())
            }) { Text(stringResource(R.string.comprimir), color = MaterialTheme.colorScheme.tertiary) }
        },
        dismissButton = { TextButton(onClick = alCerrar) { Text(stringResource(R.string.cancelar)) } },
    )
}

/** Solo se cierra con una contraseña que ya se comprobó. */
@Composable
fun DialogoClaveZip(vm: ArchivosViewModel, f: File, alCerrar: () -> Unit, alAbrir: (CharArray) -> Unit) {
    val alcance = rememberCoroutineScope()
    var clave by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<Motivo?>(null) }
    var ocupado by remember { mutableStateOf(false) }
    val foco = remember { FocusRequester() }
    LaunchedEffect(Unit) { foco.requestFocus() }
    fun probar() {
        if (ocupado || clave.isEmpty()) return
        ocupado = true
        val c = clave.toCharArray()
        alcance.launch {
            val r = withContext(Dispatchers.IO) { runCatching { Zips.claveSirve(f, c) } }
            ocupado = false
            if (r.getOrNull() == true) alAbrir(c) else error = r.exceptionOrNull()?.let(Motor::motivo) ?: Motivo.CONTRASENA
        }
    }
    DialogoConTeclado(
        onDismissRequest = alCerrar,
        title = { Text(f.name) },
        text = {
            OutlinedTextField(
                clave, { clave = it; error = null }, Modifier.fillMaxWidth().focusRequester(foco), singleLine = true, label = { Text(stringResource(R.string.contrasena)) },
                visualTransformation = PasswordVisualTransformation(), isError = error != null, supportingText = error?.let { { Text(vm.explicar(it)) } },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, autoCorrectEnabled = false, imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { probar() }),
            )
        },
        confirmButton = { TextButton(enabled = clave.isNotEmpty() && !ocupado, onClick = ::probar) { Text(stringResource(R.string.abrir), color = MaterialTheme.colorScheme.tertiary) } },
        dismissButton = { TextButton(onClick = alCerrar) { Text(stringResource(R.string.cancelar)) } },
    )
}

@Composable
private fun DialogoLicencias(alCerrar: () -> Unit) {
    val contexto = LocalContext.current
    val texto = remember { contexto.resources.openRawResource(R.raw.licencias).bufferedReader().use { it.readText() } }
    AlertDialog(
        onDismissRequest = alCerrar,
        title = { Text(stringResource(R.string.licencias)) },
        text = { Text(texto, Modifier.verticalScroll(rememberScrollState()), style = MaterialTheme.typography.bodySmall) },
        confirmButton = { TextButton(onClick = alCerrar) { Text(stringResource(R.string.cerrar)) } },
    )
}

@Composable
private fun DialogoClave(vm: ArchivosViewModel, h: Hoja.Clave, alCerrar: () -> Unit) {
    var clave by remember { mutableStateOf("") }
    var otra by remember { mutableStateOf("") }
    val corta = h.cifrar && clave.length < 8
    val sirve = clave.isNotEmpty() && !corta && (!h.cifrar || clave == otra)
    DialogoConTeclado(
        onDismissRequest = alCerrar,
        title = { Text(stringResource(if (h.cifrar) R.string.cifrar else R.string.descifrar)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(stringResource(if (h.cifrar) R.string.cifrar_texto else R.string.descifrar_texto, h.f.name))
                val opciones = KeyboardOptions(keyboardType = KeyboardType.Password, autoCorrectEnabled = false)
                OutlinedTextField(
                    clave, { clave = it }, Modifier.fillMaxWidth(), singleLine = true, label = { Text(stringResource(R.string.contrasena)) },
                    visualTransformation = PasswordVisualTransformation(), keyboardOptions = opciones,
                    supportingText = if (h.cifrar) ({ Text(stringResource(R.string.contrasena_minimo)) }) else null,
                )
                if (h.cifrar) {
                    OutlinedTextField(
                        otra, { otra = it }, Modifier.fillMaxWidth(), singleLine = true, label = { Text(stringResource(R.string.contrasena_otra)) },
                        visualTransformation = PasswordVisualTransformation(), keyboardOptions = opciones, isError = otra.isNotEmpty() && otra != clave,
                    )
                }
            }
        },
        confirmButton = {
            TextButton(enabled = sirve, onClick = {
                alCerrar()
                if (h.cifrar) vm.cifrar(h.f, clave.toCharArray()) else vm.descifrar(h.f, clave.toCharArray())
            }) { Text(stringResource(if (h.cifrar) R.string.cifrar else R.string.descifrar), color = MaterialTheme.colorScheme.tertiary) }
        },
        dismissButton = { TextButton(onClick = alCerrar) { Text(stringResource(R.string.cancelar)) } },
    )
}

@Composable
private fun DialogoNuevaCifrada(vm: ArchivosViewModel, padre: File, alCerrar: () -> Unit) {
    val propuesto = stringResource(R.string.nombre_cifrada)
    var nombre by remember { mutableStateOf(propuesto) }
    var clave by remember { mutableStateOf("") }
    var otra by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<Motivo?>(null) }
    var ocupado by remember { mutableStateOf(false) }
    DialogoConTeclado(
        onDismissRequest = { if (!ocupado) alCerrar() },
        title = { Text(stringResource(R.string.nueva_cifrada)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(stringResource(R.string.nueva_cifrada_texto))
                val opciones = KeyboardOptions(keyboardType = KeyboardType.Password, autoCorrectEnabled = false)
                OutlinedTextField(
                    nombre, { nombre = it; error = null }, Modifier.fillMaxWidth(), singleLine = true, label = { Text(stringResource(R.string.nombre)) },
                    isError = error != null, supportingText = error?.let { { Text(vm.explicar(it)) } },
                )
                OutlinedTextField(
                    clave, { clave = it }, Modifier.fillMaxWidth(), singleLine = true, label = { Text(stringResource(R.string.contrasena)) },
                    visualTransformation = PasswordVisualTransformation(), keyboardOptions = opciones,
                    supportingText = { Text(stringResource(R.string.contrasena_minimo)) },
                )
                OutlinedTextField(
                    otra, { otra = it }, Modifier.fillMaxWidth(), singleLine = true, label = { Text(stringResource(R.string.contrasena_otra)) },
                    visualTransformation = PasswordVisualTransformation(), keyboardOptions = opciones, isError = otra.isNotEmpty() && otra != clave,
                )
            }
        },
        confirmButton = {
            TextButton(enabled = !ocupado && nombre.isNotBlank() && clave.length >= 8 && clave == otra, onClick = {
                ocupado = true
                vm.crearCifrada(padre, nombre.trim(), clave.toCharArray()) {
                    ocupado = false
                    error = it
                    if (it == null) alCerrar()
                }
            }) { Text(stringResource(R.string.crear), color = MaterialTheme.colorScheme.tertiary) }
        },
        dismissButton = { TextButton(enabled = !ocupado, onClick = alCerrar) { Text(stringResource(R.string.cancelar)) } },
    )
}

@Composable
private fun DialogoAbrirComo(f: File, alCerrar: () -> Unit) {
    val contexto = LocalContext.current
    AlertDialog(
        onDismissRequest = alCerrar,
        title = { Text(stringResource(R.string.abrir_como)) },
        text = {
            Column {
                listOf(R.string.como_texto to "text/plain", R.string.imagenes to "image/*", R.string.audio to "audio/*", R.string.videos to "video/*", R.string.otros to "*/*").forEach { (t, mime) ->
                    Text(
                        stringResource(t),
                        Modifier.fillMaxWidth().clickable { alCerrar(); Abrir.con(contexto, f, mime, elegir = true) }.padding(vertical = 14.dp),
                        style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurface,
                    )
                }
            }
        },
        confirmButton = { TextButton(onClick = alCerrar) { Text(stringResource(R.string.cancelar)) } },
    )
}

/** Lo que la foto o el video revela. */
private class Oculto(val camara: String?, val tomada: String?, val lugar: String?, val ubicacion: Fotos.Ubicacion, val movimiento: Boolean)

private fun leerOculto(f: File): Oculto {
    val d = Fotos.datos(f)
    val lugar = d?.lugar?.let { String.format(Locale.ROOT, "%.5f, %.5f", it[0], it[1]) } ?: if (Tipo.de(f.name) == Tipo.VIDEO) lugarDeVideo(f) else null
    return Oculto(
        listOfNotNull(d?.marca, d?.modelo).joinToString(" ").ifBlank { null }, d?.fecha, lugar,
        if (lugar != null) Fotos.Ubicacion.CON else Fotos.revisar(f), d?.movimiento == true,
    )
}

private class Cuenta(val archivos: Int, val bytes: Long)

@Composable
private fun DialogoDetalles(vm: ArchivosViewModel, lista: List<Entrada>, alCerrar: () -> Unit) {
    val contexto = LocalContext.current
    val alcance = rememberCoroutineScope()
    val una = lista.singleOrNull()
    val cuenta by produceState<Cuenta?>(null, lista) {
        value = withContext(Dispatchers.IO) {
            var n = 0
            var bytes = 0L
            lista.forEach { e -> Motor.recorrer(e.archivo) { _, a -> ensureActive(); n++; bytes += a.size() } }
            Cuenta(n, bytes)
        }
    }
    val oculto by produceState<Oculto?>(null, una) {
        if (una != null && (una.tipo == Tipo.IMAGEN || una.tipo == Tipo.VIDEO)) value = withContext(Dispatchers.IO) { leerOculto(una.archivo) }
    }
    var huella by remember { mutableStateOf<String?>(null) }
    AlertDialog(
        onDismissRequest = alCerrar,
        title = { Text(una?.nombre ?: contarElementos(lista.size)) },
        text = {
            SelectionContainer {
                Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    val c = cuenta
                    Dato(R.string.tamano, if (c == null) "…" else "${tamanoTexto(contexto, c.bytes)} (${"%,d".format(c.bytes)} B)")
                    if (una?.esCarpeta != false) Dato(R.string.archivos, c?.let { "%,d".format(it.archivos) } ?: "…")
                    if (una != null) {
                        Dato(R.string.fecha, DateFormat.getDateTimeInstance(DateFormat.LONG, DateFormat.SHORT).format(Date(una.fecha)))
                        if (!una.esCarpeta) Dato(R.string.tipo, Abrir.mime(una.nombre))
                        Dato(R.string.ruta, una.ruta)
                        oculto?.let { o ->
                            o.camara?.let { Dato(R.string.camara, it) }
                            o.tomada?.let { Dato(R.string.tomada, it) }
                            Dato(
                                R.string.ubicacion,
                                o.lugar ?: stringResource(
                                    when (o.ubicacion) {
                                        Fotos.Ubicacion.SIN -> R.string.ubicacion_no
                                        Fotos.Ubicacion.CON -> R.string.ubicacion_si
                                        Fotos.Ubicacion.NO_SE -> R.string.ubicacion_no_se
                                    },
                                ),
                            )
                            if (o.movimiento) Text(stringResource(R.string.en_movimiento), style = MaterialTheme.typography.bodySmall)
                        }
                        huella?.let { Dato(R.string.huella, it) }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = alCerrar) { Text(stringResource(R.string.cerrar)) } },
        dismissButton = {
            if (una != null) {
                Row {
                    if (!una.esCarpeta && huella == null) {
                        TextButton(onClick = {
                            huella = "…"
                            alcance.launch {
                                huella = withContext(Dispatchers.IO) {
                                    try {
                                        Motor.huella(una.archivo) { _, _ -> ensureActive() }.joinToString("") { "%02x".format(it) }
                                    } catch (e: java.io.IOException) {
                                        vm.explicar(Motor.motivo(e))
                                    }
                                }
                            }
                        }) { Text("SHA-256") }
                    }
                    TextButton(onClick = {
                        contexto.getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText(null, una.ruta))
                        vm.aviso = Aviso(contexto.getString(R.string.ruta_copiada))
                        alCerrar()
                    }) { Text(stringResource(R.string.copiar_ruta)) }
                }
            }
        },
    )
}

@Composable
private fun Dato(nombre: Int, valor: String) = Column {
    Text(stringResource(nombre), style = MaterialTheme.typography.labelMedium)
    Text(valor, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurface)
}
