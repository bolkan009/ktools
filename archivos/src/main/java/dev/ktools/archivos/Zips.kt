package dev.ktools.archivos

import java.io.BufferedOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.InputStream
import java.nio.charset.Charset
import java.util.zip.CRC32
import java.util.zip.CheckedInputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipException
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream

object Zips {
    private const val RESERVA = 50L * 1024 * 1024
    private const val BLOQUE = 128 * 1024

    class Elemento(val ruta: String, val esCarpeta: Boolean, val tamano: Long, val fecha: Long) {
        val nombre get() = ruta.trimEnd('/').substringAfterLast('/')
    }

    private fun abrir(f: File): ZipFile = try {
        try {
            ZipFile(f)
        } catch (e: IllegalArgumentException) {
            ZipFile(f, Charset.forName("IBM437")) // ZIP viejos de Windows
        }
    } catch (e: ZipException) {
        if (e.message.orEmpty().contains("bad entry name", true) || e.message.orEmpty().contains("bad header", true)) {
            runCatching { ZipFile(f, Charset.forName("IBM437")) }.getOrElse { throw ErrorArchivo(Motivo.ZIP) }
        } else {
            throw ErrorArchivo(Motivo.ZIP)
        }
    }

    fun listar(f: File): List<Elemento> = abrir(f).use { z ->
        z.entries().asSequence().filter { segura(it.name) }.map { Elemento(it.name, it.isDirectory, it.size.coerceAtLeast(0), it.time) }.toList()
    }

    /** Lo que se ve en una carpeta del ZIP. Muchos ZIP no declaran sus carpetas, así que se deducen de las rutas. */
    fun dentro(todos: List<Elemento>, prefijo: String): List<Elemento> {
        val carpetas = LinkedHashMap<String, Elemento>()
        val archivos = ArrayList<Elemento>()
        for (e in todos) {
            if (!e.ruta.startsWith(prefijo) || e.ruta == prefijo) continue
            val resto = e.ruta.removePrefix(prefijo)
            val corte = resto.indexOf('/')
            if (corte >= 0) {
                val ruta = prefijo + resto.substring(0, corte + 1)
                carpetas.getOrPut(ruta) { Elemento(ruta, true, 0, e.fecha) }
            } else {
                archivos += e
            }
        }
        val orden = Comparator<Elemento> { a, b -> compararNombres(a.nombre, b.nombre) }
        return carpetas.values.sortedWith(orden) + archivos.sortedWith(orden)
    }

    /** Un ZIP malicioso puede intentar escribir fuera de la carpeta con rutas como "../../x". */
    fun segura(ruta: String): Boolean = ruta.isNotEmpty() && !ruta.startsWith("/") && '\\' !in ruta && '\u0000' !in ruta &&
        ruta.trimEnd('/').split('/').none { it == ".." || it == "." || it.isEmpty() }

    /** Extrae todo a una carpeta nueva junto al ZIP y devuelve esa carpeta. */
    fun extraer(f: File, carpeta: File, control: Control): File {
        val destino = Motor.libre(File(carpeta, f.nameWithoutExtension.ifBlank { "zip" }))
        val parte = Motor.provisional(carpeta)
        try {
            if (!parte.mkdir()) throw ErrorArchivo(Motivo.OTRO)
            abrir(f).use { z ->
                for (e in z.entries()) {
                    if (!segura(e.name)) throw ErrorArchivo(Motivo.ZIP)
                    val salida = File(parte, e.name)
                    if (!Motor.esDentro(salida, parte)) throw ErrorArchivo(Motivo.ZIP)
                    if (e.isDirectory) {
                        salida.mkdirs()
                    } else {
                        salida.parentFile!!.mkdirs()
                        if (salida.exists()) throw ErrorArchivo(Motivo.ZIP)
                        sacar(z, e, salida, control)
                        if (e.time > 0) salida.setLastModified(e.time)
                    }
                }
            }
            Motor.colocar(parte, destino)
            return destino
        } finally {
            if (parte.exists()) runCatching { Motor.borrar(parte) }
        }
    }

