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
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.togetherWith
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.DriveFileMove
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.DataUsage
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.FolderZip
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material3.Button
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.LifecycleResumeEffect
import dev.ktools.core.Apariencia
import dev.ktools.core.TituloPuntos
import java.io.File
import kotlinx.coroutines.delay

/** Lo que se abre encima de las listas. */
sealed interface Hoja {
    /** [en]: dónde se crea. null: en la carpeta que se está viendo. */
    data class Nueva(val en: String? = null) : Hoja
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
fun App(vm: ArchivosViewModel, apariencia: Apariencia, paquete: PaqueteLeido?) {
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
        Extension.revisar(contexto)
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
    fun pedirAcceso() {
        if (Build.VERSION.SDK_INT >= 30 || intentos >= 2) aAjustesDelSistema()
        else pedir.launch(arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE, Manifest.permission.WRITE_EXTERNAL_STORAGE))
    }
    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        when {
            vm.bloqueada -> PantallaBloqueo(vm)
            !apariencia.configurada -> Bienvenida(vm, apariencia, acceso, ::pedirAcceso) { apariencia.terminarBienvenida(); if (acceso) vm.releerCampo() }
            acceso -> Explorador(vm, apariencia, paquete)
            else -> PantallaPermiso(::pedirAcceso)
        }
    }
}

