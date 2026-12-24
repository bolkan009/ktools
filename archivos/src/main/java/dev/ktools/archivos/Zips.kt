package dev.ktools.archivos

import net.lingala.zip4j.io.outputstream.ZipOutputStream
import net.lingala.zip4j.model.ZipParameters
import net.lingala.zip4j.model.enums.AesKeyStrength
import net.lingala.zip4j.model.enums.EncryptionMethod
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.FilterInputStream
import java.io.IOException
import java.io.InputStream
import java.nio.charset.Charset
import java.util.zip.CRC32
import java.util.zip.CheckedInputStream
import java.util.zip.ZipException
import java.util.zip.ZipFile
import net.lingala.zip4j.ZipFile as ZipConClave

/** Crea ZIP y abre archivos comprimidos. */
object Zips {
    private const val RESERVA = 50L * 1024 * 1024
    private const val BLOQUE = 128 * 1024

    class Elemento(val ruta: String, val esCarpeta: Boolean, val tamano: Long, val fecha: Long, val cifrado: Boolean = false) {
        val nombre get() = ruta.trimEnd('/').substringAfterLast('/')
    }

    /** Recibe cada elemento y cómo leerlo. Devuelve false para no seguir. */
    fun interface Visita {
        fun ver(e: Elemento, abrir: () -> InputStream): Boolean
    }

    /** Devuelve cuántos elementos no se ofrecieron por ser enlaces. */
    private fun recorrer(f: File, clave: CharArray?, soloLista: Boolean = false, visita: Visita): Int {
        if (!esZip(f)) return Nativo.recorrer(f, clave, soloLista, visita)
        if (tieneClave(f)) conClave(f, clave, visita) else sinClave(f, visita)
        return 0
    }

    /** Lo que la app sabe abrir por dentro. */
    fun abre(nombre: String) = extension(nombre) in setOf("zip", "jar", "cbz", "rar", "cbr", "7z", "tar", "tgz", "gz", "bz2", "xz", "zst")

    /** Se mira el contenido: hay ZIP con nombre .cbr y RAR con nombre .cbz. */
    fun esZip(f: File): Boolean {
        val b = ByteArray(4)
        val n = f.inputStream().use { it.read(b) }
        val inicio = String(b, 0, n.coerceAtLeast(0), Charsets.ISO_8859_1)
        return inicio.startsWith("PK") || (extension(f.name) in setOf("zip", "jar", "cbz") && !inicio.startsWith("Rar!") && !inicio.startsWith("7z"))
    }

    /** "viaje.tar.gz" y "viaje.part1.rar" → "viaje". */
    fun nombreAlExtraer(f: File) = f.nameWithoutExtension.let { n ->
        if (n.endsWith(".tar", true)) n.dropLast(4) else if (extension(f.name) == "rar") n.replace(Regex("\\.part\\d+$", RegexOption.IGNORE_CASE), "") else n
    }.ifBlank { "zip" }

