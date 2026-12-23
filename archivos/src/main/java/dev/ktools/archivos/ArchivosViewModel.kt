package dev.ktools.archivos

import android.app.Application
import android.net.Uri
import android.os.SystemClock
import android.provider.OpenableColumns
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

const val INICIO = 0
const val CARPETAS = 1
const val PAPELERA = 2
const val ESPACIO = 3

/** Una pestaña: por dónde va, qué enseña y qué hay elegido. */
class Panel(inicial: Origen) {
    var origen by mutableStateOf(inicial)
    var entradas by mutableStateOf<List<Entrada>>(emptyList())
    var cargando by mutableStateOf(true)
    var ilegible by mutableStateOf(false)
    var seleccion by mutableStateOf<Set<String>>(emptySet())

    /** Solo en Duplicados: a qué grupo pertenece cada ruta. */
    var grupos by mutableStateOf<List<List<Entrada>>>(emptyList())
    internal val historial = ArrayList<Pair<Origen, Int>>()
    internal var lectura: Job? = null
    private val posiciones = HashMap<Origen, LazyGridState>()

    val posicion: LazyGridState
        get() = posiciones.getOrPut(origen.let { if (it is Origen.Busqueda) Origen.Busqueda("", null) else it }) { LazyGridState() }
    val carpeta: String? get() = (origen as? Origen.Carpeta)?.ruta
    val elegidas: List<Entrada> get() = entradas.filter { it.ruta in seleccion }
}

class Portapapeles(val archivos: List<File>, val mover: Boolean, val recibidos: List<Uri> = emptyList()) {
    val cuantos get() = if (recibidos.isEmpty()) archivos.size else recibidos.size
}

/** Mensaje breve. Con [deshacer], ofrece devolver a su sitio lo que se acaba de tirar. */
class Aviso(val texto: String, val deshacer: List<Papelera.Tirado> = emptyList(), val fallos: List<Pair<String, Motivo>> = emptyList())

class ArchivosViewModel(private val app: Application) : AndroidViewModel(app) {
    val ajustes = Ajustes(app)
    var volumenes by mutableStateOf(Volumen.todos(app))
        private set
    val papelera = Papelera({ volumenes.map { File(it.raiz) } })
    var tirados by mutableStateOf<List<Papelera.Tirado>>(emptyList())
        private set
    var tamanoPapelera by mutableStateOf(0L)
        private set

    var seccion by mutableIntStateOf(INICIO)
        private set
    val paneles = mutableStateListOf(Panel(Origen.Carpeta(volumenes[0].raiz)))
    var activo by mutableIntStateOf(0)
        private set
    val panel: Panel get() = paneles[activo.coerceIn(paneles.indices)]

    var portapapeles by mutableStateOf<Portapapeles?>(null)
    var conflicto by mutableStateOf<Int?>(null) // cuántos nombres ya existen en el destino
    var aviso by mutableStateOf<Aviso?>(null)

    var indice by mutableStateOf<Indice?>(null)
        private set
    var revisados by mutableStateOf<Int?>(null) // no null: revisando el teléfono
        private set
    private var fechaIndice = 0L
    private var trabajoIndice: Job? = null
    private var caducada = false

    // --- Bloqueo ---
    var bloqueada by mutableStateOf(ajustes.bloqueo)
        private set
    var autenticando = false

    fun desbloquear() { bloqueada = false }
    fun bloquear() { if (ajustes.bloqueo && !autenticando) bloqueada = true }

    init {
        File(app.cacheDir, "abiertos").deleteRecursively()
    }

    /** Al abrir la app, al volver a ella y después de cada operación. */
    fun refrescar(cambio: Boolean = false) {
        viewModelScope.launch {
            volumenes = withContext(Dispatchers.IO) { Volumen.todos(app) }
            if (!caducada) {
                caducada = true
                withContext(Dispatchers.IO) { papelera.caducar(ajustes.diasPapelera) }
            }
            // Si se quitó la tarjeta SD, no se queda una pestaña señalando a la nada.
            paneles.forEach { p ->
                val c = p.carpeta
                if (c != null && !File(c).isDirectory) p.origen = Origen.Carpeta(volumenes[0].raiz)
                leer(p, silencioso = true)
            }
            leerPapelera()
            if (cambio || indice == null || SystemClock.elapsedRealtime() - fechaIndice > 5 * 60_000) indexar()
        }
    }

    private suspend fun leerPapelera() {
        val (lista, tamano) = withContext(Dispatchers.IO) { papelera.listar().let { l -> l to l.sumOf { Motor.tamano(it.datos) } } }
        tirados = lista
        tamanoPapelera = tamano
    }

