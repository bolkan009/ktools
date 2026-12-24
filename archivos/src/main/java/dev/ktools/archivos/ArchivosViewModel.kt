package dev.ktools.archivos

import android.app.Application
import android.content.Context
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
import java.io.IOException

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

class Portapapeles(
    val archivos: List<File>, val mover: Boolean, val recibidos: List<Uri> = emptyList(), val ajenos: List<Documento> = emptyList(),
) {
    val cuantos get() = archivos.size + recibidos.size + ajenos.size
}

/** Lo que se iba a compartir y los nombres de lo que quizá diga dónde se tomó. */
class Dudosos(val archivos: List<File>, val nombres: List<String>)

/** Mensaje breve. Con [deshacer], ofrece devolver a su sitio lo que se acaba de tirar. */
class Aviso(val texto: String, val deshacer: List<Papelera.Tirado> = emptyList(), val fallos: List<Pair<String, Motivo>> = emptyList())

/** El mapa del espacio: dónde está y por dónde empezó. */
class MapaAbierto(val raiz: String) {
    var ruta by mutableStateOf(raiz)
}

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

    /** Una carpeta cifrada o de otra app, abierta en lugar de la sección. */
    var sitio by mutableStateOf<Sitio?>(null)
        private set
    private val ajenas = Ubicaciones(app)
    var ubicaciones by mutableStateOf<List<Ubicacion>>(emptyList())
        private set
    var paraEnviar by mutableStateOf<List<File>?>(null)
    var dudosos by mutableStateOf<Dudosos?>(null)
    var mapa by mutableStateOf<MapaAbierto?>(null)

    /** Primera carpeta elegida para comparar, mientras se busca la segunda. */
    var comparando by mutableStateOf<File?>(null)
    var comparacion by mutableStateOf<Comparar.Diferencias?>(null)
    private var salida = 0L
    private var cierre: Job? = null

    // --- Bloqueo ---
    var bloqueada by mutableStateOf(ajustes.bloqueo)
        private set
    var autenticando = false

    fun desbloquear() { bloqueada = false }
    fun bloquear() { if (ajustes.bloqueo && !autenticando) bloqueada = true }

    init {
        // Copias de paso de la vez anterior: pueden venir de un comprimido con contraseña o llevar fotos.
        viewModelScope.launch(Dispatchers.IO) { borrarCopiasViejas() }
        File(app.cacheDir, "abiertos").deleteRecursively()
        leerUbicaciones()
    }

    /** Al abrir la app, al volver a ella y después de cada operación. */
    fun refrescar(cambio: Boolean = false) {
        if (ajustes.privado) Privado.iniciar(app)
        viewModelScope.launch {
            volumenes = withContext(Dispatchers.IO) { Volumen.todos(app) }
            if (!caducada) {
                caducada = true
                withContext(Dispatchers.IO) { papelera.heredar(); papelera.caducar(ajustes.diasPapelera) }
            }
            // Si se quitó la tarjeta SD, no se queda una pestaña señalando a la nada.
            paneles.forEach { p ->
                val c = p.carpeta
                if (c != null && !File(c).isDirectory) p.origen = Origen.Carpeta(volumenes[0].raiz)
                leer(p, silencioso = true)
            }
            leerPapelera()
            when (val s = sitio) {
                is SitioCifrado -> leerCifrada(s)
                is SitioAjeno -> leerAjeno(s)
                null -> {}
            }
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
        salirDelSitio()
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
        salirDelSitio()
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
        when (val s = sitio) {
            is SitioCifrado -> {
                if (s.seleccion.isNotEmpty()) s.seleccion = emptySet()
                else if (s.prefijo.isEmpty()) salirDelSitio()
                else s.prefijo = s.prefijo.trimEnd('/').substringBeforeLast('/', "").let { if (it.isEmpty()) "" else "$it/" }
                return true
            }
            is SitioAjeno -> {
                if (s.seleccion.isNotEmpty()) {
                    s.seleccion = emptySet()
                } else if (s.pila.size == 1) {
                    salirDelSitio()
                } else {
                    s.pila.removeAt(s.pila.lastIndex)
                    leerAjeno(s, desdeCero = true)
                }
                return true
            }
            null -> {}
        }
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

    val puedeVolver: Boolean get() = seccion != INICIO || sitio != null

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
        // La lista se queda quieta donde se esté leyendo, menos arriba del todo: ahí lo nuevo tiene que verse.
        if (p.entradas.isNotEmpty() && p.posicion.firstVisibleItemIndex == 0 && !p.posicion.isScrollInProgress) p.posicion.requestScrollToItem(0)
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
            Motivo.FALTA_CLAVE -> R.string.error_falta_clave
            Motivo.SIN_SOPORTE -> R.string.error_sin_soporte
            Motivo.OTRO -> R.string.error_otro
        },
    )

    fun avisar(m: Motivo) { aviso = Aviso(explicar(m)) }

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

    /** Si lo que hay para pegar puede ir a donde se está ahora. */
    val puedePegar: Boolean get() = when (val s = sitio) {
        is SitioCifrado -> s.boveda != null && portapapeles?.archivos?.isNotEmpty() == true
        is SitioAjeno -> s.actual.aceptaNuevos && portapapeles?.archivos?.isNotEmpty() == true
        null -> seccion == CARPETAS && panel.carpeta != null
    }

    fun pegar(respuesta: Conflicto? = null) {
        val p = portapapeles ?: return
        when (val s = sitio) {
            is SitioCifrado -> return cifrarEn(s, p)
            is SitioAjeno -> return subirA(s, p)
            null -> {}
        }
        val destino = File(panel.carpeta ?: return)
        if (p.ajenos.isNotEmpty()) return bajarA(destino, p.ajenos)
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
            resumir(r, if (p.mover) R.plurals.movidos else R.plurals.copiados).conVelocidad()
        }
    }

    /** "3 copiados y comprobados · 1,2 GB a 85 MB/s", si duró lo bastante para que diga algo. */
    private fun Aviso.conVelocidad(): Aviso {
        val (media, bytes) = Tareas.ultima
        return if (media <= 0) this else Aviso(texto + " · " + texto(R.string.velocidad_media, tamanoTexto(app, bytes), tamanoTexto(app, media)), deshacer, fallos)
    }

    /** La autoridad puede llevar delante un número de usuario ("0@app…"), que Android se salta: se mira de quién es de verdad. */
    private fun esPropia(u: Uri): Boolean {
        val autoridad = u.authority.orEmpty().substringAfterLast('@')
        return autoridad.startsWith(app.packageName) || app.packageManager.resolveContentProvider(autoridad, 0)?.packageName == app.packageName
    }

    private fun guardarRecibidos(uris: List<Uri>, destino: File) = operar(R.string.guardando, { 0L }, { c ->
        val r = Resultado()
        for (u in uris) {
            var nombre = "archivo"
            try {
                // Solo contenido compartido por otra app, nunca una ruta de archivos privados de esta.
                if (u.scheme != "content" || esPropia(u)) throw ErrorArchivo(Motivo.OTRO)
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
        if (ajustes.cifradas.any { it in cambios }) ajustes.recordarCifradas(ajustes.cifradas.mapTo(HashSet()) { cambios[it] ?: it })
        if (ajustes.favoritos.any { it in cambios }) ajustes.cambiarFavoritos(ajustes.favoritos.mapTo(HashSet()) { cambios[it] ?: it })
        antes + despues
    }, alTerminar)

    /** Con [clave], el contenido del ZIP queda cifrado. */
    fun comprimir(archivos: List<File>, nombre: String, clave: CharArray? = null) {
        val carpeta = File(panel.carpeta ?: archivos[0].parent!!)
        val limpio = Motor.limpiarNombre(nombre.removeSuffix(".zip"))
        operar(R.string.comprimiendo, { archivos.sumOf(Motor::tamano) }, { c ->
            try {
                Motor.libre(File(carpeta, "$limpio.zip")).also { Zips.comprimir(archivos, it, c, clave) }
            } finally {
                clave?.fill(' ')
            }
        }) { Aviso(texto(R.string.creado, it.name)) }
    }

    fun extraer(zip: File, clave: CharArray? = null) {
        var saltados = 0
        operar(
            R.string.extrayendo, { runCatching { Zips.listar(zip, clave).sumOf { it.tamano } }.getOrDefault(0) },
            { c -> Zips.extraer(zip, zip.parentFile!!, c, clave) { saltados = it }.also { Abrir.avisarCambios(app, listOf(it)) } },
        ) { Aviso(texto(R.string.creado, it.name) + if (saltados > 0) " · " + cuantos(R.plurals.enlaces_saltados, saltados) else "") }
    }

    // --- Comparar ---
    fun comparar(a: File, b: File) {
        comparando = null
        if (Motor.esDentro(a, b) || Motor.esDentro(b, a)) {
            aviso = Aviso(texto(R.string.comparar_dentro))
            return
        }
        operar(R.string.comparar_en_curso, { 0L }, { c -> Comparar.comparar(a, b, c, Tareas::fijarTotal) }) { d ->
            if (d.nada) return@operar Aviso(texto(R.string.identicas, d.iguales))
            salirDelSitio()
            comparacion = d
            null
        }
    }

    /** Copia a un lado lo que solo está en el otro. */
    fun completar(d: Comparar.Diferencias, aB: Boolean) {
        val faltan = if (aB) d.soloA else d.soloB
        operar(R.string.copiando, { faltan.sumOf { it.bytes } }, { c ->
            Comparar.completar(if (aB) d.a else d.b, if (aB) d.b else d.a, faltan, papelera, c).also { Abrir.avisarCambios(app, it.cambios) }
        }) { r ->
            // Si todo fue bien, no hace falta volver a leer las dos carpetas. Si no, la lista ya no es de fiar.
            comparacion = if (r.fallos.isNotEmpty() || r.saltados > 0) null else Comparar.Diferencias(
                d.a, d.b, if (aB) emptyList() else d.soloA, if (aB) d.soloB else emptyList(), d.distintos, d.iguales + faltan.sumOf { it.archivos }, d.ilegibles,
            )
            resumir(r, R.plurals.copiados).conVelocidad()
        }
    }

    // --- Mapa ---
    fun abrirMapa(ruta: String) {
        salirDelSitio()
        mapa = MapaAbierto(ruta)
        if (revisados == null && indice == null) indexar()
    }

    fun subirMapa(m: MapaAbierto) { if (m.ruta == m.raiz) mapa = null else m.ruta = File(m.ruta).parent!! }

    /** Una carpeta se abre en el mapa; un archivo se enseña en la suya, ya elegido, para borrarlo o moverlo. */
    fun tocarMapa(m: MapaAbierto, e: Entrada) {
        if (e.esCarpeta) {
            m.ruta = e.ruta
        } else {
            abrir(Origen.Carpeta(File(e.ruta).parent!!))
            panel.seleccion = setOf(e.ruta)
        }
    }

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

    // --- Carpetas cifradas ---
    private fun salirDelSitio() {
        (sitio as? SitioCifrado)?.boveda?.cerrar()
        sitio = null
        mapa = null
        comparacion = null
    }

    fun entrarCifrada(f: File) {
        salirDelSitio()
        sitio = SitioCifrado(f)
    }

    /** Vuelve a pedir la contraseña. */
    fun cerrarCifrada() { (sitio as? SitioCifrado)?.let { entrarCifrada(it.carpeta) } }

    fun abrirCifrada(s: SitioCifrado, contrasena: CharArray) {
        s.abriendo = true
        viewModelScope.launch {
            try {
                val (b, todos) = withContext(Dispatchers.IO) { Boveda.abrir(s.carpeta, contrasena).let { it to it.listar() } }
                if (sitio !== s) return@launch b.cerrar() // se salió antes de terminar
                s.todos = todos
                s.boveda = b
                ajustes.recordarCifradas(ajustes.cifradas + s.carpeta.path)
            } catch (e: IOException) {
                s.error = Motor.motivo(e)
            } finally {
                contrasena.fill(' ')
                s.abriendo = false
            }
        }
    }

    fun crearCifrada(padre: File, nombre: String, contrasena: CharArray, alTerminar: (Motivo?) -> Unit) {
        viewModelScope.launch {
            val f = File(padre, nombre)
            val motivo = try {
                if (!Motor.nombreValido(nombre)) throw ErrorArchivo(Motivo.NOMBRE)
                val b = withContext(Dispatchers.IO) { Boveda.crear(f, contrasena) }
                ajustes.recordarCifradas(ajustes.cifradas + f.path)
                salirDelSitio()
                sitio = SitioCifrado(f).also { it.boveda = b }
                refrescar(cambio = true)
                null
            } catch (e: IOException) {
                Motor.motivo(e)
            } finally {
                contrasena.fill(' ')
            }
            alTerminar(motivo)
        }
    }

    private fun leerCifrada(s: SitioCifrado) {
        val b = s.boveda?.copia() ?: return
        viewModelScope.launch {
            val todos = withContext(Dispatchers.IO) { b.listar() }
            b.cerrar()
            s.todos = todos
            val hay = s.visibles.mapTo(HashSet()) { it.ruta }
            s.seleccion = s.seleccion.filterTo(HashSet()) { it in hay }
        }
    }

    private fun cifrarEn(s: SitioCifrado, p: Portapapeles) {
        val b = s.boveda?.copia() ?: return
        val prefijo = s.prefijo
        operar(if (p.mover) R.string.guardando_cifrado else R.string.cifrando, { p.archivos.sumOf(Motor::tamano) }, { c ->
            try {
                b.guardar(p.archivos, prefijo, p.mover, c, Abrir::mime) { Miniaturas.enJpeg(app, it) }.also { Abrir.avisarCambios(app, it.cambios) }
            } finally {
                b.cerrar()
            }
        }) { r ->
            portapapeles = null
            resumir(r, if (p.mover) R.plurals.movidos_cifrados else R.plurals.copiados_cifrados)
        }
    }

    fun sacarCifrados(s: SitioCifrado, destino: File) {
        val b = s.boveda?.copia() ?: return
        val elegidos = s.elegidos
        val todos = s.todos
        s.seleccion = emptySet()
        operar(R.string.descifrando, { elegidos.sumOf { e -> Boveda.deElemento(e, todos).sumOf { it.tamano } } }, { c ->
            try {
                b.sacar(elegidos, todos, destino, c).also { Abrir.avisarCambios(app, it.cambios) }
            } finally {
                b.cerrar()
            }
        }) { resumir(it, R.plurals.sacados) }
    }

    fun borrarCifrados(s: SitioCifrado, elegidos: List<Boveda.Elemento>) {
        val b = s.boveda ?: return
        val todos = s.todos
        s.seleccion = emptySet()
        operar(R.string.borrando, { 0L }, { b.borrar(elegidos, todos) }) { resumir(it, R.plurals.borrados) }
    }

    /** Lo enseña en otra app sin escribirlo descifrado. */
    fun verCifrado(contexto: Context, e: Boveda.Elemento): Boolean {
        val b = (sitio as? SitioCifrado)?.boveda ?: return false
        return Abrir.documento(contexto, ProveedorCifrado.prestar(app, b, e), Abrir.mime(e.nombre))
    }

    /** La carpeta cifrada se cierra sola un minuto después de salir de la app: da tiempo a mirar una foto y volver. */
    fun alSalir() {
        if (sitio !is SitioCifrado) return
        salida = SystemClock.elapsedRealtime()
        cierre = viewModelScope.launch {
            delay(MINUTO)
            cerrarCifrada()
        }
    }

    fun alVolver() {
        cierre?.cancel()
        cierre = null
        // Android puede haber congelado la app antes de que se cumpliera el minuto.
        if (salida > 0 && SystemClock.elapsedRealtime() - salida >= MINUTO) cerrarCifrada()
        salida = 0
        ProveedorCifrado.olvidar()
    }

    // --- Ubicaciones de otras apps ---
    private fun leerUbicaciones() {
        viewModelScope.launch {
            ubicaciones = withContext(Dispatchers.IO) {
                ajenas.todas().map { u ->
                    val deLaApp = ajenas.app(u)
                    // Si la otra app no responde, la ubicación se sigue viendo para poder quitarla.
                    val nombre = runCatching { ajenas.raiz(u).nombre }.getOrNull()
                    Ubicacion(u, nombre ?: deLaApp.ifEmpty { u.authority.orEmpty() }, deLaApp)
                }
            }
        }
    }

    fun agregarUbicacion(arbol: Uri) {
        try {
            ajenas.agregar(arbol)
            leerUbicaciones()
        } catch (e: SecurityException) {
            avisar(Motivo.OTRO)
        }
    }

    fun noResponde(arbol: Uri) = if (Privado.es(arbol)) R.string.shizuku_no_responde else R.string.ajena_no_responde

    fun quitarUbicacion(arbol: Uri) {
        ajenas.quitar(arbol)
        salirDelSitio()
        leerUbicaciones()
    }

    fun entrarUbicacion(u: Ubicacion) {
        viewModelScope.launch {
            try {
                val raiz = withContext(Dispatchers.IO) { ajenas.raiz(u.arbol) }
                salirDelSitio()
                sitio = SitioAjeno(raiz).also { leerAjeno(it) }
            } catch (e: IOException) {
                aviso = Aviso(texto(noResponde(u.arbol)))
                leerUbicaciones()
            }
        }
    }

    fun usarPrivado(si: Boolean) {
        ajustes.usarPrivado(si)
        if (!si) return
        Privado.iniciar(app)
        if (Privado.estado == Privado.Estado.SIN_PERMISO) Privado.avanzar(app)
    }

    fun estadoPrivado(): Int = when (Privado.estado) {
        Privado.Estado.FALTA -> R.string.shizuku_falta
        Privado.Estado.PARADO -> R.string.shizuku_parado
        Privado.Estado.SIN_PERMISO -> R.string.shizuku_sin_permiso
        Privado.Estado.LISTO -> R.string.shizuku_listo
    }

    /** [raiz] es Android/data o Android/obb. */
    fun entrarPrivado(raiz: String) = entrarUbicacion(Ubicacion(Privado.arbol(app, raiz), raiz, "Shizuku"))

    fun entrarAjeno(s: SitioAjeno, d: Documento) {
        s.pila += d
        leerAjeno(s, desdeCero = true)
    }

    fun leerAjeno(s: SitioAjeno, desdeCero: Boolean = false) {
        if (desdeCero) {
            s.hijos = null
            s.error = null
            s.explicacion = null
        }
        val d = s.actual
        viewModelScope.launch {
            val r = withContext(Dispatchers.IO) { runCatching { ajenas.hijos(d) } }
            if (s.actual !== d) return@launch // ya se está en otra carpeta
            s.hijos = r.getOrNull()
            s.error = r.exceptionOrNull()?.let(Motor::motivo)
            s.explicacion = (r.exceptionOrNull() as? ErrorAjeno)?.texto
            val hay = s.hijos.orEmpty().mapTo(HashSet()) { it.id }
            s.seleccion = s.seleccion.filterTo(HashSet()) { it in hay }
        }
    }

    fun tomarAjenos(s: SitioAjeno) {
        portapapeles = Portapapeles(emptyList(), false, ajenos = s.elegidos)
        irASeccion(CARPETAS)
    }

    private fun bajarA(destino: File, docs: List<Documento>) = operar(
        R.string.copiando, { docs.sumOf(ajenas::tamano) }, { c -> ajenas.bajar(docs, destino, c).also { Abrir.avisarCambios(app, it.cambios) } },
    ) { r ->
        portapapeles = null
        resumir(r, R.plurals.copiados)
    }

    private fun subirA(s: SitioAjeno, p: Portapapeles) {
        val destino = s.actual
        operar(if (p.mover) R.string.moviendo else R.string.copiando, { p.archivos.sumOf(Motor::tamano) }, { c ->
            ajenas.subir(p.archivos, destino, c, papelera.takeIf { p.mover }).also { Abrir.avisarCambios(app, it.cambios) }
        }) { r ->
            portapapeles = null
            resumir(r, if (p.mover) R.plurals.movidos else R.plurals.copiados)
        }
    }

    fun borrarAjenos(docs: List<Documento>) {
        sitio?.seleccion = emptySet()
        operar(R.string.borrando, { 0L }, { c -> ajenas.borrar(docs, c) }) { resumir(it, R.plurals.borrados) }
    }

    fun crearAjena(s: SitioAjeno, nombre: String, alTerminar: (Motivo?) -> Unit) = enAjeno(s, alTerminar) { ajenas.crearCarpeta(s.actual, nombre) }
    fun renombrarAjeno(s: SitioAjeno, d: Documento, nombre: String, alTerminar: (Motivo?) -> Unit) =
        enAjeno(s, alTerminar) { ajenas.renombrar(d, s.actual, nombre) }

    private fun enAjeno(s: SitioAjeno, alTerminar: (Motivo?) -> Unit, accion: () -> Unit) {
        viewModelScope.launch {
            val r = withContext(Dispatchers.IO) { runCatching(accion) }
            if (r.isSuccess) {
                s.seleccion = emptySet()
                leerAjeno(s)
            }
            alTerminar(r.exceptionOrNull()?.let(Motor::motivo))
        }
    }

    // --- Compartir ---
    /** Al cabo de una hora, la app que recibió una copia ya la ha leído. */
    private fun borrarCopiasViejas() {
        File(app.cacheDir, "compartir").listFiles()?.filter { System.currentTimeMillis() - it.lastModified() > 60 * MINUTO }?.forEach { it.deleteRecursively() }
    }

    /** Si hay fotos o videos que dicen dónde se tomaron, se comparte una copia que no lo dice. Los originales no cambian. */
    fun compartir(archivos: List<File>) {
        val fotos = archivos.filter { Tipo.de(it.name) == Tipo.IMAGEN || Tipo.de(it.name) == Tipo.VIDEO }
        if (!ajustes.sinUbicacion || fotos.isEmpty()) {
            paraEnviar = archivos
            return
        }
        val carpeta = File(app.cacheDir, "compartir")
        val empezo = Tareas.lanzar(app, R.string.preparando, { 0L }, { c ->
            borrarCopiasViejas()
            val lote = File(carpeta, System.nanoTime().toString())
            val sinSeguridad = ArrayList<String>()
            var limpias = 0
            try {
                val lista = archivos.mapIndexed { i, f ->
                    c.avanzar(0, f.name)
                    if (Fotos.revisar(f) == Fotos.Ubicacion.SIN) return@mapIndexed f
                    val copia = File(File(lote, i.toString()).apply { mkdirs() }, f.name)
                    if (Fotos.copiaSinUbicacion(f, copia, c)) copia.also { limpias++ } else f.also { sinSeguridad += f.name }
                }
                Triple(lista, sinSeguridad, limpias)
            } catch (e: Throwable) {
                lote.deleteRecursively() // también si se cancela a la mitad
                throw e
            }
        }) { r ->
            when {
                r == null -> aviso = Aviso(texto(R.string.cancelada))
                r.isFailure -> avisar(Motor.motivo(r.exceptionOrNull()!!))
                else -> {
                    val (lista, sinSeguridad, limpias) = r.getOrThrow()
                    if (sinSeguridad.isNotEmpty()) dudosos = Dudosos(lista, sinSeguridad) else paraEnviar = lista
                    if (limpias > 0) aviso = Aviso(cuantos(R.plurals.limpias, limpias))
                }
            }
        }
        if (!empezo) aviso = Aviso(texto(R.string.ocupada))
    }

    private companion object {
        const val MINUTO = 60_000L
        const val MAXIMO = 2000
    }
}
