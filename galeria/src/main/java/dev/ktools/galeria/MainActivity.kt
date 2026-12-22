package dev.ktools.galeria

import android.graphics.drawable.ColorDrawable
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
import dev.ktools.core.Apariencia
import dev.ktools.core.KtoolsTema
import dev.ktools.core.colores

class MainActivity : ComponentActivity() {
    private val vm: GaleriaViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val apariencia = Apariencia(this)
        setContent {
            val oscura = apariencia.esOscura()
            val esquema = remember(apariencia.tema, oscura, apariencia.negroPuro) {
                colores(this, apariencia.tema, oscura, apariencia.negroPuro)
            }
            // El tema elegido puede ser distinto al del sistema: las barras deben seguir al nuestro.
            LaunchedEffect(esquema) {
                val transparente = Color.Transparent.toArgb()
                enableEdgeToEdge(
                    SystemBarStyle.auto(transparente, transparente) { oscura },
                    SystemBarStyle.auto(transparente, transparente) { oscura },
                )
                window.setBackgroundDrawable(ColorDrawable(esquema.background.toArgb()))
            }
            KtoolsTema(esquema, apariencia.titulosDePuntos) { App(vm, apariencia) }
        }
    }

    override fun onStop() {
        super.onStop()
        if (!isChangingConfigurations) vm.bloquear()
    }
}