    private fun indexar() {
        trabajoIndice?.cancel()
        trabajoIndice = viewModelScope.launch {
            revisados = 0
            try {
                indice = withContext(Dispatchers.IO) {
                    Indice.crear(volumenes.map { File(it.raiz) }) {
                        ensureActive()
                        revisados = it
                    }
                }
                fechaIndice = SystemClock.elapsedRealtime()
                // Estas listas salen del índice; la de duplicados tarda, así que solo se rehace si se pide.
                paneles.filter { it.origen !is Origen.Carpeta && it.origen !is Origen.Busqueda && it.origen != Origen.Duplicados }
                    .forEach { leer(it, silencioso = true) }
                paneles.filter { it.origen == Origen.Duplicados && it.cargando }.forEach { leer(it) }
                paneles.filter { it.carpeta != null && ajustes.ordenDe(it.carpeta).first == Orden.TAMANO }.forEach(::reordenar)
            } finally {
                if (trabajoIndice === coroutineContext[Job]) revisados = null
            }
        }
    }

    // --- Navegar ---
    fun irASeccion(n: Int) {
        val p = panel
        p.seleccion = emptySet()
        // Tocar "Archivos" lleva a las carpetas, no a la última lista que se abrió desde Inicio.
        if (n == CARPETAS && p.carpeta == null) {
            val previa = p.historial.lastOrNull { it.first is Origen.Carpeta }?.first ?: Origen.Carpeta(volumenes[0].raiz)
            p.historial.clear()
            p.origen = previa
            leer(p)
        }
        seccion = n
        if (n == ESPACIO && revisados == null && indice == null) indexar()
    }

    fun abrir(origen: Origen, p: Panel = panel) {
        if (origen == p.origen && seccion == CARPETAS) return
        p.historial += p.origen to seccion
        p.origen = origen
        p.seleccion = emptySet()
        p.entradas = emptyList()
        seccion = CARPETAS
        leer(p)
    }

    /** true si había algo a lo que volver. */
    fun atras(): Boolean {
        val p = panel
        if (p.seleccion.isNotEmpty() && seccion == CARPETAS) {
            p.seleccion = emptySet()
            return true
        }
        if (seccion != CARPETAS) {
            if (seccion == INICIO) return false
            seccion = INICIO
            return true
        }
        val previo = p.historial.removeLastOrNull()
        val c = p.carpeta
        when {
            previo != null -> {
                p.origen = previo.first
                seccion = previo.second
            }
            c != null && volumenes.none { it.raiz == c } -> p.origen = Origen.Carpeta(File(c).parent!!)
            else -> {
                seccion = INICIO
                return true
            }
        }
        p.entradas = emptyList()
        leer(p)
        return true
    }

    val puedeVolver: Boolean get() = seccion != INICIO

    fun activar(i: Int) {
        if (i == activo) return
        panel.seleccion = emptySet()
        activo = i
    }

    fun nuevaPestana(ruta: String = panel.carpeta ?: volumenes[0].raiz) {
        if (paneles.size >= 8) return
        paneles += Panel(Origen.Carpeta(ruta)).also(::leer)
        activar(paneles.lastIndex)
        seccion = CARPETAS
    }

    fun cerrarPestana(i: Int) {
        if (paneles.size < 2) return
        paneles.removeAt(i).lectura?.cancel()
        activo = (if (i < activo) activo - 1 else activo).coerceIn(paneles.indices)
    }

    /** En pantallas anchas siempre hay dos paneles. */
    fun asegurarDos() {
        if (paneles.size < 2) paneles += Panel(Origen.Carpeta(volumenes.getOrElse(1) { volumenes[0] }.raiz)).also(::leer)
        activo = activo.coerceIn(0, 1)
    }

    // --- Leer ---
    fun releer() = paneles.forEach { leer(it, silencioso = true) }

    private fun reordenar(p: Panel) {
        val (orden, alReves) = ajustes.ordenDe(p.carpeta)
        p.entradas = ordenar(p.entradas, orden, alReves, indice?.tamanos.orEmpty())
    }

