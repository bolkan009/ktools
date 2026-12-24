package dev.ktools.archivos

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.os.Build
import android.provider.Settings
import android.view.WindowManager
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Button
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.LifecycleResumeEffect
import dev.ktools.core.Apariencia
import dev.ktools.core.TituloPuntos
import kotlinx.coroutines.delay
import java.io.File

/** Lo que se abre encima de las listas. */
sealed interface Hoja {
    data object Nueva : Hoja
    data object ArchivoNuevo : Hoja
    data class Renombrar(val lista: List<Entrada>) : Hoja
    data class Comprimir(val lista: List<Entrada>) : Hoja
    data class Detalles(val lista: List<Entrada>) : Hoja
    data class Clave(val f: File, val cifrar: Boolean) : Hoja
    data class NuevaCifrada(val padre: File) : Hoja
    data class Sacar(val s: SitioCifrado) : Hoja
    data class NuevaAjena(val s: SitioAjeno) : Hoja
    data class RenombrarAjeno(val s: SitioAjeno, val d: Documento) : Hoja
    data class AbrirComo(val f: File) : Hoja
    data object Licencias : Hoja
    data class Fallos(val lista: List<Pair<String, Motivo>>) : Hoja
}

@Composable
fun App(vm: ArchivosViewModel, apariencia: Apariencia) {
    val contexto = LocalContext.current
    // Con el bloqueo activo, o en una carpeta cifrada, tampoco se ve en "recientes" ni en capturas de pantalla.
    val ventana = (contexto as? Activity)?.window
    val oculta = vm.ajustes.bloqueo || vm.sitio is SitioCifrado
    LaunchedEffect(oculta) {
        if (oculta) ventana?.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        else ventana?.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
    }
    var acceso by remember { mutableStateOf(Permisos.hay(contexto)) }
    fun revisar() {
        acceso = Permisos.hay(contexto)
        if (acceso) vm.refrescar()
    }
    var intentos by rememberSaveable { mutableStateOf(0) }
    val pedir = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { intentos++; revisar() }
    LifecycleResumeEffect(Unit) {
        revisar()
        onPauseOrDispose { }
    }
    fun aAjustesDelSistema() {
        runCatching { contexto.startActivity(Permisos.pantallaDelSistema(contexto)) }
            .onFailure { if (Build.VERSION.SDK_INT >= 30) contexto.startActivity(Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION)) }
    }
    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        when {
            vm.bloqueada -> PantallaBloqueo(vm)
            acceso -> Explorador(vm, apariencia)
            else -> PantallaPermiso {
                if (Build.VERSION.SDK_INT >= 30 || intentos >= 2) aAjustesDelSistema()
                else pedir.launch(arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE, Manifest.permission.WRITE_EXTERNAL_STORAGE))
            }
        }
    }
}

