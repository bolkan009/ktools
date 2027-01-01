package dev.ktools.galeria

import android.app.KeyguardManager
import android.content.Context
import android.content.Intent
import android.hardware.biometrics.BiometricManager.Authenticators.BIOMETRIC_WEAK
import android.hardware.biometrics.BiometricManager.Authenticators.DEVICE_CREDENTIAL
import android.hardware.biometrics.BiometricPrompt
import android.os.Build
import android.os.CancellationSignal
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import dev.ktools.core.TituloPuntos
import kotlinx.coroutines.flow.first

object Ajustes {
    private fun prefs(contexto: Context) = contexto.getSharedPreferences("ajustes", Context.MODE_PRIVATE)
    fun bloqueo(contexto: Context) = prefs(contexto).getBoolean("bloqueo", false)
    fun columnas(contexto: Context) = prefs(contexto).getInt("columnas", 3).coerceIn(COLUMNAS)
    fun guardarColumnas(contexto: Context, cuantas: Int) = prefs(contexto).edit().putInt("columnas", cuantas).apply()
    fun orden(contexto: Context) = Orden.entries.firstOrNull { it.name == prefs(contexto).getString("orden", null) } ?: Orden.FECHA
    fun guardarOrden(contexto: Context, orden: Orden) = prefs(contexto).edit().putString("orden", orden.name).apply()
    fun ocultos(contexto: Context): Set<Long> = prefs(contexto).getStringSet("ocultos", null).orEmpty().mapNotNull { it.toLongOrNull() }.toSet()
    fun guardarOcultos(contexto: Context, ids: Set<Long>) = prefs(contexto).edit().putStringSet("ocultos", ids.map { it.toString() }.toSet()).apply()
    /** Queda en true si la app se cerró mientras otra persona tenía el teléfono: al volver a abrirla pide huella o PIN. */
    fun prestado(contexto: Context) = prefs(contexto).getBoolean("prestado", false)
    @android.annotation.SuppressLint("ApplySharedPref") // debe quedar escrito aunque la app se cierre enseguida
    fun guardarPrestado(contexto: Context, si: Boolean) { prefs(contexto).edit().putBoolean("prestado", si).commit() }
    fun fallosBorrados(contexto: Context) = prefs(contexto).getLong("fallos_borrados", 0)
    fun guardarFallosBorrados(contexto: Context, cuando: Long) = prefs(contexto).edit().putLong("fallos_borrados", cuando).apply()
    fun leerTexto(contexto: Context) = prefs(contexto).getBoolean("leer_texto", false)
    fun guardarLeerTexto(contexto: Context, si: Boolean) = prefs(contexto).edit().putBoolean("leer_texto", si).apply()
    fun enLista(contexto: Context) = prefs(contexto).getBoolean("en_lista", false)
    fun guardarEnLista(contexto: Context, si: Boolean) = prefs(contexto).edit().putBoolean("en_lista", si).apply()
    fun temaEdicion(contexto: Context) = prefs(contexto).getString("tema_edicion", null)
    fun guardarTemaEdicion(contexto: Context, id: String?) = prefs(contexto).edit().putString("tema_edicion", id).apply()
    fun guardarBloqueo(contexto: Context, activo: Boolean) =
        prefs(contexto).edit().putBoolean("bloqueo", activo).apply()
}

fun hayBloqueoDePantalla(contexto: Context): Boolean =
    contexto.getSystemService(KeyguardManager::class.java).isDeviceSecure

/** Devuelve una función que pide huella, rostro o el PIN del teléfono. La app nunca ve esos datos. */
@Composable
fun recordarAutenticacion(vm: GaleriaViewModel, alLograrlo: () -> Unit): () -> Unit {
    val contexto = LocalContext.current
    val titulo = stringResource(R.string.desbloquear_titulo)
    val lograrlo by rememberUpdatedState(alLograrlo)
    val clasico = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        vm.autenticando = false
        if (it.resultCode == android.app.Activity.RESULT_OK) lograrlo() else if (vm.prestadas == null) vm.bloquear()
    }
    return {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            BiometricPrompt.Builder(contexto).setTitle(titulo)
                .setAllowedAuthenticators(BIOMETRIC_WEAK or DEVICE_CREDENTIAL)
                .build()
                .authenticate(
                    CancellationSignal(), contexto.mainExecutor,
                    object : BiometricPrompt.AuthenticationCallback() {
                        override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult?) = lograrlo()
                    },
                )
        } else {
            @Suppress("DEPRECATION") // es la forma que ofrece Android 10 y anteriores
            val pantalla: Intent? = contexto.getSystemService(KeyguardManager::class.java)
                .createConfirmDeviceCredentialIntent(titulo, null)
            if (pantalla != null) {
                vm.autenticando = true
                clasico.launch(pantalla)
            }
        }
    }
}

@Composable
fun PantallaBloqueo(vm: GaleriaViewModel) {
    val pedir = recordarAutenticacion(vm, vm::desbloquear)
    val ciclo = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(Unit) {
        ciclo.currentStateFlow.first { it == Lifecycle.State.RESUMED }
        pedir()
    }
    Column(
        Modifier.fillMaxSize().safeDrawingPadding().padding(28.dp),
        verticalArrangement = Arrangement.spacedBy(20.dp, Alignment.CenterVertically),
    ) {
        TituloPuntos(stringResource(R.string.marca), tamano = 40.sp)
        Text(stringResource(R.string.bloqueada), style = MaterialTheme.typography.titleLarge)
        Button(onClick = pedir) { Text(stringResource(R.string.desbloquear)) }
    }
}
