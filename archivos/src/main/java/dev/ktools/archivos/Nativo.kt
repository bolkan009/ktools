package dev.ktools.archivos

import me.zhanghai.android.libarchive.Archive
import me.zhanghai.android.libarchive.ArchiveEntry
import me.zhanghai.android.libarchive.ArchiveException
import java.io.Closeable
import java.io.File
import java.io.InputStream
import java.nio.ByteBuffer

/** RAR, 7z y TAR en solo lectura, con libarchive: es libre y no usa código de WinRAR, cuya licencia pone condiciones. */
object Nativo {
    private const val BLOQUE = 128 * 1024
    private val SUELTOS = setOf("gz", "bz2", "xz", "zst")
    private val PARTE_RAR = Regex("(.*\\.part)(\\d+)(\\.rar)", RegexOption.IGNORE_CASE)

    /**
     * Devuelve cuántos enlaces y elementos especiales se saltó: extraer un enlace podría sacar algo de su carpeta. Con [soloLista], lo que
     * hay dentro no se podrá leer, pero se tarda mucho menos.
     */
    fun recorrer(f: File, clave: CharArray?, soloLista: Boolean, visita: Zips.Visita): Int {
        var saltados = 0
        var cual = -1
        val fuente = Fuente.de(f, clave, soloLista)
        val a = Archive.readNew()
        val e = ArchiveEntry.new1()
        try {
            Archive.setCharset(a, "UTF-8".toByteArray())
            Archive.readSupportFilterGzip(a)
            Archive.readSupportFilterBzip2(a)
            Archive.readSupportFilterXz(a)
            Archive.readSupportFilterZstd(a)
            // Solo estos formatos. Alguno de los otros, como mtree, puede señalar a archivos de fuera.
            Archive.readSupportFormatRar(a)
            Archive.readSupportFormatRar5(a)
            Archive.readSupportFormat7zip(a)
            Archive.readSupportFormatTar(a)
            if (extension(f.name) in SUELTOS) Archive.readSupportFormatRaw(a)
            if (fuente != null) fuente.poner(a)
            else Archive.readOpenFileNames(a, volumenes(f).map { it.path.toByteArray() }.toTypedArray(), BLOQUE.toLong())
            while (siguiente(a, e)) {
                val este = ++cual
                val suelto = Archive.format(a) and Archive.FORMAT_BASE_MASK == Archive.FORMAT_RAW
                val ruta = if (suelto) f.nameWithoutExtension
                else (ArchiveEntry.pathnameUtf8(e) ?: ArchiveEntry.pathname(e)?.let { String(it) }).orEmpty().removePrefix("./").replace(Regex("/{2,}"), "/")
                val tipo = ArchiveEntry.filetype(e)
                val esCarpeta = tipo == ArchiveEntry.AE_IFDIR
                if (ruta.isEmpty() || ruta == ".") continue
                if (!esCarpeta && tipo != ArchiveEntry.AE_IFREG || ArchiveEntry.hardlinkIsSet(e)) {
                    saltados++
                    continue
                }
                // Al pasar por Fuente ya llega descifrado, y no se sabe si este lo estaba.
                val cifrado = !esCarpeta && (clave != null || ArchiveEntry.isEncrypted(e))
                val elemento = Zips.Elemento(
                    if (esCarpeta) ruta.trimEnd('/') + "/" else ruta, esCarpeta, if (ArchiveEntry.sizeIsSet(e)) ArchiveEntry.size(e).coerceAtLeast(0) else 0,
                    if (ArchiveEntry.mtimeIsSet(e)) ArchiveEntry.mtime(e) * 1000 else 0, cifrado,
                )
                val seguir = visita.ver(elemento) {
                    if (cifrado && clave == null) throw ErrorArchivo(Motivo.FALTA_CLAVE)
                    Zips.Lectura(Datos(a, fuente), if (cifrado) Motivo.CONTRASENA else Motivo.ZIP) { fuente?.rar?.coincide(este, it) ?: true }
                }
                if (!seguir) break
            }
            fuente?.fallo?.let { throw it } // hay errores al leer que libarchive toma por el final del archivo
        } catch (x: ArchiveException) {
            throw fuente?.fallo ?: ErrorArchivo(
                when {
                    // Los RAR 4 sólidos.
                    "support unavailable" in x.message.orEmpty() && "encryption" !in x.message.orEmpty() -> Motivo.SIN_SOPORTE
                    clave != null -> Motivo.CONTRASENA
                    // Cuando también se cifran los nombres, sin contraseña ni siquiera se puede mirar dentro.
                    Archive.readHasEncryptedEntries(a) > 0 -> Motivo.FALTA_CLAVE
                    else -> Motivo.ZIP
                },
                x.message,
            )
        } finally {
            ArchiveEntry.free(e)
            runCatching { Archive.free(a) }
            fuente?.close()
        }
        return saltados
    }