@Composable
private fun PantallaPermiso(alPedir: () -> Unit) = Column(
    Modifier.fillMaxSize().safeDrawingPadding().padding(28.dp),
    verticalArrangement = Arrangement.spacedBy(20.dp, Alignment.CenterVertically),
) {
    TituloPuntos(stringResource(R.string.marca), tamano = 40.sp)
    Text(stringResource(R.string.permiso_titulo), style = MaterialTheme.typography.titleLarge)
    Text(
        stringResource(if (Build.VERSION.SDK_INT >= 30) R.string.permiso_texto else R.string.permiso_texto_viejo),
        style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    Button(onClick = alPedir) { Text(stringResource(R.string.permitir)) }
}

@Composable
private fun Explorador(vm: ArchivosViewModel, apariencia: Apariencia) {
    val contexto = LocalContext.current
    var ajustes by rememberSaveable { mutableStateOf(false) }
    var hoja by remember { mutableStateOf<Hoja?>(null) }
    var zip by remember { mutableStateOf<File?>(null) }
    var texto by remember { mutableStateOf<File?>(null) }

    fun abrir(e: Entrada) {
        val f = e.archivo
        when {
            e.esCarpeta && Boveda.es(f) -> vm.entrarCifrada(f)
            e.esCarpeta -> vm.abrir(Origen.Carpeta(e.ruta))
            Zips.abre(e.nombre) -> zip = f
            Boveda.esSuyo(e.nombre) && Boveda.es(f.parentFile!!) -> vm.entrarCifrada(f.parentFile!!)
            f.name.endsWith(Cifrado.EXTENSION, ignoreCase = true) -> hoja = Hoja.Clave(f, cifrar = false)
            esTexto(e.nombre) && e.tamano <= Textos.MAXIMO -> texto = f
            !Abrir.con(contexto, f) -> hoja = Hoja.AbrirComo(f)
        }
    }

    // La primera operación larga es el momento de explicar para qué sirve la notificación.
    val pedirAviso = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }
    var pedido by rememberSaveable { mutableStateOf(false) }
    val tarea = Tareas.actual
    LaunchedEffect(tarea) {
        if (tarea == null || pedido || Build.VERSION.SDK_INT < 33) return@LaunchedEffect
        delay(4000)
        pedido = true
        pedirAviso.launch(Manifest.permission.POST_NOTIFICATIONS)
    }

    BackHandler(enabled = vm.puedeVolver) { vm.atras() }
    Column(Modifier.fillMaxSize().statusBarsPadding()) {
        Box(Modifier.weight(1f)) {
            val s = vm.sitio
            when {
                s is SitioCifrado -> PantallaCifrada(vm, s) { hoja = it }
                s is SitioAjeno -> PantallaAjena(vm, s) { hoja = it }
                vm.comparacion != null -> PantallaComparar(vm, vm.comparacion!!) { hoja = it }
                vm.mapa != null -> PantallaMapa(vm, vm.mapa!!)
                vm.seccion == INICIO -> PantallaInicio(vm, { ajustes = true }, { hoja = it }, ::abrir)
                vm.seccion == CARPETAS -> PantallaCarpetas(vm, ::abrir, { hoja = it }) { ajustes = true }
                vm.seccion == PAPELERA -> PantallaPapelera(vm)
                else -> PantallaEspacio(vm)
            }
        }
        BarraTarea()
        BarraAviso(vm) { hoja = Hoja.Fallos(it) }
        BarraPegar(vm)
        BarraComparar(vm)
        val p = vm.panel
        val sitio = vm.sitio
        if (sitio != null && sitio.seleccion.isNotEmpty()) {
            BarraSitio(vm, sitio) { hoja = it }
        } else if (sitio == null && vm.seccion == CARPETAS && p.seleccion.isNotEmpty()) {
            BarraInferior {
                AccionBarra(R.string.copiar) { vm.tomar(mover = false) }
                AccionBarra(R.string.mover) { vm.tomar(mover = true) }
                AccionBarra(R.string.renombrar) { hoja = Hoja.Renombrar(p.elegidas) }
                AccionBarra(R.string.comprimir) { hoja = Hoja.Comprimir(p.elegidas) }
            }
        } else {
            BarraInferior {
                Pestana(R.string.inicio, vm.seccion == INICIO, Modifier.weight(1f)) { vm.irASeccion(INICIO) }
                Pestana(R.string.archivos, vm.seccion == CARPETAS, Modifier.weight(1f)) { vm.irASeccion(CARPETAS) }
                Pestana(R.string.papelera, vm.seccion == PAPELERA, Modifier.weight(1f)) { vm.irASeccion(PAPELERA) }
                Pestana(R.string.espacio, vm.seccion == ESPACIO, Modifier.weight(1f)) { vm.irASeccion(ESPACIO) }
            }
        }
    }

    AnimatedVisibility(
        ajustes,
        enter = fadeIn(tween(200)) + slideInHorizontally(tween(260)) { it / 6 },
        exit = fadeOut(tween(160)) + slideOutHorizontally(tween(200)) { it / 6 },
    ) { PantallaAjustes(vm, apariencia, { hoja = Hoja.Licencias }) { ajustes = false } }
    zip?.let { f ->
        PantallaZip(vm, f, { zip = null }, { hoja = Hoja.AbrirComo(it) })
    }
    texto?.let { f -> PantallaTexto(f, { hoja = Hoja.AbrirComo(f) }) { cambio -> texto = null; if (cambio) vm.refrescar(cambio = true) } }
    hoja?.let { Hojas(vm, it) { hoja = null } }
    vm.paraEnviar?.let { l ->
        LaunchedEffect(l) {
            vm.paraEnviar = null
            if (!Abrir.compartir(contexto, l)) vm.avisar(Motivo.OTRO)
        }
    }
    vm.dudosos?.let { d ->
        Dialogo(stringResource(R.string.ubicacion_dudosa), d.nombres.take(5).joinToString("\n") + "\n\n" + stringResource(R.string.ubicacion_dudosa_texto), R.string.compartir_igual, { vm.dudosos = null }) {
            vm.dudosos = null
            vm.paraEnviar = d.archivos
        }
    }
    vm.conflicto?.let { DialogoConflicto(it, { vm.conflicto = null }, vm::pegar) }
}

/** Cabecera común: título de puntos y acciones a la derecha. */
@Composable
fun Cabecera(titulo: String, izquierda: @Composable () -> Unit = {}, derecha: @Composable () -> Unit = {}) = Row(
    Modifier.fillMaxWidth().heightIn(min = 64.dp).padding(horizontal = 8.dp),
    verticalAlignment = Alignment.CenterVertically,
) {
    izquierda()
    TituloPuntos(titulo, Modifier.weight(1f).padding(horizontal = 8.dp))
    derecha()
}

@Composable
fun BotonesInicio(vm: ArchivosViewModel, alAjustes: () -> Unit) {
    BotonIcono(Icons.Filled.Search, R.string.buscar) { vm.buscarEn(Origen.Busqueda("", null)) }
    BotonIcono(Icons.Filled.Settings, R.string.ajustes, alTocar = alAjustes)
}

@Composable
private fun Tarjeta(contenido: @Composable () -> Unit) = Box(
    Modifier.fillMaxWidth().padding(horizontal = 12.dp).padding(top = 8.dp).clip(RoundedCornerShape(26.dp))
        .background(MaterialTheme.colorScheme.surfaceVariant),
) { contenido() }

