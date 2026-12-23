package dev.ktools.archivos

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.nio.ByteBuffer
import java.nio.charset.CharacterCodingException

object Textos {
    const val MAXIMO = 512 * 1024L

    /** El texto y si se puede editar: lo que no es UTF-8 solo se enseña, para no estropearlo al guardar. */
    fun leer(datos: ByteArray): Pair<String, Boolean> = try {
        val t = Charsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(datos)).toString()
        t to ('\u0000' !in t)
    } catch (e: CharacterCodingException) {
        String(datos, Charsets.ISO_8859_1) to false
    }
}

/** Lector y editor sencillo de texto. */
@Composable
fun PantallaTexto(f: File, alAbrirCon: () -> Unit, alCerrar: (Boolean) -> Unit) {
    val alcance = rememberCoroutineScope()
    var guardado by remember(f) { mutableStateOf<String?>(null) }
    var texto by remember(f) { mutableStateOf("") }
    var editable by remember(f) { mutableStateOf(false) }
    var fallo by remember(f) { mutableStateOf(false) }
    var cambio by remember(f) { mutableStateOf(false) }
    var salir by remember { mutableStateOf(false) }
    LaunchedEffect(f) {
        try {
            val (t, e) = withContext(Dispatchers.IO) { Textos.leer(f.readBytes()) }
            texto = t
            guardado = t
            editable = e
        } catch (e: IOException) {
            fallo = true
        }
    }
    val pendiente = guardado != null && texto != guardado
    fun volver() { if (pendiente) salir = true else alCerrar(cambio) }
    BackHandler(onBack = ::volver)
    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().imePadding()) {
            Cabecera(f.name, izquierda = { BotonIcono(Icons.AutoMirrored.Filled.ArrowBack, R.string.atras, alTocar = ::volver) }) {
                if (pendiente) {
                    TextButton(onClick = {
                        val nuevo = texto
                        alcance.launch {
                            try {
                                withContext(Dispatchers.IO) { Motor.guardarTexto(f, nuevo.toByteArray()) }
                                guardado = nuevo
                                cambio = true
                                fallo = false
                            } catch (e: IOException) {
                                fallo = true
                            }
                        }
                    }) { Text(stringResource(R.string.guardar)) }
                } else {
                    MenuMas { Opcion(R.string.abrir_con, alTocar = alAbrirCon) }
                }
            }
            if (fallo) Text(stringResource(R.string.error_otro), Modifier.padding(20.dp), color = MaterialTheme.colorScheme.tertiary)
            if (guardado != null && !editable) {
                Text(stringResource(R.string.solo_lectura), Modifier.padding(horizontal = 20.dp), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            if (guardado != null) {
                BasicTextField(
                    texto, { texto = it }, Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).padding(20.dp),
                    readOnly = !editable, cursorBrush = SolidColor(MaterialTheme.colorScheme.secondary),
                    textStyle = MaterialTheme.typography.bodyMedium.copy(fontFamily = FontFamily.Monospace, color = MaterialTheme.colorScheme.onSurface),
                )
            }
        }
    }
    if (salir) {
        Dialogo(stringResource(R.string.sin_guardar), stringResource(R.string.sin_guardar_texto), R.string.descartar, { salir = false }) { alCerrar(cambio) }
    }
}
