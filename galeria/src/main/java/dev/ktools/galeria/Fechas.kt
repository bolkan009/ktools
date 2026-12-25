package dev.ktools.galeria

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import android.media.ExifInterface
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.time.DateTimeException
import java.time.LocalDateTime
import java.time.OffsetDateTime
import java.time.ZoneId
import java.time.ZoneOffset

/** Averigua cuándo se tomó una foto cuando Android no lo sabe, por ejemplo si se copió de otro teléfono. */
object Fechas {
    private val EN_NOMBRE = Regex(
        """(?<!\d)(20\d{2})[-_.]?(0[1-9]|1[0-2])[-_.]?(0[1-9]|[12]\d|3[01])""" +
            """(?:[-_ .T]*(?:at )?([01]\d|2[0-3])[-_.:h]?([0-5]\d)[-_.:m]?([0-5]\d)\d{0,3})?(?!\d)""",
    )

    /** Entiende nombres como IMG_20240503_123456, Screenshot_2024-05-03-12-34-56 o IMG-20240503-WA0001. */
    fun deNombre(nombre: String, modificado: Long, zona: ZoneId = ZoneId.systemDefault()): Long? {
        val g = EN_NOMBRE.find(nombre)?.groupValues ?: return null
        val conHora = g[4].isNotEmpty()
        return try {
            val hora = if (conHora) g[4].toInt() else 12
            val momento = LocalDateTime.of(
                g[1].toInt(), g[2].toInt(), g[3].toInt(), hora,
                if (conHora) g[5].toInt() else 0, if (conHora) g[6].toInt() else 0,
            )
            // Los Pixel ponen la hora UTC en el nombre.
            val fecha = momento.atZone(if (nombre.startsWith("PXL_")) ZoneOffset.UTC else zona)
            val mismoDia = java.time.Instant.ofEpochMilli(modificado).atZone(zona).toLocalDate() == momento.toLocalDate()
            when {
                !conHora && mismoDia -> modificado // conserva el orden dentro del día
                else -> fecha.toInstant().toEpochMilli()
            }
        } catch (e: DateTimeException) {
            null // 31 de febrero y similares
        }
    }

    /** Convierte "2021:07:15 18:30:00" y, si existe, la zona "-06:00". */
    fun deExif(texto: String?, desfase: String?, zona: ZoneId = ZoneId.systemDefault()): Long? {
        val n = Regex("""(\d{4}):(\d\d):(\d\d) (\d\d):(\d\d):(\d\d).*""").matchEntire(texto.orEmpty().trim())
            ?.groupValues?.drop(1)?.map { it.toInt() } ?: return null
        return try {
            val momento = LocalDateTime.of(n[0], n[1], n[2], n[3], n[4], n[5])
            if (momento.year < 1980) return null // cámaras con el reloj sin configurar
            val conZona = desfase?.trim()?.takeIf { it.isNotEmpty() }?.let {
                try {
                    OffsetDateTime.of(momento, ZoneOffset.of(it)).toInstant()
                } catch (e: DateTimeException) {
                    null
                }
            }
            (conZona ?: momento.atZone(zona).toInstant()).toEpochMilli()
        } catch (e: DateTimeException) {
            null
        }
    }

    fun leerExif(contexto: Context, medio: Medio): Long? =
        Exif.leer { medio.abrir(contexto) }?.let { deExif(it.fecha, it.desfase) }
}

object Exif {
    /** Usa el lector propio y, solo para formatos raros, el de Android. Null si no se pudo abrir. */
    fun leer(abrir: () -> InputStream?): DatosExif? = try {
        abrir()?.buffered()?.use { LectorExif.leer(it) } ?: LectorExif.leerHeif(abrir) ?: abrir()?.use {
            val e = ExifInterface(it)
            val punto = FloatArray(2)
            val hay = e.getLatLong(punto)
            DatosExif(
                orientacion = e.getAttributeInt(ExifInterface.TAG_ORIENTATION, 1),
                fecha = e.getAttribute(ExifInterface.TAG_DATETIME_ORIGINAL),
                desfase = e.getAttribute("OffsetTimeOriginal"),
                marca = e.getAttribute(ExifInterface.TAG_MAKE),
                modelo = e.getAttribute(ExifInterface.TAG_MODEL),
                lugar = if (hay) doubleArrayOf(punto[0].toDouble(), punto[1].toDouble()) else null,
                lugarIlegible = !hay && e.getAttribute(ExifInterface.TAG_GPS_LATITUDE) != null,
            )
        }
    } catch (e: Exception) {
        null
    } catch (e: OutOfMemoryError) {
        null
    }
}

