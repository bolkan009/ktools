package dev.ktools.archivos

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.os.SystemClock
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** La operación en curso. No depende de ninguna pantalla: sigue aunque se cierre la app. */
object Tareas {
    class Tarea(val titulo: Int) {
        var nombre by mutableStateOf("")
        var fraccion by mutableFloatStateOf(-1f) // -1: todavía no se sabe
        var porSegundo by mutableLongStateOf(0L)
        var restan by mutableLongStateOf(-1L) // segundos; -1: todavía no se sabe
        @Volatile internal var ritmo: Ritmo? = null
        internal var trabajo: Job? = null
        fun cancelar() = trabajo?.cancel()
    }

    var actual by mutableStateOf<Tarea?>(null)
        private set
    private val ambito = CoroutineScope(SupervisorJob() + Dispatchers.Main)

    /** Velocidad media de la operación que acaba de terminar, y cuánto procesó. */
    var ultima: Pair<Long, Long> = 0L to 0L
        private set

    /** Para las operaciones que solo saben cuánto hay que hacer cuando ya empezaron. */
    fun fijarTotal(bytes: Long) { actual?.ritmo?.total = bytes }

    /** Devuelve false si ya hay otra en marcha. [alTerminar] recibe null si se canceló. */
    fun <T> lanzar(contexto: Context, titulo: Int, total: () -> Long, accion: (Control) -> T, alTerminar: (Result<T>?) -> Unit): Boolean {
        if (actual != null) return false
        val app = contexto.applicationContext
        val tarea = Tarea(titulo)
        actual = tarea
        tarea.trabajo = ambito.launch {
            val aviso = launch {
                delay(800) // lo corto no necesita notificación
                runCatching { app.startForegroundService(Intent(app, Servicio::class.java)) }
            }
            var resultado: Result<T>? = null
            try {
                resultado = Result.success(
                    withContext(Dispatchers.IO) {
                        val ritmo = Ritmo(total(), SystemClock.elapsedRealtime())
                        tarea.ritmo = ritmo
                        var ultima = 0L
                        accion(Control { bytes, nombre ->
                            ensureActive()
                            ritmo.sumar(bytes)
                            val ahora = SystemClock.elapsedRealtime()
                            if (ahora - ultima > 120) {
                                ultima = ahora
                                tarea.nombre = nombre
                                if (ritmo.total > 0) tarea.fraccion = (ritmo.hechos.toFloat() / ritmo.total).coerceIn(0f, 1f)
                                tarea.porSegundo = ritmo.porSegundo(ahora)
                                tarea.restan = ritmo.restan(ahora)
                            }
                        })
                    },
                )
            } catch (e: CancellationException) {
                resultado = null
            } catch (e: Exception) {
                resultado = Result.failure(e)
            } finally {
                aviso.cancel()
                ultima = tarea.ritmo?.let { it.media(SystemClock.elapsedRealtime()) to it.hechos } ?: (0L to 0L)
                actual = null
                alTerminar(resultado)
            }
        }
        return true
    }
}

/** Solo mantiene viva la app y enseña el avance mientras hay una operación larga. */
class Servicio : Service() {
    private val ambito = CoroutineScope(SupervisorJob() + Dispatchers.Main)

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == CANCELAR) Tareas.actual?.cancelar()
        getSystemService(NotificationManager::class.java)
            .createNotificationChannel(NotificationChannel(CANAL, getString(R.string.canal), NotificationManager.IMPORTANCE_LOW))
        if (Build.VERSION.SDK_INT >= 29) startForeground(1, aviso(), ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC) else startForeground(1, aviso())
        ambito.launch {
            while (Tareas.actual != null) {
                getSystemService(NotificationManager::class.java).notify(1, aviso())
                delay(700)
            }
            stopSelf()
        }
        return START_NOT_STICKY
    }

    private fun aviso(): Notification {
        val t = Tareas.actual
        val abrir = PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        val cancelar = PendingIntent.getService(this, 1, Intent(this, Servicio::class.java).setAction(CANCELAR), PendingIntent.FLAG_IMMUTABLE)
        val f = t?.fraccion ?: 1f
        // Sin nombres de archivos: la notificación puede verse con el teléfono bloqueado.
        return Notification.Builder(this, CANAL).setSmallIcon(R.drawable.ic_aviso)
            .setContentTitle(getString(t?.titulo ?: R.string.app_name)).setContentText(t?.let { ritmoTexto(this, it) })
            .setProgress(100, (f * 100).toInt().coerceAtLeast(0), f < 0).setOngoing(true).setOnlyAlertOnce(true).setContentIntent(abrir)
            .addAction(Notification.Action.Builder(null, getString(R.string.cancelar), cancelar).build()).build()
    }

    // Android 15 limita a 6 horas al día este tipo de servicio.
    override fun onTimeout(startId: Int, fgsType: Int) = stopSelf()

    override fun onDestroy() {
        ambito.coroutineContext[Job]?.cancel()
        super.onDestroy()
    }

    private companion object {
        const val CANAL = "operaciones"
        const val CANCELAR = "cancelar"
    }
}
