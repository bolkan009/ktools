package dev.ktools.archivos

import java.io.File
import java.io.IOException
import java.io.InputStream
import java.nio.file.FileVisitResult
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.SimpleFileVisitor
import java.nio.file.attribute.BasicFileAttributes

/** En qué se diferencian dos carpetas. Los que pesan lo mismo se leen enteros: la fecha no basta para saber si son iguales. */
object Comparar {
    /** Algo que solo está en un lado. Si falta una carpeta entera, es una sola línea. */
    class Falta(val ruta: String, val esCarpeta: Boolean, val archivos: Int, val bytes: Long)
    class Distinto(val ruta: String, val a: Entrada, val b: Entrada)
    class Diferencias(
        val a: File, val b: File, val soloA: List<Falta>, val soloB: List<Falta>, val distintos: List<Distinto>, val iguales: Int, val ilegibles: List<String>,
    ) {
        val nada get() = soloA.isEmpty() && soloB.isEmpty() && distintos.isEmpty() && ilegibles.isEmpty()
    }

    private class Arbol(val entradas: Map<String, Entrada>, val ilegibles: List<String>)

    private fun leer(raiz: File, control: Control): Arbol {
        val inicio = raiz.toPath()
        val entradas = LinkedHashMap<String, Entrada>()
        val ilegibles = ArrayList<String>()
        fun relativa(p: Path) = inicio.relativize(p).toString()
        Files.walkFileTree(
            inicio,
            object : SimpleFileVisitor<Path>() {
                override fun preVisitDirectory(p: Path, a: BasicFileAttributes): FileVisitResult {
                    if (p == inicio) return FileVisitResult.CONTINUE
                    if (p.fileName.toString() == Papelera.NOMBRE) return FileVisitResult.SKIP_SUBTREE
                    control.avanzar(0, p.fileName.toString())
                    entradas[relativa(p)] = Entrada(p.toString(), true, 0, a.lastModifiedTime().toMillis())
                    return FileVisitResult.CONTINUE
                }

                override fun visitFile(p: Path, a: BasicFileAttributes): FileVisitResult {
                    if (a.isRegularFile && !p.fileName.toString().endsWith(Motor.PARTE)) {
                        entradas[relativa(p)] = Entrada(p.toString(), false, a.size(), a.lastModifiedTime().toMillis())
                    }
                    return FileVisitResult.CONTINUE
                }

                override fun visitFileFailed(p: Path, e: IOException): FileVisitResult {
                    if (p == inicio) throw e
                    ilegibles += relativa(p)
                    return FileVisitResult.CONTINUE
                }

                override fun postVisitDirectory(p: Path, e: IOException?): FileVisitResult {
                    if (e != null) ilegibles += relativa(p)
                    return FileVisitResult.CONTINUE
                }
            },
        )
        return Arbol(entradas, ilegibles)
    }

    /** [alSaberTotal] recibe cuántos bytes habrá que leer, contando los dos lados. */
    fun comparar(a: File, b: File, control: Control, alSaberTotal: (Long) -> Unit = {}): Diferencias {
        val x = leer(a, control)
        val y = leer(b, control)
        // Lo que no se pudo leer en un lado no se puede dar por ausente en el otro.
        val ilegibles = (x.ilegibles + y.ilegibles).toSortedSet()
        fun dudosa(ruta: String) = ilegibles.any { ruta == it || ruta.startsWith("$it/") }
        val distintos = ArrayList<Distinto>()
        val porLeer = ArrayList<Distinto>()
        for ((ruta, e) in x.entradas) {
            val f = y.entradas[ruta] ?: continue
            if (e.esCarpeta != f.esCarpeta || e.tamano != f.tamano) distintos += Distinto(ruta, e, f)
            else if (!e.esCarpeta) porLeer += Distinto(ruta, e, f)
        }
        alSaberTotal(porLeer.sumOf { it.a.tamano * 2 })
        var iguales = 0
        for (d in porLeer) {
            try {
                if (mismoContenido(d.a.archivo, d.b.archivo, control)) iguales++ else distintos += d
            } catch (e: IOException) {
                ilegibles += d.ruta
            }
        }
        val orden = Comparator<String>(::compararNombres)
        return Diferencias(
            a, b, faltan(x.entradas, y.entradas).filterNot { dudosa(it.ruta) }.sortedWith(compareBy(orden) { it.ruta }),
            faltan(y.entradas, x.entradas).filterNot { dudosa(it.ruta) }.sortedWith(compareBy(orden) { it.ruta }),
            distintos.sortedWith(compareBy(orden) { it.ruta }), iguales, ilegibles.toList(),
        )
    }

    private fun faltan(aqui: Map<String, Entrada>, alli: Map<String, Entrada>): List<Falta> {
        class Suma(var archivos: Int = 0, var bytes: Long = 0)
        val sumas = LinkedHashMap<String, Suma>()
        for ((ruta, e) in aqui) {
            if (ruta in alli) continue
            // La carpeta más alta que tampoco está al otro lado.
            var cima = ruta
            while (true) {
                val padre = cima.substringBeforeLast('/', "")
                if (padre.isEmpty() || padre in alli) break
                cima = padre
            }
            // Si al otro lado hay un archivo con el nombre de esta carpeta, ya sale en "distintos".
            if (alli[cima.substringBeforeLast('/', "")]?.esCarpeta == false) continue
            sumas.getOrPut(cima) { Suma() }.let { if (!e.esCarpeta) { it.archivos++; it.bytes += e.tamano } }
        }
        return sumas.map { (ruta, s) -> Falta(ruta, aqui.getValue(ruta).esCarpeta, s.archivos, s.bytes) }
    }

    private fun mismoContenido(a: File, b: File, control: Control): Boolean = a.inputStream().use { x ->
        b.inputStream().use { y ->
            val p = ByteArray(BLOQUE)
            val q = ByteArray(BLOQUE)
            while (true) {
                val n = llenar(x, p)
                val m = llenar(y, q)
                if (n != m) return false
                for (i in 0 until n) if (p[i] != q[i]) return false
                control.avanzar(n * 2L, a.name)
                if (n < BLOQUE) return true
            }
            @Suppress("UNREACHABLE_CODE")
            false
        }
    }

    private fun llenar(e: InputStream, b: ByteArray): Int {
        var n = 0
        while (n < b.size) {
            val k = e.read(b, n, b.size - n)
            if (k < 0) break
            n += k
        }
        return n
    }

    private const val BLOQUE = 256 * 1024

    /** Copia lo que falta de un lado al otro, en su misma carpeta. No reemplaza nada: si apareció mientras tanto, se queda. */
    fun completar(de: File, a: File, faltan: List<Falta>, papelera: Papelera, control: Control): Resultado {
        val total = Resultado()
        for ((padre, lista) in faltan.groupBy { it.ruta.substringBeforeLast('/', "") }) {
            val r = Motor.pasar(lista.map { File(de, it.ruta) }, if (padre.isEmpty()) a else File(a, padre), false, Conflicto.SALTAR, papelera, control)
            total.bien += r.bien
            total.saltados += r.saltados
            total.fallos += r.fallos
            total.cambios += r.cambios
        }
        return total
    }
}
