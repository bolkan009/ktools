package dev.ktools.galeria

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import java.io.File
import java.io.IOException
import java.security.MessageDigest
import java.util.zip.ZipInputStream

/**
 * El paquete opcional para buscar fotos por descripción. La app no tiene internet: lo descarga el navegador
 * y la persona elige el archivo. Solo se acepta si es idéntico al publicado con esta versión.
 */
object Paquete {
    const val ENLACE = "https://github.com/bolkan009/ktools/releases/download/paquete-descripcion-1/ktools-buscar-por-descripcion-1.zip"
    private val HUELLAS = mapOf(
        "imagen.onnx" to "10bc8b00d44970a48fb41b1c58fd622c630f38254e716e177c9046e7f1061c52",
        "frase.onnx" to "b2c205260dedd68b2407e48205b20b2758695733c1965cb437a733cb07af8555",
        "vocabulario.txt" to "4240bbea32c4d7a0182f2347f6289c86f6ebfd605b6d5538c98d716338afa658",
    )

    /** Bastante más de lo que ocupa. Un archivo falso podría inflarse hasta llenar el teléfono antes de comprobar su huella. */
    private const val MAXIMO = 600L * 1024 * 1024

    private fun carpeta(contexto: Context) = File(contexto.filesDir, "descripcion-1")
    fun archivo(contexto: Context, nombre: String) = File(carpeta(contexto), nombre)
    fun instalado(contexto: Context) = carpeta(contexto).isDirectory

    /** Lo copia dentro de la app. Falla sin dejar nada a medias si el archivo no es el esperado o falta espacio. */
    fun instalar(contexto: Context, uri: Uri) {
        val temporal = File(contexto.filesDir, "descripcion-temporal").apply { deleteRecursively(); mkdirs() }
        try {
            val faltan = HUELLAS.toMutableMap()
            var total = 0L
            ZipInputStream(contexto.contentResolver.openInputStream(uri) ?: throw IOException()).use { zip ->
                while (faltan.isNotEmpty()) {
                    val entrada = zip.nextEntry ?: break
                    val huella = faltan.remove(entrada.name) ?: continue
                    val resumen = MessageDigest.getInstance("SHA-256")
                    File(temporal, entrada.name).outputStream().use { salida ->
                        val parte = ByteArray(1 shl 16)
                        while (true) {
                            val n = zip.read(parte)
                            if (n < 0) break
                            total += n
                            if (total > MAXIMO) throw IOException("No es el paquete publicado")
                            resumen.update(parte, 0, n)
                            salida.write(parte, 0, n)
                        }
                    }
                    if (resumen.digest().joinToString("") { "%02x".format(it) } != huella) throw IOException("No es el paquete publicado")
                }
            }
            if (faltan.isNotEmpty()) throw IOException("Falta una parte del paquete")
            carpeta(contexto).deleteRecursively()
            if (!temporal.renameTo(carpeta(contexto))) throw IOException()
        } finally {
            temporal.deleteRecursively()
        }
    }

    fun borrar(contexto: Context) { carpeta(contexto).deleteRecursively() }
}

/** Explica el paquete, ayuda a instalarlo y cuenta cómo va la lectura de las fotos. */
@Composable
fun TarjetaDescripcion(vm: GaleriaViewModel, modifier: Modifier = Modifier) {
    val contexto = LocalContext.current
    var sinNavegador by remember { mutableStateOf(false) }
    val fallo = if (sinNavegador) R.string.sin_navegador else if (vm.falloPaquete) R.string.paquete_mal else null
    Column(
        modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surfaceVariant, RoundedCornerShape(20.dp)).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text(stringResource(R.string.descripcion_titulo), style = MaterialTheme.typography.titleMedium)
        if (vm.paqueteListo) AvanceLectura(vm.descripciones, R.string.descripcion_listo)
        else {
            Text(stringResource(R.string.descripcion_explica), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            fallo?.let { Text(stringResource(it), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error) }
            if (vm.instalandoPaquete) LinearProgressIndicator(Modifier.fillMaxWidth(), color = MaterialTheme.colorScheme.secondary, trackColor = MaterialTheme.colorScheme.outlineVariant)
            else Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = {
                    sinNavegador = runCatching { contexto.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(Paquete.ENLACE))) }.isFailure
                }) { Text(stringResource(R.string.paquete_descargar)) }
                TextButton(onClick = { vm.elegirPaquete() }) { Text(stringResource(R.string.paquete_elegir)) }
            }
        }
    }
}
