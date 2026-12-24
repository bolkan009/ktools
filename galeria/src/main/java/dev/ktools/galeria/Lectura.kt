package dev.ktools.galeria

import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.ClipData
import android.content.ClipboardManager
import android.content.ComponentName
import android.content.Context
import android.os.Process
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
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.cancel
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.util.concurrent.Executors

/** Lee las fotos para poder buscarlas por su texto o por lo que se ve. Nada sale del teléfono. */
object Lectura {
    private const val TAREA = 1

    /** Nunca dos lecturas a la vez: comparten procesador, memoria e índice. */
    private val turno = Mutex()

    /**
     * Leer miles de fotos con la app abierta no debe frenarla: este hilo, y los que crea el motor desde él, ceden el paso
     * a la pantalla. Con 10 o más Android los dejaría en los núcleos lentos y tardaría mucho más.
     */
    private val sinEstorbar = Executors.newSingleThreadExecutor { tarea ->
        Thread({ Process.setThreadPriority(9); tarea.run() }, "lectura")
    }.asCoroutineDispatcher()

    private fun lectorTexto(contexto: Context, hilos: Int): LectorTexto {
        fun abrir(nombre: String) = contexto.assets.open("texto/$nombre").use { it.readBytes() }
        return LectorTexto(abrir("zonas.onnx"), abrir("letras.onnx"), String(abrir("letras.txt")), hilos)
    }

    private fun puntos(contexto: Context, medio: Medio, lado: Int): Puntos? {
        val b = Imagenes.decodificar(contexto, medio, lado, porSoftware = true) ?: return null
        return Puntos(IntArray(b.width * b.height).also { b.getPixels(it, 0, b.width, 0, 0, b.width, b.height) }, b.width, b.height)
            .also { b.recycle() }
    }

    /** El texto de una sola foto, tal como está escrito. */
    suspend fun texto(contexto: Context, medio: Medio): String = withContext(Dispatchers.Default) {
        turno.withLock {
            lectorTexto(contexto, hilos = 4).use { lector ->
                puntos(contexto, medio, 1600)?.let { lector.leer(it).joinToString("\n") }.orEmpty()
            }
        }
    }

    fun pendientes(medios: List<Medio>, listos: Map<Long, Long>) = medios.filter { !it.esVideo && listos[it.id] != it.modificado }

    suspend fun textos(contexto: Context, hilos: Int, alAvanzar: suspend (faltan: Int) -> Unit = {}) {
        val indice = IndiceFechas.de(contexto)
        recorrer(contexto, indice::textosListos, 1600, { lectorTexto(contexto, hilos) }, alAvanzar, { lector, p, seguir -> lector.leer(p, seguir).joinToString("\n") }) { medio, texto ->
            if (Ajustes.leerTexto(contexto)) indice.guardarTexto(medio, Busqueda.normalizar(texto.orEmpty()))
        }
    }

    suspend fun descripciones(contexto: Context, hilos: Int, alAvanzar: suspend (faltan: Int) -> Unit = {}) {
        val indice = IndiceFechas.de(contexto)
        recorrer(contexto, indice::resumenesListos, 640, { LectorFotos(Paquete.archivo(contexto, "imagen.onnx"), hilos) }, alAvanzar, { lector, p, _ -> lector.leer(p) }) { medio, resumen ->
            if (Paquete.instalado(contexto)) indice.guardarResumen(medio, resumen ?: ByteArray(0))
        }
    }

    /** Lee las que faltan, de la más nueva a la más vieja. Se puede cancelar en cualquier momento sin perder lo hecho. */
    private suspend fun <L : AutoCloseable, R> recorrer(
        contexto: Context, listos: () -> Map<Long, Long>, lado: Int, crear: () -> L, alAvanzar: suspend (Int) -> Unit,
        leer: (L, Puntos, () -> Boolean) -> R, guardar: (Medio, R?) -> Unit,
    ) = withContext(sinEstorbar) {
        turno.withLock {
            val lista = pendientes(leerMedios(contexto, IndiceFechas.de(contexto).todas()), listos())
            alAvanzar(lista.size)
            if (lista.isEmpty()) return@withLock
            crear().use { lector ->
                lista.forEachIndexed { i, medio ->
                    ensureActive()
                    val resultado = try {
                        puntos(contexto, medio, lado)?.let { leer(lector, it) { isActive } }
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        null // dañada o de un formato que el teléfono no abre: no se vuelve a intentar
                    } catch (e: OutOfMemoryError) {
                        null
                    }
                    ensureActive() // si se canceló a mitad de la foto, no se guarda incompleta
                    guardar(medio, resultado)
                    alAvanzar(lista.size - i - 1)
                }
            }
        }
    }

