package dev.ktools.galeria

import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.provider.MediaStore
import android.provider.Settings
import android.view.WindowManager
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.LifecycleResumeEffect
import dev.ktools.core.Apariencia
import dev.ktools.core.TituloPuntos
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

const val PRIVACIDAD = 3

/** Android no acepta más de 2000 archivos por petición, y menos es más fácil de revisar. */
private const val MAXIMO_POR_VEZ = 500

/** Lo que las pantallas pueden hacer con las fotos. */
class Acciones(
    val compartir: (List<Medio>) -> Unit,
    val borrar: (List<Medio>) -> Unit,
    val restaurar: (List<Medio>) -> Unit,
    val borrarSiempre: (List<Medio>) -> Unit,
    val limpiar: (List<Medio>) -> Unit,
    val favorito: (List<Medio>) -> Unit,
)

@Composable
fun App(vm: GaleriaViewModel, apariencia: Apariencia) {
    val contexto = LocalContext.current

    // Con el bloqueo activo, tampoco se ve en "recientes" ni en capturas de pantalla.
    val ventana = (contexto as? Activity)?.window
    LaunchedEffect(vm.bloqueoActivo) {
        if (vm.bloqueoActivo) ventana?.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        else ventana?.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
    }
    var acceso by remember { mutableStateOf(Permisos.hayAcceso(contexto)) }
    var parcial by remember { mutableStateOf(Permisos.esParcial(contexto)) }
    var intentos by rememberSaveable { mutableIntStateOf(0) }

    fun revisar() {
        acceso = Permisos.hayAcceso(contexto)
        parcial = Permisos.esParcial(contexto)
        if (acceso) vm.recargar()
    }
    val pedir = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        intentos++
        revisar()
    }
    // También cubre volver desde los ajustes del sistema.
    LifecycleResumeEffect(Unit) {
        revisar()
        onPauseOrDispose { }
    }

    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        if (vm.bloqueada) {
            PantallaBloqueo(vm)
        } else if (acceso) {
            Galeria(vm, apariencia, parcial) { pedir.launch(Permisos.aPedir()) }
        } else {
            PantallaPermiso(
                mostrarAjustes = intentos >= 2,
                alPedir = { pedir.launch(Permisos.aPedir()) },
                alAbrirAjustes = {
                    contexto.startActivity(
                        Intent(
                            Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                            Uri.fromParts("package", contexto.packageName, null),
                        ),
                    )
                },
            )
        }
    }
}

