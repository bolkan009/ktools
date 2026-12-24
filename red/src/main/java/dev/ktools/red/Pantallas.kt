package dev.ktools.red

import android.app.Activity
import android.view.WindowManager
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.ktools.core.TituloPuntos
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
fun Pantalla(vm: RedViewModel, eligiendo: Boolean, alElegir: (Conexion) -> Unit) {
    var licencias by remember { mutableStateOf(false) }
    val f = vm.formulario
    // Al crear una conexión mientras se elige, se entrega esa misma sin tener que tocarla otra vez.
    val alGuardar: (Conexion) -> Unit = { if (eligiendo) alElegir(it) }
    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        when {
            f != null -> PantallaFormulario(vm, f, alGuardar)
            licencias -> PantallaLicencias { licencias = false }
            else -> PantallaLista(vm, eligiendo, alElegir) { licencias = true }
        }
    }
    vm.dudoso?.let { (_, e) ->
        val cambio = e.fallo == Fallo.CAMBIADO
        AlertDialog(
            onDismissRequest = { vm.dudoso = null },
            title = { Text(stringResource(if (cambio) R.string.cambio_titulo else R.string.huella_titulo)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(stringResource(if (cambio) R.string.cambio_texto else R.string.huella_texto))
                    SelectionContainer { Text(e.huella.orEmpty(), fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.bodySmall) }
                }
            },
            confirmButton = { TextButton(onClick = { vm.confiar(alGuardar) }) { Text(stringResource(R.string.confiar)) } },
            dismissButton = { TextButton(onClick = { vm.dudoso = null }) { Text(stringResource(R.string.cancelar)) } },
        )
    }
}

@Composable
private fun Cabecera(titulo: String, alVolver: (() -> Unit)?) = Row(
    Modifier.fillMaxWidth().heightIn(min = 64.dp).padding(start = if (alVolver == null) 20.dp else 4.dp, end = 8.dp),
    verticalAlignment = Alignment.CenterVertically,
) {
    if (alVolver != null) IconButton(onClick = alVolver) { Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.atras)) }
    TituloPuntos(titulo, Modifier.weight(1f))
}

@Composable
private fun Suave(texto: String, modifier: Modifier = Modifier) =
    Text(texto, modifier, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)

private fun nombreDe(t: Datos.Tipo) = when (t) {
    Datos.Tipo.SMB -> R.string.tipo_smb
    Datos.Tipo.SFTP -> R.string.tipo_sftp
    Datos.Tipo.DAV, Datos.Tipo.DAVS -> R.string.tipo_dav
}