/** Recuerda las fechas ya leídas para no abrir cada foto en cada arranque. Se guarda solo en el teléfono. */
class IndiceFechas private constructor(contexto: Context) : SQLiteOpenHelper(contexto, "fechas.db", null, 7) {
    class Entrada(val modificado: Long, val fecha: Long?)

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL("CREATE TABLE fechas (id INTEGER PRIMARY KEY, modificado INTEGER NOT NULL, fecha INTEGER)")
        crearUbicacion(db)
        crearFavoritos(db)
        crearEtiquetas(db)
        crearConservadas(db)
        crearTextos(db)
        crearResumenes(db)
    }

    override fun onUpgrade(db: SQLiteDatabase, vieja: Int, nueva: Int) {
        if (vieja < 2) crearUbicacion(db)
        if (vieja < 3) crearFavoritos(db)
        if (vieja < 4) crearEtiquetas(db)
        if (vieja < 5) crearConservadas(db)
        if (vieja < 6) crearTextos(db)
        if (vieja < 7) crearResumenes(db)
    }

    // Guarda si hay ubicación o no, nunca cuál es.
    private fun crearUbicacion(db: SQLiteDatabase) =
        db.execSQL("CREATE TABLE ubicacion (id INTEGER PRIMARY KEY, modificado INTEGER NOT NULL, estado INTEGER NOT NULL)")

    // Nombre y tamaño sirven para reconocer la foto si Android le cambia el número, por ejemplo al moverla.
    private fun crearFavoritos(db: SQLiteDatabase) =
        db.execSQL("CREATE TABLE favoritos (id INTEGER PRIMARY KEY, nombre TEXT NOT NULL, bytes INTEGER NOT NULL)")

    private fun crearEtiquetas(db: SQLiteDatabase) =
        db.execSQL("CREATE TABLE etiquetas (id INTEGER NOT NULL, nombre TEXT NOT NULL, bytes INTEGER NOT NULL, etiqueta TEXT NOT NULL, PRIMARY KEY (id, etiqueta))")

    // Fotos que la persona ya decidió conservar en la limpieza rápida, para no volver a preguntar.
    private fun crearConservadas(db: SQLiteDatabase) = db.execSQL("CREATE TABLE conservadas (id INTEGER PRIMARY KEY)")

    // Lo que se leyó en cada foto, sin acentos ni mayúsculas. Vacío si no tiene texto.
    private fun crearTextos(db: SQLiteDatabase) =
        db.execSQL("CREATE TABLE textos (id INTEGER PRIMARY KEY, modificado INTEGER NOT NULL, texto TEXT NOT NULL)")

    // Los números que resumen lo que se ve en cada foto; ver LectorFotos. Vacío si no se pudo abrir.
    private fun crearResumenes(db: SQLiteDatabase) =
        db.execSQL("CREATE TABLE resumenes (id INTEGER PRIMARY KEY, modificado INTEGER NOT NULL, resumen BLOB NOT NULL)")

    fun textosListos() = leidas("textos")
    fun resumenesListos() = leidas("resumenes")

    /** Fotos ya leídas y la fecha de modificación que tenían entonces. */
    private fun leidas(tabla: String): Map<Long, Long> {
        val mapa = HashMap<Long, Long>()
        readableDatabase.query(tabla, arrayOf("id", "modificado"), null, null, null, null, null).use { c ->
            while (c.moveToNext()) mapa[c.getLong(0)] = c.getLong(1)
        }
        return mapa
    }

    fun guardarTexto(medio: Medio, texto: String) = enLote { db ->
        val fila = ContentValues().apply {
            put("id", medio.id)
            put("modificado", medio.modificado)
            put("texto", texto)
        }
        db.insertWithOnConflict("textos", null, fila, SQLiteDatabase.CONFLICT_REPLACE)
    }

    fun guardarResumen(medio: Medio, resumen: ByteArray) = enLote { db ->
        val fila = ContentValues().apply {
            put("id", medio.id)
            put("modificado", medio.modificado)
            put("resumen", resumen)
        }
        db.insertWithOnConflict("resumenes", null, fila, SQLiteDatabase.CONFLICT_REPLACE)
    }

    fun resumenes(): Resumenes {
        val ids = ArrayList<Long>()
        val datos = ByteArrayOutputStream()
        readableDatabase.rawQuery("SELECT id, resumen FROM resumenes WHERE length(resumen) > 0", null).use { c ->
            while (c.moveToNext()) {
                ids += c.getLong(0)
                datos.write(c.getBlob(1))
            }
        }
        return Resumenes(ids.toLongArray(), datos.toByteArray())
    }

    fun conTexto(palabra: String): Set<Long> {
        val ids = HashSet<Long>()
        readableDatabase.rawQuery("SELECT id FROM textos WHERE instr(texto, ?) > 0", arrayOf(palabra)).use { c -> while (c.moveToNext()) ids += c.getLong(0) }
        return ids
    }

    /** Olvida lo leído en las fotos que ya no están: por ejemplo, las que se borraron o pasaron a la bóveda. */
    fun conservarLeidas(existentes: Set<Long>) = listOf("textos", "resumenes").forEach { tabla ->
        val sobran = leidas(tabla).keys - existentes
        if (sobran.isNotEmpty()) enLote { db -> sobran.forEach { db.delete(tabla, "id = ?", arrayOf(it.toString())) } }
    }

    fun borrarTextos() = enLote { it.delete("textos", null, null) }

    fun borrarResumenes() = enLote { it.delete("resumenes", null, null) }

    fun conservadas(): Set<Long> {
        val ids = HashSet<Long>()
        readableDatabase.query("conservadas", arrayOf("id"), null, null, null, null, null).use { c -> while (c.moveToNext()) ids += c.getLong(0) }
        return ids
    }

    fun guardarConservadas(ids: Collection<Long>, si: Boolean) = enLote { db ->
        ids.forEach { id ->
            if (si) db.insertWithOnConflict("conservadas", null, ContentValues().apply { put("id", id) }, SQLiteDatabase.CONFLICT_REPLACE)
            else db.delete("conservadas", "id = ?", arrayOf(id.toString()))
        }
    }

    fun etiquetas(medios: List<Medio>): Map<Long, Set<String>> {
        val porId = medios.associateBy { it.id }
        val porNombre by lazy { medios.associateBy { it.nombre to it.bytes } }
        val mapa = HashMap<Long, HashSet<String>>()
        readableDatabase.query("etiquetas", arrayOf("id", "nombre", "bytes", "etiqueta"), null, null, null, null, null).use { c ->
            while (c.moveToNext()) {
                val nombre = c.getString(1)
                val id = porId[c.getLong(0)]?.takeIf { it.nombre == nombre }?.id ?: porNombre[nombre to c.getLong(2)]?.id ?: continue
                mapa.getOrPut(id) { HashSet() } += c.getString(3)
            }
        }
        return mapa
    }

    fun guardarEtiqueta(medios: List<Medio>, etiqueta: String, poner: Boolean) = enLote { db ->
        medios.forEach { m ->
            db.delete(
                "etiquetas", "etiqueta = ? AND (id = ? OR (nombre = ? AND bytes = ?))",
                arrayOf(etiqueta, m.id.toString(), m.nombre, m.bytes.toString()),
            )
            if (poner) {
                val fila = ContentValues().apply {
                    put("id", m.id)
                    put("nombre", m.nombre)
                    put("bytes", m.bytes)
                    put("etiqueta", etiqueta)
                }
                db.insert("etiquetas", null, fila)
            }
        }
    }

    fun favoritos(medios: List<Medio>): Set<Long> {
        class Fila(val id: Long, val nombre: String, val bytes: Long)
        val filas = ArrayList<Fila>()
        readableDatabase.query("favoritos", arrayOf("id", "nombre", "bytes"), null, null, null, null, null).use { c ->
            while (c.moveToNext()) filas += Fila(c.getLong(0), c.getString(1), c.getLong(2))
        }
        if (filas.isEmpty()) return emptySet()
        val porId = medios.associateBy { it.id }
        val porNombre by lazy { medios.associateBy { it.nombre to it.bytes } }
        return filas.mapNotNullTo(HashSet()) { f ->
            porId[f.id]?.takeIf { it.nombre == f.nombre }?.id ?: porNombre[f.nombre to f.bytes]?.id
        }
    }

    fun guardarFavoritos(medios: List<Medio>, si: Boolean) = enLote { db ->
        medios.forEach { m ->
            db.delete("favoritos", "id = ? OR (nombre = ? AND bytes = ?)", arrayOf(m.id.toString(), m.nombre, m.bytes.toString()))
            if (si) {
                val fila = ContentValues().apply {
                    put("id", m.id)
                    put("nombre", m.nombre)
                    put("bytes", m.bytes)
                }
                db.insert("favoritos", null, fila)
            }
        }
    }

    class Revision(val modificado: Long, val estado: Estado)

    fun revisiones(): Map<Long, Revision> {
        val mapa = HashMap<Long, Revision>()
        readableDatabase.query("ubicacion", arrayOf("id", "modificado", "estado"), null, null, null, null, null).use { c ->
            while (c.moveToNext()) {
                val estado = Estado.entries.firstOrNull { it.codigo == c.getInt(2) } ?: continue
                mapa[c.getLong(0)] = Revision(c.getLong(1), estado)
            }
        }
        return mapa
    }

    fun guardarRevisiones(lote: List<Pair<Medio, Estado>>) = enLote {
        lote.forEach { (medio, estado) ->
            val fila = ContentValues().apply {
                put("id", medio.id)
                put("modificado", medio.modificado)
                put("estado", estado.codigo)
            }
            it.insertWithOnConflict("ubicacion", null, fila, SQLiteDatabase.CONFLICT_REPLACE)
        }
    }

    fun olvidarRevisiones(medios: List<Medio>) = enLote { db ->
        medios.forEach { db.delete("ubicacion", "id = ?", arrayOf(it.id.toString())) }
    }

    private fun enLote(accion: (SQLiteDatabase) -> Unit) {
        val db = writableDatabase
        db.beginTransaction()
        try {
            accion(db)
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    fun todas(): Map<Long, Entrada> {
        val mapa = HashMap<Long, Entrada>()
        readableDatabase.query("fechas", arrayOf("id", "modificado", "fecha"), null, null, null, null, null).use { c ->
            while (c.moveToNext()) {
                mapa[c.getLong(0)] = Entrada(c.getLong(1), if (c.isNull(2)) null else c.getLong(2))
            }
        }
        return mapa
    }

    fun guardar(lote: List<Pair<Medio, Long?>>) = enLote { db ->
        lote.forEach { (medio, fecha) ->
            val fila = ContentValues().apply {
                put("id", medio.id)
                put("modificado", medio.modificado)
                put("fecha", fecha)
            }
            db.insertWithOnConflict("fechas", null, fila, SQLiteDatabase.CONFLICT_REPLACE)
        }
    }

    companion object {
        @Volatile
        private var unico: IndiceFechas? = null

        /** Uno solo para toda la app: la lectura de texto escribe mientras la galería lee. */
        fun de(contexto: Context): IndiceFechas = unico ?: synchronized(this) {
            unico ?: IndiceFechas(contexto.applicationContext).also {
                it.setWriteAheadLoggingEnabled(true)
                unico = it
            }
        }
    }
}
