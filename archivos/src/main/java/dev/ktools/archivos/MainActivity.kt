package dev.ktools.archivos

import android.content.Intent
import android.graphics.drawable.ColorDrawable
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.core.content.IntentCompat
import dev.ktools.core.Apariencia
import dev.ktools.core.KtoolsTema
import dev.ktools.core.colores

class MainActivity : ComponentActivity() {
    private val vm: ArchivosViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        if (savedInstanceState == null) recibir(intent)
        val apariencia = Apariencia(this)
        setContent {
            val oscura = apariencia.esOscura()
            val esquema = remember(apariencia.tema, oscura, apariencia.negroPuro) {
                colores(this, apariencia.tema, oscura, apariencia.negroPuro)
            }
            // El tema elegido puede ser distinto al del sistema: las barras deben seguir al nuestro.
            LaunchedEffect(esquema) {
                val nada = Color.Transparent.toArgb()
                enableEdgeToEdge(SystemBarStyle.auto(nada, nada) { oscura }, SystemBarStyle.auto(nada, nada) { oscura })
                window.setBackgroundDrawable(ColorDrawable(esquema.background.toArgb()))
            }
            KtoolsTema(esquema, apariencia.estilo, apariencia.letra) { App(vm, apariencia) }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        recibir(intent)
    }

    /** Otra app compartió algo para guardarlo aquí. */
    private fun recibir(intent: Intent?) {
        val uris = when (intent?.action) {
            Intent.ACTION_SEND -> listOfNotNull(IntentCompat.getParcelableExtra(intent, Intent.EXTRA_STREAM, Uri::class.java))
            Intent.ACTION_SEND_MULTIPLE -> IntentCompat.getParcelableArrayListExtra(intent, Intent.EXTRA_STREAM, Uri::class.java).orEmpty()
            else -> emptyList()
        }
        if (uris.isNotEmpty()) vm.recibir(uris.take(500))
    }

    override fun onStop() {
        super.onStop()
        if (!isChangingConfigurations) {
            vm.bloquear()
            vm.alSalir()
        }
    }

    override fun onStart() {
        super.onStart()
        vm.alVolver()
    }
}
