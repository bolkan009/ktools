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

    private var carga: Job? = null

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
                val lista = leerMedios(app)
                Triple(lista, leerMedios(app, enPapelera = true), agruparAlbumes(lista))
            }
            medios = todos
            papelera = borrados
            albumes = grupos
            cargando = false
        }
    }

    override fun onCleared() {
        getApplication<Application>().contentResolver.unregisterContentObserver(observador)
    }
}
