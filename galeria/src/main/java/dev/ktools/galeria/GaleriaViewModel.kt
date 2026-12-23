package dev.ktools.galeria

import android.app.Application
import android.database.ContentObserver
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Cuántas fotos caben por fila. */
val COLUMNAS = 2..6

class GaleriaViewModel(app: Application) : AndroidViewModel(app) {
    var cargando by mutableStateOf(true)
        private set
    /** Todo lo que hay, incluidos los álbumes ocultos. La revisión de privacidad usa esta lista. */
    var todos by mutableStateOf<List<Medio>>(emptyList())
        private set
    var ocultos by mutableStateOf(Ajustes.ocultos(app))
        private set
    var mostrarOcultos by mutableStateOf(false)
    val medios by derivedStateOf { if (mostrarOcultos || ocultos.isEmpty()) todos else todos.filter { it.albumId !in ocultos } }
    val albumes by derivedStateOf { agruparAlbumes(medios) }

    fun alternarOculto(albumId: Long) {
        ocultos = if (albumId in ocultos) ocultos - albumId else ocultos + albumId
        Ajustes.guardarOcultos(getApplication(), ocultos)
    }

    var orden by mutableStateOf(Ajustes.orden(app))
        private set

    fun cambiarOrden(nuevo: Orden) {
        orden = nuevo
        Ajustes.guardarOrden(getApplication(), nuevo)
    }
    var papelera by mutableStateOf<List<Medio>>(emptyList())
        private set

    /** Si la app pide huella o PIN al abrirse. */
    var bloqueoActivo by mutableStateOf(Ajustes.bloqueo(app))
        private set
    var bloqueada by mutableStateOf(bloqueoActivo && hayBloqueoDePantalla(app))
        private set

    var columnas by mutableIntStateOf(Ajustes.columnas(app))
        private set

    fun cambiarColumnas(cuantas: Int) {
        columnas = cuantas.coerceIn(COLUMNAS)
        Ajustes.guardarColumnas(getApplication(), columnas)
    }

    private val indice = IndiceFechas(app)
    class Avance(val hechas: Int, val total: Int, val limpiando: Boolean)

    /** Mientras se revisa o limpia la ubicación; null si no se está haciendo. */
    var avance by mutableStateOf<Avance?>(null)
        private set
    private var revisiones by mutableStateOf<Map<Long, IndiceFechas.Revision>>(emptyMap())
    private var trabajo: Job? = null

    private fun estado(m: Medio): Estado? = revisiones[m.id]?.takeIf { it.modificado == m.modificado }?.estado
    val conUbicacion by derivedStateOf { todos.filter { estado(it) == Estado.CON } }
    val noComprobables by derivedStateOf { todos.count { estado(it) == Estado.NO_SE } }
    val sinRevisar by derivedStateOf { todos.count { estado(it) == null } }

    private var carga: Job? = null
    private var lecturaFechas: Job? = null

    private val observador = object : ContentObserver(Handler(Looper.getMainLooper())) {
        override fun onChange(selfChange: Boolean) = recargar(espera = 400)
    }

    init {
        app.contentResolver.registerContentObserver(MediaStore.Files.getContentUri("external"), true, observador)
        viewModelScope.launch(Dispatchers.IO) { Compartir.borrarCopiasViejas(app) }
    }

    var favoritos by mutableStateOf<Set<Long>>(emptySet())
        private set

    /** Si todas ya son favoritas las quita; si no, las agrega. */
    fun alternarFavoritos(lista: List<Medio>) {
        val agregar = lista.any { it.id !in favoritos }
        val ids = lista.map { it.id }.toSet()
        favoritos = if (agregar) favoritos + ids else favoritos - ids
        viewModelScope.launch(Dispatchers.IO) { indice.guardarFavoritos(lista, agregar) }
    }

    var etiquetas by mutableStateOf<Map<Long, Set<String>>>(emptyMap())
        private set
    val todasLasEtiquetas by derivedStateOf { etiquetas.values.flatten().distinct().sortedBy { it.lowercase() } }

    fun etiquetar(lista: List<Medio>, etiqueta: String, poner: Boolean) {
        val nuevas = HashMap(etiquetas)
        lista.forEach { nuevas[it.id] = nuevas[it.id].orEmpty().let { e -> if (poner) e + etiqueta else e - etiqueta } }
        etiquetas = nuevas
        viewModelScope.launch(Dispatchers.IO) { indice.guardarEtiqueta(lista, etiqueta, poner) }
    }

    /** Copias exactas que sobran, o null si no se han buscado. */
    var duplicados by mutableStateOf<List<Medio>?>(null)
        private set
    var buscandoDuplicados by mutableStateOf<String?>(null)
        private set

    fun buscarDuplicados() {
        if (buscandoDuplicados != null) return
        buscandoDuplicados = ""
        duplicados = null
        val lista = todos
        viewModelScope.launch {
            try {
                duplicados = withContext(Dispatchers.IO) {
                    Organizar.copiasExactas(getApplication(), lista) { n, total -> buscandoDuplicados = "$n / $total" }
                }
            } finally {
                buscandoDuplicados = null
            }
        }
    }

    fun mover(lista: List<Medio>, destino: String, alTerminar: (Int) -> Unit) {
        viewModelScope.launch {
            val bien = withContext(Dispatchers.IO) { lista.count { Organizar.mover(getApplication(), it, destino) } }
            alTerminar(bien)
            recargar(espera = 500)
        }
    }