    fun leer(p: Panel, silencioso: Boolean = false) {
        p.lectura?.cancel()
        if (!silencioso) p.cargando = true
        val origen = p.origen
        p.lectura = viewModelScope.launch {
            val ix = indice
            if (origen !is Origen.Duplicados) p.grupos = emptyList()
            when (origen) {
                is Origen.Carpeta -> {
                    val (orden, alReves) = ajustes.ordenDe(origen.ruta)
                    val ocultos = ajustes.ocultos
                    val lista = withContext(Dispatchers.IO) {
                        File(origen.ruta).listFiles()?.filter { it.name != Papelera.NOMBRE && (ocultos || !it.name.startsWith(".")) }
                            ?.map { ensureActive(); Entrada.de(it) }?.let { ordenar(it, orden, alReves, ix?.tamanos.orEmpty()) }
                    }
                    p.ilegible = lista == null
                    mostrar(p, lista.orEmpty())
                }
                is Origen.Busqueda -> buscar(p, origen)
                Origen.Duplicados -> {
                    if (ix == null) return@launch // se llama otra vez cuando haya índice
                    p.cargando = true
                    val grupos = withContext(Dispatchers.IO) { Indice.duplicados(ix.porTipo.values.flatten()) { _, _ -> ensureActive() } }
                    p.grupos = grupos
                    mostrar(p, grupos.flatten())
                }
                else -> {
                    if (ix == null) return@launch
                    mostrar(
                        p,
                        when (origen) {
                            is Origen.DeTipo -> withContext(Dispatchers.Default) { ix.porTipo[origen.tipo].orEmpty().sortedByDescending { it.fecha } }
                            Origen.Recientes -> ix.recientes
                            Origen.Grandes -> ix.grandes
                            else -> ix.vacias
                        },
                    )
                }
            }
        }
    }

    private fun mostrar(p: Panel, lista: List<Entrada>) {
        p.entradas = lista
        p.cargando = false
        val hay = lista.mapTo(HashSet()) { it.ruta }
        p.seleccion = p.seleccion.filterTo(HashSet()) { it in hay }
    }

    fun buscarEn(b: Origen.Busqueda) {
        val p = panel
        if (p.origen is Origen.Busqueda) {
            p.origen = b
            p.seleccion = emptySet()
            leer(p)
        } else {
            abrir(b)
        }
    }

    private suspend fun buscar(p: Panel, b: Origen.Busqueda) {
        if (b.texto.isBlank() && b.tipo == null && b.tamano == 0L && b.dias == 0) return mostrar(p, emptyList())
        delay(250) // espera a que se deje de escribir
        val hallados = ArrayList<Entrada>()
        var ultima = 0L
        val raices = b.raiz?.let { listOf(File(it)) } ?: volumenes.map { File(it.raiz) }
        val ocultos = ajustes.ocultos
        withContext(Dispatchers.IO) {
            try {
                Indice.buscar(raices, b, ocultos, System.currentTimeMillis(), { if (hallados.size < MAXIMO) hallados += it }) {
                    ensureActive()
                    if (hallados.size >= MAXIMO) throw Basta()
                    val ahora = SystemClock.elapsedRealtime()
                    if (hallados.size > p.entradas.size && ahora - ultima > 200) {
                        ultima = ahora
                        val parcial = hallados.toList()
                        launch(Dispatchers.Main) { p.entradas = parcial }
                    }
                }
            } catch (e: Basta) {
                // Hay de sobra: conviene afinar la búsqueda.
            }
        }
        mostrar(p, hallados.toList())
    }

    private class Basta : RuntimeException()

    // --- Operaciones ---
    private fun texto(id: Int, vararg x: Any) = app.getString(id, *x)
    private fun cuantos(id: Int, n: Int) = app.resources.getQuantityString(id, n, n)

    fun explicar(m: Motivo) = texto(
        when (m) {
            Motivo.SIN_ESPACIO -> R.string.error_espacio
            Motivo.DENTRO_DE_SI -> R.string.error_dentro
            Motivo.COPIA_DISTINTA -> R.string.error_distinta
            Motivo.CAMBIO -> R.string.error_cambio
            Motivo.YA_EXISTE -> R.string.error_existe
            Motivo.NOMBRE -> R.string.error_nombre
            Motivo.NO_EXISTE -> R.string.error_no_existe
            Motivo.ZIP -> R.string.error_zip
            Motivo.CONTRASENA -> R.string.error_contrasena
            Motivo.OTRO -> R.string.error_otro
        },
    )

    private fun <T> operar(titulo: Int, total: () -> Long, accion: (Control) -> T, bien: (T) -> Aviso?) {
        val empezo = Tareas.lanzar(app, titulo, total, accion) { r ->
            aviso = when {
                r == null -> Aviso(texto(R.string.cancelada))
                r.isSuccess -> bien(r.getOrThrow())
                else -> Aviso(explicar(Motor.motivo(r.exceptionOrNull()!!)))
            }
            refrescar(cambio = true)
        }
        if (empezo) panel.seleccion = emptySet() else aviso = Aviso(texto(R.string.ocupada))
    }