    /** Extrae un solo archivo, para verlo sin descomprimir el resto. */
    fun extraerUno(f: File, ruta: String, carpeta: File, control: Control): File = abrir(f).use { z ->
        val e = z.getEntry(ruta) ?: throw ErrorArchivo(Motivo.NO_EXISTE)
        carpeta.mkdirs()
        val salida = Motor.libre(File(carpeta, Motor.limpiarNombre(ruta.substringAfterLast('/'))))
        try {
            sacar(z, e, salida, control)
        } catch (x: Exception) {
            salida.delete()
            throw x
        }
        salida
    }

    private fun sacar(z: ZipFile, e: ZipEntry, salida: File, control: Control) {
        try {
            val entrada = CheckedInputStream(z.getInputStream(e) ?: throw ErrorArchivo(Motivo.ZIP), CRC32())
            entrada.use {
                FileOutputStream(salida).use { s -> copiar(entrada, e.name, control, salida.parentFile!!) { b, n -> s.write(b, 0, n) } }
            }
            // ZipFile no comprueba esto por su cuenta: un ZIP dañado se extraería mal sin avisar.
            if (e.crc >= 0 && e.crc != entrada.checksum.value) throw ErrorArchivo(Motivo.ZIP)
        } catch (x: ZipException) {
            throw ErrorArchivo(Motivo.ZIP)
        }
    }

    /** Frena si quedara poco espacio: un ZIP diminuto puede ocultar cientos de gigas. */
    private fun copiar(entrada: InputStream, nombre: String, control: Control, donde: File?, escribir: (ByteArray, Int) -> Unit) {
        val b = ByteArray(BLOQUE)
        var desde = Long.MAX_VALUE / 2
        while (true) {
            val n = entrada.read(b)
            if (n < 0) return
            if (donde != null && desde > 16L * 1024 * 1024) {
                if (donde.usableSpace < RESERVA) throw ErrorArchivo(Motivo.SIN_ESPACIO)
                desde = 0
            }
            escribir(b, n)
            desde += n
            control.avanzar(n.toLong(), nombre.substringAfterLast('/'))
        }
    }

    /** Crea el ZIP, lo vuelve a leer entero para comprobarlo y entonces le da su nombre. */
    fun comprimir(origenes: List<File>, destino: File, control: Control) {
        val parte = Motor.provisional(destino.parentFile!!)
        try {
            val salida = FileOutputStream(parte)
            ZipOutputStream(BufferedOutputStream(salida, BLOQUE)).use { z ->
                origenes.forEach { agregar(z, it, it.name, control) }
                z.finish()
                z.flush()
                salida.fd.sync()
            }
            ZipFile(parte).use { z ->
                for (e in z.entries()) {
                    if (e.isDirectory) continue
                    val c = CheckedInputStream(z.getInputStream(e), CRC32())
                    c.use { copiar(it, e.name, { _, n -> control.avanzar(0, n) }, null) { _, _ -> } }
                    if (c.checksum.value != e.crc) throw ErrorArchivo(Motivo.COPIA_DISTINTA)
                }
            }
            Motor.colocar(parte, destino)
        } finally {
            parte.delete()
        }
    }

    private fun agregar(z: ZipOutputStream, f: File, ruta: String, control: Control) {
        if (f.isDirectory) {
            z.putNextEntry(ZipEntry("$ruta/").apply { time = f.lastModified() })
            z.closeEntry()
            (f.listFiles() ?: throw ErrorArchivo(Motivo.OTRO)).forEach { agregar(z, it, "$ruta/${it.name}", control) }
        } else {
            z.putNextEntry(ZipEntry(ruta).apply { time = f.lastModified() })
            f.inputStream().use { copiar(it, f.name, control, null) { b, n -> z.write(b, 0, n) } }
            z.closeEntry()
        }
    }
}
