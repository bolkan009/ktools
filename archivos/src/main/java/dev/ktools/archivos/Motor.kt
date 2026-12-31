package dev.ktools.archivos

import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException
import java.io.InputStream
import java.io.RandomAccessFile
import java.nio.file.FileVisitResult
import java.nio.file.Files
import java.nio.file.LinkOption.NOFOLLOW_LINKS
import java.nio.file.Path
import java.nio.file.SimpleFileVisitor
import java.nio.file.StandardCopyOption.ATOMIC_MOVE
import java.nio.file.attribute.BasicFileAttributes
import java.security.MessageDigest
import java.util.UUID
import kotlin.coroutines.cancellation.CancellationException

enum class Motivo { SIN_ESPACIO, DENTRO_DE_SI, COPIA_DISTINTA, CAMBIO, YA_EXISTE, NOMBRE, NO_EXISTE, ZIP, CONTRASENA, FALTA_CLAVE, SIN_SOPORTE, OTRO }

class ErrorArchivo(val motivo: Motivo, detalle: String? = null) : IOException(detalle ?: motivo.name)

enum class Conflicto { SALTAR, CONSERVAR, REEMPLAZAR }

/** Se llama a menudo durante una operación larga. Lanza CancellationException si la persona la canceló. */
fun interface Control {
    fun avanzar(bytes: Long, nombre: String)
}

class Resultado {
    var bien = 0
    var saltados = 0
    val fallos = mutableListOf<Pair<String, Motivo>>()

    /** Rutas que aparecieron o desaparecieron, para avisar a las demás apps. */
    val cambios = mutableListOf<File>()
    val tirados = mutableListOf<Papelera.Tirado>()

    /** De dónde salió cada cosa y dónde quedó, para poder deshacerlo. */
    val pares = mutableListOf<Pair<File, File>>()
}

/**
 * Copia, mueve y renombra sin perder nada:
 *
 * - Lo nuevo se escribe con un nombre provisional y solo toma el definitivo cuando está completo y comprobado.
 * - Nada se sobrescribe: lo que se reemplaza va antes a la papelera.
 * - Al mover entre memorias, el original se borra solo si la copia tiene la misma huella SHA-256.
 */
object Motor {
    const val PARTE = ".ktparte"
    private const val BLOQUE = 256 * 1024
    private val PROHIBIDOS = "/\\:*?\"<>|".toSet()

    fun nombreValido(nombre: String): Boolean = nombre.isNotBlank() && nombre != "." && nombre != ".." &&
        nombre.none { it in PROHIBIDOS || it < ' ' } && nombre.toByteArray().size <= 255 && nombre.trim() == nombre && !nombre.endsWith(".")

    /** Convierte un nombre que llega de otra app en uno seguro. */
    fun limpiarNombre(nombre: String): String {
        val limpio = nombre.map { if (it in PROHIBIDOS || it < ' ') '_' else it }.joinToString("").trim().trimEnd('.').trimStart('.').take(120).trim()
        return limpio.ifEmpty { "archivo" }
    }

    fun existe(f: File) = Files.exists(f.toPath(), NOFOLLOW_LINKS)

    /** true si [f] es [carpeta] o está en su interior. */
    fun esDentro(f: File, carpeta: File) = f.canonicalFile.toPath().startsWith(carpeta.canonicalFile.toPath())

    /** "foto.jpg" → "foto (2).jpg", el primero que esté libre. */
    fun libre(f: File): File {
        if (!existe(f)) return f
        val ext = if (f.isDirectory) "" else f.name.substringAfterLast('.', "").let { if (it.isEmpty() || f.name.lastIndexOf('.') == 0) "" else ".$it" }
        val base = f.name.removeSuffix(ext)
        return generateSequence(2) { it + 1 }.map { File(f.parentFile, "$base ($it)$ext") }.first { !existe(it) }
    }

    fun provisional(carpeta: File) = File(carpeta, ".${UUID.randomUUID()}$PARTE")

    /** Cambia el nombre de golpe. No copia, y falla si el destino ya existe o está en otra memoria. */
    fun colocar(origen: File, destino: File) {
        if (existe(destino)) throw ErrorArchivo(Motivo.YA_EXISTE)
        Files.move(origen.toPath(), destino.toPath(), ATOMIC_MOVE)
    }

