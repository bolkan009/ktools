package dev.ktools.archivos

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.DocumentsContract.Document
import android.webkit.MimeTypeMap
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException
import java.io.InputStream
import java.security.MessageDigest
import kotlin.coroutines.cancellation.CancellationException

/** Un archivo o carpeta que ofrece otra app (Nextcloud, Termux, un teléfono por USB…). [arbol] es la carpeta que eligió la persona. */
class Documento(
    val arbol: Uri, val id: String, val nombre: String, val mime: String, val tamano: Long, val fecha: Long, private val permisos: Int,
) {
    val uri: Uri get() = DocumentsContract.buildDocumentUriUsingTree(arbol, id)
    val esCarpeta get() = mime == Document.MIME_TYPE_DIR
    val seBorra get() = permisos and Document.FLAG_SUPPORTS_DELETE != 0
    val seRenombra get() = permisos and Document.FLAG_SUPPORTS_RENAME != 0
    val aceptaNuevos get() = permisos and Document.FLAG_DIR_SUPPORTS_CREATE != 0
}

/** La otra app explicó por qué no puede. */
class ErrorAjeno(val texto: String) : IOException(texto)

/** Habla con las demás apps mediante el sistema de Android. Esta app sigue sin red: si algo viaja a la nube, lo envía la otra. */
class Ubicaciones(private val contexto: Context) {
    private val cr get() = contexto.contentResolver

    /** Las que la persona agregó y siguen permitidas. */
    fun todas(): List<Uri> = cr.persistedUriPermissions.filter { it.isReadPermission && DocumentsContract.isTreeUri(it.uri) }.sortedBy { it.persistedTime }.map { it.uri }