    fun marcas(): List<Respaldo.Marca> = todos.flatMap { m ->
        val f = if (m.id in favoritos) listOf(Respaldo.Marca(m.nombre, m.bytes, null)) else emptyList()
        f + etiquetas[m.id].orEmpty().map { Respaldo.Marca(m.nombre, m.bytes, it) }
    }

    fun restaurarMarcas(marcas: List<Respaldo.Marca>) {
        columnas = Ajustes.columnas(getApplication())
        orden = Ajustes.orden(getApplication())
        ocultos = Ajustes.ocultos(getApplication())
        val porNombre = todos.associateBy { it.nombre to it.bytes }
        viewModelScope.launch {
            withContext(Dispatchers.IO) {
                marcas.groupBy { it.etiqueta }.forEach { (etiqueta, grupo) ->
                    val lista = grupo.mapNotNull { porNombre[it.nombre to it.bytes] }
                    if (etiqueta == null) indice.guardarFavoritos(lista, true) else indice.guardarEtiqueta(lista, etiqueta, true)
                }
            }
            recargar()
        }
    }

    fun recargar(espera: Long = 0) {
        carga?.cancel()
        carga = viewModelScope.launch {
            delay(espera)
            val app = getApplication<Application>()
            if (!Permisos.hayAcceso(app)) return@launch
            val (lista, borrados) = withContext(Dispatchers.IO) {
                val fechas = indice.todas()
                val lista = leerMedios(app, fechas)
                lista to leerMedios(app, fechas, enPapelera = true)
            }
            if (avance == null) revisiones = withContext(Dispatchers.IO) { indice.revisiones() }
            favoritos = withContext(Dispatchers.IO) { indice.favoritos(lista) }
            etiquetas = withContext(Dispatchers.IO) { indice.etiquetas(lista) }
            todos = lista
            papelera = borrados
            cargando = false
            completarFechas(lista)
        }
    }

    /** Lee en segundo plano la fecha de las fotos que Android no supo fechar y luego reordena. */
    private fun completarFechas(lista: List<Medio>) {
        val pendientes = lista.filter { it.fechaPendiente }
        if (pendientes.isEmpty() || lecturaFechas?.isActive == true) return
        lecturaFechas = viewModelScope.launch {
            withContext(Dispatchers.IO) {
                pendientes.chunked(100).forEach { lote ->
                    indice.guardar(lote.map { ensureActive(); it to Fechas.leerExif(getApplication(), it) })
                }
            }
            lecturaFechas = null
            recargar()
        }
    }

    /** En Android 10 y anteriores el PIN se pide en otra pantalla: salir hacia ella no debe bloquear. */
    var autenticando = false

    fun revisarPrivacidad() {
        if (trabajo?.isActive == true) return
        trabajo = viewModelScope.launch {
            try {
                revisarPendientes()
            } finally {
                avance = null
            }
        }
    }

    private suspend fun revisarPendientes() {
        val pendientes = todos.filter { estado(it) == null }
        val nuevas = HashMap(revisiones)
        var hechas = 0
        pendientes.chunked(60).forEach { lote ->
            avance = Avance(hechas, pendientes.size, false)
            val listos = withContext(Dispatchers.IO) {
                lote.chunked(20).map { parte -> async { parte.map { it to Privacidad.revisar(getApplication(), it) } } }
                    .awaitAll().flatten().also { indice.guardarRevisiones(it) }
            }
            listos.forEach { (m, e) -> nuevas[m.id] = IndiceFechas.Revision(m.modificado, e) }
            hechas += lote.size
        }
        revisiones = nuevas
    }

    /** Llamar solo después de que la persona y, en Android 11+, el sistema lo hayan aprobado. */
    fun limpiarUbicacion(lista: List<Medio>, alTerminar: (limpias: Int, fallidas: Int) -> Unit) {
        if (trabajo?.isActive == true || lista.isEmpty()) return
        trabajo = viewModelScope.launch {
            var limpias = 0
            try {
                lista.forEachIndexed { i, medio ->
                    avance = Avance(i, lista.size, true)
                    val bien = withContext(Dispatchers.IO) {
                        // Pase lo que pase, este archivo se vuelve a revisar desde cero.
                        indice.olvidarRevisiones(listOf(medio))
                        Privacidad.limpiar(getApplication(), medio)
                    }
                    if (bien) limpias++
                }
                delay(600) // deja que Android actualice su índice
                todos = withContext(Dispatchers.IO) { leerMedios(getApplication(), indice.todas()) }
                revisiones = withContext(Dispatchers.IO) { indice.revisiones() }
                revisarPendientes()
            } finally {
                avance = null
            }
            alTerminar(limpias, lista.size - limpias)
            recargar()
        }
    }

    fun bloquear() {
        if (!autenticando && bloqueoActivo && hayBloqueoDePantalla(getApplication())) bloqueada = true
    }

    fun desbloquear() {
        bloqueada = false
    }

    fun cambiarBloqueo(activo: Boolean) {
        Ajustes.guardarBloqueo(getApplication(), activo)
        bloqueoActivo = activo
    }

    override fun onCleared() {
        getApplication<Application>().contentResolver.unregisterContentObserver(observador)
    }
}