@Composable
private fun BarraTarea() {
    val t = Tareas.actual ?: return
    var tarda by remember(t) { mutableStateOf(false) }
    LaunchedEffect(t) {
        delay(350) // lo corto ni se nota
        tarda = true
    }
    if (!tarda) return
    val contexto = LocalContext.current
    Tarjeta {
        Row(Modifier.padding(start = 20.dp, end = 8.dp, top = 10.dp, bottom = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                val parte = if (t.fraccion >= 0) " ${(t.fraccion * 100).toInt()} %" else ""
                Text(stringResource(t.titulo) + parte, style = MaterialTheme.typography.labelLarge)
                if (t.fraccion >= 0) {
                    LinearProgressIndicator(
                        progress = { t.fraccion }, modifier = Modifier.fillMaxWidth(),
                        color = MaterialTheme.colorScheme.secondary, trackColor = MaterialTheme.colorScheme.outlineVariant,
                    )
                } else {
                    LinearProgressIndicator(
                        Modifier.fillMaxWidth(), color = MaterialTheme.colorScheme.secondary, trackColor = MaterialTheme.colorScheme.outlineVariant,
                    )
                }
                ritmoTexto(contexto, t).let { if (it.isNotEmpty()) Text(it, style = MaterialTheme.typography.bodyMedium) }
                Text(
                    t.nombre, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
            }
            TextButton(onClick = { t.cancelar() }) { Text(stringResource(R.string.cancelar)) }
        }
    }
}

@Composable
private fun BarraAviso(vm: ArchivosViewModel, alVerFallos: (List<Pair<String, Motivo>>) -> Unit) {
    val a = vm.aviso
    var ultimo by remember { mutableStateOf<Aviso?>(null) }
    LaunchedEffect(a) {
        if (a == null) return@LaunchedEffect
        ultimo = a
        delay(if (a.deshacer.isNotEmpty() || a.fallos.isNotEmpty()) 8000 else 4000)
        if (vm.aviso === a) vm.aviso = null
    }
    AnimatedVisibility(a != null, enter = fadeIn() + expandVertically(), exit = fadeOut() + shrinkVertically()) {
        val x = a ?: ultimo ?: return@AnimatedVisibility
        Tarjeta {
            Row(
                Modifier.clickable { vm.aviso = null }.heightIn(min = 52.dp).padding(start = 20.dp, end = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    x.texto, Modifier.weight(1f).padding(vertical = 10.dp).semantics { liveRegion = LiveRegionMode.Polite },
                    style = MaterialTheme.typography.bodyMedium,
                )
                if (x.fallos.isNotEmpty()) {
                    TextButton(onClick = { vm.aviso = null; alVerFallos(x.fallos) }) {
                        Text(stringResource(R.string.ver), color = MaterialTheme.colorScheme.tertiary)
                    }
                }
                if (x.deshacer.isNotEmpty()) {
                    TextButton(onClick = { vm.aviso = null; vm.restaurar(x.deshacer) }) {
                        Text(stringResource(R.string.deshacer), color = MaterialTheme.colorScheme.tertiary)
                    }
                }
            }
        }
    }
}

@Composable
private fun BarraComparar(vm: ArchivosViewModel) {
    val f = vm.comparando ?: return
    if (Tareas.actual != null) return
    Tarjeta {
        Row(Modifier.heightIn(min = 56.dp).padding(start = 20.dp, end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(
                stringResource(R.string.comparar_nombre, f.name), Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium,
                maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
            TextButton(onClick = { vm.comparando = null }) { Text(stringResource(R.string.cancelar)) }
            val aqui = vm.panel.carpeta?.takeIf { vm.seccion == CARPETAS && vm.sitio == null && it != f.path }
            Button(onClick = { if (aqui != null) vm.comparar(f, File(aqui)) else vm.irASeccion(CARPETAS) }) {
                Text(stringResource(if (aqui != null) R.string.con_esta else R.string.elegir_carpeta))
            }
        }
    }
}

@Composable
private fun BarraPegar(vm: ArchivosViewModel) {
    val p = vm.portapapeles ?: return
    if (Tareas.actual != null || (vm.sitio as? SitioCifrado)?.let { it.boveda == null } == true) return
    Tarjeta {
        Row(Modifier.heightIn(min = 56.dp).padding(start = 20.dp, end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(
                contarElementos(p.cuantos),
                Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
            TextButton(onClick = { vm.portapapeles = null }) { Text(stringResource(R.string.cancelar)) }
            val listo = vm.puedePegar
            Button(onClick = { if (listo) vm.pegar() else vm.irASeccion(CARPETAS) }) {
                Text(
                    stringResource(
                        when {
                            !listo -> R.string.elegir_carpeta
                            p.recibidos.isNotEmpty() || vm.sitio is SitioCifrado && !p.mover -> R.string.guardar_aqui
                            p.mover -> R.string.mover_aqui
                            else -> R.string.copiar_aqui
                        },
                    ),
                )
            }
        }
    }
}