    /** Lo que se lee pasando antes por código propio: lo que tiene contraseña y los RAR 5, en los que libarchive tropieza a veces. */
    private class Fuente(val rar: RarClaro?, private val siete: SieteClaro?) : Closeable {
        /** libarchive solo conserva el texto de un error: aquí queda el de verdad. */
        var fallo: ErrorArchivo? = null
        private var pos = 0L
        private val bloque = ByteArray(BLOQUE)

        fun poner(a: Long) {
            if (siete != null) Archive.readSetSeekCallback<Any?>(a) { _, _, desde, donde ->
                pos = desde + when (donde) { 0 -> 0L; 1 -> pos; else -> siete.tamano }
                pos
            }
            Archive.readOpen<Any?>(a, null, null, { _, _ -> leer() }, null)
        }

        private fun leer(): ByteBuffer? = try {
            val n = rar?.read(bloque) ?: siete!!.leer(pos, bloque)
            if (n > 0) pos += n
            if (n < 0) null else ByteBuffer.wrap(bloque, 0, n)
        } catch (e: Exception) {
            fallo = e as? ErrorArchivo ?: ErrorArchivo(Motivo.OTRO, e.message)
            throw ArchiveException(Archive.ERRNO_FATAL, "$e")
        }

        override fun close() {
            rar?.close()
            siete?.close()
        }

        companion object {
            /** null si libarchive puede leerlo directamente. */
            fun de(f: File, clave: CharArray?, soloLista: Boolean): Fuente? {
                val partes = volumenes(f)
                val b = ByteArray(8)
                val n = partes[0].inputStream().use { it.read(b) }
                val inicio = String(b, 0, n.coerceAtLeast(0), Charsets.ISO_8859_1)
                return when {
                    inicio.startsWith("Rar!") && (clave != null || !soloLista && b[6].toInt() == 1) ->
                        Fuente(RarClaro(partes, clave, soloLista), null)
                    inicio.startsWith("7z") && clave != null -> Fuente(null, SieteClaro(f, clave))
                    else -> null
                }
            }
        }
    }

    private fun siguiente(a: Long, e: Long): Boolean = try {
        Archive.readNextHeader2(a, e) != 0L
    } catch (x: ArchiveException) {
        // Un aviso, como un nombre raro, no impide leer el contenido.
        if (x.code != Archive.ERRNO_WARN) throw x
        true
    }

    /** Un RAR partido se abre entero desde cualquiera de sus partes. */
    private fun volumenes(f: File): List<File> {
        val m = PARTE_RAR.matchEntire(f.name)
        if (m != null) {
            val (antes, numero, despues) = m.destructured
            val partes = generateSequence(1) { it + 1 }.map { File(f.parentFile, antes + it.toString().padStart(numero.length, '0') + despues) }.takeWhile { it.isFile }.toList()
            return partes.ifEmpty { listOf(f) }
        }
        if (extension(f.name) != "rar") return listOf(f)
        // Los antiguos: x.rar, x.r00, x.r01…
        return listOf(f) + generateSequence(0) { it + 1 }.map { File(f.parentFile, f.nameWithoutExtension + ".r%02d".format(it)) }.takeWhile { it.isFile }
    }

    private class Datos(private val a: Long, private val fuente: Fuente?) : InputStream() {
        private val bloque = ByteBuffer.allocateDirect(BLOQUE).apply { limit(0) }

        override fun read(): Int = ByteArray(1).let { if (read(it, 0, 1) < 0) -1 else it[0].toInt() and 0xff }

        override fun read(b: ByteArray, desde: Int, n: Int): Int {
            if (n == 0) return 0
            if (!bloque.hasRemaining()) {
                bloque.clear()
                try {
                    Archive.readData(a, bloque)
                } catch (e: ArchiveException) {
                    throw fuente?.fallo ?: e
                }
                fuente?.fallo?.let { throw it }
                bloque.flip()
                if (!bloque.hasRemaining()) return -1
            }
            val k = minOf(n, bloque.remaining())
            bloque.get(b, desde, k)
            return k
        }
    }
}
