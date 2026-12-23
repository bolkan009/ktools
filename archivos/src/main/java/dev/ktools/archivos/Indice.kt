package dev.ktools.archivos

import java.io.File
import java.io.IOException
import java.nio.ByteBuffer
import java.nio.file.FileVisitResult
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.SimpleFileVisitor
import java.nio.file.attribute.BasicFileAttributes

/** Todo lo que hay en el teléfono, leído de una pasada. Vive en memoria y nunca se guarda. */
class Indice(
    val porTipo: Map<Tipo, List<Entrada>>,
    val recientes: List<Entrada>,
    val grandes: List<Entrada>,
    val vacias: List<Entrada>,
    /** Lo que ocupa cada carpeta con todo lo que contiene. */
    val tamanos: Map<String, Long>,
) {
    fun suma(tipo: Tipo) = porTipo[tipo].orEmpty().sumOf { it.tamano }

    companion object {
        private const val RECIENTES = 200
        private const val GRANDES = 200

        /** [alAvanzar] recibe cuántos archivos van, y puede lanzar CancellationException para parar. */
        fun crear(raices: List<File>, alAvanzar: (Int) -> Unit): Indice {
            val todos = ArrayList<Entrada>()
            val vacias = ArrayList<Entrada>()
            val tamanos = HashMap<String, Long>()
            for (raiz in raices) {
                val sistema = File(raiz, "Android").toPath()
                Files.walkFileTree(
                    raiz.toPath(),
                    object : SimpleFileVisitor<Path>() {
                        val pila = ArrayList<LongArray>() // tamaño, elementos
                        var ocultas = 0

                        override fun preVisitDirectory(p: Path, a: BasicFileAttributes): FileVisitResult {
                            if (p.fileName?.toString() == Papelera.NOMBRE) return FileVisitResult.SKIP_SUBTREE
                            pila.lastOrNull()?.let { it[1]++ }
                            pila += longArrayOf(0, 0)
                            if (p.esOculta() && pila.size > 1) ocultas++
                            return FileVisitResult.CONTINUE
                        }

                        override fun visitFile(p: Path, a: BasicFileAttributes): FileVisitResult {
                            pila.lastOrNull()?.let { it[0] += a.size(); it[1]++ }
                            if (ocultas == 0 && !p.esOculta() && a.isRegularFile) {
                                todos += Entrada(p.toString(), false, a.size(), a.lastModifiedTime().toMillis())
                                if (todos.size % 250 == 0) alAvanzar(todos.size)
                            }
                            return FileVisitResult.CONTINUE
                        }

                        override fun visitFileFailed(p: Path, e: IOException): FileVisitResult {
                            pila.lastOrNull()?.let { it[1]++ } // no se pudo leer: no se puede decir que esté vacía
                            return FileVisitResult.CONTINUE
                        }

                        override fun postVisitDirectory(p: Path, e: IOException?): FileVisitResult {
                            val (tamano, elementos) = pila.removeAt(pila.lastIndex)
                            tamanos[p.toString()] = tamano
                            if (elementos == 0L && e == null && ocultas == 0 && pila.size > 1 && !p.startsWith(sistema)) {
                                vacias += Entrada(p.toString(), true, 0, p.toFile().lastModified())
                            }
                            if (p.esOculta() && pila.isNotEmpty()) ocultas--
                            pila.lastOrNull()?.let { it[0] += tamano }
                            return FileVisitResult.CONTINUE
                        }
                    },
                )
            }
            alAvanzar(todos.size)
            return Indice(
                porTipo = todos.groupBy { it.tipo },
                recientes = todos.filter { !Boveda.esSuyo(it.nombre) }.sortedByDescending { it.fecha }.take(RECIENTES),
                grandes = todos.sortedByDescending { it.tamano }.take(GRANDES).filter { it.tamano > 0 },
                vacias = vacias.sortedBy { it.ruta },
                tamanos = tamanos,
            )
        }

        private fun Path.esOculta() = fileName?.toString()?.startsWith(".") == true

        /**
         * Grupos de archivos idénticos byte a byte (misma huella SHA-256), con el más antiguo primero.
         * Solo se leen enteros los que ya coinciden en tamaño y en el comienzo.
         */
        fun duplicados(todos: List<Entrada>, control: Control): List<List<Entrada>> = todos
            .filter { it.tamano >= 1024 }.groupBy { it.tamano }.values.filter { it.size > 1 }
            .flatMap { grupo -> partir(grupo) { f -> f.inputStream().use { e -> ByteArray(16 * 1024).let { b -> b.copyOf(e.read(b).coerceAtLeast(0)) } } } }
            .flatMap { grupo -> partir(grupo) { f -> Motor.huella(f, control) } }
            .map { g -> g.sortedWith(compareBy({ it.fecha }, { it.ruta })) }
            .sortedByDescending { it[0].tamano * (it.size - 1) }

        private fun partir(grupo: List<Entrada>, clave: (File) -> ByteArray): List<List<Entrada>> = grupo
            .mapNotNull { e ->
                try {
                    ByteBuffer.wrap(clave(e.archivo)) to e
                } catch (x: IOException) {
                    null
                }
            }
            .groupBy({ it.first }, { it.second }).values.filter { it.size > 1 }

        /** Busca bajando por las carpetas y entrega cada resultado en cuanto aparece. */
        fun buscar(raices: List<File>, b: Origen.Busqueda, ocultos: Boolean, ahora: Long, alEncontrar: (Entrada) -> Unit, alRevisar: () -> Unit) {
            val consulta = Consulta(b.texto)
            val desde = if (b.dias > 0) ahora - b.dias * 86_400_000L else Long.MIN_VALUE
            for (raiz in raices) {
                val inicio = raiz.toPath()
                Files.walkFileTree(
                    inicio,
                    object : SimpleFileVisitor<Path>() {
                        override fun preVisitDirectory(p: Path, a: BasicFileAttributes): FileVisitResult {
                            alRevisar()
                            if (p == inicio) return FileVisitResult.CONTINUE
                            if (p.fileName.toString() == Papelera.NOMBRE || (p.esOculta() && !ocultos)) return FileVisitResult.SKIP_SUBTREE
                            ver(p, a)
                            return FileVisitResult.CONTINUE
                        }

                        override fun visitFile(p: Path, a: BasicFileAttributes): FileVisitResult {
                            alRevisar()
                            if (ocultos || !p.esOculta()) ver(p, a)
                            return FileVisitResult.CONTINUE
                        }

                        private fun ver(p: Path, a: BasicFileAttributes) {
                            val e = Entrada(p.toString(), a.isDirectory, if (a.isDirectory) 0 else a.size(), a.lastModifiedTime().toMillis())
                            if (e.tamano >= b.tamano && e.fecha >= desde && (b.tipo == null || e.tipo == b.tipo) && consulta.coincide(e.nombre)) alEncontrar(e)
                        }

                        override fun visitFileFailed(p: Path, e: IOException) = FileVisitResult.CONTINUE
                        override fun postVisitDirectory(p: Path, e: IOException?) = FileVisitResult.CONTINUE
                    },
                )
            }
        }
    }
}
