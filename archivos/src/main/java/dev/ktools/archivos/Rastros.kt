package dev.ktools.archivos

import android.content.Context
import android.provider.MediaStore
import java.io.File

/** Lo que queda de un archivo fuera de él: su ficha en la galería de Android, sus miniaturas y las copias de paso de esta app. */
object Rastros {
    private val COLECCION = MediaStore.Files.getContentUri("external")
    private val CON_MINIATURAS = listOf("DCIM", "Pictures", "Movies", "Music")

    /** Los números con los que Android conoce [rutas]. Hay que pedirlos antes de tirarlas: después ya los ha olvidado. */
    fun medios(contexto: Context, rutas: List<File>): List<Long> = runCatching {
        rutas.take(MAXIMO).chunked(200).flatMap { l ->
            contexto.contentResolver.query(
                COLECCION, arrayOf(MediaStore.Files.FileColumns._ID), "_data IN (${l.joinToString(",") { "?" }})", l.map { it.path }.toTypedArray(), null,
            )?.use { c -> List(c.count) { c.moveToPosition(it); c.getLong(0) } }.orEmpty()
        }
    }.getOrDefault(emptyList())

    /** Nada de esto debe impedir el borrado: lo que no se pueda quitar, lo limpia Android a su ritmo. */
    fun borrar(contexto: Context, t: Papelera.Tirado, rutas: List<String>, volumenes: List<String>) {
        val propias = rutas + t.datos.path
        runCatching {
            propias.chunked(200).forEach { l -> contexto.contentResolver.delete(COLECCION, "_data IN (${l.joinToString(",") { "?" }})", l.toTypedArray()) }
        }
        for (v in volumenes) for (c in CON_MINIATURAS) for (m in t.medios) runCatching { File(v, "$c/.thumbnails/$m.jpg").delete() }
        // Las copias para compartir y para abrir llevan el mismo nombre que el original.
        val nombres = rutas.mapTo(HashSet()) { it.substringAfterLast('/') }
        for (carpeta in listOf("compartir", "abiertos")) {
            runCatching { File(contexto.cacheDir, carpeta).walkBottomUp().filter { it.isFile && it.name in nombres }.forEach { it.delete() } }
        }
        val juntas = propias.toSet()
        Miniaturas.olvidar(juntas)
        Interiores.olvidar(juntas)
    }

    private const val MAXIMO = 3000
}
