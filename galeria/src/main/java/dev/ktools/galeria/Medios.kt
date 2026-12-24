package dev.ktools.galeria

import android.content.ContentResolver
import android.content.ContentUris
import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.MediaStore
import android.provider.MediaStore.Files.FileColumns
import java.io.File
import java.io.InputStream
import java.time.Instant
import java.time.ZoneId
import kotlin.math.abs

data class Medio(
    val id: Long,
    val uri: Uri,
    val esVideo: Boolean,
    val mime: String,
    val fecha: Long,
    val duracion: Long,
    val albumId: Long,
    val album: String,
    val nombre: String,
    val modificado: Long,
    val bytes: Long,
    val ancho: Int,
    val alto: Int,
    /** Falta abrir el archivo para saber cuándo se tomó. */
    val fechaPendiente: Boolean,
    /** Solo en Android 10 y anteriores; ver [abrir]. */
    val ruta: String?,
    val rutaVisible: String?,
) {
    /** Día en que se tomó. Se calcula al leer la lista, en segundo plano, y no al dibujarla. */
    val dia: Long = Instant.ofEpochMilli(fecha).atZone(ZoneId.systemDefault()).toLocalDate().toEpochDay()

    /**
     * El servicio de fotos de Android 10 se traba para todas las apps si abre un JPEG cortado,
     * así que ahí se lee el archivo directamente.
     */
    fun abrir(contexto: Context): InputStream? =
        archivo()?.inputStream() ?: contexto.contentResolver.openInputStream(uri)

    fun archivo(): File? = ruta?.let(::File)?.takeIf { it.canRead() }
}

/** Número del álbum Favoritos, que no existe para Android. */
const val FAVORITOS = Long.MIN_VALUE

/** Igual, pero con las copias exactas que sobran. */
const val DUPLICADOS = Long.MIN_VALUE + 1

enum class Orden(val nombre: Int) { FECHA(R.string.orden_fecha), NOMBRE(R.string.orden_nombre), TAMANO(R.string.orden_tamano) }

fun ordenar(medios: List<Medio>, orden: Orden): List<Medio> = when (orden) {
    Orden.FECHA -> medios
    Orden.NOMBRE -> medios.sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { it.nombre })
    Orden.TAMANO -> medios.sortedByDescending { it.bytes }
}

data class Album(val id: Long, val nombre: String, val portadas: List<Medio>, val total: Int)

val hayPapelera: Boolean get() = Build.VERSION.SDK_INT >= Build.VERSION_CODES.R

/** Lee fotos y videos del índice del sistema, del más nuevo al más viejo. */
fun leerMedios(contexto: Context, fechas: Map<Long, IndiceFechas.Entrada>, enPapelera: Boolean = false): List<Medio> {
    if (enPapelera && !hayPapelera) return emptyList()
    val columnas = arrayOf(
        FileColumns._ID, FileColumns.MEDIA_TYPE, FileColumns.MIME_TYPE, FileColumns.DATE_MODIFIED,
        "datetaken", "duration", "bucket_id", "bucket_display_name",
        FileColumns.DISPLAY_NAME, FileColumns.SIZE, "width", "height",
        "_data",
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
            val modificado = c.getLong(3) * 1000
            val nombre = c.getString(8).orEmpty()
            val guardada = fechas[id]?.takeIf { it.modificado == modificado }
            // Android 10 y anteriores ponen la fecha del archivo como si fuera la de la foto.
            val dudosa = tomada <= 0 || (!hayPapelera && abs(tomada - modificado) < 2000)
            val fecha = when {
                !dudosa -> tomada
                else -> guardada?.fecha ?: Fechas.deNombre(nombre, modificado) ?: modificado
            }
            lista += Medio(
                id = id,
                uri = ContentUris.withAppendedId(base, id),
                esVideo = esVideo,
                mime = c.getString(2) ?: if (esVideo) "video/*" else "image/*",
                fecha = fecha,
                duracion = c.getLong(5),
                albumId = c.getLong(6),
                album = c.getString(7) ?: "/",
                nombre = nombre,
                modificado = modificado,
                bytes = c.getLong(9),
                ancho = c.getInt(10),
                alto = c.getInt(11),
                fechaPendiente = dudosa && !esVideo && guardada == null,
                ruta = if (hayPapelera) null else c.getString(12),
                rutaVisible = c.getString(12),
            )
        }
    }
    lista.sortWith(compareByDescending<Medio> { it.fecha }.thenByDescending { it.id })
    return lista
}

fun agruparAlbumes(medios: List<Medio>): List<Album> =
    medios.groupBy { it.albumId }.map { (id, lista) -> Album(id, lista.first().album, lista.take(6), lista.size) }