    private fun resumir(r: Resultado, plural: Int): Aviso {
        val partes = mutableListOf(cuantos(plural, r.bien))
        if (r.saltados > 0) partes += cuantos(R.plurals.saltados, r.saltados)
        if (r.fallos.isNotEmpty()) partes += cuantos(R.plurals.fallidos, r.fallos.size)
        return Aviso(partes.joinToString(" · "), fallos = r.fallos)
    }

    fun tomar(mover: Boolean) {
        portapapeles = Portapapeles(panel.elegidas.map { it.archivo }, mover)
        panel.seleccion = emptySet()
        // Desde una lista no se puede pegar: se vuelve a las carpetas para elegir destino.
        if (panel.carpeta == null) irASeccion(CARPETAS)
    }

    fun recibir(uris: List<Uri>) {
        portapapeles = Portapapeles(emptyList(), false, uris)
        irASeccion(CARPETAS)
    }

    fun pegar(respuesta: Conflicto? = null) {
        val destino = File(panel.carpeta ?: return)
        val p = portapapeles ?: return
        if (p.recibidos.isNotEmpty()) return guardarRecibidos(p.recibidos, destino)
        if (respuesta == null) {
            val repetidos = p.archivos.count { it.parentFile != destino && Motor.existe(File(destino, it.name)) }
            if (repetidos > 0) {
                conflicto = repetidos
                return
            }
        }
        conflicto = null
        operar(
            if (p.mover) R.string.moviendo else R.string.copiando,
            { p.archivos.sumOf(Motor::tamano) },
            { c -> Motor.pasar(p.archivos, destino, p.mover, respuesta ?: Conflicto.CONSERVAR, papelera, c).also { Abrir.avisarCambios(app, it.cambios) } },
        ) { r ->
            portapapeles = null
            resumir(r, if (p.mover) R.plurals.movidos else R.plurals.copiados)
        }
    }

