package dev.ktools.galeria

import android.graphics.drawable.ColorDrawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import dev.ktools.core.Apariencia
import dev.ktools.core.KtoolsTema
import dev.ktools.core.colores
import dev.ktools.core.esquema

/** Aplica el tema elegido y mantiene las barras del teléfono a juego. */
fun ComponentActivity.contenidoConTema(vm: GaleriaViewModel? = null, contenido: @Composable (Apariencia) -> Unit) {
    val apariencia = Apariencia(this)
    pedirMasCuadros()
    setContent {
        val modoOscuro = apariencia.esOscura()
        // Un tema de la Edición K manda sobre el de la app, y trae su propio fondo.
        val edicion = vm?.edicion
        val propio = edicion?.temas?.firstOrNull { it.id == vm.temaEdicion }
        val oscura = if (propio != null) luz(propio.fondo) < .5f else modoOscuro
        val tema = temaQueToca(apariencia.tema, edicion)
        val esquema = remember(tema, oscura, apariencia.negroPuro, propio) {
            propio?.tonos?.let { esquema(it, oscura) } ?: colores(this, tema, oscura, apariencia.negroPuro && edicion != null)
        }
        val campo = remember(esquema, propio) { propio ?: temaDelCampo(tema, oscura, esquema) }
        // El tema elegido puede ser distinto al del sistema: las barras deben seguir al nuestro.
        LaunchedEffect(esquema) {
            val transparente = Color.Transparent.toArgb()
            enableEdgeToEdge(
                SystemBarStyle.auto(transparente, transparente) { oscura },
                SystemBarStyle.auto(transparente, transparente) { oscura },
            )
            window.setBackgroundDrawable(ColorDrawable(esquema.background.toArgb()))
        }
        KtoolsTema(esquema, apariencia.estilo, apariencia.letra) {
            CompositionLocalProvider(LocalCampo provides campo) { contenido(apariencia) }
        }
    }
}

/** Pide la frecuencia más alta de la pantalla: hay teléfonos de 90 o 120 Hz que dejan en 60 a las apps que no la piden. */
private fun ComponentActivity.pedirMasCuadros() {
    @Suppress("DEPRECATION")
    val pantalla = (if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) display else windowManager.defaultDisplay) ?: return
    val actual = pantalla.mode
    val mejor = pantalla.supportedModes
        .filter { it.physicalWidth == actual.physicalWidth && it.physicalHeight == actual.physicalHeight }
        .maxByOrNull { it.refreshRate } ?: return
    if (mejor.refreshRate > 61f) window.attributes = window.attributes.apply { preferredDisplayModeId = mejor.modeId }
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
        vm.recargar(soloSiCambio = true) // mientras se prepara la pantalla ya se va leyendo la lista
        contenidoConTema(vm) {
            // Quien solo viene a elegir una foto para otra app no tiene por qué configurar nada.
            if (it.configurada || eleccion) App(vm, boveda, it, if (eleccion) ::entregar else null) else PantallaBienvenida(it, vm.edicion)
        }
    }

    @Suppress("DEPRECATION") // en Android 14+ solo llegan los dos avisos que usamos
    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        if (level >= TRIM_MEMORY_UI_HIDDEN) Imagenes.liberar(todo = level >= TRIM_MEMORY_BACKGROUND)
    }

    override fun onStart() {
        super.onStart()
        vm.buscarEdicion() // pudo instalarse o quitarse mientras tanto
    }

    override fun onStop() {
        super.onStop()
        if (!isChangingConfigurations) {
            vm.bloquear()
            boveda.cerrar()
        }
    }
}
