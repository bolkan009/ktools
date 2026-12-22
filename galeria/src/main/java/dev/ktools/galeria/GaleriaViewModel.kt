package dev.ktools.galeria

import android.app.Application
import android.database.ContentObserver
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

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

    private val indice = IndiceFechas(app)
    private var carga: Job? = null
    private var lecturaFechas: Job? = null

    private val observador = object : ContentObserver(Handler(Looper.getMainLooper())) {
        override fun onChange(selfChange: Boolean) = recargar(espera = 400)
    }

    init {
        app.contentResolver.registerContentObserver(MediaStore.Files.getContentUri("external"), true, observador)
        viewModelScope.launch(Dispatchers.IO) { Compartir.borrarCopiasViejas(app) }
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
                    indice.guardar(lote.map { ensureActive(); it to Fechas.leerExif(getApplication(), it.uri) })
                }
            }
            lecturaFechas = null
            recargar()
        }
    }

    /** En Android 10 y anteriores el PIN se pide en otra pantalla: salir hacia ella no debe bloquear. */
    var autenticando = false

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
