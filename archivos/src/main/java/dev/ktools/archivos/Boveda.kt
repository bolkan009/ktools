package dev.ktools.archivos

import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException
import java.io.OutputStream
import java.nio.file.Files
import java.nio.file.LinkOption.NOFOLLOW_LINKS
import java.nio.file.attribute.BasicFileAttributes
import java.util.UUID
import kotlin.coroutines.cancellation.CancellationException
import dev.ktools.galeria.Cifrado as Formato

/**
 * Una carpeta cifrada: `boveda.ktools` con la clave protegida por la contraseña y un `*.kta` por archivo, con nombres al
 * azar. Es el mismo formato de la bóveda de la Galería. Copiar la carpeta entera es tener una copia de seguridad.
 *
 * La ruta de cada archivo ("Viaje/foto.jpg") también va cifrada. Una que acaba en "/" es una carpeta.
 */
class Boveda private constructor(val carpeta: File, private val clave: ByteArray) {
    class Guardado(val archivo: File, val ruta: String, val tamano: Long, val fecha: Long, val miniatura: ByteArray)

    /** Lo que se ve al estar en una carpeta de la bóveda. [guardado] es null si es una carpeta. */
    class Elemento(val ruta: String, val guardado: Guardado?) {
        val nombre get() = ruta.trimEnd('/').substringAfterLast('/')
        val esCarpeta get() = guardado == null
    }

    /** Lo que no se puede leer, por dañado o por ser de otra bóveda, no se toca ni se enseña. */
    fun listar(): List<Guardado> = carpeta.listFiles { f -> f.name.endsWith(EXTENSION) }.orEmpty().mapNotNull { f ->
        try {
            FileInputStream(f).use {
                val l = Formato.Lector(it.channel, clave)
                Guardado(f, l.ficha.nombre, l.tamano, l.ficha.fecha, l.ficha.miniatura)
            }
        } catch (e: IOException) {
            null
        }
    }

    /** Lee un archivo desde cualquier punto sin escribirlo descifrado. Quien lo pide debe cerrar [entrada]. */
    fun lector(entrada: FileInputStream) = Formato.Lector(entrada.channel, clave)

    /**
     * Cifra [origenes] dentro de [prefijo]. Cada archivo se vuelve a leer del disco, descifrado, y se compara con el original.
     * Con [mover], el original se borra solo cuando todo lo suyo quedó comprobado.
     */
    fun guardar(
        origenes: List<File>, prefijo: String, mover: Boolean, control: Control, mime: (String) -> String = { "" },
        miniatura: (File) -> ByteArray = { ByteArray(0) },
    ): Resultado {
        val r = Resultado()
        val ocupadas = listar().mapTo(HashSet()) { primera(it.ruta, prefijo) }
        for (o in origenes) {
            val nuevos = ArrayList<File>()
            val leidos = ArrayList<Leido>()
            try {
                control.avanzar(0, o.name)
                if (!Motor.existe(o)) throw ErrorArchivo(Motivo.NO_EXISTE)
                // Guardar la bóveda, o la carpeta que la contiene, dentro de sí misma la perdería.
                if (Motor.esDentro(carpeta, o) || Motor.esDentro(o, carpeta)) throw ErrorArchivo(Motivo.DENTRO_DE_SI)
                if (Motor.tamano(o) > carpeta.usableSpace) throw ErrorArchivo(Motivo.SIN_ESPACIO)
                val nombre = libre(o.name, ocupadas)
                meter(o, prefijo + nombre, control, mime, miniatura, nuevos, leidos)
                ocupadas += nombre.lowercase()
                r.bien++
            } catch (e: Exception) {
                nuevos.forEach { it.delete() }
                if (e is CancellationException) throw e
                r.fallos += o.name to Motor.motivo(e)
                continue
            }
            if (mover) {
                r.cambios += leidos.map { it.archivo }
                if (!quitarLeidos(leidos)) r.fallos += o.name to Motivo.CAMBIO
            }
        }
        return r
    }

    private class Leido(val archivo: File, val tamano: Long, val fecha: Long, val esCarpeta: Boolean)

