package dev.ktools.archivos

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageInstaller
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat
import androidx.core.content.IntentCompat
import dev.ktools.core.Apariencia
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Alkoba Red como extensión. Es un paquete aparte, sin icono, porque es quien se conecta: así esta app sigue sin permiso de internet.
 * Viene dentro de esta app y se instala desde aquí, con la confirmación de Android.
 */
object Extension {
    const val RED = "io.github.bolkan009.alkoba.red"
    private const val INCLUIDA = "alkoba-red.apk"

    var activa by mutableStateOf(false)
        private set
    var instalando by mutableStateOf(false)
        private set

    fun revisar(contexto: Context) { activa = Paquetes.deCasa(contexto, RED) }

    /** false en las compilaciones caseras, que no la llevan dentro. */
    fun incluida(contexto: Context) = runCatching { INCLUIDA in contexto.assets.list("").orEmpty() }.getOrDefault(false)

    private fun version(contexto: Context) = runCatching {
        contexto.packageManager.getPackageInfo(RED, 0).let { if (Build.VERSION.SDK_INT >= 28) it.longVersionCode else @Suppress("DEPRECATION") it.versionCode.toLong() }
    }.getOrDefault(-1L)

    /** Al actualizar Archivos puede venir una extensión más nueva que la instalada. */
    fun hayNueva(contexto: Context) = activa && incluida(contexto) && version(contexto) < BuildConfig.VERSION_RED

    /** Pide a Android que la instale. [alTerminar] recibe si se logró; si la persona dijo que no, false. */
    suspend fun instalar(contexto: Context, alTerminar: (Boolean) -> Unit) {
        if (instalando) return
        instalando = true
        val app = contexto.applicationContext
        val accion = "${app.packageName}.INSTALADA"
        val oido = object : BroadcastReceiver() {
            override fun onReceive(c: Context, i: Intent) {
                val estado = i.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)
                if (estado == PackageInstaller.STATUS_PENDING_USER_ACTION) {
                    val pregunta = IntentCompat.getParcelableExtra(i, Intent.EXTRA_INTENT, Intent::class.java) ?: return
                    runCatching { contexto.startActivity(pregunta) }
                    return
                }
                runCatching { app.unregisterReceiver(this) }
                instalando = false
                revisar(app)
                alTerminar(estado == PackageInstaller.STATUS_SUCCESS)
            }
        }
        ContextCompat.registerReceiver(app, oido, IntentFilter(accion), ContextCompat.RECEIVER_NOT_EXPORTED)
        try {
            withContext(Dispatchers.IO) {
                val instalador = app.packageManager.packageInstaller
                // Un intento anterior sin contestar no debe estorbar.
                instalador.mySessions.forEach { runCatching { instalador.abandonSession(it.sessionId) } }
                val datos = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL).apply { setAppPackageName(RED) }
                instalador.openSession(instalador.createSession(datos)).use { s ->
                    app.assets.open(INCLUIDA).use { e -> s.openWrite("red", 0, -1).use { salida -> e.copyTo(salida); s.fsync(salida) } }
                    // Android rellena el resultado en este aviso, así que tiene que poder modificarlo. Va dirigido solo a esta app.
                    val marcas = PendingIntent.FLAG_UPDATE_CURRENT or if (Build.VERSION.SDK_INT >= 31) PendingIntent.FLAG_MUTABLE else 0
                    s.commit(PendingIntent.getBroadcast(app, 7, Intent(accion).setPackage(app.packageName), marcas).intentSender)
                }
            }
        } catch (e: Exception) {
            runCatching { app.unregisterReceiver(oido) }
            instalando = false
            alTerminar(false)
        }
    }

    /** Abre la extensión con el mismo aspecto que esta app. [accion]: ELEGIR una conexión o GESTIONAR las que hay. */
    fun para(contexto: Context, accion: String): Intent = Apariencia(contexto).ponerEn(Intent("$RED.$accion").setPackage(RED))

    /** La ficha de Android de la extensión, desde donde se desinstala. */
    fun ficha(contexto: Context) { runCatching { contexto.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", RED, null))) } }
}
