package dev.ktools.galeria

import android.content.Context
import dev.ktools.core.Apariencia
import dev.ktools.core.Estilo
import dev.ktools.core.Letra
import dev.ktools.core.Modo
import dev.ktools.core.Tema
import org.json.JSONArray
import org.json.JSONObject

/** Ajustes, favoritos y etiquetas en un archivo que guarda la persona. No incluye fotos ni la bóveda. */
object Respaldo {
    class Marca(val nombre: String, val bytes: Long, val etiqueta: String?)

    fun crear(contexto: Context, apariencia: Apariencia, marcas: List<Marca>): String = JSONObject().apply {
        put("ktools", 1)
        put("tema", apariencia.tema.name)
        put("modo", apariencia.modo.name)
        put("negro", apariencia.negroPuro)
        put("estilo", apariencia.estilo.name)
        put("letra", apariencia.letra.name)
        put("columnas", Ajustes.columnas(contexto))
        put("orden", Ajustes.orden(contexto).name)
        put("ocultos", JSONArray(Ajustes.ocultos(contexto).toList()))
        put("marcas", JSONArray().also { a ->
            marcas.forEach { a.put(JSONObject().put("n", it.nombre).put("b", it.bytes).apply { if (it.etiqueta != null) put("e", it.etiqueta) }) }
        })
    }.toString()

    /** Lanza una excepción si el archivo no es un respaldo. */
    fun leer(contexto: Context, texto: String, apariencia: Apariencia): List<Marca> {
        val o = JSONObject(texto)
        require(o.getInt("ktools") == 1)
        val a = o.getJSONArray("marcas")
        val marcas = (0 until a.length()).map { i ->
            a.getJSONObject(i).let { Marca(it.getString("n"), it.getLong("b"), if (it.has("e")) it.getString("e") else null) }
        }
        Estilo.entries.firstOrNull { it.name == o.optString("estilo") }?.let(apariencia::elegir) // antes que sus colores y su letra
        Tema.disponibles.firstOrNull { it.name == o.optString("tema") }?.let(apariencia::elegir)
        Modo.entries.firstOrNull { it.name == o.optString("modo") }?.let(apariencia::elegir)
        apariencia.usarNegroPuro(o.optBoolean("negro"))
        // Los respaldos de la 0.9 o anteriores solo dicen si los títulos eran de puntos.
        val letra = Letra.entries.firstOrNull { it.name == o.optString("letra") }
        apariencia.elegir(letra ?: if (o.optBoolean("puntos", true)) Letra.PUNTOS else Letra.SISTEMA)
        Ajustes.guardarColumnas(contexto, o.optInt("columnas", 3).coerceIn(COLUMNAS))
        Orden.entries.firstOrNull { it.name == o.optString("orden") }?.let { Ajustes.guardarOrden(contexto, it) }
        o.optJSONArray("ocultos")?.let { l -> Ajustes.guardarOcultos(contexto, (0 until l.length()).map { l.getLong(it) }.toSet()) }
        return marcas
    }
}
