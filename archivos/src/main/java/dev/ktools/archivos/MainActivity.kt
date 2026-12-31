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
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.core.content.IntentCompat
import androidx.lifecycle.lifecycleScope
import dev.ktools.core.Apariencia
import dev.ktools.core.KtoolsTema
import dev.ktools.core.colores
import dev.ktools.core.esquema
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class MainActivity : ComponentActivity() {
    private val vm: ArchivosViewModel by viewModels()
    private var paquete by mutableStateOf<PaqueteLeido?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        if (savedInstanceState == null) recibir(intent)
        val apariencia = Apariencia(this)
        setContent {
            val oscuro = apariencia.esOscura()
            // Un tema de paquete manda sobre el de la app, y trae su propio fondo.
            val propio = paquete?.temas?.firstOrNull { it.id == vm.ajustes.temaPaquete }
            val oscura = if (propio != null) TemaPropio.luz(propio.fondo) < .5f else oscuro
            val deLaApp = remember(apariencia.tema, oscuro, apariencia.negroPuro) { colores(this, apariencia.tema, oscuro, apariencia.negroPuro) }
            val esquema = remember(deLaApp, propio) { propio?.tonos?.let { esquema(it, oscura) } ?: deLaApp }
            val campo = remember(esquema, propio) { propio ?: temaDelCampo("${apariencia.tema.name}-${if (oscura) "oscuro" else "claro"}", esquema) }
            // El tema elegido puede ser distinto al del sistema: las barras deben seguir al nuestro.
            LaunchedEffect(esquema) {
                val nada = Color.Transparent.toArgb()
                enableEdgeToEdge(SystemBarStyle.auto(nada, nada) { oscura }, SystemBarStyle.auto(nada, nada) { oscura })
                window.setBackgroundDrawable(ColorDrawable(esquema.background.toArgb()))
            }
            KtoolsTema(esquema, apariencia.estilo, apariencia.letra) {
                CompositionLocalProvider(LocalCampo provides campo, LocalMarcos provides (paquete?.marcos ?: SIN_DIBUJOS)) { App(vm, apariencia, paquete) }
            }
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
        lifecycleScope.launch { paquete = withContext(Dispatchers.IO) { Paquetes.buscar(this@MainActivity) } }
    }

    private companion object { val SIN_DIBUJOS = Marcos() }
}