    private fun meter(
        o: File, ruta: String, control: Control, mime: (String) -> String, miniatura: (File) -> ByteArray,
        nuevos: MutableList<File>, leidos: MutableList<Leido>,
    ) {
        val a = Files.readAttributes(o.toPath(), BasicFileAttributes::class.java, NOFOLLOW_LINKS)
        val fecha = a.lastModifiedTime().toMillis()
        if (a.isDirectory) {
            escribir(null, Formato.Ficha("$ruta/", "", false, fecha, 0, ByteArray(0)), o.name, control, nuevos)
            val hijos = o.listFiles() ?: throw IOException("No se puede leer ${o.name}")
            hijos.forEach { meter(it, "$ruta/${it.name}", control, mime, miniatura, nuevos, leidos) }
            leidos += Leido(o, 0, fecha, true)
        } else if (a.isRegularFile) {
            val ficha = Formato.Ficha(ruta, mime(o.name), Tipo.de(o.name) == Tipo.VIDEO, fecha, 0, miniatura(o))
            escribir(o, ficha, o.name, control, nuevos)
            leidos += Leido(o, a.size(), fecha, false)
        } else {
            throw IOException("No es un archivo normal: ${o.name}")
        }
    }

    private fun escribir(o: File?, ficha: Formato.Ficha, nombre: String, control: Control, nuevos: MutableList<File>) {
        val destino = File(carpeta, UUID.randomUUID().toString().replace("-", "") + EXTENSION)
        val parte = Motor.provisional(carpeta)
        try {
            var hechos = 0L
            val huella = FileOutputStream(parte).use { s ->
                val salida = s.buffered(256 * 1024)
                val h = (o?.inputStream() ?: ByteArray(0).inputStream()).use { e ->
                    Formato.cifrar(e, ficha, clave, salida) { total ->
                        control.avanzar(total - hechos, nombre)
                        hechos = total
                    }
                }
                salida.flush()
                s.fd.sync()
                h
            }
            val leida = FileInputStream(parte).use { lector(it).copiar(Vigia(null, nombre, control)) }
            if (!leida.contentEquals(huella)) throw ErrorArchivo(Motivo.COPIA_DISTINTA)
            Motor.colocar(parte, destino)
            nuevos += destino
        } finally {
            parte.delete()
        }
    }

    private fun quitarLeidos(leidos: List<Leido>): Boolean {
        var todos = true
        for (l in leidos) {
            val igual = l.esCarpeta || (l.archivo.length() == l.tamano && l.archivo.lastModified() == l.fecha)
            if (!igual || !l.archivo.delete()) todos = false
        }
        return todos
    }

    /**
     * Devuelve [elementos] a [destino] sin cifrar y, solo si la copia es idéntica, los quita de la bóveda.
     * [todos] es la lista completa, para sacar también lo que hay dentro de cada carpeta.
     */
    fun sacar(elementos: List<Elemento>, todos: List<Guardado>, destino: File, control: Control): Resultado {
        val r = Resultado()
        for (e in elementos) {
            val parte = Motor.provisional(destino)
            try {
                val suyos = deElemento(e, todos)
                if (suyos.sumOf { it.tamano } > destino.usableSpace) throw ErrorArchivo(Motivo.SIN_ESPACIO)
                if (e.esCarpeta) {
                    Files.createDirectory(parte.toPath())
                    for (g in suyos.sortedBy { it.ruta }) {
                        val f = dentroDe(parte, g.ruta.removePrefix(e.ruta))
                        if (g.ruta.endsWith("/")) f.mkdirs() else extraer(g, f.also { it.parentFile!!.mkdirs() }, control)
                    }
                } else {
                    extraer(suyos.single(), parte, control)
                }
                val final = Motor.libre(File(destino, Motor.limpiarNombre(e.nombre)))
                Motor.colocar(parte, final)
                r.cambios += final
                r.bien++
                suyos.forEach { it.archivo.delete() }
            } catch (x: CancellationException) {
                throw x
            } catch (x: Exception) {
                r.fallos += e.nombre to Motor.motivo(x)
            } finally {
                if (Motor.existe(parte)) runCatching { Motor.borrar(parte) }
            }
        }
        return r
    }

    private fun extraer(g: Guardado, f: File, control: Control) {
        val huella = FileInputStream(g.archivo).use { e ->
            FileOutputStream(f).use { s -> lector(e).copiar(Vigia(s, g.ruta, control)).also { s.fd.sync() } }
        }
        if (!Motor.huella(f) { _, n -> control.avanzar(0, n) }.contentEquals(huella)) throw ErrorArchivo(Motivo.COPIA_DISTINTA)
        if (g.fecha > 0) f.setLastModified(g.fecha)
    }

    /** Borra para siempre. */
    fun borrar(elementos: List<Elemento>, todos: List<Guardado>): Resultado {
        val r = Resultado()
        for (e in elementos) {
            if (deElemento(e, todos).map { it.archivo.delete() }.all { it }) r.bien++ else r.fallos += e.nombre to Motivo.OTRO
        }
        return r
    }