    fun tamano(f: File): Long {
        var total = 0L
        recorrer(f) { _, a -> total += a.size() }
        return total
    }

    /** Visita cada archivo sin seguir enlaces y se salta lo que no se puede leer. */
    fun recorrer(f: File, alVer: (File, BasicFileAttributes) -> Unit) {
        Files.walkFileTree(
            f.toPath(),
            object : SimpleFileVisitor<Path>() {
                override fun visitFile(p: Path, a: BasicFileAttributes): FileVisitResult {
                    alVer(p.toFile(), a)
                    return FileVisitResult.CONTINUE
                }

                override fun visitFileFailed(p: Path, e: IOException) = FileVisitResult.CONTINUE
                override fun postVisitDirectory(p: Path, e: IOException?) = FileVisitResult.CONTINUE
            },
        )
    }

    /** Borra para siempre, sin seguir enlaces. */
    /**
     * Escribe encima de cada archivo antes de borrarlo y le quita el nombre, para que en una tarjeta SD o un USB no se recupere con un programa
     * corriente. No es una garantía: esas memorias pueden guardar copias por su cuenta. Un enlace no se sigue.
     */
    fun machacar(f: File, control: Control? = null) {
        val ceros = ByteArray(1 shl 16)
        recorrer(f) { h, a ->
            if (!a.isRegularFile) return@recorrer
            RandomAccessFile(h, "rw").use { r ->
                var queda = r.length()
                while (queda > 0) {
                    val n = minOf(queda, ceros.size.toLong()).toInt()
                    r.write(ceros, 0, n)
                    queda -= n
                    control?.avanzar(n.toLong(), h.name)
                }
                r.fd.sync()
                r.setLength(0)
            }
        }
        // De dentro afuera, para que cada ruta siga valiendo al cambiar el nombre.
        Files.walk(f.toPath()).use { s -> s.map(Path::toFile).filter { it != f }.toArray().map { it as File } }.sortedByDescending { it.path.length }.forEach { h -> runCatching { h.renameTo(File(h.parentFile, UUID.randomUUID().toString().take(12))) } }
    }

    fun borrar(f: File) {
        if (!existe(f)) return
        Files.walkFileTree(
            f.toPath(),
            object : SimpleFileVisitor<Path>() {
                override fun visitFile(p: Path, a: BasicFileAttributes): FileVisitResult {
                    Files.delete(p)
                    return FileVisitResult.CONTINUE
                }

                override fun postVisitDirectory(p: Path, e: IOException?): FileVisitResult {
                    if (e != null) throw e
                    Files.delete(p)
                    return FileVisitResult.CONTINUE
                }
            },
        )
    }

    fun huella(f: File, control: Control? = null): ByteArray = FileInputStream(f).use { huella(it, f.name, control) }

    private fun huella(entrada: InputStream, nombre: String, control: Control?): ByteArray {
        val h = MessageDigest.getInstance("SHA-256")
        val b = ByteArray(BLOQUE)
        while (true) {
            val n = entrada.read(b)
            if (n < 0) return h.digest()
            h.update(b, 0, n)
            control?.avanzar(n.toLong(), nombre)
        }
    }

    /** Escribe en un archivo provisional, lo comprueba y le da su nombre. Si algo falla, no deja restos. */
    fun escribir(entrada: InputStream, destino: File, control: Control, fecha: Long = 0) {
        val parte = provisional(destino.parentFile!!)
        try {
            escribirParte(entrada, parte, destino.name, control)
            if (fecha > 0) parte.setLastModified(fecha)
            colocar(parte, destino)
        } finally {
            parte.delete()
        }
    }

    private fun escribirParte(entrada: InputStream, parte: File, nombre: String, control: Control) {
        val h = MessageDigest.getInstance("SHA-256")
        FileOutputStream(parte).use { salida ->
            val b = ByteArray(BLOQUE)
            while (true) {
                val n = entrada.read(b)
                if (n < 0) break
                salida.write(b, 0, n)
                h.update(b, 0, n)
                control.avanzar(n.toLong(), nombre)
            }
            salida.fd.sync()
        }
        val escrita = huella(parte) { _, _ -> control.avanzar(0, nombre) }
        if (!escrita.contentEquals(h.digest())) throw ErrorArchivo(Motivo.COPIA_DISTINTA)
    }