    /** Android la inicia cuando el teléfono está cargando, y la detiene al desconectarlo. */
    fun programar(contexto: Context) {
        val agenda = contexto.getSystemService(JobScheduler::class.java)
        if (!Ajustes.leerTexto(contexto) && !Paquete.instalado(contexto)) return agenda.cancel(TAREA)
        if (agenda.getPendingJob(TAREA) != null) return
        val tarea = JobInfo.Builder(TAREA, ComponentName(contexto, LecturaService::class.java))
            .setRequiresCharging(true).setPeriodic(60 * 60 * 1000L).build()
        runCatching { agenda.schedule(tarea) }
    }
}

/** El avance de una lectura que se puede iniciar y pausar con la app abierta. */
class LecturaVisible(
    private val alcance: CoroutineScope, private val medios: () -> List<Medio>, private val listos: () -> Map<Long, Long>,
    private val completar: suspend (alAvanzar: suspend (Int) -> Unit) -> Unit,
) {
    var faltan by mutableIntStateOf(0)
        private set
    var total by mutableIntStateOf(0)
        private set
    var leyendo by mutableStateOf(false)
        private set
    private var tarea: Job? = null

    fun empezar() {
        if (tarea?.isActive == true) return
        tarea = alcance.launch {
            leyendo = true
            try {
                total = medios().count { !it.esVideo }
                completar { n -> withContext(Dispatchers.Main) { faltan = n; total = maxOf(total, n) } }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // Se queda con lo leído; se puede volver a intentar.
            } finally {
                leyendo = false
            }
        }
    }

    fun pausar() { tarea?.cancel() }

    suspend fun detener() { tarea?.cancelAndJoin() }

    suspend fun contar() {
        if (tarea?.isActive == true) return
        val lista = medios()
        faltan = withContext(Dispatchers.IO) { Lectura.pendientes(lista, listos()).size }
        total = lista.count { !it.esVideo }
    }
}

/** Lee las fotos mientras el teléfono carga. */
class LecturaService : JobService() {
    private val alcance = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var trabajo: Job? = null

    override fun onStartJob(tarea: JobParameters): Boolean {
        if (!Permisos.hayAcceso(this) || !(Ajustes.leerTexto(this) || Paquete.instalado(this))) return false
        trabajo = alcance.launch {
            try {
                if (Ajustes.leerTexto(applicationContext)) Lectura.textos(applicationContext, hilos = 2)
                if (Paquete.instalado(applicationContext)) Lectura.descripciones(applicationContext, hilos = 2)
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

/** Cuántas van y el botón para seguir o pausar. */
@Composable
fun AvanceLectura(lectura: LecturaVisible, listo: Int) {
    val texto = if (lectura.faltan == 0) stringResource(listo, lectura.total) else stringResource(R.string.texto_avance, lectura.total - lectura.faltan, lectura.total)
    Text(texto, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    if (lectura.leyendo) {
        LinearProgressIndicator(
            progress = { if (lectura.total == 0) 0f else 1f - lectura.faltan.toFloat() / lectura.total },
            modifier = Modifier.fillMaxWidth(), color = MaterialTheme.colorScheme.secondary, trackColor = MaterialTheme.colorScheme.outlineVariant,
        )
        TextButton(onClick = lectura::pausar) { Text(stringResource(R.string.pausar)) }
    } else if (lectura.faltan > 0) Button(onClick = lectura::empezar) { Text(stringResource(R.string.leer_ahora)) }
}

/** Ofrece leer el texto de las fotos o cuenta cómo va. Sale al buscar y en Ajustes. */
@Composable
fun TarjetaTexto(vm: GaleriaViewModel, modifier: Modifier = Modifier) = Column(
    modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surfaceVariant, RoundedCornerShape(20.dp)).padding(16.dp),
    verticalArrangement = Arrangement.spacedBy(10.dp),
) {
    Text(stringResource(R.string.texto_titulo), style = MaterialTheme.typography.titleMedium)
    if (vm.leerTexto) AvanceLectura(vm.textos, R.string.texto_listo)
    else {
        Text(stringResource(R.string.texto_explica), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Button(onClick = { vm.activarTexto(true) }) { Text(stringResource(R.string.activar)) }
    }
}

/** El texto de una foto, para seleccionarlo o copiarlo. */
@Composable
fun DialogoTexto(medio: Medio, alCerrar: () -> Unit) {
    val contexto = LocalContext.current
    val texto by produceState<String?>(null, medio.uri) {
        value = try {
            Lectura.texto(contexto, medio)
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
