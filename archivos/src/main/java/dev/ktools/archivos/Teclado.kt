package dev.ktools.archivos

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController

/** Baja el teclado y deja de escribir. */
@Composable
fun recordarRecoger(): () -> Unit {
    val foco = LocalFocusManager.current
    val teclado = LocalSoftwareKeyboardController.current
    return remember(foco, teclado) { { teclado?.hide(); foco.clearFocus() } }
}

/**
 * Con el teclado a la vista, «atrás» solo lo baja. Android ya lo hace, pero desde la versión 13 gana quien se apunta el último:
 * si al escribir aparecen resultados, la pantalla se apunta después del teclado y se cerraba la búsqueda en vez de él.
 * Va junto al campo de texto, para quedar por delante de los «atrás» de la pantalla.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AtrasBajaElTeclado() {
    BackHandler(enabled = WindowInsets.isImeVisible, onBack = recordarRecoger())
}
