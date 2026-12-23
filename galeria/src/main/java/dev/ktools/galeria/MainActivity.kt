package dev.ktools.galeria

import android.graphics.drawable.ColorDrawable
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import dev.ktools.core.Apariencia
import dev.ktools.core.KtoolsTema
import dev.ktools.core.colores

/** Aplica el tema elegido y mantiene las barras del teléfono a juego. */
fun ComponentActivity.contenidoConTema(contenido: @Composable (Apariencia) -> Unit) {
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
        KtoolsTema(esquema, apariencia.titulosDePuntos) { contenido(apariencia) }
    }
}

open class MainActivity : ComponentActivity() {
    private val vm: GaleriaViewModel by viewModels()
    private val boveda: BovedaViewModel by viewModels()

    /** true si otra app nos pidió elegir una foto. */
    protected open val eleccion = false
    protected open fun entregar(uris: List<Uri>) = Unit

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        contenidoConTema { App(vm, boveda, it, if (eleccion) ::entregar else null) }
    }

    @Suppress("DEPRECATION") // en Android 14+ solo llegan los dos avisos que usamos
    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        if (level >= TRIM_MEMORY_UI_HIDDEN) Imagenes.liberar(todo = level >= TRIM_MEMORY_BACKGROUND)
    }

    override fun onStop() {
        super.onStop()
        if (!isChangingConfigurations) {
            vm.bloquear()
            boveda.cerrar()
        }
    }
}
