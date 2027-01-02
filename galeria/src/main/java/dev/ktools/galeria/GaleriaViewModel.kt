package dev.ktools.galeria

import android.app.Activity
import android.app.ActivityManager
import android.app.Application
import android.app.KeyguardManager
import android.database.ContentObserver
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.provider.MediaStore
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Cuántas fotos caben por fila. */
val COLUMNAS = 2..6

private const val ESPERA_MAXIMA = 2000L

/** Desde qué parecido se enseña una foto. Se midió con 1000 fotos y sus descripciones en español; ver modelos/preparar_descripcion.py. */
private const val PARECIDO = 0.07f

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
    var bloqueada by mutableStateOf((bloqueoActivo || Ajustes.prestado(app)) && hayBloqueoDePantalla(app))
        private set

    var columnas by mutableIntStateOf(Ajustes.columnas(app))
        private set

    fun cambiarColumnas(cuantas: Int) {
        columnas = cuantas.coerceIn(COLUMNAS)
        Ajustes.guardarColumnas(getApplication(), columnas)
    }

    private val indice = IndiceFechas.de(app)

    /** De una en una: "conservar" y "deshacer" deben guardarse en el orden en que se tocaron. */
    @OptIn(ExperimentalCoroutinesApi::class)
    private val cola = Dispatchers.IO.limitedParallelism(1)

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
        viewModelScope.launch(Dispatchers.IO) {
            Compartir.borrarCopiasViejas(app)
            Lectura.programar(app)
        }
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

    /** Lanzadas al muro: esperan ahí hasta que se confirme. Si la app se cierra, vuelven a su sitio sin que se haya borrado nada. */
    var muro by mutableStateOf<Set<Long>>(emptySet())
        private set
    /** Las que viajan de un álbum a otro. */
    var bolsillo by mutableStateOf<Set<Long>>(emptySet())
        private set

    fun alMuro(ids: List<Long>, poner: Boolean) {
        muro = if (poner) muro + ids else muro - ids.toSet()
        if (poner) bolsillo = bolsillo - ids.toSet()
    }

    fun alBolsillo(ids: List<Long>, poner: Boolean) { bolsillo = if (poner) bolsillo + ids else bolsillo - ids.toSet() }

    /** Los temas que trae la Edición K, o null si no está instalada. */
    var edicion by mutableStateOf<EdicionK?>(null)
        private set
    var temaEdicion by mutableStateOf(Ajustes.temaEdicion(app))
        private set

    fun elegirTemaEdicion(id: String?) {
        temaEdicion = id
        Ajustes.guardarTemaEdicion(getApplication(), id)
    }

    fun buscarEdicion() { viewModelScope.launch { edicion = withContext(Dispatchers.IO) { EdicionK.buscar(getApplication()) } } }

    /** Las fotos como una lista en lugar de como campo de puntos. */
    var enLista by mutableStateOf(Ajustes.enLista(app))
        private set

    fun verEnLista(si: Boolean) {
        enLista = si
        Ajustes.guardarEnLista(getApplication(), si)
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

    fun mover(cambios: List<Pair<List<Medio>, String>>, alTerminar: (Int) -> Unit) {
        viewModelScope.launch {
            val bien = withContext(Dispatchers.IO) { cambios.sumOf { (lista, destino) -> lista.count { Organizar.mover(getApplication(), it, destino) } } }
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

    private var leyendo = false
    private var otraVez = false
    private var pedidaDesde = 0L
    private var ultimoSello: String? = null

    /**
     * Con [soloSiCambio] no hace nada si Android dice que no hay fotos nuevas: así, volver a la app es inmediato.
     * Si llegan muchos cambios seguidos se agrupan, pero nunca se espera más de [ESPERA_MAXIMA].
     */
    fun recargar(espera: Long = 0, soloSiCambio: Boolean = false) {
        if (leyendo) {
            if (!soloSiCambio) otraVez = true
            return
        }
        val ahora = SystemClock.elapsedRealtime()
        if (carga?.isActive == true) {
            if (soloSiCambio) return
            carga?.cancel()
        } else pedidaDesde = ahora
        val pausa = minOf(espera, (pedidaDesde + ESPERA_MAXIMA - ahora).coerceAtLeast(0))
        carga = viewModelScope.launch {
            delay(pausa)
            val app = getApplication<Application>()
            if (!Permisos.hayAcceso(app)) return@launch
            val sello = withContext(Dispatchers.IO) { sello(app) }
            if (soloSiCambio && !cargando && sello != null && sello == ultimoSello) return@launch
            leyendo = true
            try {
                leer(app)
                ultimoSello = sello
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // Por ejemplo, si se quita el permiso a media lectura. Se conserva lo que ya se veía.
                cargando = false
            } finally {
                leyendo = false
            }
            if (otraVez) {
                otraVez = false
                carga = null
                recargar(espera = 200)
            }
        }
    }

    private suspend fun leer(app: Application) {
        // Primero lo que se ve al abrir; la papelera y la revisión de privacidad llegan después.
        val fechas = withContext(Dispatchers.IO) { indice.todas() }
        val lista = withContext(Dispatchers.IO) { leerMedios(app, fechas) }
        val (favoritas, conEtiqueta) = withContext(Dispatchers.IO) { indice.favoritos(lista) to indice.etiquetas(lista) }
        favoritos = favoritas
        etiquetas = conEtiqueta
        todos = lista
        if (muro.isNotEmpty() || bolsillo.isNotEmpty()) {
            val hay = lista.mapTo(HashSet()) { it.id }
            muro = muro.filterTo(HashSet()) { it in hay }
            bolsillo = bolsillo.filterTo(HashSet()) { it in hay }
        }
        cargando = false
        papelera = withContext(Dispatchers.IO) { leerMedios(app, fechas, enPapelera = true) }
        if (avance == null) revisiones = withContext(Dispatchers.IO) { indice.revisiones() }
        withContext(Dispatchers.IO) {
            if (lista.isNotEmpty() && !Permisos.esParcial(app)) indice.conservarLeidas((lista + papelera).mapTo(HashSet()) { it.id })
        }
        textos.contar()
        descripciones.contar()
        completarFechas(lista)
    }

    // ---- Buscar dentro de las fotos

    var leerTexto by mutableStateOf(Ajustes.leerTexto(app))
        private set
    val textos = LecturaVisible(viewModelScope, { todos }, indice::textosListos) { Lectura.textos(getApplication(), hilos = 3, it) }
    val descripciones = LecturaVisible(viewModelScope, { todos }, indice::resumenesListos) { Lectura.descripciones(getApplication(), hilos = 3, it) }

    /** Al activarlo empieza ya, con la app abierta; el resto se lee cuando el teléfono está cargando. */
    fun activarTexto(si: Boolean) {
        leerTexto = si
        Ajustes.guardarLeerTexto(getApplication(), si)
        Lectura.programar(getApplication())
        if (si) return textos.empezar()
        viewModelScope.launch {
            textos.detener()
            withContext(Dispatchers.IO) { indice.borrarTextos() }
            textos.contar()
        }
    }

    var paqueteListo by mutableStateOf(Paquete.instalado(app))
        private set
    var instalandoPaquete by mutableStateOf(false)
        private set

    var falloPaquete by mutableStateOf(false)
        private set
    var elegirPaquete: () -> Unit = {}

    fun instalarPaquete(uri: Uri) {
        if (instalandoPaquete) return
        instalandoPaquete = true
        falloPaquete = false
        viewModelScope.launch {
            paqueteListo = withContext(Dispatchers.IO) { runCatching { Paquete.instalar(getApplication(), uri) }.isSuccess }
            instalandoPaquete = false
            falloPaquete = !paqueteListo
            Lectura.programar(getApplication())
            if (paqueteListo) descripciones.empezar()
        }
    }

    fun borrarPaquete() {
        paqueteListo = false
        viewModelScope.launch {
            descripciones.detener()
            cerrarBuscador()
            withContext(Dispatchers.IO) {
                Paquete.borrar(getApplication())
                indice.borrarResumenes()
                Lectura.programar(getApplication())
            }
            descripciones.contar()
        }
    }

    private class Buscador(val frases: LectorFrases, val fotos: Resumenes)

    private var buscador: Buscador? = null

    /** Las fotos que se parecen a la frase, de más a menos. Vacío si no se instaló el paquete. */
    suspend fun parecidas(consulta: String): List<Long> {
        if (!paqueteListo || consulta.trim().length < 3) return emptyList()
        return withContext(cola) {
            runCatching {
                val b = buscador ?: Buscador(
                    LectorFrases(Paquete.archivo(getApplication(), "frase.onnx"), Paquete.archivo(getApplication(), "vocabulario.txt")), indice.resumenes(),
                ).also { buscador = it }
                b.fotos.parecidas(b.frases.leer(consulta.trim()), desde = PARECIDO).take(200)
            }.getOrDefault(emptyList())
        }
    }

    /** Las que más se parecen a una foto por lo que muestran. Vacío sin el paquete, o si esa foto aún no se ha leído. */
    suspend fun parecidasA(id: Long): List<Long> {
        if (!paqueteListo) return emptyList()
        return withContext(cola) { runCatching { (buscador?.fotos ?: indice.resumenes()).comoEsta(id, Campo.TOPE_IMAN) }.getOrDefault(emptyList()) }
    }

    /** Suelta la memoria del modelo al dejar de buscar. */
    fun cerrarBuscador() {
        viewModelScope.launch(cola) {
            buscador?.frases?.close()
            buscador = null
        }
    }

    /** Para cada palabra de la búsqueda, las fotos que la llevan escrita. */
    suspend fun fotosConTexto(consulta: String): Map<String, Set<Long>> =
        if (!leerTexto) emptyMap() else withContext(Dispatchers.IO) { Busqueda.palabras(consulta).filter { it.length > 1 }.associateWith(indice::conTexto) }

    /** Cambia cada vez que Android añade, borra o modifica una foto. Null si no se puede saber. */
    private fun sello(app: Application): String? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R || Permisos.esParcial(app)) return null
        return try {
            MediaStore.getExternalVolumeNames(app).sorted().joinToString { "$it:${MediaStore.getVersion(app, it)}:${MediaStore.getGeneration(app, it)}" }
        } catch (e: Exception) {
            null
        }
    }

    // ---- Limpieza rápida

    /** Ya revisadas: no se vuelven a preguntar. */
    var conservadas by mutableStateOf<Set<Long>>(emptySet())
        private set
    var paraBorrar by mutableStateOf<Set<Long>>(emptySet())
        private set
    private var decisiones by mutableStateOf<List<Long>>(emptyList())
    val hayDecisiones get() = decisiones.isNotEmpty()

    fun abrirLimpieza() {
        paraBorrar = emptySet()
        decisiones = emptyList()
        viewModelScope.launch { conservadas = withContext(cola) { indice.conservadas() } }
    }

    fun decidir(medio: Medio, borrar: Boolean) {
        if (medio.id in paraBorrar || medio.id in conservadas) return
        decisiones = decisiones + medio.id
        if (borrar) paraBorrar = paraBorrar + medio.id
        else {
            conservadas = conservadas + medio.id
            viewModelScope.launch(cola) { indice.guardarConservadas(listOf(medio.id), true) }
        }
    }

    fun deshacerDecision() {
        val id = decisiones.lastOrNull() ?: return
        decisiones = decisiones.dropLast(1)
        if (id in paraBorrar) paraBorrar = paraBorrar - id
        else {
            conservadas = conservadas - id
            viewModelScope.launch(cola) { indice.guardarConservadas(listOf(id), false) }
        }
    }

    fun repasarDeNuevo(lista: List<Medio>) {
        val ids = lista.map { it.id }.toSet()
        conservadas = conservadas - ids
        decisiones = decisiones - ids
        viewModelScope.launch(cola) { indice.guardarConservadas(ids, false) }
    }

    // ---- Prestar el teléfono

    /** Las únicas fotos a la vista mientras otra persona tiene el teléfono. */
    var prestadas by mutableStateOf<List<Medio>?>(null)
        private set

    fun prestar(lista: List<Medio>) {
        Ajustes.guardarPrestado(getApplication(), true)
        prestadas = lista
    }

    /** Pide la huella o el PIN una sola vez. Al soltar una app fijada, Android ya bloquea el teléfono: con eso basta. */
    fun terminarPrestamo(actividad: Activity?, pedir: () -> Unit) {
        val sistema = getApplication<Application>().getSystemService(ActivityManager::class.java)
        if (actividad == null || sistema.lockTaskModeState != ActivityManager.LOCK_TASK_MODE_PINNED) return pedir()
        viewModelScope.launch {
            runCatching { actividad.stopLockTask() }
            val candado = getApplication<Application>().getSystemService(KeyguardManager::class.java)
            repeat(15) {
                if (candado.isDeviceLocked) {
                    delay(300) // que onStop termine antes
                    desbloquear()
                    return@launch
                }
                delay(100)
            }
            if (prestadas != null) pedir()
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
        if (autenticando || !hayBloqueoDePantalla(getApplication())) return
        if (bloqueoActivo || prestadas != null) bloqueada = true
        prestadas = null
    }

    fun desbloquear() {
        bloqueada = false
        prestadas = null
        Ajustes.guardarPrestado(getApplication(), false)
    }

    fun cambiarBloqueo(activo: Boolean) {
        Ajustes.guardarBloqueo(getApplication(), activo)
        bloqueoActivo = activo
    }

    override fun onCleared() {
        getApplication<Application>().contentResolver.unregisterContentObserver(observador)
    }
}
