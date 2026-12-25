package dev.ktools.galeria

import android.app.Application
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.media.MediaDataSource
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.provider.DocumentsContract
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException
import java.security.MessageDigest
import java.util.UUID

/**
 * La bóveda es una carpeta que elige la persona, no el espacio privado de la app: así sobrevive si se desinstala, y
 * copiar la carpeta es tener una copia de seguridad.
 */
class CarpetaBoveda(private val contexto: Context, private val arbol: Uri) {
    class Doc(val uri: Uri, val nombre: String)

    fun listar(): List<Doc> {
        val hijos = DocumentsContract.buildChildDocumentsUriUsingTree(arbol, DocumentsContract.getTreeDocumentId(arbol))
        val columnas = arrayOf(DocumentsContract.Document.COLUMN_DOCUMENT_ID, DocumentsContract.Document.COLUMN_DISPLAY_NAME)
        val lista = ArrayList<Doc>()
        val cursor = contexto.contentResolver.query(hijos, columnas, null, null, null) ?: throw IOException("Carpeta no disponible")
        cursor.use { c ->
            while (c.moveToNext()) lista += Doc(DocumentsContract.buildDocumentUriUsingTree(arbol, c.getString(0)), c.getString(1).orEmpty())
        }
        return lista
    }

    fun crear(nombre: String): Uri {
        val padre = DocumentsContract.buildDocumentUriUsingTree(arbol, DocumentsContract.getTreeDocumentId(arbol))
        return DocumentsContract.createDocument(contexto.contentResolver, padre, "application/octet-stream", nombre)
            ?: throw IOException("No se pudo crear")
    }

    fun abrir(uri: Uri, modo: String): ParcelFileDescriptor =
        contexto.contentResolver.openFileDescriptor(uri, modo) ?: throw IOException("No se pudo abrir")

    fun borrar(uri: Uri) = runCatching { DocumentsContract.deleteDocument(contexto.contentResolver, uri) }.getOrDefault(false)
}

class Guardado(val uri: Uri, val ficha: Cifrado.Ficha)

class BovedaViewModel(app: Application) : AndroidViewModel(app) {
    enum class Estado { SIN_CARPETA, NUEVA, CERRADA, ABIERTA }

    private val prefs = app.getSharedPreferences("boveda", Context.MODE_PRIVATE)
    private var carpeta: CarpetaBoveda? = null
    private var maestra: ByteArray? = null
    private var cerrarAlTerminar = false

    var estado by mutableStateOf(Estado.SIN_CARPETA)
        private set
    var elementos by mutableStateOf<List<Guardado>>(emptyList())
        private set
    var ocupada by mutableStateOf<String?>(null)
        private set
    /** Su pantalla está abierta. Desde antes de escribir la contraseña, no debe salir en capturas ni grabaciones. */
    var aLaVista by mutableStateOf(false)

    /** Recurso de texto con el último problema, o null. */
    var aviso by mutableStateOf<Int?>(null)

    init {
        prefs.getString("carpeta", null)?.let { conectar(Uri.parse(it)) }
    }

    fun elegir(uri: Uri) {
        val permisos = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
        try {
            getApplication<Application>().contentResolver.takePersistableUriPermission(uri, permisos)
        } catch (e: SecurityException) {
            aviso = R.string.boveda_sin_carpeta
            return
        }
        prefs.edit().putString("carpeta", uri.toString()).apply()
        conectar(uri)
    }

    private fun conectar(uri: Uri) = trabajar(null) {
        val c = CarpetaBoveda(getApplication(), uri)
        val hay = try {
            c.listar().any { it.nombre == CABECERA }
        } catch (e: Exception) { // la carpeta se borró o se perdió el permiso
            withContext(Dispatchers.Main) {
                estado = Estado.SIN_CARPETA
                aviso = R.string.boveda_sin_carpeta
            }
            return@trabajar
        }
        withContext(Dispatchers.Main) {
            carpeta = c
            estado = if (hay) Estado.CERRADA else Estado.NUEVA
        }
    }

