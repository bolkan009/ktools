package dev.ktools.archivos

import me.zhanghai.android.libarchive.Archive
import me.zhanghai.android.libarchive.ArchiveEntry
import me.zhanghai.android.libarchive.ArchiveException
import java.io.File
import java.io.InputStream
import java.nio.ByteBuffer

/** RAR, 7z y TAR en solo lectura, con libarchive: es libre y no usa código de WinRAR, cuya licencia pone condiciones. */
object Nativo {
    private const val BLOQUE = 128 * 1024
    private val SUELTOS = setOf("gz", "bz2", "xz", "zst")
    private val PARTE_RAR = Regex("(.*\\.part)(\\d+)(\\.rar)", RegexOption.IGNORE_CASE)

    /** Devuelve cuántos enlaces y elementos especiales se saltó: extraer un enlace podría sacar algo de su carpeta. */
    fun recorrer(f: File, visita: Zips.Visita): Int {
        var saltados = 0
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
            Archive.readOpenFileNames(a, volumenes(f).map { it.path.toByteArray() }.toTypedArray(), BLOQUE.toLong())
            while (siguiente(a, e)) {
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
                val cifrado = ArchiveEntry.isEncrypted(e)
                val elemento = Zips.Elemento(
                    if (esCarpeta) ruta.trimEnd('/') + "/" else ruta, esCarpeta, if (ArchiveEntry.sizeIsSet(e)) ArchiveEntry.size(e).coerceAtLeast(0) else 0,
                    if (ArchiveEntry.mtimeIsSet(e)) ArchiveEntry.mtime(e) * 1000 else 0, cifrado,
                )
                val seguir = visita.ver(elemento) {
                    if (cifrado) throw ErrorArchivo(Motivo.SIN_SOPORTE)
                    Zips.Lectura(Datos(a), Motivo.ZIP)
                }
                if (!seguir) break
            }
        } catch (x: ArchiveException) {
            // Cuando también se cifran los nombres, ni siquiera se puede mirar dentro.
            throw ErrorArchivo(if (Archive.readHasEncryptedEntries(a) > 0) Motivo.SIN_SOPORTE else Motivo.ZIP, x.message)
        } finally {
            ArchiveEntry.free(e)
            runCatching { Archive.free(a) }
        }
        return saltados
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

    private class Datos(private val a: Long) : InputStream() {
        private val bloque = ByteBuffer.allocateDirect(BLOQUE).apply { limit(0) }

        override fun read(): Int = ByteArray(1).let { if (read(it, 0, 1) < 0) -1 else it[0].toInt() and 0xff }

        override fun read(b: ByteArray, desde: Int, n: Int): Int {
            if (n == 0) return 0
            if (!bloque.hasRemaining()) {
                bloque.clear()
                Archive.readData(a, bloque)
                bloque.flip()
                if (!bloque.hasRemaining()) return -1
            }
            val k = minOf(n, bloque.remaining())
            bloque.get(b, desde, k)
            return k
        }
    }
}
