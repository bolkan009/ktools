package dev.ktools.galeria

import android.content.Context
import android.os.Build
import android.provider.Settings
import android.view.HapticFeedbackConstants
import android.view.View
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Rect
import dev.ktools.core.TemaCampo
import kotlinx.coroutines.CoroutineScope
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Locale

/** Lo que se puede pedir de un toque en el campo. */
enum class Idea(val nombre: Int) { SEMANA(R.string.idea_semana), VIDEOS(R.string.idea_videos), UBICACION(R.string.idea_ubicacion) }

/** Lo que hizo el último gesto, y cómo volver atrás. */
class Aviso(val texto: String, val deshacer: (() -> Unit)?)

/** Une el campo, que no sabe de fotos ni de Android, con el resto de la app. Vive mientras la galería está en pantalla. */
class EstadoCampo(contexto: Context, private val vista: View, alcance: CoroutineScope, tema: TemaCampo) : Anfitrion {
    var alElegir: (Long?) -> Unit = {}
    var alAbrir: (Long) -> Unit = {}
    var alLanzar: (List<Long>, Destino) -> Unit = { _, _ -> }
    var alDeshacer: () -> Unit = {}
    var alMantenerAlbum: (Long) -> Unit = {}

    /** Sube cada vez que cambia algo que la interfaz de alrededor tiene que enseñar. */
    var version by mutableIntStateOf(0)
        private set
    var pista by mutableStateOf<Int?>(null)
    var densidad = 1f
    /** Lo que ocupan los botones de abajo, en dp: los avisos van encima, sin taparlos. */
    var altoMandos by mutableFloatStateOf(0f)

    val campo = Campo(
        this,
        Rotulos(
            cuantas = { contexto.resources.getQuantityString(R.plurals.cuantas_fotos, it, it) },
            mes = { escribir(it, "MMMM yyyy") },
            dia = {
                val hoy = LocalDate.now()
                when (it) {
                    hoy -> contexto.getString(R.string.hoy)
                    hoy.minusDays(1) -> contexto.getString(R.string.ayer)
                    else -> mayuscula(it.format(DateTimeFormatter.ofLocalizedDate(FormatStyle.FULL)))
                }
            },
            parecidas = contexto.getString(R.string.se_parecen),
        ),
    ).also { it.calma = Settings.Global.getFloat(contexto.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f }
    val fotos = FotosDelCampo(contexto, alcance, campo::despertar)
    val pintor = PintorCampo(contexto, campo, fotos, tema)

    private var puestos: List<Medio>? = null

    fun poner(medios: List<Medio>, albumes: List<Album>) {
        if (puestos === medios) return
        puestos = medios
        fotos.poner(medios)
        pintor.videos = medios.filter { it.esVideo }.mapTo(HashSet()) { it.id }
        campo.destinos = albumes.filter { Organizar.carpeta(it.portadas.first()) != null }.sortedByDescending { it.total }.map { it.id }
        campo.poner(
            medios.map { m ->
                Pieza(m.id).apply {
                    dia = m.dia; fecha = m.fecha; album = m.albumId
                    proporcion = if (m.ancho > 0 && m.alto > 0) (m.ancho.toFloat() / m.alto).coerceIn(.3f, 3.3f) else 1f
                }
            },
            albumes.map { AlbumCampo(it.id, it.nombre) },
        )
    }

    /** Dónde está la foto, en píxeles. */
    fun lugar(id: Long): Rect? = campo.lugar(id)?.let { (x, y, w, h) -> Rect(x * densidad, y * densidad, (x + w) * densidad, (y + h) * densidad) }

    override fun cambio() { version++ }
    override fun vibrar(fuerte: Boolean) {
        vista.performHapticFeedback(
            if (fuerte) (if (Build.VERSION.SDK_INT >= 30) HapticFeedbackConstants.CONFIRM else HapticFeedbackConstants.LONG_PRESS) else HapticFeedbackConstants.VIRTUAL_KEY,
        )
    }
    override fun alElegir(album: Long?) = alElegir.invoke(album)
    override fun alAbrir(id: Long) = alAbrir.invoke(id)
    override fun alLanzar(ids: List<Long>, destino: Destino) = alLanzar.invoke(ids, destino)
    override fun alDeshacer() = alDeshacer.invoke()
    override fun alMantenerAlbum(album: Long) = alMantenerAlbum.invoke(album)
    override fun alDudar(solas: Boolean) { pista = if (solas) R.string.pista_solas else R.string.pista_circulo }

    private companion object {
        fun mayuscula(t: String) = t.replaceFirstChar { it.titlecase(Locale.getDefault()) }
        fun escribir(d: LocalDate, patron: String) = mayuscula(d.format(DateTimeFormatter.ofPattern(patron)))
    }
}
