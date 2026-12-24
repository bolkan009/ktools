package dev.ktools.galeria

import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.ClipData
import android.content.ClipboardManager
import android.content.ComponentName
import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/** Lee el texto de las fotos y lo recuerda para buscarlo. Nada sale del teléfono. */
object Textos {
    private const val LADO = 1600
    private const val TAREA = 1

    /** Nunca dos lecturas a la vez: comparten procesador, memoria e índice. */
    private val turno = Mutex()

    private fun crear(contexto: Context, hilos: Int): LectorTexto {
        fun abrir(nombre: String) = contexto.assets.open("texto/$nombre").use { it.readBytes() }
        return LectorTexto(abrir("zonas.onnx"), abrir("letras.onnx"), String(abrir("letras.txt")), hilos)
    }

    private fun puntos(contexto: Context, medio: Medio): Puntos? {
        val b = Imagenes.decodificar(contexto, medio, LADO, porSoftware = true) ?: return null
        return Puntos(IntArray(b.width * b.height).also { b.getPixels(it, 0, b.width, 0, 0, b.width, b.height) }, b.width, b.height)
            .also { b.recycle() }
    }

    /** El texto de una sola foto, tal como está escrito. */
    suspend fun leer(contexto: Context, medio: Medio): String = withContext(Dispatchers.Default) {
        turno.withLock {
            crear(contexto, hilos = 4).use { lector ->
                puntos(contexto, medio)?.let { lector.leer(it).joinToString("\n") }.orEmpty()
            }
        }
    }

    fun pendientes(medios: List<Medio>, listos: Map<Long, Long>) = medios.filter { !it.esVideo && listos[it.id] != it.modificado }

    /** Lee las que faltan, de la más nueva a la más vieja. Se puede cancelar en cualquier momento sin perder lo hecho. */
    suspend fun completar(contexto: Context, hilos: Int, alAvanzar: suspend (faltan: Int) -> Unit = {}) = withContext(Dispatchers.Default) {
        turno.withLock {
            val indice = IndiceFechas.de(contexto)
            val lista = pendientes(leerMedios(contexto, indice.todas()), indice.textosListos())
            alAvanzar(lista.size)
            if (lista.isEmpty()) return@withLock
            crear(contexto, hilos).use { lector ->
                lista.forEachIndexed { i, medio ->
                    ensureActive()
                    val texto = try {
                        val trabajo = coroutineContext[Job]
                        puntos(contexto, medio)?.let { p -> lector.leer(p) { trabajo?.isActive != false }.joinToString("\n") }.orEmpty()
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        "" // dañada o de un formato que el teléfono no abre: no se vuelve a intentar
                    } catch (e: OutOfMemoryError) {
                        ""
                    }
                    ensureActive() // si se canceló a mitad de la foto, no se guarda incompleta
                    if (Ajustes.leerTexto(contexto)) indice.guardarTexto(medio, Busqueda.normalizar(texto))
                    alAvanzar(lista.size - i - 1)
                }
            }
        }
    }

    /** Android la inicia cuando el teléfono está cargando, y la detiene al desconectarlo. */
    fun programar(contexto: Context) {
        val agenda = contexto.getSystemService(JobScheduler::class.java)
        if (!Ajustes.leerTexto(contexto)) return agenda.cancel(TAREA)
        if (agenda.getPendingJob(TAREA) != null) return
        val tarea = JobInfo.Builder(TAREA, ComponentName(contexto, LecturaService::class.java))
            .setRequiresCharging(true).setPeriodic(60 * 60 * 1000L).build()
        runCatching { agenda.schedule(tarea) }
    }
}

/** Lee el texto de las fotos mientras el teléfono carga. */
class LecturaService : JobService() {
    private val alcance = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var trabajo: Job? = null

    override fun onStartJob(tarea: JobParameters): Boolean {
        if (!Permisos.hayAcceso(this) || !Ajustes.leerTexto(this)) return false
        trabajo = alcance.launch {
            try {
                Textos.completar(applicationContext, hilos = 2)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // Por ejemplo, si se quitó el permiso a media lectura. Se reintenta la próxima vez.
            }
            jobFinished(tarea, false)
        }
        return true
    }

    override fun onStopJob(tarea: JobParameters): Boolean {
        trabajo?.cancel()
        return true
    }

    override fun onDestroy() {
        alcance.cancel()
        super.onDestroy()
    }
}

/** Ofrece leer el texto de las fotos o cuenta cómo va. Sale al buscar y en Ajustes. */
@Composable
fun TarjetaTexto(vm: GaleriaViewModel, modifier: Modifier = Modifier) {
    val estado = vm.lectura
    Column(
        modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surfaceVariant, RoundedCornerShape(20.dp)).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text(stringResource(R.string.texto_titulo), style = MaterialTheme.typography.titleMedium)
        val explicacion = when {
            !vm.leerTexto -> stringResource(R.string.texto_explica)
            estado.faltan == 0 -> stringResource(R.string.texto_listo, estado.total)
            else -> stringResource(R.string.texto_avance, estado.total - estado.faltan, estado.total)
        }
        Text(explicacion, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        when {
            !vm.leerTexto -> Button(onClick = { vm.activarTexto(true) }) { Text(stringResource(R.string.activar)) }
            estado.leyendo -> {
                LinearProgressIndicator(
                    progress = { if (estado.total == 0) 0f else 1f - estado.faltan.toFloat() / estado.total },
                    modifier = Modifier.fillMaxWidth(), color = MaterialTheme.colorScheme.secondary, trackColor = MaterialTheme.colorScheme.outlineVariant,
                )
                TextButton(onClick = vm::pausarLectura) { Text(stringResource(R.string.pausar)) }
            }
            estado.faltan > 0 -> Button(onClick = vm::leerAhora) { Text(stringResource(R.string.leer_ahora)) }
        }
    }
}

/** El texto de una foto, para seleccionarlo o copiarlo. */
@Composable
fun DialogoTexto(medio: Medio, alCerrar: () -> Unit) {
    val contexto = LocalContext.current
    val texto by produceState<String?>(null, medio.uri) {
        value = try {
            Textos.leer(contexto, medio)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            ""
        }
    }
    val leido = texto
    AlertDialog(
        onDismissRequest = alCerrar,
        title = { Text(stringResource(R.string.leer_texto)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                if (leido == null) LinearProgressIndicator(Modifier.fillMaxWidth(), color = MaterialTheme.colorScheme.secondary, trackColor = MaterialTheme.colorScheme.outlineVariant)
                else SelectionContainer { Text(leido.ifEmpty { stringResource(R.string.sin_texto) }) }
            }
        },
        confirmButton = {
            if (!leido.isNullOrEmpty()) TextButton(onClick = {
                contexto.getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText(null, leido))
                alCerrar()
            }) { Text(stringResource(R.string.copiar)) }
        },
        dismissButton = { TextButton(onClick = alCerrar) { Text(stringResource(R.string.cerrar)) } },
    )
}
