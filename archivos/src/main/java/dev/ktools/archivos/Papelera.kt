package dev.ktools.archivos

import java.io.File
import java.util.Properties
import java.util.UUID

/**
 * Papelera propia, una por memoria, para que tirar algo sea instantáneo y no gaste espacio.
 * Cada cosa va en su carpeta: `.AlkobaPapelera/<id>/info` y `.AlkobaPapelera/<id>/datos/<nombre>`.
 */
class Papelera(private val raices: () -> List<File>, private val ahora: () -> Long = System::currentTimeMillis) {
    class Tirado(val carpeta: File, val original: File, val fecha: Long, val datos: File)

    private fun raizDe(f: File): File? = raices().filter { Motor.esDentro(f, it) }.maxByOrNull { it.path.length }

    /** La papelera de la versión 0.2, cuando la app se llamaba Ktools, pasa a ser esta. Si ya hay una nueva, se juntan. */
    fun heredar() = raices().forEach { raiz ->
        val vieja = File(raiz, ".KtoolsPapelera")
        val nueva = File(raiz, NOMBRE)
        if (!vieja.isDirectory) return@forEach
        if (runCatching { Motor.colocar(vieja, nueva) }.isSuccess) return@forEach
        nueva.mkdirs()
        vieja.listFiles()?.filter { it.isDirectory }?.forEach { runCatching { Motor.colocar(it, File(nueva, it.name)) } }
        if (vieja.listFiles()?.all { it.name == ".nomedia" } == true) vieja.deleteRecursively()
    }

    fun tirar(f: File): Tirado {
        val raiz = raizDe(f) ?: throw ErrorArchivo(Motivo.OTRO)
        val cesto = File(raiz, NOMBRE)
        // Nunca la memoria entera, ni la propia papelera, ni una carpeta que la contenga.
        if (Motor.esDentro(raiz, f) || Motor.esDentro(f, cesto)) throw ErrorArchivo(Motivo.DENTRO_DE_SI)
        if (!Motor.existe(f)) throw ErrorArchivo(Motivo.NO_EXISTE)
        val fecha = ahora()
        val carpeta = File(cesto, "$fecha-${UUID.randomUUID().toString().take(8)}")
        val datos = File(carpeta, "datos")
        if (!datos.mkdirs()) throw ErrorArchivo(Motivo.OTRO)
        try {
            File(cesto, ".nomedia").createNewFile() // que la galería no enseñe lo borrado
            File(carpeta, INFO).writer().use { w ->
                Properties().apply {
                    // Relativa: una tarjeta SD puede montarse en otra ruta.
                    setProperty("ruta", f.canonicalFile.relativeTo(raiz.canonicalFile).path)
                    setProperty("fecha", fecha.toString())
                }.store(w, null)
            }
            val destino = File(datos, f.name)
            Motor.colocar(f, destino)
            return Tirado(carpeta, f, fecha, destino)
        } catch (e: Exception) {
            File(carpeta, INFO).delete()
            datos.delete()
            carpeta.delete()
            throw e
        }
    }

    fun listar(): List<Tirado> = raices().flatMap { raiz ->
        File(raiz, NOMBRE).listFiles { f -> f.isDirectory }.orEmpty().mapNotNull { carpeta ->
            runCatching {
                val p = Properties().apply { File(carpeta, INFO).reader().use(::load) }
                val datos = File(carpeta, "datos").listFiles()!!.single()
                val original = File(raiz, p.getProperty("ruta"))
                // El índice está a la vista de otras apps: no se acepta una ruta fuera de la memoria.
                require(Motor.esDentro(original, raiz) && !Motor.esDentro(original, File(raiz, NOMBRE)))
                Tirado(carpeta, original, p.getProperty("fecha").toLong(), datos)
            }.getOrNull()
        }
    }.sortedByDescending { it.fecha }

    /** Lo devuelve a su sitio, o al lado con otro nombre si ya hay algo ahí. */
    fun restaurar(t: Tirado): File {
        val padre = t.original.parentFile!!
        if (!padre.isDirectory && !padre.mkdirs()) throw ErrorArchivo(Motivo.OTRO)
        val destino = Motor.libre(t.original)
        Motor.colocar(t.datos, destino)
        runCatching { Motor.borrar(t.carpeta) }
        return destino
    }

    fun borrar(t: Tirado) = Motor.borrar(t.carpeta)

    /** Borra lo que lleva más de [dias] en la papelera. Con 0 no caduca nada. */
    fun caducar(dias: Int): Int {
        if (dias <= 0) return 0
        val limite = ahora() - dias * 86_400_000L
        return listar().filter { it.fecha < limite }.count { runCatching { borrar(it) }.isSuccess }
    }

    companion object {
        const val NOMBRE = ".AlkobaPapelera"
        private const val INFO = "info"
    }
}
