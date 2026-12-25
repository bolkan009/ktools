package dev.ktools.galeria

import android.app.Activity
import android.app.ActivityManager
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
import androidx.compose.runtime.SideEffect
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

private const val MAXIMO_DE_ANDROID = 2000

/** Por petición; menos es más fácil de revisar. */
private const val MAXIMO_POR_VEZ = 500

/** Lo que las pantallas pueden hacer con las fotos. */
class Acciones(
    val compartir: (List<Medio>) -> Unit,
    val borrar: (List<Medio>) -> Unit,
    val restaurar: (List<Medio>) -> Unit,
    val borrarSiempre: (List<Medio>) -> Unit,
    val limpiar: (List<Medio>) -> Unit,
    val favorito: (List<Medio>) -> Unit,
    val editar: (Medio) -> Unit = {},
    val usarComo: (Medio) -> Unit = {},
    val etiquetar: (List<Medio>) -> Unit = {},
    val mover: (List<Medio>) -> Unit = {},
    val boveda: (List<Medio>) -> Unit = {},
    val prestar: (List<Medio>) -> Unit = {},
)

@Composable
fun App(vm: GaleriaViewModel, boveda: BovedaViewModel, apariencia: Apariencia, alEntregar: ((List<Uri>) -> Unit)?) {
    val contexto = LocalContext.current

    // Con el bloqueo activo, tampoco se ve en "recientes" ni en capturas de pantalla.
    val ventana = (contexto as? Activity)?.window
    val secreta = vm.bloqueoActivo || boveda.aLaVista || boveda.estado == BovedaViewModel.Estado.ABIERTA
    LaunchedEffect(secreta) {
        if (secreta) ventana?.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        else ventana?.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
    }
    var acceso by remember { mutableStateOf(Permisos.hayAcceso(contexto)) }
    var parcial by remember { mutableStateOf(Permisos.esParcial(contexto)) }
    var intentos by rememberSaveable { mutableIntStateOf(0) }

    fun revisar() {
        acceso = Permisos.hayAcceso(contexto)
        parcial = Permisos.esParcial(contexto)
        if (acceso) vm.recargar(soloSiCambio = true)
    }
    val pedir = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        intentos++
        revisar()
    }
    // Aquí, y no en su tarjeta: mientras se elige el archivo la app puede bloquearse y la tarjeta desaparece.
    val elegirPaquete = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { it?.let(vm::instalarPaquete) }
    SideEffect {
        vm.elegirPaquete = { runCatching { elegirPaquete.launch(arrayOf("application/zip", "application/octet-stream", "application/x-zip-compressed")) } }
    }
    // También cubre volver desde los ajustes del sistema.
    LifecycleResumeEffect(Unit) {
        revisar()
        onPauseOrDispose { }
    }

    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        val prestadas = vm.prestadas
        val prestado = prestadas != null || vm.bloqueada
        LaunchedEffect(prestado) {
            if (prestado) return@LaunchedEffect
            val sistema = contexto.getSystemService(ActivityManager::class.java)
            if (sistema.lockTaskModeState != ActivityManager.LOCK_TASK_MODE_NONE) runCatching { (contexto as? Activity)?.stopLockTask() }
        }
        if (vm.bloqueada) {
            PantallaBloqueo(vm)
        } else if (prestadas != null) {
            PantallaPrestar(vm, prestadas)
        } else if (acceso) {
            Galeria(vm, boveda, apariencia, alEntregar, parcial) { pedir.launch(Permisos.aPedir()) }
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
private fun Galeria(
    vm: GaleriaViewModel,
    boveda: BovedaViewModel,
    apariencia: Apariencia,
    alEntregar: ((List<Uri>) -> Unit)?,
    parcial: Boolean,
    alCambiarAcceso: () -> Unit,
) {
    val contexto = LocalContext.current
    val alcance = rememberCoroutineScope()
    val foco = LocalFocusManager.current
    var seccion by rememberSaveable { mutableIntStateOf(0) }
    var albumAbierto by rememberSaveable { mutableStateOf<Long?>(null) }
    var visorAbierto by rememberSaveable { mutableStateOf<Long?>(null) }
    var seleccion by remember { mutableStateOf<Set<Long>>(emptySet()) }
    var consulta by rememberSaveable { mutableStateOf<String?>(null) } // null: no se está buscando
    var ajustes by rememberSaveable { mutableStateOf(false) }
    var editando by remember { mutableStateOf<Medio?>(null) }
    var etiquetando by remember { mutableStateOf<List<Medio>?>(null) }
    var moviendo by remember { mutableStateOf<List<Medio>?>(null) }
    var porMover by remember { mutableStateOf<Pair<List<Medio>, String>?>(null) }
    var enBoveda by rememberSaveable { mutableStateOf(false) }
    var paraBoveda by remember { mutableStateOf<List<Medio>>(emptyList()) }
    var presentacion by remember { mutableStateOf(false) }
    var albumMantenido by remember { mutableStateOf<Album?>(null) }
    var limpiando by rememberSaveable { mutableStateOf(false) }
    var soloFavoritos by rememberSaveable { mutableStateOf(false) }
    var ultimaVista by remember { mutableStateOf<Long?>(null) }
    val lugares = remember { Lugares() }
    var confirmarPrestamo by remember { mutableStateOf<List<Medio>?>(null) }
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

    fun mover(lista: List<Medio>, destino: String) = vm.mover(lista, destino) { bien ->
        seleccion = emptySet()
        Toast.makeText(contexto, contexto.getString(R.string.movidas, bien, lista.size), Toast.LENGTH_LONG).show()
    }
    val permisoMover = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { r ->
        porMover?.let { (lista, destino) -> if (r.resultCode == Activity.RESULT_OK) mover(lista, destino) }
        porMover = null
    }
    fun pedirMover(lista: List<Medio>, destino: String) {
        if (!hayPapelera) return mover(lista, destino)
        porMover = lista to destino
        val peticion = MediaStore.createWriteRequest(contexto.contentResolver, lista.map { it.uri })
        permisoMover.launch(IntentSenderRequest.Builder(peticion.intentSender).build())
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

    fun conCopia(medio: Medio, accion: (Uri) -> Unit) {
        if (envio?.isActive == true) return
        avanceEnvio = 0f
        envio = alcance.launch {
            try {
                accion(Compartir.copias(contexto, listOf(medio)) { avanceEnvio = it }[0])
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                avisar(R.string.error_compartir)
            } finally {
                envio = null
            }
        }
    }
    fun usarComo(medio: Medio) = conCopia(medio) { uri ->
        val uso = Intent(Intent.ACTION_ATTACH_DATA).setDataAndType(uri, "image/*").putExtra("mimeType", "image/*")
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        contexto.startActivity(Intent.createChooser(uso, null))
    }

    // En Android 11+ el propio sistema pide confirmar cada una de estas acciones.
    fun pedirAlSistema(medios: List<Medio>, papelera: Boolean?) {
        if (!hayPapelera || medios.isEmpty()) return
        val cr = contexto.contentResolver
        val uris = medios.take(MAXIMO_DE_ANDROID).map { it.uri }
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
            editar = { editando = it },
            usarComo = ::usarComo,
            etiquetar = { etiquetando = it },
            mover = { moviendo = it },
            boveda = {
                paraBoveda = it
                enBoveda = true
            },
            prestar = { if (hayBloqueoDePantalla(contexto)) confirmarPrestamo = it else avisar(R.string.bloqueo_sin_pin) },
        )
    }

    val enPapelera = seccion == 2
    val palabraFoto = stringResource(R.string.foto)
    val palabraVideo = stringResource(R.string.video)
    val encontrados by produceState(Encontrados(), vm.medios, vm.etiquetas, consulta, vm.textos.leyendo) {
        val texto = consulta
        if (texto.isNullOrBlank()) {
            value = Encontrados()
        } else {
            delay(120) // espera a que se deje de escribir
            val enTexto = vm.fotosConTexto(texto)
            val exactos = withContext(Dispatchers.Default) { Busqueda.filtrar(vm.medios, texto, palabraFoto, palabraVideo, vm.etiquetas, enTexto) }
            value = Encontrados(exactos)
            if (!vm.paqueteListo) return@produceState
            delay(250)
            val porId = vm.medios.associateBy { it.id }
            val yaEstan = exactos.mapTo(HashSet()) { it.id }
            value = Encontrados(exactos, vm.parecidas(texto).filter { it !in yaEstan }.mapNotNull(porId::get))
        }
    }
    val buscando = consulta != null
    LaunchedEffect(buscando, vm.descripciones.leyendo) { if (!buscando) vm.cerrarBuscador() }
    val existentes = remember(vm.todos) { vm.todos.mapTo(HashSet()) { it.id } }
    val visibles = remember(seccion, albumAbierto, vm.medios, vm.papelera, vm.conUbicacion, vm.favoritos, vm.duplicados, vm.orden, consulta, encontrados, soloFavoritos) {
        val lista = when {
            consulta != null -> encontrados.exactos
            enPapelera -> vm.papelera
            seccion == PRIVACIDAD -> vm.conUbicacion
            albumAbierto == DUPLICADOS -> vm.duplicados.orEmpty().filter { it.id in existentes }
            albumAbierto == FAVORITOS -> vm.medios.filter { it.id in vm.favoritos }
            albumAbierto != null -> vm.medios.filter { it.albumId == albumAbierto && (!soloFavoritos || it.id in vm.favoritos) }
            seccion == 0 && soloFavoritos -> vm.medios.filter { it.id in vm.favoritos }
            else -> vm.medios
        }
        ordenar(lista, vm.orden) + if (consulta != null) encontrados.parecidos else emptyList()
    }
    val elegidos = remember(visibles, seleccion) { visibles.filter { it.id in seleccion } }

    // Si se borra lo último del álbum abierto, se vuelve a la lista.
    LaunchedEffect(visibles, vm.cargando) {
        if (!vm.cargando && visibles.isEmpty()) {
            if (albumAbierto != DUPLICADOS && !soloFavoritos) albumAbierto = null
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
            alPresentar = {
                visibles.firstOrNull { !it.esVideo }?.let {
                    presentacion = true
                    visorAbierto = it.id
                }
            },
            alAbrirBoveda = { enBoveda = true },
            alMantenerAlbum = { albumMantenido = it },
            eligiendo = alEntregar != null,
            alLimpiezaRapida = {
                vm.abrirLimpieza()
                limpiando = true
            },
            soloFavoritos = soloFavoritos,
            alFiltrarFavoritos = { soloFavoritos = it },
            ultimaVista = ultimaVista,
            lugares = lugares,
            albumAbierto = albumAbierto,
            alAbrirAlbum = { albumAbierto = it; seleccion = emptySet() },
            visibles = visibles,
            hayParecidas = buscando && encontrados.parecidos.isNotEmpty(),
            elegidos = elegidos,
            seleccion = seleccion,
            alSeleccionar = { seleccion = it },
            alAbrir = {
                foco.clearFocus() // cierra el teclado si se estaba buscando
                if (alEntregar != null) conCopia(it) { uri -> alEntregar(listOf(uri)) } else visorAbierto = it.id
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
            Visor(visibles, abierto, enPapelera, vm.favoritos, acciones, presentacion = presentacion, lugar = lugares::de, alVer = { ultimaVista = it.id }) {
                visorAbierto = null
                presentacion = false
            }
        }
    }

    AnimatedVisibility(
        ajustes,
        enter = fadeIn(tween(200)) + slideInHorizontally(tween(260)) { it / 6 },
        exit = fadeOut(tween(160)) + slideOutHorizontally(tween(200)) { it / 6 },
    ) { PantallaAjustes(vm, apariencia) { ajustes = false } }
    if (limpiando) PantallaLimpieza(vm, acciones.borrar) { limpiando = false }
    editando?.let { m ->
        PantallaEditor(m, { editando = null }) { bien ->
            editando = null
            avisar(if (bien) R.string.copia_guardada else R.string.error_editar)
            if (bien) {
                visorAbierto = null
                vm.recargar(espera = 300)
            }
        }
    }
    etiquetando?.let { DialogoEtiquetas(vm, it) { etiquetando = null } }
    moviendo?.let { lista ->
        DialogoMover(vm, { moviendo = null }) { destino ->
            moviendo = null
            visorAbierto = null
            pedirMover(lista, destino)
        }
    }
    albumMantenido?.let { a ->
        val oculto = a.id in vm.ocultos
        Dialogo(
            if (oculto) R.string.mostrar_album else R.string.ocultar_album, R.string.ocultar_texto,
            if (oculto) R.string.mostrar else R.string.ocultar, { albumMantenido = null },
        ) { vm.alternarOculto(a.id) }
    }
    if (enBoveda) {
        PantallaBoveda(boveda, paraBoveda, alGuardar = { guardados ->
            paraBoveda = emptyList()
            seleccion = emptySet()
            visorAbierto = null
            // El original se borra del todo: en la papelera seguiría a la vista de otras apps.
            if (hayPapelera) pedirAlSistema(guardados, null) else confirmarBorrado = guardados
        }) {
            enBoveda = false
            paraBoveda = emptyList()
        }
    }
    envio?.let { PreparandoEnvio(avanceEnvio) { it.cancel() } }
    confirmarPrestamo?.let { medios ->
        Dialogo(R.string.prestar, R.string.prestar_texto, R.string.empezar, { confirmarPrestamo = null }) { vm.prestar(medios) }
    }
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

/** Lo que coincide con las palabras y, si está el paquete opcional, lo que se parece a la descripción. */
private class Encontrados(val exactos: List<Medio> = emptyList(), val parecidos: List<Medio> = emptyList())