    fun crear(contrasena: CharArray) = conClave(contrasena) {
        val c = carpeta!!
        if (c.listar().any { it.nombre == CABECERA }) throw IOException("Ya existe")
        val (datos, clave) = Cifrado.crear(contrasena)
        val uri = c.crear(CABECERA)
        c.abrir(uri, "w").use { fd -> FileOutputStream(fd.fileDescriptor).let { it.write(datos); fd.fileDescriptor.sync() } }
        // Antes de darla por buena, comprueba que se abre leyéndola del disco.
        val leida = c.abrir(uri, "r").use { FileInputStream(it.fileDescriptor).readBytes() }
        if (Cifrado.abrir(leida, contrasena)?.contentEquals(clave) != true) {
            c.borrar(uri)
            throw IOException("No se guardó bien")
        }
        entrar(clave)
    }

    fun abrir(contrasena: CharArray) = conClave(contrasena) {
        val c = carpeta!!
        val cabecera = c.listar().first { it.nombre == CABECERA }
        val clave = Cifrado.abrir(c.abrir(cabecera.uri, "r").use { FileInputStream(it.fileDescriptor).readBytes() }, contrasena)
        if (clave == null) withContext(Dispatchers.Main) { aviso = R.string.boveda_mal } else entrar(clave)
    }

    /** Pase lo que pase, la contraseña no se queda en la memoria. */
    private fun conClave(contrasena: CharArray, accion: suspend () -> Unit) = trabajar(R.string.boveda_error) {
        try {
            accion()
        } finally {
            contrasena.fill('0')
        }
    }

    private suspend fun entrar(clave: ByteArray) {
        val lista = leerLista(clave)
        withContext(Dispatchers.Main) {
            maestra = clave
            elementos = lista
            aviso = null
            estado = Estado.ABIERTA
        }
    }

    private fun leerLista(clave: ByteArray): List<Guardado> {
        val c = carpeta!!
        return c.listar().filter { it.nombre.endsWith(EXTENSION) }.mapNotNull { d ->
            try {
                c.abrir(d.uri, "r").use { Guardado(d.uri, Cifrado.Lector(FileInputStream(it.fileDescriptor).channel, clave).ficha) }
            } catch (e: IOException) {
                null // de otra bóveda o dañado: no se toca
            }
        }.sortedByDescending { it.ficha.fecha }
    }

    /**
     * Cifra cada archivo, lo vuelve a leer del disco y compara. Solo se informan en [alGuardar] los que quedaron idénticos,
     * que son los únicos cuyo original conviene borrar.
     */
    fun agregar(medios: List<Medio>, alGuardar: (List<Medio>) -> Unit) = trabajar(R.string.boveda_error) {
        val c = carpeta!!
        val clave = maestra ?: return@trabajar
        val app = getApplication<Application>()
        val buenos = ArrayList<Medio>()
        medios.forEachIndexed { i, m ->
            withContext(Dispatchers.Main) { ocupada = "${i + 1} / ${medios.size}" }
            val mini = ByteArrayOutputStream()
            Imagenes.miniatura(app, m)?.let { b ->
                val copia = if (b.config == Bitmap.Config.ARGB_8888) b else b.copy(Bitmap.Config.ARGB_8888, false)
                copia?.compress(Bitmap.CompressFormat.JPEG, 82, mini)
            }
            val uri = c.crear(UUID.randomUUID().toString().replace("-", "") + EXTENSION)
            val bien = try {
                val huella = c.abrir(uri, "w").use { fd ->
                    val salida = FileOutputStream(fd.fileDescriptor).buffered(256 * 1024)
                    val ficha = Cifrado.Ficha(m.nombre, m.mime, m.esVideo, m.fecha, m.duracion, mini.toByteArray())
                    val h = (Privacidad.abrir(app, m) ?: throw IOException("No se pudo leer")).use { Cifrado.cifrar(it, ficha, clave, salida) }
                    salida.flush()
                    fd.fileDescriptor.sync()
                    h
                }
                c.abrir(uri, "r").use { Cifrado.Lector(FileInputStream(it.fileDescriptor).channel, clave).copiar(null) }.contentEquals(huella)
            } catch (e: Exception) {
                false
            }
            if (bien) buenos += m else c.borrar(uri)
        }
        val lista = leerLista(clave)
        withContext(Dispatchers.Main) {
            elementos = lista
            if (buenos.size < medios.size) aviso = R.string.boveda_no_todos
            if (buenos.isNotEmpty()) alGuardar(buenos)
        }
    }