    private fun tieneClave(f: File) = try {
        ZipConClave(f).use { it.isEncrypted }
    } catch (e: IOException) {
        false // si está dañado, lo dirá el lector normal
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

    private fun sinClave(f: File, visita: Visita) = abrir(f).use { z ->
        for (e in z.entries()) {
            val seguir = visita.ver(Elemento(e.name, e.isDirectory, e.size.coerceAtLeast(0), e.time)) {
                // ZipFile no comprueba la suma por su cuenta: un ZIP dañado se extraería mal sin avisar.
                Lectura(z.getInputStream(e) ?: throw ErrorArchivo(Motivo.ZIP), Motivo.ZIP) { e.crc < 0 || it == e.crc }
            }
            if (!seguir) break
        }
    }

    private fun conClave(f: File, clave: CharArray?, visita: Visita) = ZipConClave(f, clave).use { z ->
        for (h in z.fileHeaders) {
            val e = Elemento(h.fileName, h.isDirectory, h.uncompressedSize.coerceAtLeast(0), h.lastModifiedTimeEpoch, h.isEncrypted)
            val seguir = visita.ver(e) {
                if (h.isEncrypted && clave == null) throw ErrorArchivo(Motivo.FALTA_CLAVE)
                val motivo = if (h.isEncrypted) Motivo.CONTRASENA else Motivo.ZIP
                try {
                    Lectura(z.getInputStream(h), motivo)
                } catch (x: IOException) {
                    throw ErrorArchivo(motivo)
                }
            }
            if (!seguir) break
        }
    }

    /** Al leer, distingue lo que falla por el archivo comprimido de lo que falla al escribir. Al terminar comprueba el CRC con [vale]. */
    class Lectura(e: InputStream, private val motivo: Motivo, private val vale: (Long) -> Boolean = { true }) : FilterInputStream(CheckedInputStream(e, CRC32())) {
        override fun read(): Int = ByteArray(1).let { if (read(it, 0, 1) < 0) -1 else it[0].toInt() and 0xff }

        override fun read(b: ByteArray, desde: Int, n: Int): Int {
            val leidos = try {
                super.read(b, desde, n)
            } catch (e: ErrorArchivo) {
                throw e
            } catch (e: IOException) {
                throw ErrorArchivo(motivo)
            }
            if (leidos < 0 && !vale((`in` as CheckedInputStream).checksum.value)) throw ErrorArchivo(motivo)
            return leidos
        }

        // Al cerrar a medias, zip4j intenta terminar de leer y puede quejarse otra vez.
        override fun close() { runCatching { super.close() } }
    }

    /** Falla con FALTA_CLAVE si hasta los nombres van cifrados. */
    fun listar(f: File, clave: CharArray? = null): List<Elemento> {
        val lista = ArrayList<Elemento>()
        recorrer(f, clave, soloLista = true) { e, _ ->
            if (segura(e.ruta)) lista += e
            true
        }
        return lista
    }

    /** Prueba la contraseña con un archivo de dentro, sin escribir nada. */
    fun claveSirve(f: File, clave: CharArray): Boolean {
        val cifrados = try {
            listar(f, clave).filter { it.cifrado && !it.esCarpeta }
        } catch (x: ErrorArchivo) {
            if (x.motivo == Motivo.CONTRASENA) return false else throw x
        }
        // En un ZIP se llega enseguida al más pequeño. En los demás puede que haya que descomprimir todo lo de delante.
        val menor = (if (esZip(f)) cifrados.minByOrNull { it.tamano } else cifrados.firstOrNull { it.tamano > 0 }) ?: return true
        var sirve = false
        recorrer(f, clave) { e, abrir ->
            if (e.ruta != menor.ruta) return@recorrer true
            sirve = try {
                // Leerlo entero es la única prueba segura con el cifrado antiguo, que acepta 1 de cada 256 contraseñas malas.
                abrir().use { entrada ->
                    val b = ByteArray(BLOQUE)
                    var quedan = 32L * 1024 * 1024
                    while (quedan > 0) {
                        val n = entrada.read(b)
                        if (n < 0) break
                        quedan -= n
                    }
                }
                true
            } catch (x: ErrorArchivo) {
                if (x.motivo != Motivo.CONTRASENA) throw x
                false
            }
            false
        }
        return sirve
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
    fun extraer(f: File, carpeta: File, control: Control, clave: CharArray? = null, alSaltar: (Int) -> Unit = {}): File {
        val destino = Motor.libre(File(carpeta, nombreAlExtraer(f)))
        val parte = Motor.provisional(carpeta)
        try {
            if (!parte.mkdir()) throw ErrorArchivo(Motivo.OTRO)
            val saltados = recorrer(f, clave) { e, abrir ->
                if (!segura(e.ruta)) throw ErrorArchivo(Motivo.ZIP)
                val salida = File(parte, e.ruta)
                if (!Motor.esDentro(salida, parte)) throw ErrorArchivo(Motivo.ZIP)
                if (e.esCarpeta) {
                    salida.mkdirs()
                } else {
                    salida.parentFile!!.mkdirs()
                    if (salida.exists()) throw ErrorArchivo(Motivo.ZIP)
                    sacar(abrir, salida, e.nombre, control)
                    if (e.fecha > 0) salida.setLastModified(e.fecha)
                }
                true
            }
            Motor.colocar(parte, destino)
            alSaltar(saltados)
            return destino
        } finally {
            if (parte.exists()) runCatching { Motor.borrar(parte) }
        }
    }

    /** Extrae un solo archivo, para verlo sin descomprimir el resto. */
    fun extraerUno(f: File, ruta: String, carpeta: File, control: Control, clave: CharArray? = null): File {
        var hecho: File? = null
        recorrer(f, clave) { e, abrir ->
            if (e.ruta != ruta) return@recorrer true
            carpeta.mkdirs()
            val salida = Motor.libre(File(carpeta, Motor.limpiarNombre(e.nombre)))
            try {
                sacar(abrir, salida, e.nombre, control)
            } catch (x: Exception) {
                salida.delete()
                throw x
            }
            hecho = salida
            false
        }
        return hecho ?: throw ErrorArchivo(Motivo.NO_EXISTE)
    }

    private fun sacar(abrir: () -> InputStream, salida: File, nombre: String, control: Control) = abrir().use { entrada ->
        FileOutputStream(salida).use { s -> copiar(entrada, nombre, control, salida.parentFile!!) { b, n -> s.write(b, 0, n) } }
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
            control.avanzar(n.toLong(), nombre)
        }
    }

    /** Crea el ZIP, lo vuelve a leer entero para comprobarlo y entonces le da su nombre. Con [clave], cifra el contenido con AES-256. */
    fun comprimir(origenes: List<File>, destino: File, control: Control, clave: CharArray? = null) {
        val parte = Motor.provisional(destino.parentFile!!)
        val sumas = HashMap<String, Long>()
        try {
            val salida = FileOutputStream(parte)
            // Cerrar zip4j después de un fallo puede lanzar otro que taparía el primero.
            salida.use {
                val z = ZipOutputStream(BufferedOutputStream(salida, BLOQUE), clave)
                origenes.forEach { agregar(z, it, it.name, control, clave != null, sumas) }
                z.close()
            }
            java.io.RandomAccessFile(parte, "rw").use { it.fd.sync() }
            var leidos = 0
            recorrer(parte, clave) { e, abrir ->
                if (!e.esCarpeta) {
                    val c = CRC32()
                    abrir().use { copiar(it, e.nombre, { _, n -> control.avanzar(0, n) }, null) { b, n -> c.update(b, 0, n) } }
                    if (sumas[e.ruta] != c.value) throw ErrorArchivo(Motivo.COPIA_DISTINTA)
                    leidos++
                }
                true
            }
            if (leidos != sumas.size) throw ErrorArchivo(Motivo.COPIA_DISTINTA)
            Motor.colocar(parte, destino)
        } finally {
            parte.delete()
        }
    }

    private fun agregar(z: ZipOutputStream, f: File, ruta: String, control: Control, cifrar: Boolean, sumas: MutableMap<String, Long>) {
        val datos = ZipParameters().apply { lastModifiedFileTime = f.lastModified() }
        if (f.isDirectory) {
            z.putNextEntry(datos.apply { fileNameInZip = "$ruta/" })
            z.closeEntry()
            (f.listFiles() ?: throw ErrorArchivo(Motivo.OTRO)).forEach { agregar(z, it, "$ruta/${it.name}", control, cifrar, sumas) }
        } else {
            datos.fileNameInZip = ruta
            datos.entrySize = f.length()
            if (cifrar) {
                datos.isEncryptFiles = true
                datos.encryptionMethod = EncryptionMethod.AES
                datos.aesKeyStrength = AesKeyStrength.KEY_STRENGTH_256
            }
            val suma = CRC32()
            z.putNextEntry(datos)
            f.inputStream().use { copiar(it, f.name, control, null) { b, n -> z.write(b, 0, n); suma.update(b, 0, n) } }
            z.closeEntry()
            if (sumas.put(ruta, suma.value) != null) throw ErrorArchivo(Motivo.YA_EXISTE)
        }
    }
}