@Composable
private fun PantallaPermiso(mostrarAjustes: Boolean, alPedir: () -> Unit, alAbrirAjustes: () -> Unit) {
    Column(
        Modifier.fillMaxSize().safeDrawingPadding().padding(28.dp),
        verticalArrangement = Arrangement.spacedBy(20.dp, androidx.compose.ui.Alignment.CenterVertically),
    ) {
        TituloPuntos(stringResource(R.string.app_name), tamano = 40.sp)
        Text(stringResource(R.string.permiso_titulo), style = MaterialTheme.typography.titleLarge)
        Text(
            stringResource(R.string.permiso_texto),
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Button(onClick = if (mostrarAjustes) alAbrirAjustes else alPedir) {
            Text(stringResource(if (mostrarAjustes) R.string.abrir_ajustes else R.string.permitir))
        }
    }
}

@Composable
private fun Galeria(vm: GaleriaViewModel, apariencia: Apariencia, parcial: Boolean, alCambiarAcceso: () -> Unit) {
    val contexto = LocalContext.current
    val alcance = rememberCoroutineScope()
    val foco = LocalFocusManager.current
    var seccion by rememberSaveable { mutableIntStateOf(0) }
    var albumAbierto by rememberSaveable { mutableStateOf<Long?>(null) }
    var visorAbierto by rememberSaveable { mutableStateOf<Long?>(null) }
    var seleccion by remember { mutableStateOf<Set<Long>>(emptySet()) }
    var consulta by rememberSaveable { mutableStateOf<String?>(null) } // null: no se está buscando
    var ajustes by rememberSaveable { mutableStateOf(false) }
    var confirmarBorrado by remember { mutableStateOf<List<Medio>?>(null) }
    var confirmarLimpieza by remember { mutableStateOf<List<Medio>?>(null) }
    var porLimpiar by remember { mutableStateOf<List<Medio>>(emptyList()) }
    var confirmarEnvio by remember { mutableStateOf<List<Medio>?>(null) }

    fun avisar(texto: Int) = Toast.makeText(contexto, texto, Toast.LENGTH_LONG).show()

    val confirmacionSistema = rememberLauncherForActivityResult(
        ActivityResultContracts.StartIntentSenderForResult(),
    ) { resultado ->
        if (resultado.resultCode == Activity.RESULT_OK) {
            seleccion = emptySet()
            vm.recargar()
        }
    }

    fun limpiar(medios: List<Medio>) = vm.limpiarUbicacion(medios) { limpias, fallidas ->
        val texto = if (fallidas == 0) contexto.resources.getQuantityString(R.plurals.limpias, limpias, limpias)
        else contexto.getString(R.string.limpias_parcial, limpias, fallidas)
        Toast.makeText(contexto, texto, Toast.LENGTH_LONG).show()
    }
    val permisoEscritura = rememberLauncherForActivityResult(
        ActivityResultContracts.StartIntentSenderForResult(),
    ) { resultado ->
        if (resultado.resultCode == Activity.RESULT_OK) {
            seleccion = emptySet()
            limpiar(porLimpiar)
        }
        porLimpiar = emptyList()
    }
    fun pedirLimpieza(medios: List<Medio>) {
        if (!hayPapelera) {
            seleccion = emptySet()
            limpiar(medios)
            return
        }
        porLimpiar = medios
        val peticion = MediaStore.createWriteRequest(contexto.contentResolver, medios.map { it.uri })
        permisoEscritura.launch(IntentSenderRequest.Builder(peticion.intentSender).build())
    }

    var envio by remember { mutableStateOf<Job?>(null) }
    var avanceEnvio by remember { mutableFloatStateOf(0f) }
    fun enviar(medios: List<Medio>, aunSinLimpiar: Boolean = false) {
        if (envio?.isActive == true) return
        avanceEnvio = 0f
        envio = alcance.launch {
            try {
                contexto.startActivity(Compartir.preparar(contexto, medios, aunSinLimpiar) { avanceEnvio = it })
                seleccion = emptySet()
            } catch (e: Compartir.SinLimpiar) {
                confirmarEnvio = medios
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                avisar(R.string.error_compartir)
            } finally {
                envio = null
            }
        }
    }

    // En Android 11+ el propio sistema pide confirmar cada una de estas acciones.
    fun pedirAlSistema(medios: List<Medio>, papelera: Boolean?) {
        if (!hayPapelera || medios.isEmpty()) return
        val cr = contexto.contentResolver
        val uris = medios.map { it.uri }
        try {
            val peticion = if (papelera == null) MediaStore.createDeleteRequest(cr, uris)
            else MediaStore.createTrashRequest(cr, uris, papelera)
            confirmacionSistema.launch(IntentSenderRequest.Builder(peticion.intentSender).build())
        } catch (e: Exception) {
            avisar(R.string.error_borrar)
        }
    }

    fun borrarSinPapelera(medios: List<Medio>) {
        alcance.launch {
            val completo = withContext(Dispatchers.IO) {
                medios.map { m ->
                    try {
                        contexto.contentResolver.delete(m.uri, null, null) > 0
                    } catch (e: Exception) {
                        false
                    }
                }.all { it }
            }
            if (!completo) avisar(R.string.error_borrar)
            seleccion = emptySet()
            vm.recargar()
        }
    }

    val acciones = remember(contexto) {
        Acciones(
            compartir = { enviar(it) },
            borrar = { if (hayPapelera) pedirAlSistema(it, true) else confirmarBorrado = it },
            restaurar = { pedirAlSistema(it, false) },
            borrarSiempre = { pedirAlSistema(it, null) },
            limpiar = { confirmarLimpieza = it.take(MAXIMO_POR_VEZ) },
            favorito = vm::alternarFavoritos,
        )
    }

    val enPapelera = seccion == 2
    val palabraFoto = stringResource(R.string.foto)
    val palabraVideo = stringResource(R.string.video)
    val encontrados by produceState(emptyList<Medio>(), vm.medios, consulta) {
        val texto = consulta
        if (texto.isNullOrBlank()) {
            value = emptyList()
        } else {
            delay(120) // espera a que se deje de escribir
            value = withContext(Dispatchers.Default) { Busqueda.filtrar(vm.medios, texto, palabraFoto, palabraVideo) }
        }
    }
    val visibles = remember(seccion, albumAbierto, vm.medios, vm.papelera, vm.conUbicacion, vm.favoritos, consulta, encontrados) {
        when {
            consulta != null -> encontrados
            enPapelera -> vm.papelera
            seccion == PRIVACIDAD -> vm.conUbicacion
            albumAbierto == FAVORITOS -> vm.medios.filter { it.id in vm.favoritos }
            albumAbierto != null -> vm.medios.filter { it.albumId == albumAbierto }
            else -> vm.medios
        }
    }
    val elegidos = remember(visibles, seleccion) { visibles.filter { it.id in seleccion } }

    // Si se borra lo último del álbum abierto, se vuelve a la lista.
    LaunchedEffect(visibles, vm.cargando) {
        if (!vm.cargando && visibles.isEmpty()) {
            albumAbierto = null
            visorAbierto = null
        }
    }

    Box(Modifier.fillMaxSize()) {
        PantallaPrincipal(
            vm = vm,
            seccion = seccion,
            alCambiarSeccion = { seccion = it; albumAbierto = null; seleccion = emptySet(); consulta = null },
            consulta = consulta,
            alBuscar = { consulta = it; seleccion = emptySet() },
            alAbrirAjustes = { ajustes = true },
            albumAbierto = albumAbierto,
            alAbrirAlbum = { albumAbierto = it; seleccion = emptySet() },
            visibles = visibles,
            elegidos = elegidos,
            seleccion = seleccion,
            alSeleccionar = { seleccion = it },
            alAbrir = {
                foco.clearFocus() // cierra el teclado si se estaba buscando
                visorAbierto = it.id
            },
            acciones = acciones,
            parcial = parcial,
            alCambiarAcceso = alCambiarAcceso,
        )
        BackHandler(enabled = albumAbierto != null) { albumAbierto = null }
        BackHandler(enabled = consulta != null) { consulta = null }
        BackHandler(enabled = seleccion.isNotEmpty()) { seleccion = emptySet() }

        val abierto = visorAbierto
        if (abierto != null && visibles.isNotEmpty()) {
            Visor(visibles, abierto, enPapelera, vm.favoritos, acciones) { visorAbierto = null }
        }
    }

    AnimatedVisibility(
        ajustes,
        enter = fadeIn(tween(200)) + slideInHorizontally(tween(260)) { it / 6 },
        exit = fadeOut(tween(160)) + slideOutHorizontally(tween(200)) { it / 6 },
    ) { PantallaAjustes(vm, apariencia) { ajustes = false } }
    envio?.let { PreparandoEnvio(avanceEnvio) { it.cancel() } }
    confirmarBorrado?.let { medios ->
        Dialogo(R.string.borrar_siempre, R.string.borrar_aviso, R.string.borrar, { confirmarBorrado = null }) {
            borrarSinPapelera(medios)
        }
    }
    confirmarLimpieza?.let { medios ->
        Dialogo(
            R.string.limpiar_titulo, R.string.limpiar_aviso, R.string.limpiar, { confirmarLimpieza = null },
        ) { pedirLimpieza(medios) }
    }
    confirmarEnvio?.let { medios ->
        Dialogo(
            R.string.sin_limpiar_titulo, R.string.sin_limpiar_texto, R.string.compartir_igual,
            { confirmarEnvio = null },
        ) { enviar(medios, aunSinLimpiar = true) }
    }
}

/** Solo aparece si tarda: con fotos normales ni se nota. */
@Composable
private fun PreparandoEnvio(avance: Float, alCancelar: () -> Unit) {
    var tarda by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        delay(400)
        tarda = true
    }
    if (!tarda) return
    AlertDialog(
        onDismissRequest = {},
        title = { Text(stringResource(R.string.preparando)) },
        text = {
            LinearProgressIndicator(
                progress = { avance },
                modifier = Modifier.fillMaxWidth(),
                color = MaterialTheme.colorScheme.secondary,
                trackColor = MaterialTheme.colorScheme.outlineVariant,
            )
        },
        confirmButton = { TextButton(onClick = alCancelar) { Text(stringResource(R.string.cancelar)) } },
    )
}

@Composable
private fun Dialogo(titulo: Int, texto: Int, aceptar: Int, alCerrar: () -> Unit, alAceptar: () -> Unit) {
    AlertDialog(
        onDismissRequest = alCerrar,
        title = { Text(stringResource(titulo)) },
        text = { Text(stringResource(texto)) },
        confirmButton = {
            TextButton(onClick = { alCerrar(); alAceptar() }) {
                Text(stringResource(aceptar), color = MaterialTheme.colorScheme.tertiary)
            }
        },
        dismissButton = { TextButton(onClick = alCerrar) { Text(stringResource(R.string.cancelar)) } },
    )
}