    /** Devuelve los archivos a la galería y, solo si quedaron idénticos, los quita de la bóveda. */
    fun sacar(g: Guardado, alTerminar: () -> Unit) = trabajar(R.string.boveda_error) {
        val c = carpeta!!
        val clave = maestra ?: return@trabajar
        val app = getApplication<Application>()
        c.abrir(g.uri, "r").use { fd ->
            val lector = Cifrado.Lector(FileInputStream(fd.fileDescriptor).channel, clave)
            var huella = ByteArray(0)
            val nuevo = Organizar.crear(app, g.ficha.nombre, g.ficha.mime, "Pictures/Alkoba/") { huella = lector.copiar(it) }
            val suma = MessageDigest.getInstance("SHA-256")
            app.contentResolver.openInputStream(nuevo)!!.use { e ->
                val b = ByteArray(256 * 1024)
                while (true) {
                    val n = e.read(b)
                    if (n < 0) break
                    suma.update(b, 0, n)
                }
            }
            // Android puede ocultarnos la ubicación al releer una foto; en ese caso no coincide y se conserva la cifrada.
            if (suma.digest().contentEquals(huella)) c.borrar(g.uri)
        }
        val lista = leerLista(clave)
        withContext(Dispatchers.Main) {
            elementos = lista
            alTerminar()
        }
    }

    fun borrar(g: Guardado) = trabajar(R.string.boveda_error) {
        carpeta!!.borrar(g.uri)
        withContext(Dispatchers.Main) { elementos = elementos.filter { it !== g } }
    }

    /** Para fotos: el contenido solo pasa por la memoria. */
    suspend fun contenido(g: Guardado): ByteArray? = withContext(Dispatchers.IO) {
        val clave = maestra ?: return@withContext null
        try {
            carpeta!!.abrir(g.uri, "r").use { fd ->
                val l = Cifrado.Lector(FileInputStream(fd.fileDescriptor).channel, clave)
                ByteArrayOutputStream(l.tamano.coerceAtMost(Int.MAX_VALUE.toLong()).toInt()).also { l.copiar(it) }.toByteArray()
            }
        } catch (e: IOException) {
            null
        } catch (e: OutOfMemoryError) {
            null
        }
    }

    fun fuente(g: Guardado): MediaDataSource {
        val fd = carpeta!!.abrir(g.uri, "r")
        val lector = Cifrado.Lector(FileInputStream(fd.fileDescriptor).channel, maestra!!)
        return object : MediaDataSource() {
            override fun readAt(position: Long, buffer: ByteArray, offset: Int, size: Int): Int =
                if (size == 0) 0 else lector.leer(position, buffer, offset, size)
            override fun getSize() = lector.tamano
            override fun close() = fd.close()
        }
    }

    fun cerrar() {
        if (ocupada != null) {
            cerrarAlTerminar = true
            return
        }
        cerrarAlTerminar = false
        maestra?.fill(0)
        maestra = null
        elementos = emptyList()
        if (estado == Estado.ABIERTA) estado = Estado.CERRADA
    }

    private fun trabajar(siFalla: Int?, accion: suspend () -> Unit) {
        if (ocupada != null) return
        ocupada = ""
        viewModelScope.launch {
            try {
                withContext(Dispatchers.IO) { accion() }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                if (siFalla != null) aviso = siFalla
            } finally {
                ocupada = null
                if (cerrarAlTerminar) cerrar()
            }
        }
    }

    companion object {
        const val CABECERA = "boveda.ktools"
        const val EXTENSION = ".kta"
    }
}