/** Si falta el permiso después de la bienvenida. */
@Composable
private fun PantallaPermiso(alPedir: () -> Unit) = Column(Modifier.fillMaxSize().safeDrawingPadding()) {
    Column(
        Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(vertical = 28.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp, Alignment.CenterVertically),
    ) {
        TituloPuntos(stringResource(R.string.marca), Modifier.padding(horizontal = 24.dp), 40.sp)
        Text(stringResource(R.string.permiso_titulo), Modifier.padding(horizontal = 24.dp), style = MaterialTheme.typography.titleLarge)
        Text(
            stringResource(if (Build.VERSION.SDK_INT >= 30) R.string.permiso_texto else R.string.permiso_texto_viejo),
            Modifier.padding(horizontal = 24.dp), style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
    Button(onClick = alPedir, Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 12.dp).heightIn(min = 52.dp)) {
        Text(stringResource(R.string.permitir), style = MaterialTheme.typography.titleMedium)
    }
}

@Composable
private fun Explorador(vm: ArchivosViewModel, apariencia: Apariencia, paquete: PaqueteLeido?) {
    val contexto = LocalContext.current
    var ajustes by rememberSaveable { mutableStateOf(false) }
    var hoja by remember { mutableStateOf<Hoja?>(null) }
    var zip by remember { mutableStateOf<File?>(null) }
    var texto by remember { mutableStateOf<File?>(null) }
    var gestos by remember { mutableStateOf(false) }
    var aspecto by remember { mutableStateOf(false) }
    val tema = LocalCampo.current
    val estado = remember { EstadoCampo(contexto, vm, tema) }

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
    val mixta = vm.ajustes.exploracion == Exploracion.MIXTA
    /** De la lista a los puntos, en la misma carpeta. */
    fun aPuntos() {
        val aqui = when (vm.seccion) { CARPETAS -> vm.panel.carpeta; PAPELERA -> GRUPO_PAPELERA; else -> null }
        vm.ajustes.verCampo(true)
        vm.irASeccion(INICIO)
        estado.irA(aqui)
    }
    /** De los puntos a la lista, también en la misma carpeta. */
    fun aLista() {
        val c = estado.campo.abierto
        vm.ajustes.verCampo(false)
        if (c?.clase == Clase.PAPELERA) vm.irASeccion(PAPELERA) else if (c != null) vm.abrir(Origen.Carpeta(c.clave))
    }
    val enPuntos = vm.ajustes.enCampo && vm.seccion == INICIO && vm.sitio == null && vm.comparacion == null && vm.mapa == null
    val barras: @Composable () -> Unit = {
        Column {
            BarraTarea()
            BarraAviso(vm) { hoja = Hoja.Fallos(it) }
            BarraPegar(vm)
            BarraComparar(vm)
        }
    }
    if (enPuntos) {
        PantallaPuntos(
            vm, estado, tema, LocalMarcos.current, apariencia.letra, barras, ::abrir, { hoja = it }, { ajustes = true }, { aspecto = true }, { gestos = true }, if (mixta) ::aLista else null,
        )
    } else CompositionLocalProvider(LocalAPuntos provides if (mixta) ::aPuntos else null) { Column(Modifier.fillMaxSize().statusBarsPadding()) {
        val donde = lugar(vm)
        val antes = remember { intArrayOf(donde.second) }
        val lado = remember(donde) { donde.second.compareTo(antes[0]).also { antes[0] = donde.second } }
        Box(Modifier.weight(1f).aparecer(donde, lado)) {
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
        barras()
        val p = vm.panel
        val sitio = vm.sitio
        val eligiendo = if (sitio != null) sitio.seleccion.isNotEmpty() else vm.seccion == CARPETAS && p.seleccion.isNotEmpty()
        AnimatedContent(
            if (eligiendo) sitio ?: CARPETAS else null, label = "barra",
            transitionSpec = {
                (fadeIn(tween(180)) + slideInVertically(tween(220)) { it / 3 }) togetherWith fadeOut(tween(90)) using SizeTransform(clip = false)
            },
        ) { cual ->
            when (cual) {
                is Sitio -> BarraSitio(vm, cual) { hoja = it }
                null -> BarraInferior {
                    Pestana(R.string.inicio, Icons.Outlined.Home, vm.seccion == INICIO) { vm.irASeccion(INICIO) }
                    // Quien eligió solo los puntos tiene ahí sus carpetas y su papelera.
                    if (vm.ajustes.exploracion != Exploracion.PUNTOS) {
                        Pestana(R.string.archivos, Icons.Outlined.Folder, vm.seccion == CARPETAS) { vm.irASeccion(CARPETAS) }
                        Pestana(R.string.papelera, Icons.Outlined.Delete, vm.seccion == PAPELERA) { vm.irASeccion(PAPELERA) }
                    }
                    Pestana(R.string.espacio, Icons.Outlined.DataUsage, vm.seccion == ESPACIO) { vm.irASeccion(ESPACIO) }
                }
                else -> BarraInferior {
                    // Mientras la barra se va, ya no hay nada elegido.
                    fun con(accion: () -> Unit) { if (vm.panel.seleccion.isNotEmpty()) accion() }
                    AccionBarra(R.string.copiar, Icons.Outlined.ContentCopy) { con { vm.tomar(mover = false) } }
                    AccionBarra(R.string.mover, Icons.AutoMirrored.Outlined.DriveFileMove) { con { vm.tomar(mover = true) } }
                    AccionBarra(R.string.renombrar, Icons.Outlined.Edit) { con { hoja = Hoja.Renombrar(vm.panel.elegidas) } }
                    AccionBarra(R.string.comprimir, Icons.Outlined.FolderZip) { con { hoja = Hoja.Comprimir(vm.panel.elegidas) } }
                }
            }
        }
    } }

    Encima(Unit.takeIf { aspecto }) { PantallaAspecto(vm, apariencia, paquete) { aspecto = false } }
    Encima(Unit.takeIf { ajustes }) { PantallaAjustes(vm, apariencia, paquete, { hoja = Hoja.Licencias }, { gestos = true }) { ajustes = false } }
    Encima(Unit.takeIf { gestos }) {
        PantallaGestos({ g ->
            // La demostración se ve en el campo.
            gestos = false
            ajustes = false
            if (vm.ajustes.exploracion != Exploracion.CLASICA) {
                vm.ajustes.verCampo(true)
                vm.irASeccion(INICIO)
                estado.demostrar(g)
            }
        }) { gestos = false }
    }
    Encima(zip) { f -> PantallaZip(vm, f, { zip = null }, { hoja = Hoja.AbrirComo(it) }) }
    Encima(texto) { f -> PantallaTexto(f, { hoja = Hoja.AbrirComo(f) }) { cambio -> texto = null; if (cambio) vm.refrescar(cambio = true) } }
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
    vm.cotejo?.let { DialogoCotejo(vm, it) }
    vm.conflicto?.let { DialogoConflicto(it, { vm.conflicto = null }, vm::pegar) }
}

/** Qué pantalla se ve y a qué profundidad, para que avanzar y volver se muevan en sentidos contrarios. */
private fun lugar(vm: ArchivosViewModel): Pair<Any, Int> {
    val s = vm.sitio
    val p = vm.panel
    return when {
        s is SitioCifrado -> listOf("cifrada", s.carpeta, s.prefijo) to 100 + s.prefijo.count { it == '/' }
        s is SitioAjeno -> listOf("ajena", s.actual.arbol, s.actual.id) to 100 + s.pila.size
        vm.comparacion != null -> "comparar" to 90
        vm.mapa != null -> "mapa" to 90
        vm.seccion == CARPETAS -> when (val o = p.origen) {
            is Origen.Carpeta -> o.ruta to 1 + o.ruta.count { it == '/' }
            is Origen.Busqueda -> "busqueda" to 80 // escribir no cambia de sitio
            else -> o to 70
        }
        else -> vm.seccion to if (vm.seccion < CARPETAS) 0 else 60 + vm.seccion
    }
}

/** Cabecera común: título de puntos y acciones a la derecha. */
@Composable
fun Cabecera(titulo: String, izquierda: @Composable () -> Unit = {}, derecha: @Composable () -> Unit = {}) = Row(
    Modifier.fillMaxWidth().heightIn(min = 64.dp).padding(horizontal = 8.dp),
    verticalAlignment = Alignment.CenterVertically,
) {
    izquierda()
    Box(Modifier.weight(1f).padding(horizontal = 8.dp)) { TituloPuntos(titulo, Modifier.sombras(), franja = LocalCampo.current.franja) }
    derecha()
}

/** Lleva a la interfaz de puntos. null cuando la persona eligió usar solo la clásica. */
val LocalAPuntos = staticCompositionLocalOf<(() -> Unit)?> { null }

@Composable
fun BotonAPuntos() {
    val ir = LocalAPuntos.current ?: return
    val nombre = stringResource(R.string.vista_puntos)
    Box(Modifier.size(48.dp).clip(CircleShape).clickable(role = Role.Button, onClick = ir).semantics { contentDescription = nombre }, contentAlignment = Alignment.Center) {
        DibujoPuntos("campo", Modifier.size(22.dp))
    }
}

@Composable
fun BotonesInicio(vm: ArchivosViewModel, alAjustes: () -> Unit) {
    BotonAPuntos()
    BotonIcono(Icons.Filled.Search, R.string.buscar) { vm.buscarEn(Origen.Busqueda("", null)) }
    BotonIcono(Icons.Filled.Settings, R.string.ajustes, alTocar = alAjustes)
}

@Composable
private fun Tarjeta(contenido: @Composable () -> Unit) = Box(
    Modifier.fillMaxWidth().padding(horizontal = 12.dp).padding(top = 8.dp).clip(RoundedCornerShape(if (clasico) 16.dp else 26.dp))
        .background(MaterialTheme.colorScheme.surfaceVariant),
) { contenido() }

@Composable
private fun BarraTarea() {
    val actual = Tareas.actual
    var tarda by remember(actual) { mutableStateOf(false) }
    LaunchedEffect(actual) {
        delay(350) // lo corto ni se nota
        tarda = true
    }
    Asoma(actual?.takeIf { tarda }) { TarjetaTarea(it) }
}

@Composable
private fun TarjetaTarea(t: Tareas.Tarea) {
    val contexto = LocalContext.current
    val avance by animateFloatAsState(t.fraccion.coerceAtLeast(0f), tween(300), label = "avance")
    Tarjeta {
        Row(Modifier.padding(start = 20.dp, end = 8.dp, top = 10.dp, bottom = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                val parte = if (t.fraccion >= 0) " ${(t.fraccion * 100).toInt()} %" else ""
                Text(stringResource(t.titulo) + parte, style = MaterialTheme.typography.labelLarge)
                if (t.fraccion >= 0) {
                    LinearProgressIndicator(
                        progress = { avance }, modifier = Modifier.fillMaxWidth(),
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
    LaunchedEffect(a) {
        if (a == null) return@LaunchedEffect
        delay(if (a.deshacer != null || a.fallos.isNotEmpty()) 8000 else 4000)
        if (vm.aviso === a) vm.aviso = null
    }
    Asoma(a) { x ->
        val campo = LocalCampo.current
        val franja = campo.fundido(.28f)
        val letra = if (franja != null) Color(campo.sobreTinta) else MaterialTheme.colorScheme.tertiary
        Tarjeta {
            Row(
                Modifier.then(if (franja != null) Modifier.background(franja) else Modifier).clickable { vm.aviso = null }.heightIn(min = 52.dp).padding(start = 20.dp, end = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    x.texto, Modifier.weight(1f).padding(vertical = 10.dp).semantics { liveRegion = LiveRegionMode.Polite },
                    color = if (franja != null) letra else Color.Unspecified, style = MaterialTheme.typography.bodyMedium,
                )
                if (x.fallos.isNotEmpty()) {
                    TextButton(onClick = { vm.aviso = null; alVerFallos(x.fallos) }) {
                        Text(stringResource(R.string.ver), color = letra)
                    }
                }
                if (x.deshacer != null) {
                    TextButton(onClick = vm::deshacer) {
                        Text(stringResource(R.string.deshacer), color = letra)
                    }
                }
            }
        }
    }
}

@Composable
private fun BarraComparar(vm: ArchivosViewModel) = Asoma(vm.comparando.takeIf { Tareas.actual == null }) { f ->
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
private fun BarraPegar(vm: ArchivosViewModel) = Asoma(
    vm.portapapeles.takeIf { Tareas.actual == null && (vm.sitio as? SitioCifrado)?.let { it.boveda == null } != true },
) { p ->
    Tarjeta {
        Row(Modifier.heightIn(min = 56.dp).padding(start = 20.dp, end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(
                contarElementos(p.cuantos),
                Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
            TextButton(onClick = { vm.portapapeles = null }) { Text(stringResource(R.string.cancelar)) }
            val listo = vm.puedePegar
            // En los puntos no hace falta cambiar de pantalla: basta con abrir una carpeta.
            val enCampo = vm.ajustes.enCampo && vm.seccion == INICIO && vm.sitio == null
            Button(onClick = { if (listo) vm.pegar() else vm.irASeccion(CARPETAS) }, enabled = listo || !enCampo) {
                Text(
                    stringResource(
                        when {
                            !listo && enCampo -> R.string.abre_carpeta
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