@Composable
private fun PantallaLista(vm: RedViewModel, eligiendo: Boolean, alElegir: (Conexion) -> Unit, alVerLicencias: () -> Unit) {
    var quitando by remember { mutableStateOf<Conexion?>(null) }
    Column(Modifier.fillMaxSize().statusBarsPadding()) {
        Cabecera(stringResource(if (eligiendo) R.string.elegir_titulo else R.string.titulo), null)
        Column(
            Modifier.weight(1f).verticalScroll(rememberScrollState()).navigationBarsPadding().padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Suave(stringResource(R.string.intro), Modifier.padding(horizontal = 4.dp))
            if (vm.conexiones.isEmpty()) Suave(stringResource(R.string.vacia), Modifier.fillMaxWidth().padding(vertical = 40.dp))
            vm.conexiones.forEach { c ->
                Row(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(MaterialTheme.colorScheme.surfaceVariant)
                        .clickable { alElegir(c) }.padding(start = 20.dp, top = 12.dp, bottom = 12.dp, end = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(c.nombre, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(
                            stringResource(nombreDe(c.datos.tipo)) + " · " + c.datos.host, style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis,
                        )
                    }
                    var abierto by remember { mutableStateOf(false) }
                    IconButton(onClick = { abierto = true }) {
                        Icon(Icons.Filled.MoreVert, stringResource(R.string.mas))
                        DropdownMenu(abierto, { abierto = false }, shape = RoundedCornerShape(20.dp)) {
                            DropdownMenuItem({ Text(stringResource(R.string.editar)) }, { abierto = false; vm.editar(c) })
                            DropdownMenuItem({ Text(stringResource(R.string.quitar)) }, { abierto = false; quitando = c })
                        }
                    }
                }
            }
            Button(onClick = { vm.editar(null) }, Modifier.fillMaxWidth().heightIn(min = 52.dp)) { Text(stringResource(R.string.nueva)) }
            Suave(stringResource(R.string.privacidad), Modifier.padding(horizontal = 4.dp, vertical = 8.dp))
            if (!eligiendo) TextButton(onClick = alVerLicencias) { Text(stringResource(R.string.licencias)) }
        }
    }
    quitando?.let { c ->
        AlertDialog(
            onDismissRequest = { quitando = null },
            title = { Text(stringResource(R.string.quitar_titulo)) }, text = { Text(c.nombre + "\n" + stringResource(R.string.quitar_texto)) },
            confirmButton = { TextButton(onClick = { quitando = null; vm.quitar(c) }) { Text(stringResource(R.string.quitar)) } },
            dismissButton = { TextButton(onClick = { quitando = null }) { Text(stringResource(R.string.cancelar)) } },
        )
    }
}

@Composable
private fun PantallaFormulario(vm: RedViewModel, f: Formulario, alGuardar: (Conexion) -> Unit) {
    var verClave by remember { mutableStateOf(false) }
    // Con la contraseña a la vista, la pantalla no sale en capturas ni en las apps recientes.
    val ventana = (LocalContext.current as? Activity)?.window
    DisposableEffect(verClave) {
        if (verClave) ventana?.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        onDispose { ventana?.clearFlags(WindowManager.LayoutParams.FLAG_SECURE) }
    }
    BackHandler(onBack = vm::cerrarFormulario)
    Column(Modifier.fillMaxSize().statusBarsPadding().imePadding()) {
        Cabecera(stringResource(if (f.anterior == null) R.string.nueva else R.string.editar_titulo), vm::cerrarFormulario)
        Column(
            Modifier.weight(1f).verticalScroll(rememberScrollState()).navigationBarsPadding().padding(horizontal = 20.dp, vertical = 8.dp).widthIn(max = 640.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            val tipos = listOf(Datos.Tipo.SMB, Datos.Tipo.SFTP, Datos.Tipo.DAV)
            Row(Modifier.fillMaxWidth().clip(CircleShape).background(MaterialTheme.colorScheme.surfaceVariant).padding(4.dp)) {
                tipos.forEach { t ->
                    val activa = t == f.tipo
                    Text(
                        stringResource(nombreDe(t)),
                        Modifier.weight(if (t == Datos.Tipo.SMB) 1.5f else 1f).clip(CircleShape)
                            .background(if (activa) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant)
                            .selectable(activa, role = Role.RadioButton) { f.tipo = t }.padding(vertical = 13.dp),
                        textAlign = TextAlign.Center, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.labelLarge,
                        color = if (activa) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            Suave(stringResource(when (f.tipo) { Datos.Tipo.SMB -> R.string.detalle_smb; Datos.Tipo.SFTP -> R.string.detalle_sftp; else -> R.string.detalle_dav }))
            Campo(f.direccion, f::escribirDireccion, R.string.direccion, R.string.direccion_ayuda, KeyboardType.Uri)
            if (f.tipo == Datos.Tipo.DAV) {
                Row(
                    Modifier.fillMaxWidth().toggleable(f.cifrada, role = Role.Switch) { f.cifrada = it }, verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(stringResource(R.string.cifrada), Modifier.weight(1f))
                    Switch(f.cifrada, null)
                }
                if (!f.cifrada) Text(stringResource(R.string.sin_cifrar), color = MaterialTheme.colorScheme.tertiary, style = MaterialTheme.typography.bodyMedium)
            }
            Campo(f.usuario, { f.usuario = it }, R.string.usuario, teclado = KeyboardType.Email)
            OutlinedTextField(
                f.clave, { f.clave = it }, Modifier.fillMaxWidth(), singleLine = true, label = { Text(stringResource(R.string.clave)) },
                visualTransformation = if (verClave) VisualTransformation.None else PasswordVisualTransformation(),
                supportingText = if (f.anterior != null) ({ Text(stringResource(R.string.clave_guardada)) }) else null,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, autoCorrectEnabled = false),
            )
            TextButton(onClick = { verClave = !verClave }) { Text(stringResource(if (verClave) R.string.ocultar_clave else R.string.ver_clave)) }
            Campo(f.carpeta, { f.carpeta = it }, R.string.carpeta, if (f.tipo == Datos.Tipo.SMB) R.string.carpeta_smb else null, KeyboardType.Uri)
            Campo(f.puerto, { t -> f.puerto = t.filter(Char::isDigit).take(5) }, R.string.puerto, teclado = KeyboardType.Number, pista = f.tipoReal.puerto.toString())
            Campo(f.nombre, { f.nombre = it }, R.string.nombre)
        }
        // Siempre a la vista, también con el teclado abierto.
        Column(Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 20.dp, vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            vm.error?.let { Text(it, color = MaterialTheme.colorScheme.tertiary, style = MaterialTheme.typography.bodyMedium) }
            if (vm.probando) LinearProgressIndicator(Modifier.fillMaxWidth(), color = MaterialTheme.colorScheme.secondary, trackColor = MaterialTheme.colorScheme.outlineVariant)
            Button(onClick = { vm.probar(alGuardar) }, Modifier.fillMaxWidth().heightIn(min = 52.dp), enabled = f.direccion.isNotBlank() && !vm.probando) {
                Text(stringResource(if (vm.probando) R.string.probando else R.string.probar))
            }
        }
    }
}

@Composable
private fun Campo(valor: String, alCambiar: (String) -> Unit, nombre: Int, ayuda: Int? = null, teclado: KeyboardType = KeyboardType.Text, pista: String? = null) =
    OutlinedTextField(
        valor, alCambiar, Modifier.fillMaxWidth(), singleLine = true, label = { Text(stringResource(nombre)) },
        placeholder = pista?.let { { Text(it) } }, supportingText = ayuda?.let { { Text(stringResource(it)) } },
        keyboardOptions = KeyboardOptions(keyboardType = teclado, autoCorrectEnabled = false),
    )

@Composable
private fun PantallaLicencias(alCerrar: () -> Unit) {
    val contexto = LocalContext.current
    val texto by produceState("") { value = withContext(Dispatchers.IO) { contexto.resources.openRawResource(R.raw.licencias).bufferedReader().readText() } }
    BackHandler(onBack = alCerrar)
    Column(Modifier.fillMaxSize().statusBarsPadding()) {
        Cabecera(stringResource(R.string.licencias), alCerrar)
        SelectionContainer(Modifier.weight(1f).verticalScroll(rememberScrollState()).navigationBarsPadding().padding(20.dp)) {
            Text(texto, style = MaterialTheme.typography.bodySmall)
        }
    }
}
