package dev.ktools.galeria

import android.content.ContentResolver
import android.content.ContentUris
import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.MediaStore
import android.provider.MediaStore.Files.FileColumns

data class Medio(
    val id: Long,
    val uri: Uri,
    val esVideo: Boolean,
    val mime: String,
    val fecha: Long,
    val duracion: Long,
    val albumId: Long,
    val album: String,
)

data class Album(val id: Long, val nombre: String, val portada: Medio, val total: Int)

val hayPapelera: Boolean get() = Build.VERSION.SDK_INT >= Build.VERSION_CODES.R

/** Lee fotos y videos del índice del sistema, del más nuevo al más viejo. */
fun leerMedios(contexto: Context, enPapelera: Boolean = false): List<Medio> {
    if (enPapelera && !hayPapelera) return emptyList()
    val columnas = arrayOf(
        FileColumns._ID, FileColumns.MEDIA_TYPE, FileColumns.MIME_TYPE, FileColumns.DATE_MODIFIED,
        "datetaken", "duration", "bucket_id", "bucket_display_name",
    )
    val filtro = "${FileColumns.MEDIA_TYPE} IN (${FileColumns.MEDIA_TYPE_IMAGE}, ${FileColumns.MEDIA_TYPE_VIDEO})"
    val coleccion = MediaStore.Files.getContentUri("external")
    val cursor = if (enPapelera && Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
        val opciones = Bundle().apply {
            putString(ContentResolver.QUERY_ARG_SQL_SELECTION, filtro)
            putInt(MediaStore.QUERY_ARG_MATCH_TRASHED, MediaStore.MATCH_ONLY)
        }
        contexto.contentResolver.query(coleccion, columnas, opciones, null)
    } else {
        contexto.contentResolver.query(coleccion, columnas, filtro, null, null)
    }
    val lista = ArrayList<Medio>()
    cursor?.use { c ->
        while (c.moveToNext()) {
            val id = c.getLong(0)
            val esVideo = c.getInt(1) == FileColumns.MEDIA_TYPE_VIDEO
            val base = if (esVideo) MediaStore.Video.Media.EXTERNAL_CONTENT_URI
            else MediaStore.Images.Media.EXTERNAL_CONTENT_URI
            val tomada = c.getLong(4)
            lista += Medio(
                id = id,
                uri = ContentUris.withAppendedId(base, id),
                esVideo = esVideo,
                mime = c.getString(2) ?: if (esVideo) "video/*" else "image/*",
                fecha = if (tomada > 0) tomada else c.getLong(3) * 1000,
                duracion = c.getLong(5),
                albumId = c.getLong(6),
                album = c.getString(7) ?: "/",
            )
        }
    }
    lista.sortWith(compareByDescending<Medio> { it.fecha }.thenByDescending { it.id })
    return lista
}

fun agruparAlbumes(medios: List<Medio>): List<Album> =
    medios.groupBy { it.albumId }.map { (id, lista) -> Album(id, lista.first().album, lista.first(), lista.size) }