    private fun guardarRecibidos(uris: List<Uri>, destino: File) = operar(R.string.guardando, { 0L }, { c ->
        val r = Resultado()
        for (u in uris) {
            var nombre = "archivo"
            try {
                // Solo contenido compartido por otra app, nunca una ruta de archivos privados de esta.
                if (u.scheme != "content" || u.authority.orEmpty().startsWith(app.packageName)) throw ErrorArchivo(Motivo.OTRO)
                app.contentResolver.query(u, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use {
                    if (it.moveToFirst() && !it.isNull(0)) nombre = Motor.limpiarNombre(it.getString(0))
                }
                val f = Motor.libre(File(destino, nombre))
                (app.contentResolver.openInputStream(u) ?: throw ErrorArchivo(Motivo.NO_EXISTE)).use { Motor.escribir(it, f, c) }
                r.bien++
                r.cambios += f
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                r.fallos += nombre to Motor.motivo(e)
            }
        }
        Abrir.avisarCambios(app, r.cambios)
        r
    }) { r ->
        portapapeles = null
        resumir(r, R.plurals.guardados)
    }

    fun tirar(archivos: List<File>) = operar(R.string.tirando, { 0L }, { c ->
        val r = Resultado()
        for (f in archivos) {
            c.avanzar(0, f.name)
            // Los cambios se avisan con las rutas de antes, así que hay que anotarlas ya.
            val dentro = if (f.isDirectory) ArrayList<File>().also { l -> Motor.recorrer(f) { h, _ -> if (l.size < 3000) l += h } } else listOf(f)
            try {
                r.tirados += papelera.tirar(f)
                r.cambios += dentro
                r.bien++
            } catch (e: Exception) {
                r.fallos += f.name to Motor.motivo(e)
            }
        }
        Abrir.avisarCambios(app, r.cambios)
        r
    }) { r -> resumir(r, R.plurals.tirados).let { Aviso(it.texto, r.tirados, r.fallos) } }

    fun restaurar(lista: List<Papelera.Tirado>) = operar(R.string.restaurando, { 0L }, { c ->
        val r = Resultado()
        for (t in lista) {
            c.avanzar(0, t.original.name)
            try {
                r.cambios += papelera.restaurar(t)
                r.bien++
            } catch (e: Exception) {
                r.fallos += t.original.name to Motor.motivo(e)
            }
        }
        Abrir.avisarCambios(app, r.cambios)
        r
    }) { resumir(it, R.plurals.restaurados) }

    fun borrarSiempre(lista: List<Papelera.Tirado>) = operar(R.string.borrando, { 0L }, { c ->
        val r = Resultado()
        for (t in lista) {
            c.avanzar(0, t.original.name)
            if (runCatching { papelera.borrar(t) }.isSuccess) r.bien++ else r.fallos += t.original.name to Motivo.OTRO
        }
        r
    }) { resumir(it, R.plurals.borrados) }

    /** Cosas instantáneas que solo necesitan un nombre. Devuelve el motivo si no se puede. */
    private fun corto(accion: () -> List<File>, alTerminar: (Motivo?) -> Unit) {
        viewModelScope.launch {
            val motivo = withContext(Dispatchers.IO) {
                try {
                    Abrir.avisarCambios(app, accion())
                    null
                } catch (e: Exception) {
                    Motor.motivo(e)
                }
            }
            if (motivo == null) {
                panel.seleccion = emptySet()
                refrescar(cambio = true)
            }
            alTerminar(motivo)
        }
    }

    fun crear(nombre: String, carpeta: Boolean, alTerminar: (Motivo?) -> Unit) {
        val f = File(panel.carpeta ?: return, nombre)
        corto({
            if (!Motor.nombreValido(nombre)) throw ErrorArchivo(Motivo.NOMBRE)
            if (Motor.existe(f)) throw ErrorArchivo(Motivo.YA_EXISTE)
            if (!(if (carpeta) f.mkdir() else f.createNewFile())) throw ErrorArchivo(Motivo.OTRO)
            if (carpeta) emptyList() else listOf(f)
        }, alTerminar)
    }

    fun renombrar(archivos: List<File>, nombres: List<String>, alTerminar: (Motivo?) -> Unit) = corto({
        val antes = archivos.filter { !it.isDirectory }
        val despues = if (archivos.size == 1) listOf(Motor.renombrar(archivos[0], nombres[0])) else Motor.renombrarVarios(archivos, nombres)
        // Un favorito sigue siéndolo con su nombre nuevo.
        val cambios = archivos.map { it.path }.zip(despues.map { it.path }).toMap()
        if (ajustes.favoritos.any { it in cambios }) ajustes.cambiarFavoritos(ajustes.favoritos.mapTo(HashSet()) { cambios[it] ?: it })
        antes + despues
    }, alTerminar)

    fun comprimir(archivos: List<File>, nombre: String) {
        val carpeta = File(panel.carpeta ?: archivos[0].parent!!)
        val limpio = Motor.limpiarNombre(nombre.removeSuffix(".zip"))
        operar(R.string.comprimiendo, { archivos.sumOf(Motor::tamano) }, { c ->
            Motor.libre(File(carpeta, "$limpio.zip")).also { Zips.comprimir(archivos, it, c) }
        }) { Aviso(texto(R.string.creado, it.name)) }
    }

    fun extraer(zip: File) = operar(
        R.string.extrayendo, { runCatching { Zips.listar(zip).sumOf { it.tamano } }.getOrDefault(0) },
        { c -> Zips.extraer(zip, zip.parentFile!!, c).also { Abrir.avisarCambios(app, listOf(it)) } },
    ) { Aviso(texto(R.string.creado, it.name)) }

    fun cifrar(f: File, contrasena: CharArray) = operar(R.string.cifrando, { f.length() }, { c ->
        try {
            Motor.libre(File(f.path + Cifrado.EXTENSION)).also { Cifrado.cifrar(f, it, contrasena, c) }
        } finally {
            contrasena.fill(' ')
        }
    }) { Aviso(texto(R.string.creado, it.name)) }

    fun descifrar(f: File, contrasena: CharArray) = operar(R.string.descifrando, { f.length() }, { c ->
        try {
            Motor.libre(File(f.path.removeSuffix(Cifrado.EXTENSION))).also {
                Cifrado.descifrar(f, it, contrasena, c)
                Abrir.avisarCambios(app, listOf(it))
            }
        } finally {
            contrasena.fill(' ')
        }
    }) { Aviso(texto(R.string.creado, it.name)) }

    fun alternarFavoritos(rutas: List<String>) {
        val todos = rutas.all { it in ajustes.favoritos }
        ajustes.cambiarFavoritos(if (todos) ajustes.favoritos - rutas.toSet() else ajustes.favoritos + rutas)
        panel.seleccion = emptySet()
    }

    private companion object {
        const val MAXIMO = 2000
    }
}
