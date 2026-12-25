package dev.ktools.galeria

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.PersistableBundle
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import com.google.zxing.BinaryBitmap
import com.google.zxing.DecodeHintType
import com.google.zxing.MultiFormatReader
import com.google.zxing.NotFoundException
import com.google.zxing.RGBLuminanceSource
import com.google.zxing.common.HybridBinarizer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private class Leido(val texto: String?, val listo: Boolean)

private fun leerCodigo(contexto: Context, medio: Medio): String? {
    val lector = MultiFormatReader().apply { setHints(mapOf(DecodeHintType.TRY_HARDER to true, DecodeHintType.ALSO_INVERTED to true)) }
    for (lado in listOf(1000, 2400)) { // los códigos grandes se leen mejor en pequeño y al revés
        val b = Imagenes.decodificar(contexto, medio, lado, porSoftware = true) ?: return null
        val puntos = IntArray(b.width * b.height).also { b.getPixels(it, 0, b.width, 0, 0, b.width, b.height) }
        try {
            return lector.decodeWithState(BinaryBitmap(HybridBinarizer(RGBLuminanceSource(b.width, b.height, puntos)))).text
        } catch (e: NotFoundException) {
            lector.reset()
        } finally {
            b.recycle()
        }
    }
    return null
}

/** Android 13 y posteriores muestran lo copiado en pantalla: puede ser la clave de un Wi-Fi o un documento, así que se pide ocultarlo. */
fun copiarTexto(contexto: Context, texto: String) {
    val copia = ClipData.newPlainText(null, texto)
    copia.description.extras = PersistableBundle().apply { putBoolean("android.content.extra.IS_SENSITIVE", true) }
    contexto.getSystemService(ClipboardManager::class.java).setPrimaryClip(copia)
}

/** Muestra lo que dice el código. Nunca abre un enlace por su cuenta. */
@Composable
fun DialogoCodigo(medio: Medio, alCerrar: () -> Unit) {
    val contexto = LocalContext.current
    val leido by produceState(Leido(null, false), medio.uri) {
        value = Leido(withContext(Dispatchers.IO) { runCatching { leerCodigo(contexto, medio) }.getOrNull() }, true)
    }
    val texto = leido.texto
    AlertDialog(
        onDismissRequest = alCerrar,
        title = { Text(stringResource(R.string.leer_codigo)) },
        text = {
            SelectionContainer { Text(texto ?: if (leido.listo) stringResource(R.string.sin_codigo) else "…") }
        },
        confirmButton = {
            if (texto != null) {
                TextButton(onClick = {
                    copiarTexto(contexto, texto)
                    alCerrar()
                }) { Text(stringResource(R.string.copiar)) }
                if (texto.startsWith("http://", true) || texto.startsWith("https://", true)) {
                    TextButton(onClick = {
                        runCatching { contexto.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(texto))) }
                        alCerrar()
                    }) { Text(stringResource(R.string.abrir_enlace)) }
                }
            }
        },
        dismissButton = { TextButton(onClick = alCerrar) { Text(stringResource(R.string.cerrar)) } },
    )
}