    /** La clave deja de estar en la memoria. Una operación en marcha usa su propia [copia]. */
    fun cerrar() = clave.fill(0)

    fun copia() = Boveda(carpeta, clave.copyOf())

    /** Avisa del avance y permite cancelar mientras se descifra. */
    private class Vigia(private val salida: OutputStream?, private val nombre: String, private val control: Control) : OutputStream() {
        override fun write(b: Int) = write(byteArrayOf(b.toByte()))
        override fun write(b: ByteArray, desde: Int, n: Int) {
            salida?.write(b, desde, n)
            control.avanzar(if (salida != null) n.toLong() else 0, nombre)
        }
    }

    companion object {
        const val CABECERA = "boveda.ktools"
        const val EXTENSION = ".kta"

        /** Los archivos de una carpeta cifrada, con nombres al azar, no dicen nada en una lista. */
        fun esSuyo(nombre: String) = nombre == CABECERA || nombre.endsWith(EXTENSION)

        fun es(carpeta: File) = File(carpeta, CABECERA).isFile

        fun crear(carpeta: File, contrasena: CharArray): Boveda {
            if (Motor.existe(carpeta)) throw ErrorArchivo(Motivo.YA_EXISTE)
            if (!carpeta.mkdir()) throw ErrorArchivo(Motivo.OTRO)
            try {
                val (datos, clave) = Formato.crear(contrasena)
                Motor.escribir(datos.inputStream(), File(carpeta, CABECERA), { _, _ -> })
                File(carpeta, ".nomedia").createNewFile()
                // Antes de darla por buena, comprueba que se abre leyéndola del disco.
                val b = abrir(carpeta, contrasena)
                if (!b.clave.contentEquals(clave)) throw ErrorArchivo(Motivo.COPIA_DISTINTA)
                return b
            } catch (e: Exception) {
                runCatching { Motor.borrar(carpeta) }
                throw e
            }
        }

        fun abrir(carpeta: File, contrasena: CharArray): Boveda {
            // Ocupa unos 85 bytes. Uno enorme, puesto ahí por otra app, llenaría la memoria.
            val datos = File(carpeta, CABECERA).let { if (it.length() > 4096) throw IOException("No es una bóveda") else it.readBytes() }
            return Boveda(carpeta, Formato.abrir(datos, contrasena) ?: throw ErrorArchivo(Motivo.CONTRASENA))
        }

        /** Lo que hay justo dentro de [prefijo] ("" o "Viaje/"): primero las carpetas y todo por nombre. */
        fun dentro(todos: List<Guardado>, prefijo: String): List<Elemento> {
            val carpetas = LinkedHashSet<String>()
            val archivos = ArrayList<Elemento>()
            for (g in todos) {
                if (!g.ruta.startsWith(prefijo) || g.ruta == prefijo) continue
                val resto = g.ruta.substring(prefijo.length)
                val corte = resto.indexOf('/')
                if (corte >= 0) carpetas += prefijo + resto.substring(0, corte + 1) else archivos += Elemento(g.ruta, g)
            }
            val porNombre = Comparator<Elemento> { a, b -> compararNombres(a.nombre, b.nombre) }
            return carpetas.map { Elemento(it, null) }.sortedWith(porNombre) + archivos.sortedWith(porNombre)
        }

        fun deElemento(e: Elemento, todos: List<Guardado>) = if (e.guardado != null) listOf(e.guardado) else todos.filter { it.ruta.startsWith(e.ruta) }

        /** Nombre, en minúsculas, de lo que [ruta] ocupa justo dentro de [prefijo]. */
        private fun primera(ruta: String, prefijo: String) =
            if (ruta.startsWith(prefijo)) ruta.substring(prefijo.length).substringBefore('/').lowercase() else ""

        private fun libre(nombre: String, ocupadas: Set<String>): String {
            if (nombre.lowercase() !in ocupadas) return nombre
            val ext = nombre.lastIndexOf('.').let { if (it > 0) nombre.substring(it) else "" }
            val base = nombre.removeSuffix(ext)
            return generateSequence(2) { it + 1 }.map { "$base ($it)$ext" }.first { it.lowercase() !in ocupadas }
        }

        /** Una ruta guardada nunca puede salirse de [raiz]. */
        private fun dentroDe(raiz: File, ruta: String): File {
            val tramos = ruta.split('/').filter { it.isNotEmpty() }
            if (tramos.any { it == "." || it == ".." }) throw ErrorArchivo(Motivo.NOMBRE)
            return tramos.fold(raiz) { f, t -> File(f, t) }
        }
    }
}
