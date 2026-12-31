package dev.ktools.archivos

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

@Composable
fun PantallaPapelera(vm: ArchivosViewModel) {
    val contexto = LocalContext.current
    var elegidos by remember(vm.tirados) { mutableStateOf<Set<File>>(emptySet()) }
    var confirmar by remember { mutableStateOf<List<Papelera.Tirado>?>(null) }
    val lista = vm.tirados.filter { it.carpeta in elegidos }
    BackHandler(enabled = elegidos.isNotEmpty()) { elegidos = emptySet() }
    Column(Modifier.fillMaxSize()) {
        if (elegidos.isNotEmpty()) {
            Cabecera(elegidos.size.toString(), izquierda = { BotonIcono(Icons.Filled.Close, R.string.cerrar) { elegidos = emptySet() } }) {
                TextButton(onClick = { vm.restaurar(lista) }) { Text(stringResource(R.string.restaurar)) }
                BotonIcono(Icons.Filled.Delete, R.string.borrar_siempre) { confirmar = lista }
            }
        } else {
            Cabecera(stringResource(R.string.papelera)) {
                BotonAPuntos()
                if (vm.tirados.isNotEmpty()) TextButton(onClick = { confirmar = vm.tirados }) { Text(stringResource(R.string.vaciar)) }
            }
        }
        if (vm.tirados.isEmpty()) {
            Column(
                Modifier.fillMaxSize().padding(28.dp),
                verticalArrangement = Arrangement.spacedBy(18.dp, Alignment.CenterVertically), horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                DibujoPuntos("papelera", Modifier.size(64.dp), MaterialTheme.colorScheme.outline)
                Text(stringResource(R.string.papelera_vacia), color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        } else {
            val dias = vm.ajustes.diasPapelera
            LazyColumn(Modifier.fillMaxSize()) {
                item {
                    Text(
                        tamanoTexto(contexto, vm.tamanoPapelera) + " · " +
                            if (dias > 0) stringResource(R.string.caduca, dias) else stringResource(R.string.no_caduca),
                        Modifier.padding(horizontal = 20.dp, vertical = 8.dp),
                        style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                items(vm.tirados, key = { it.carpeta.path }) { t ->
                    val e by produceState(Entrada(t.datos.path, false, 0, t.fecha), t) { value = withContext(Dispatchers.IO) { Entrada.de(t.datos) } }
                    fun alternar() { elegidos = if (t.carpeta in elegidos) elegidos - t.carpeta else elegidos + t.carpeta }
                    FilaEntrada(e.copy(fecha = t.fecha), t.carpeta in elegidos, true, Vista.LISTA, t.original.parentFile?.name, ::alternar, ::alternar, Modifier.animateItem())
                }
            }
        }
    }
    confirmar?.let { l ->
        Dialogo(stringResource(R.string.borrar_siempre), pluralStringResource(R.plurals.borrar_aviso, l.size, l.size), R.string.borrar, { confirmar = null }) {
            confirmar = null
            vm.borrarSiempre(l)
        }
    }
}

@Composable
fun PantallaEspacio(vm: ArchivosViewModel) {
    val contexto = LocalContext.current
    val ix = vm.indice
    Column(Modifier.fillMaxSize()) {
        Cabecera(stringResource(R.string.espacio))
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 16.dp)) {
            items(vm.volumenes, key = { it.raiz }) { v -> TarjetaMemoria(v, null) }
            if (ix == null) {
                item { Revisando(vm) }
                return@LazyColumn
            }
            items(vm.volumenes, key = { "mapa " + it.raiz }) { v ->
                Fila("mapa", stringResource(R.string.mapa), if (vm.volumenes.size > 1) v.nombre else stringResource(R.string.mapa_detalle)) { vm.abrirMapa(v.raiz) }
            }
            item { Etiqueta(R.string.liberar, Modifier.padding(top = 10.dp)) }
            item {
                Fila("grande", stringResource(R.string.grandes), ix.grandes.firstOrNull()?.let { stringResource(R.string.el_mayor, tamanoTexto(contexto, it.tamano)) } ?: stringResource(R.string.nada)) {
                    vm.abrir(Origen.Grandes)
                }
            }
            item { Fila("duplicado", stringResource(R.string.duplicados), stringResource(R.string.duplicados_detalle)) { vm.abrir(Origen.Duplicados) } }
            item { Fila("vacia", stringResource(R.string.vacias), contarElementos(ix.vacias.size)) { vm.abrir(Origen.Vacias) } }
            item {
                Fila("papelera", stringResource(R.string.papelera), contarElementos(vm.tirados.size) + " · " + tamanoTexto(contexto, vm.tamanoPapelera)) { vm.irASeccion(PAPELERA) }
            }
            item { Etiqueta(R.string.por_tipo_titulo, Modifier.padding(top = 10.dp)) }
            item {
                val partes = remember(ix) { Tipo.entries.filter { it != Tipo.CARPETA }.map { it to ix.suma(it) }.filter { it.second > 0 }.sortedByDescending { it.second } }
                val mayor = partes.firstOrNull()?.second ?: 1
                Column { partes.forEach { (t, n) -> Barra(stringResource(nombreDe(t)), tamanoTexto(contexto, n), n.toFloat() / mayor) { vm.abrir(Origen.DeTipo(t)) } } }
            }
            item { Etiqueta(R.string.por_carpeta, Modifier.padding(top = 10.dp)) }
            item {
                val carpetas = remember(ix, vm.volumenes) {
                    val raices = vm.volumenes.map { it.raiz }.toSet()
                    ix.tamanos.filter { it.value > 0 && it.key.substringBeforeLast('/') in raices }.toList().sortedByDescending { it.second }.take(10)
                }
                val mayor = carpetas.firstOrNull()?.second ?: 1
                Column { carpetas.forEach { (ruta, n) -> Barra(File(ruta).name, tamanoTexto(contexto, n), n.toFloat() / mayor) { vm.abrir(Origen.Carpeta(ruta)) } } }
            }
        }
    }
}

@Composable
private fun Barra(nombre: String, valor: String, parte: Float, alTocar: () -> Unit) = Column(
    Modifier.fillMaxWidth().clickable(onClick = alTocar).padding(horizontal = 20.dp, vertical = 10.dp),
    verticalArrangement = Arrangement.spacedBy(8.dp),
) {
    Row {
        Text(nombre, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge, maxLines = 1)
        Text(valor, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
    Box(Modifier.fillMaxWidth().height(6.dp).clip(CircleShape).background(MaterialTheme.colorScheme.outlineVariant)) {
        Box(Modifier.fillMaxWidth(parte.coerceIn(.012f, 1f)).height(6.dp).clip(CircleShape).background(MaterialTheme.colorScheme.onSurface))
    }
}

/** Mira dentro de un ZIP, RAR o 7z sin descomprimirlo. */
@Composable
fun PantallaZip(vm: ArchivosViewModel, f: File, alCerrar: () -> Unit, alNoPoder: (File) -> Unit) {
    val contexto = LocalContext.current
    val alcance = rememberCoroutineScope()
    var prefijo by remember(f) { mutableStateOf("") }
    var clave by remember(f) { mutableStateOf<CharArray?>(null) }
    var alTenerClave by remember(f) { mutableStateOf<((CharArray?) -> Unit)?>(null) }
    var nombresOcultos by remember(f) { mutableStateOf(false) }
    val paraListar = clave.takeIf { nombresOcultos }
    val todos by produceState<Result<List<Zips.Elemento>>?>(null, f, paraListar) {
        val r = withContext(Dispatchers.IO) { runCatching { Zips.listar(f, paraListar) } }
        if (r.isFailure && paraListar == null && Motor.motivo(r.exceptionOrNull()!!) == Motivo.FALTA_CLAVE) {
            nombresOcultos = true
            alTenerClave = {}
        } else {
            value = r
        }
    }
    fun subir() { if (prefijo.isEmpty()) alCerrar() else prefijo = prefijo.trimEnd('/').substringBeforeLast('/', "").let { if (it.isEmpty()) "" else "$it/" } }
    /** Pide la contraseña una sola vez, y solo si hace falta. */
    fun conClave(cifrado: Boolean, accion: (CharArray?) -> Unit) { if (cifrado && clave == null) alTenerClave = accion else accion(clave) }
    BackHandler(onBack = ::subir)
    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()) {
            Cabecera(
                if (prefijo.isEmpty()) f.name else prefijo.trimEnd('/').substringAfterLast('/'),
                izquierda = { BotonIcono(Icons.AutoMirrored.Filled.ArrowBack, R.string.atras, alTocar = ::subir) },
            ) {
                todos?.getOrNull()?.let { l ->
                    TextButton(onClick = {
                        conClave(l.any { it.cifrado }) { alCerrar(); vm.extraer(f, it) }
                    }) { Text(stringResource(R.string.extraer_todo)) }
                }
            }
            val r = todos ?: return@Column
            val lista = r.getOrNull()
            if (lista == null) {
                Text(vm.explicar(Motor.motivo(r.exceptionOrNull()!!)), Modifier.padding(28.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
                return@Column
            }
            val visibles = remember(lista, prefijo) { Zips.dentro(lista, prefijo) }
            LazyColumn(Modifier.fillMaxSize()) {
                items(visibles, key = { it.ruta }) { e ->
                    Fila(
                        if (e.esCarpeta) "carpeta" else if (e.cifrado && clave == null) "cifrado" else dibujo(Tipo.de(e.nombre)), e.nombre,
                        if (e.esCarpeta) stringResource(R.string.carpeta) else tamanoTexto(contexto, e.tamano),
                    ) {
                        if (e.esCarpeta) {
                            prefijo = e.ruta
                        } else {
                            conClave(e.cifrado) { c ->
                                alcance.launch {
                                    val sacado = withContext(Dispatchers.IO) {
                                        runCatching { Zips.extraerUno(f, e.ruta, File(contexto.cacheDir, "abiertos"), { _, _ -> ensureActive() }, c) }
                                    }
                                    sacado.onSuccess { if (!Abrir.con(contexto, it)) alNoPoder(it) }
                                        .onFailure { vm.aviso = Aviso(vm.explicar(Motor.motivo(it))) }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
    alTenerClave?.let { accion ->
        DialogoClaveZip(vm, f, { alTenerClave = null; if (nombresOcultos) alCerrar() }) {
            clave = it
            alTenerClave = null
            accion(it)
        }
    }
}
