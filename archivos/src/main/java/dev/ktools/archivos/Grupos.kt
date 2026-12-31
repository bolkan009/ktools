package dev.ktools.archivos

import java.io.File

const val GRUPO_PAPELERA = "papelera"

/** Qué carpetas se ven como grupos en el inicio del campo: aquellas donde de verdad están los archivos, no las que solo contienen otras. */
object Grupos {
    const val MAXIMO = 7

    /**
     * [previas] conservan su sitio aunque cambien las cuentas, para que nada baile al mover un archivo. Las [siempre] están aunque se queden vacías.
     * [cuentas] dice cuántos archivos hay directamente en cada carpeta.
     */
    fun elegir(cuentas: Map<String, Int>, raices: Set<String>, siempre: List<String>, previas: List<String>): List<String> {
        val fijas = siempre.distinct()
        val vale = cuentas.keys.filter { r -> r !in raices && raices.none { r.startsWith("$it/Android/") && !r.startsWith("$it/Android/media/") } }
        val hueco = (MAXIMO - fijas.size).coerceAtLeast(2)
        val libres = vale.filter { it !in fijas }.sortedWith(compareByDescending<String> { cuentas.getValue(it) }.thenBy { it })
        val siguen = previas.filter { it in libres && it !in fijas }.take(hueco)
        val nuevas = libres.filter { it !in siguen }.take(hueco - siguen.size)
        val todas = (fijas + siguen + nuevas).toSet()
        return previas.filter { it in todas } + todas.filter { it !in previas }.sortedByDescending { cuentas[it] ?: 0 }
    }

    /** Las que casi todos los teléfonos tienen, para enseñar algo antes de haberlo revisado entero. */
    fun habituales(raiz: String) = listOf("DCIM/Camera", "Download", "Documents", "Pictures/Screenshots", "Music").map { File(raiz, it).path }

    /** El dibujo de una carpeta: por su nombre si es conocida, y si no, por lo que más tiene. */
    fun dibujo(ruta: String, entradas: List<Entrada>): String {
        val n = ruta.substringAfterLast('/').lowercase()
        return when {
            n == "camera" -> "camara"
            n.startsWith("download") || n == "descargas" -> "descargas"
            "whatsapp" in ruta.lowercase() || "telegram" in ruta.lowercase() -> "chat"
            else -> entradas.filter { !it.esCarpeta }.groupingBy { it.tipo }.eachCount().maxByOrNull { it.value }?.key?.takeIf { it != Tipo.OTRO }?.name?.lowercase() ?: "carpeta"
        }
    }
}