    private class Copiado(val archivo: File, val tamano: Long, val fecha: Long, val esCarpeta: Boolean)

    private fun copiarArbol(origen: File, destino: File, control: Control, copiados: MutableList<Copiado>) {
        val ruta = origen.toPath()
        val a = Files.readAttributes(ruta, BasicFileAttributes::class.java, NOFOLLOW_LINKS)
        val fecha = a.lastModifiedTime().toMillis()
        when {
            a.isDirectory -> {
                Files.createDirectory(destino.toPath())
                val hijos = origen.listFiles() ?: throw IOException("No se puede leer ${origen.name}")
                hijos.forEach { copiarArbol(it, File(destino, it.name), control, copiados) }
                copiados += Copiado(origen, 0, fecha, true)
            }
            a.isRegularFile -> {
                FileInputStream(origen).use { escribirParte(it, destino, origen.name, control) }
                if (destino.length() != a.size()) throw ErrorArchivo(Motivo.CAMBIO)
                copiados += Copiado(origen, a.size(), fecha, false)
            }
            else -> throw IOException("No es un archivo normal: ${origen.name}")
        }
        destino.setLastModified(fecha)
    }

    /** Copia o mueve [origenes] a [carpeta]. Un fallo en uno no detiene a los demás. */
    fun pasar(
        origenes: List<File>, carpeta: File, mover: Boolean, conflicto: Conflicto, papelera: Papelera, control: Control,
    ): Resultado {
        val r = Resultado()
        for (o in origenes) {
            try {
                val destino = pasarUno(o, carpeta, mover, conflicto, papelera, control, r)
                if (destino == null) {
                    r.saltados++
                } else {
                    r.bien++
                    r.cambios += destino
                    r.pares += o to destino
                    if (mover) r.cambios += o
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                r.fallos += o.name to motivo(e)
            }
        }
        return r
    }

    fun motivo(e: Throwable) = when {
        e is ErrorArchivo -> e.motivo
        e.cause is java.security.GeneralSecurityException -> Motivo.CONTRASENA // no se pudo descifrar
        e is java.nio.file.NoSuchFileException || e is java.io.FileNotFoundException -> Motivo.NO_EXISTE
        "ENOSPC" in e.message.orEmpty() || "No space" in e.message.orEmpty() -> Motivo.SIN_ESPACIO
        else -> Motivo.OTRO
    }

    private fun pasarUno(
        o: File, carpeta: File, mover: Boolean, conflicto: Conflicto, papelera: Papelera, control: Control, r: Resultado,
    ): File? {
        control.avanzar(0, o.name)
        if (!existe(o)) throw ErrorArchivo(Motivo.NO_EXISTE)
        if (o.isDirectory && esDentro(carpeta, o)) throw ErrorArchivo(Motivo.DENTRO_DE_SI)
        val aqui = o.parentFile?.canonicalFile == carpeta.canonicalFile
        if (aqui && mover) return null
        val ideal = File(carpeta, o.name)
        val ocupado = existe(ideal)
        val destino = when {
            !ocupado -> ideal
            aqui || conflicto == Conflicto.CONSERVAR -> libre(ideal)
            conflicto == Conflicto.SALTAR -> return null
            // Tirar la carpeta que contiene al original se llevaría también el original.
            esDentro(o, ideal) -> throw ErrorArchivo(Motivo.DENTRO_DE_SI)
            else -> ideal
        }

        fun entregar(listo: File) {
            val anterior = if (existe(destino)) {
                if (conflicto != Conflicto.REEMPLAZAR || aqui) throw ErrorArchivo(Motivo.YA_EXISTE)
                papelera.tirar(destino)
            } else {
                null
            }
            try {
                colocar(listo, destino)
            } catch (e: Exception) {
                anterior?.let { papelera.restaurar(it) }
                throw e
            }
            anterior?.let { r.tirados += it }
        }

        val total = tamano(o)
        if (mover) {
            try {
                entregar(o)
                control.avanzar(total, o.name)
                return destino
            } catch (e: ErrorArchivo) {
                throw e
            } catch (e: IOException) {
                // Está en otra memoria: hay que copiar.
            }
        }
        if (total > carpeta.usableSpace) throw ErrorArchivo(Motivo.SIN_ESPACIO)
        val parte = provisional(carpeta)
        val copiados = mutableListOf<Copiado>()
        try {
            copiarArbol(o, parte, control, copiados)
            entregar(parte)
        } finally {
            if (existe(parte)) runCatching { borrar(parte) }
        }
        if (mover) borrarCopiados(copiados)
        return destino
    }

    /** Quita solo lo que se copió y sigue igual. Si algo cambió o apareció mientras tanto, se queda donde estaba. */
    private fun borrarCopiados(copiados: List<Copiado>) {
        var quedan = false
        for (c in copiados) {
            val f = c.archivo
            if (c.esCarpeta) {
                if (!f.delete()) quedan = true
            } else if (f.length() != c.tamano || f.lastModified() != c.fecha || !f.delete()) {
                quedan = true
            }
        }
        if (quedan) throw ErrorArchivo(Motivo.CAMBIO)
    }

    fun renombrar(f: File, nombre: String): File {
        if (!nombreValido(nombre)) throw ErrorArchivo(Motivo.NOMBRE)
        if (f.name == nombre) return f
        val destino = File(f.parentFile, nombre)
        if (!existe(destino)) return destino.also { colocar(f, it) }
        if (!f.name.equals(nombre, ignoreCase = true)) throw ErrorArchivo(Motivo.YA_EXISTE)
        return renombrarVarios(listOf(f), listOf(nombre)).first()
    }

    /**
     * Renombra todo o nada. Pasa por nombres provisionales, así que se pueden intercambiar nombres o cambiar solo una
     * mayúscula, algo que en la memoria de Android parece "ya existe".
     */
    fun renombrarVarios(archivos: List<File>, nombres: List<String>): List<File> {
        require(archivos.size == nombres.size)
        if (nombres.any { !nombreValido(it) }) throw ErrorArchivo(Motivo.NOMBRE)
        val destinos = archivos.zip(nombres) { f, n -> File(f.parentFile, n) }
        if (destinos.map { it.path.lowercase() }.toSet().size != destinos.size) throw ErrorArchivo(Motivo.YA_EXISTE)
        val hechos = mutableListOf<Pair<File, File>>() // dónde está ahora, dónde estaba
        try {
            val provisionales = archivos.map { f ->
                provisional(f.parentFile!!).also {
                    colocar(f, it)
                    hechos += it to f
                }
            }
            provisionales.forEachIndexed { i, p ->
                colocar(p, destinos[i])
                hechos[i] = destinos[i] to archivos[i]
            }
        } catch (e: Exception) {
            // Primero se libera cada nombre, por si uno ocupa el de otro.
            hechos.map { (ahora, antes) -> provisional(antes.parentFile!!).also { colocar(ahora, it) } to antes }
                .forEach { (ahora, antes) -> colocar(ahora, antes) }
            throw e
        }
        return destinos
    }

    /** "Viaje" con 12 fotos → "Viaje 01.jpg"… conservando cada extensión. */
    fun numerar(nombres: List<String>, base: String): List<String> {
        val cifras = nombres.size.toString().length
        return nombres.mapIndexed { i, n ->
            val ext = if (n.lastIndexOf('.') > 0) n.substring(n.lastIndexOf('.')) else ""
            "$base ${(i + 1).toString().padStart(cifras, '0')}$ext"
        }
    }

    /** Reemplaza el contenido de golpe: si se corta la luz, queda el texto viejo o el nuevo, nunca la mitad. */
    fun guardarTexto(f: File, datos: ByteArray) {
        val parte = provisional(f.parentFile!!)
        try {
            FileOutputStream(parte).use {
                it.write(datos)
                it.fd.sync()
            }
            Files.move(parte.toPath(), f.toPath(), ATOMIC_MOVE)
        } finally {
            parte.delete()
        }
    }
}
