package dev.ktools.galeria

import android.app.ActivityManager
import android.app.Application
import android.app.ApplicationExitInfo
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import java.io.File
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.temporal.ChronoUnit

class GaleriaApp : Application() {
    override fun onCreate() {
        super.onCreate()
        Fallos.vigilar(this)
    }
}

/** Anota los cierres inesperados solo en el teléfono. La persona decide si los comparte. */
object Fallos {
    private const val SEPARADOR = "\n----\n"
    private const val MAXIMO = 5
    private const val LINEAS = 25

    private fun archivo(contexto: Context) = File(contexto.filesDir, "fallos.txt")

    fun vigilar(contexto: Context) {
        val delSistema = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { hilo, error ->
            runCatching {
                val anteriores = leer(contexto).split(SEPARADOR).filter { it.isNotBlank() }
                archivo(contexto).writeText((listOf(describir(error, LocalDateTime.now())) + anteriores).take(MAXIMO).joinToString(SEPARADOR))
            }
            delSistema?.uncaughtException(hilo, error)
        }
    }

    /** Solo el tipo de error y el lugar del código. El mensaje se omite: puede llevar nombres de archivos. */
    fun describir(error: Throwable, cuando: LocalDateTime): String = buildString {
        append(cuando.truncatedTo(ChronoUnit.MINUTES)).append('\n')
        val vistos = HashSet<Throwable>()
        var actual: Throwable? = error
        while (actual != null && vistos.add(actual)) {
            append(if (vistos.size == 1) "" else "Causa: ").append(actual.javaClass.name).append('\n')
            actual.stackTrace.take(LINEAS).forEach { append("  ").append(it).append('\n') }
            actual = actual.cause
        }
    }.trimEnd()

    fun leer(contexto: Context): String = runCatching { archivo(contexto).readText() }.getOrDefault("")

    /** Null si no hay nada que contar. */
    fun informe(contexto: Context): String? {
        val cierres = delSistema(contexto)
        val propios = leer(contexto)
        if (cierres.isEmpty() && propios.isBlank()) return null
        val version = runCatching { contexto.packageManager.getPackageInfo(contexto.packageName, 0).versionName }.getOrNull()
        return listOf(
            "Alkoba Galería $version · Android ${Build.VERSION.RELEASE} · ${Build.MANUFACTURER} ${Build.MODEL}",
            cierres.joinToString("\n"), propios,
        ).filter { it.isNotBlank() }.joinToString("\n\n")
    }

    /** Cierres que la app no puede anotar por sí misma, porque Android la cerró de golpe. */
    private fun delSistema(contexto: Context): List<String> {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return emptyList()
        val desde = Ajustes.fallosBorrados(contexto)
        return runCatching {
            contexto.getSystemService(ActivityManager::class.java).getHistoricalProcessExitReasons(null, 0, 20).mapNotNull {
                val motivo = when (it.reason) {
                    ApplicationExitInfo.REASON_ANR -> "ANR: dejó de responder"
                    ApplicationExitInfo.REASON_CRASH_NATIVE -> "Fallo nativo"
                    // Que falte memoria estando en segundo plano es normal.
                    ApplicationExitInfo.REASON_LOW_MEMORY ->
                        if (it.importance <= ActivityManager.RunningAppProcessInfo.IMPORTANCE_VISIBLE) "Sin memoria" else null
                    else -> null
                }
                if (motivo == null || it.timestamp <= desde) null
                else "${Instant.ofEpochMilli(it.timestamp).atZone(ZoneId.systemDefault()).toLocalDateTime().truncatedTo(ChronoUnit.MINUTES)} $motivo"
            }
        }.getOrDefault(emptyList())
    }

    fun borrar(contexto: Context) {
        archivo(contexto).delete()
        Ajustes.guardarFallosBorrados(contexto, System.currentTimeMillis())
    }
}

@Composable
fun DialogoFallos(informe: String, alCerrar: () -> Unit, alBorrar: () -> Unit) {
    val contexto = LocalContext.current
    AlertDialog(
        onDismissRequest = alCerrar,
        title = { Text(stringResource(R.string.fallos)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                SelectionContainer { Text(informe, style = MaterialTheme.typography.bodySmall) }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                val envio = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, informe)
                contexto.startActivity(Intent.createChooser(envio, null))
            }) { Text(stringResource(R.string.compartir)) }
        },
        dismissButton = { TextButton(onClick = alBorrar) { Text(stringResource(R.string.borrar)) } },
    )
}
