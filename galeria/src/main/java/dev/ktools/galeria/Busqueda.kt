package dev.ktools.galeria

import java.text.Normalizer
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/** Busca por nombre de archivo, álbum, tipo y fecha escrita ("julio 2021"). Todo ocurre en el teléfono. */
object Busqueda {
    private val MARCAS = Regex("\\p{Mn}+")

    fun normalizar(texto: String): String =
        Normalizer.normalize(texto, Normalizer.Form.NFD).replace(MARCAS, "").lowercase(Locale.ROOT)

    fun palabras(consulta: String) = normalizar(consulta).split(' ').filter { it.isNotBlank() }

    /** Todas las palabras de la consulta deben aparecer, en cualquier orden. [enTexto]: qué fotos llevan escrita cada una. */
    fun filtrar(
        medios: List<Medio>, consulta: String, foto: String, video: String, etiquetas: Map<Long, Set<String>>, enTexto: Map<String, Set<Long>> = emptyMap(),
    ): List<Medio> {
        val palabras = palabras(consulta)
        if (palabras.isEmpty()) return emptyList()
        val zona = ZoneId.systemDefault()
        val formato = DateTimeFormatter.ofPattern("d MMMM yyyy")
        val dias = HashMap<LocalDate, String>()
        return medios.filter { m ->
            val dia = Instant.ofEpochMilli(m.fecha).atZone(zona).toLocalDate()
            val fecha = dias.getOrPut(dia) { normalizar(dia.format(formato)) }
            val texto = normalizar("${m.nombre} ${m.album} ${if (m.esVideo) video else foto} ${etiquetas[m.id]?.joinToString(" ").orEmpty()}") + " " + fecha
            palabras.all { it in texto || m.id in enTexto[it].orEmpty() }
        }
    }
}
