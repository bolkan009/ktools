package dev.ktools.archivos

import java.io.File
import java.text.Normalizer

/** Un archivo o carpeta tal como estaba al leerlo. */
data class Entrada(val ruta: String, val esCarpeta: Boolean, val tamano: Long, val fecha: Long) {
    val archivo: File get() = File(ruta)
    val nombre: String get() = ruta.substringAfterLast('/')
    val sinExtension: String get() = nombre.lastIndexOf('.').let { if (esCarpeta || it <= 0) nombre else nombre.substring(0, it) }
    val oculta: Boolean get() = nombre.startsWith(".")
    val tipo: Tipo get() = if (esCarpeta) Tipo.CARPETA else Tipo.de(nombre)

    companion object {
        fun de(f: File) = f.isDirectory.let { Entrada(f.path, it, if (it) 0 else f.length(), f.lastModified()) }
    }
}

enum class Tipo(private vararg val extensiones: String) {
    CARPETA,
    IMAGEN("jpg", "jpeg", "png", "gif", "webp", "heic", "heif", "avif", "bmp", "svg", "dng", "raw", "cr2", "nef", "arw", "tif", "tiff", "jxl"),
    VIDEO("mp4", "mkv", "webm", "mov", "3gp", "avi", "m4v", "flv", "wmv", "mpg", "mpeg", "ts"),
    AUDIO("mp3", "m4a", "ogg", "opus", "flac", "wav", "aac", "amr", "mid", "wma", "oga", "aiff"),
    DOCUMENTO(
        "pdf", "doc", "docx", "xls", "xlsx", "ppt", "pptx", "odt", "ods", "odp", "rtf", "epub", "mobi", "txt", "md", "csv", "tsv",
        "json", "xml", "yaml", "yml", "log", "html", "htm", "ini", "conf", "srt", "tex",
    ),
    APK("apk", "apks", "xapk", "apkm"),
    COMPRIMIDO("zip", "rar", "7z", "tar", "gz", "tgz", "bz2", "xz", "zst", "jar", "cbz", "cbr"),
    CIFRADO("ktc", "kta", "ktools"),
    OTRO,
    ;

    companion object {
        private val porExtension = entries.flatMap { t -> t.extensiones.map { it to t } }.toMap()
        fun de(nombre: String): Tipo = porExtension[extension(nombre)] ?: OTRO
    }
}

private val DE_TEXTO = setOf(
    "txt", "md", "csv", "tsv", "json", "xml", "yaml", "yml", "log", "ini", "conf", "srt", "tex", "html", "htm", "css", "js", "kt", "kts",
    "java", "py", "sh", "c", "h", "cpp", "rs", "go", "sql", "toml", "properties", "gradle", "bat", "ps1",
)

fun esTexto(nombre: String) = extension(nombre) in DE_TEXTO

/** "foto.JPG" → "jpg". Los archivos ocultos como ".nomedia" no tienen extensión. */
fun extension(nombre: String): String {
    val punto = nombre.lastIndexOf('.')
    return if (punto <= 0) "" else nombre.substring(punto + 1).lowercase()
}

enum class Orden { NOMBRE, FECHA, TAMANO, TIPO }

/** Las carpetas van primero. [tamanos] trae lo que ocupa cada carpeta, si ya se calculó. */
fun ordenar(lista: List<Entrada>, orden: Orden, alReves: Boolean, tamanos: Map<String, Long> = emptyMap()): List<Entrada> {
    val porNombre = Comparator<Entrada> { a, b ->
        // Sin la extensión primero: así "nota.txt" queda antes que "nota (2).txt".
        compararNombres(a.sinExtension, b.sinExtension).let { if (it != 0) it else compararNombres(a.nombre, b.nombre) }
    }
    // Lo más útil arriba: lo más nuevo y lo más grande.
    val base = when (orden) {
        Orden.NOMBRE -> porNombre
        Orden.FECHA -> compareByDescending<Entrada> { it.fecha }.then(porNombre)
        Orden.TAMANO -> compareByDescending<Entrada> { if (it.esCarpeta) tamanos[it.ruta] ?: 0 else it.tamano }.then(porNombre)
        Orden.TIPO -> compareBy<Entrada> { extension(it.nombre) }.then(porNombre)
    }
    return lista.sortedWith(compareByDescending<Entrada> { it.esCarpeta }.then(if (alReves) base.reversed() else base))
}

/** Como lo haría una persona: "foto 2" va antes que "foto 10", sin importar mayúsculas. */
fun compararNombres(a: String, b: String): Int {
    var i = 0
    var j = 0
    while (i < a.length && j < b.length) {
        if (a[i].esCifra() && b[j].esCifra()) {
            val x = a.drop(i).takeWhile { it.esCifra() }
            val y = b.drop(j).takeWhile { it.esCifra() }
            val nx = x.trimStart('0')
            val ny = y.trimStart('0')
            val c = if (nx.length != ny.length) nx.length.compareTo(ny.length) else nx.compareTo(ny)
            if (c != 0) return c
            i += x.length
            j += y.length
        } else {
            val c = a[i].lowercaseChar().compareTo(b[j].lowercaseChar())
            if (c != 0) return c
            i++
            j++
        }
    }
    val resto = (a.length - i).compareTo(b.length - j)
    return if (resto != 0) resto else a.compareTo(b)
}

private fun Char.esCifra() = this in '0'..'9'

private val TILDES = Regex("\\p{Mn}+")
fun sinTildes(texto: String): String = Normalizer.normalize(texto.lowercase(), Normalizer.Form.NFD).replace(TILDES, "")

/** Busca todas las palabras en cualquier orden. También entiende comodines: `*.pdf`, `IMG_202?*`. */
class Consulta(texto: String) {
    private val partes = sinTildes(texto).split(' ').filter { it.isNotBlank() }.map { p ->
        if ('*' in p || '?' in p) {
            Regex(p.map { if (it == '*') ".*" else if (it == '?') "." else Regex.escape(it.toString()) }.joinToString(""))
        } else {
            p
        }
    }

    fun coincide(nombre: String): Boolean {
        val n = sinTildes(nombre)
        return partes.all { if (it is Regex) it.matches(n) else (it as String) in n }
    }
}

/** De dónde sale la lista que se ve en un panel. */
sealed interface Origen {
    data class Carpeta(val ruta: String) : Origen
    data class DeTipo(val tipo: Tipo) : Origen
    data object Recientes : Origen
    data object Grandes : Origen
    data object Duplicados : Origen
    data object Vacias : Origen

    /** [raiz] null: en todo el teléfono. [tamano] en bytes como mínimo y [dias] como antigüedad máxima. */
    data class Busqueda(val texto: String, val raiz: String?, val tipo: Tipo? = null, val tamano: Long = 0, val dias: Int = 0) : Origen
}