    fun agregar(arbol: Uri) = try {
        cr.takePersistableUriPermission(arbol, Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
    } catch (e: SecurityException) {
        cr.takePersistableUriPermission(arbol, Intent.FLAG_GRANT_READ_URI_PERMISSION) // solo lectura
    }

    fun quitar(arbol: Uri) {
        for (permiso in listOf(Intent.FLAG_GRANT_READ_URI_PERMISSION, Intent.FLAG_GRANT_WRITE_URI_PERMISSION)) {
            runCatching { cr.releasePersistableUriPermission(arbol, permiso) }
        }
    }

    /** El nombre de la app que ofrece [arbol]. */
    fun app(arbol: Uri): String = arbol.authority?.let { contexto.packageManager.resolveContentProvider(it, 0) }
        ?.applicationInfo?.loadLabel(contexto.packageManager)?.toString().orEmpty()

    fun raiz(arbol: Uri): Documento = uno(arbol, DocumentsContract.getTreeDocumentId(arbol))

    private fun uno(arbol: Uri, id: String): Documento =
        consultar(arbol, DocumentsContract.buildDocumentUriUsingTree(arbol, id)).firstOrNull() ?: throw ErrorArchivo(Motivo.NO_EXISTE)

    fun hijos(d: Documento): List<Documento> = consultar(d.arbol, DocumentsContract.buildChildDocumentsUriUsingTree(d.arbol, d.id))
        .sortedWith(compareByDescending<Documento> { it.esCarpeta }.then { a, b -> compararNombres(a.nombre, b.nombre) })

    /** La otra app puede fallar de cualquier forma: todo se convierte en un error normal. */
    private fun <T> pedir(accion: () -> T): T = try {
        accion()
    } catch (e: CancellationException) {
        throw e
    } catch (e: IOException) {
        throw e
    } catch (e: RuntimeException) {
        throw IOException(e)
    }

    private fun consultar(arbol: Uri, uri: Uri): List<Documento> = pedir {
        val lista = ArrayList<Documento>()
        val c = cr.query(uri, COLUMNAS, null, null, null) ?: throw IOException("La otra app no respondió")
        c.use {
            c.extras?.getString(DocumentsContract.EXTRA_ERROR)?.let { throw ErrorAjeno(it.take(300)) }
            // El orden de las columnas lo decide la otra app.
            val i = COLUMNAS.map(c::getColumnIndex)
            fun numero(n: Int, siFalta: Long) = if (i[n] < 0 || c.isNull(i[n])) siFalta else c.getLong(i[n])
            fun texto(n: Int) = if (i[n] < 0) null else c.getString(i[n])
            while (c.moveToNext()) {
                val id = texto(0) ?: continue
                lista += Documento(arbol, id, texto(1) ?: id, texto(2).orEmpty(), numero(3, -1), numero(4, 0), numero(5, 0).toInt())
            }
        }
        lista
    }

    private fun leer(d: Documento): InputStream = pedir { cr.openInputStream(d.uri) } ?: throw ErrorArchivo(Motivo.NO_EXISTE)

    fun tamano(d: Documento): Long = tamano(d, 0)

    /** Otra app puede ofrecer carpetas sin fin, una dentro de otra. */
    private fun tamano(d: Documento, nivel: Int): Long = when {
        nivel > 60 -> 0
        d.esCarpeta -> hijos(d).sumOf { tamano(it, nivel + 1) }
        else -> d.tamano.coerceAtLeast(0)
    }

    /** Copia al teléfono. Lo que llega de otra app se guarda siempre con un nombre seguro y sin reemplazar nada. */
    fun bajar(docs: List<Documento>, destino: File, control: Control): Resultado {
        val r = Resultado()
        for (d in docs) {
            try {
                r.cambios += bajarUno(d, destino, control, 0)
                r.bien++
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                r.fallos += d.nombre to Motor.motivo(e)
            }
        }
        return r
    }

    private fun bajarUno(d: Documento, carpeta: File, control: Control, nivel: Int): File {
        if (nivel > 60) throw ErrorArchivo(Motivo.OTRO)
        control.avanzar(0, d.nombre)
        val destino = Motor.libre(File(carpeta, Motor.limpiarNombre(d.nombre)))
        if (!d.esCarpeta) {
            if (d.tamano > carpeta.usableSpace) throw ErrorArchivo(Motivo.SIN_ESPACIO)
            leer(d).use { Motor.escribir(it, destino, control, d.fecha) }
            return destino
        }
        // Se arma aparte y solo toma su nombre cuando está entera.
        val parte = Motor.provisional(carpeta)
        try {
            if (!parte.mkdir()) throw ErrorArchivo(Motivo.OTRO)
            hijos(d).forEach { bajarUno(it, parte, control, nivel + 1) }
            Motor.colocar(parte, destino)
        } finally {
            if (Motor.existe(parte)) runCatching { Motor.borrar(parte) }
        }
        return destino
    }

    /** Copia [archivos] a la otra app y vuelve a leer cada uno para comprobarlo. Con [papelera], el original se tira después. */
    fun subir(archivos: List<File>, destino: Documento, control: Control, papelera: Papelera?): Resultado {
        val r = Resultado()
        val ocupados = hijos(destino).mapTo(HashSet()) { it.nombre.lowercase() }
        for (f in archivos) {
            try {
                if (!Motor.existe(f)) throw ErrorArchivo(Motivo.NO_EXISTE)
                val nombre = libre(f.name, f.isDirectory, ocupados)
                subirUno(f, nombre, destino, control)
                ocupados += nombre.lowercase()
                r.bien++
                if (papelera != null) {
                    val antes = ArrayList<File>().also { l -> Motor.recorrer(f) { h, _ -> if (l.size < 3000) l += h } }
                    r.tirados += papelera.tirar(f)
                    r.cambios += antes
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                r.fallos += f.name to Motor.motivo(e)
            }
        }
        return r
    }

    private fun subirUno(f: File, nombre: String, padre: Documento, control: Control) {
        control.avanzar(0, f.name)
        val nuevo = crear(padre, nombre, if (f.isDirectory) Document.MIME_TYPE_DIR else mimeExacto(nombre))
        try {
            if (f.isDirectory) {
                val hijos = f.listFiles() ?: throw IOException("No se puede leer ${f.name}")
                val dentro = uno(padre.arbol, DocumentsContract.getDocumentId(nuevo))
                hijos.forEach { subirUno(it, it.name, dentro, control) }
                return
            }
            val huella = MessageDigest.getInstance("SHA-256")
            pedir {
                val fd = cr.openFileDescriptor(nuevo, "w") ?: throw IOException("La otra app no respondió")
                fd.use {
                    FileInputStream(f).use { e ->
                        val s = FileOutputStream(fd.fileDescriptor)
                        val b = ByteArray(256 * 1024)
                        while (true) {
                            val n = e.read(b)
                            if (n < 0) break
                            s.write(b, 0, n)
                            huella.update(b, 0, n)
                            control.avanzar(n.toLong(), f.name)
                        }
                    }
                }
            }
            if (!seLeeIgual(nuevo, huella.digest(), f.name, control)) throw ErrorArchivo(Motivo.COPIA_DISTINTA)
        } catch (e: Exception) {
            runCatching { DocumentsContract.deleteDocument(cr, nuevo) }
            throw e
        }
    }

    /** Algunas apps terminan de guardar un momento después de cerrar el archivo: se les da hasta tres oportunidades. */
    private fun seLeeIgual(uri: Uri, esperada: ByteArray, nombre: String, control: Control): Boolean {
        repeat(3) { vez ->
            if (vez > 0) Thread.sleep(700)
            val h = MessageDigest.getInstance("SHA-256")
            try {
                pedir { cr.openInputStream(uri) }?.use { e ->
                    val b = ByteArray(256 * 1024)
                    while (true) {
                        val n = e.read(b)
                        if (n < 0) break
                        h.update(b, 0, n)
                        control.avanzar(0, nombre)
                    }
                }
                if (h.digest().contentEquals(esperada)) return true
            } catch (e: IOException) {
                // se intenta otra vez
            }
        }
        return false
    }

    private fun crear(padre: Documento, nombre: String, mime: String): Uri =
        pedir { DocumentsContract.createDocument(cr, padre.uri, mime, nombre) } ?: throw ErrorArchivo(Motivo.OTRO)

    fun crearCarpeta(padre: Documento, nombre: String) {
        if (!Motor.nombreValido(nombre)) throw ErrorArchivo(Motivo.NOMBRE)
        if (hijos(padre).any { it.nombre.equals(nombre, ignoreCase = true) }) throw ErrorArchivo(Motivo.YA_EXISTE)
        crear(padre, nombre, Document.MIME_TYPE_DIR)
    }

    fun renombrar(d: Documento, padre: Documento, nombre: String) {
        if (!Motor.nombreValido(nombre)) throw ErrorArchivo(Motivo.NOMBRE)
        if (hijos(padre).any { it.id != d.id && it.nombre.equals(nombre, ignoreCase = true) }) throw ErrorArchivo(Motivo.YA_EXISTE)
        pedir { DocumentsContract.renameDocument(cr, d.uri, nombre) }
    }

    fun borrar(docs: List<Documento>, control: Control): Resultado {
        val r = Resultado()
        for (d in docs) {
            control.avanzar(0, d.nombre)
            val bien = try {
                pedir { DocumentsContract.deleteDocument(cr, d.uri) }
            } catch (e: IOException) {
                false
            }
            if (bien) r.bien++ else r.fallos += d.nombre to Motivo.OTRO
        }
        return r
    }

    private companion object {
        val COLUMNAS = arrayOf(
            Document.COLUMN_DOCUMENT_ID, Document.COLUMN_DISPLAY_NAME, Document.COLUMN_MIME_TYPE, Document.COLUMN_SIZE,
            Document.COLUMN_LAST_MODIFIED, Document.COLUMN_FLAGS,
        )

        // Con un tipo que no corresponde a la extensión, Android le añadiría otra al nombre.
        fun mimeExacto(nombre: String) = MimeTypeMap.getSingleton().getMimeTypeFromExtension(extension(nombre)) ?: "application/octet-stream"

        fun libre(nombre: String, esCarpeta: Boolean, ocupados: Set<String>): String {
            if (nombre.lowercase() !in ocupados) return nombre
            val ext = nombre.lastIndexOf('.').let { if (it > 0 && !esCarpeta) nombre.substring(it) else "" }
            val base = nombre.removeSuffix(ext)
            return generateSequence(2) { it + 1 }.map { "$base ($it)$ext" }.first { it.lowercase() !in ocupados }
        }
    }
}
