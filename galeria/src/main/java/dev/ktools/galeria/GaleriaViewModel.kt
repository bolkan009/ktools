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
    var medios by mutableStateOf<List<Medio>>(emptyList())
        private set
    var albumes by mutableStateOf<List<Album>>(emptyList())
        private set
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
    val conUbicacion by derivedStateOf { medios.filter { estado(it) == Estado.CON } }
    val noComprobables by derivedStateOf { medios.count { estado(it) == Estado.NO_SE } }
    val sinRevisar by derivedStateOf { medios.count { estado(it) == null } }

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

    fun recargar(espera: Long = 0) {
        carga?.cancel()
        carga = viewModelScope.launch {
            delay(espera)
            val app = getApplication<Application>()
            if (!Permisos.hayAcceso(app)) return@launch
            val (todos, borrados, grupos) = withContext(Dispatchers.IO) {
                val fechas = indice.todas()
                val lista = leerMedios(app, fechas)
                Triple(lista, leerMedios(app, fechas, enPapelera = true), agruparAlbumes(lista))
            }
            if (avance == null) revisiones = withContext(Dispatchers.IO) { indice.revisiones() }
            favoritos = withContext(Dispatchers.IO) { indice.favoritos(todos) }
            medios = todos
            papelera = borrados
            albumes = grupos
            cargando = false
            completarFechas(todos)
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
        val pendientes = medios.filter { estado(it) == null }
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
                medios = withContext(Dispatchers.IO) { leerMedios(getApplication(), indice.todas()) }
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
