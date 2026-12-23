package dev.ktools.archivos

import android.content.ContentProvider
import android.content.ContentValues
import android.content.Context
import android.database.MatrixCursor
import android.net.Uri
import android.os.Handler
import android.os.HandlerThread
import android.os.ParcelFileDescriptor
import android.os.ProxyFileDescriptorCallback
import android.os.storage.StorageManager
import android.provider.OpenableColumns
import android.system.ErrnoException
import android.system.OsConstants
import java.io.FileInputStream
import java.io.FileNotFoundException
import java.io.IOException
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

/**
 * Enseña un archivo de una carpeta cifrada a otra app sin escribirlo nunca descifrado: se descifra trozo a trozo, en
 * memoria, según lo va leyendo. Solo funciona con la dirección al azar que se crea al abrirlo, y solo para la app elegida.
 */
class ProveedorCifrado : ContentProvider() {
    private class Prestado(val boveda: Boveda, val guardado: Boveda.Guardado, val nombre: String, val mime: String)

    private val hilo by lazy { Handler(HandlerThread("cifrado").apply { start() }.looper) }

    override fun onCreate() = true

    private fun de(uri: Uri): Prestado? = uri.lastPathSegment?.let { prestados[it] }

    override fun getType(uri: Uri): String? = de(uri)?.mime

    override fun query(uri: Uri, columnas: Array<out String>?, s: String?, a: Array<out String>?, o: String?): MatrixCursor? {
        val p = de(uri) ?: return null
        val nombres = (columnas ?: arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE))
            .filter { it == OpenableColumns.DISPLAY_NAME || it == OpenableColumns.SIZE }
        return MatrixCursor(nombres.toTypedArray(), 1).apply {
            addRow(nombres.map { if (it == OpenableColumns.SIZE) p.guardado.tamano else p.nombre })
        }
    }

    override fun openFile(uri: Uri, modo: String): ParcelFileDescriptor {
        if (modo != "r") throw SecurityException("Solo lectura")
        val p = de(uri) ?: throw FileNotFoundException()
        val entrada = FileInputStream(p.guardado.archivo)
        try {
            val lector = p.boveda.lector(entrada)
            return context!!.getSystemService(StorageManager::class.java).openProxyFileDescriptor(
                ParcelFileDescriptor.MODE_READ_ONLY,
                object : ProxyFileDescriptorCallback() {
                    override fun onGetSize() = lector.tamano

                    override fun onRead(pos: Long, cuantos: Int, destino: ByteArray): Int {
                        try {
                            var n = 0
                            while (n < cuantos) {
                                val leidos = lector.leer(pos + n, destino, n, cuantos - n)
                                if (leidos <= 0) break
                                n += leidos
                            }
                            return n
                        } catch (e: IOException) {
                            throw ErrnoException("onRead", OsConstants.EIO)
                        }
                    }

                    override fun onRelease() = entrada.close()
                },
                hilo,
            )
        } catch (e: IOException) {
            entrada.close()
            throw FileNotFoundException(e.message)
        }
    }

    override fun insert(uri: Uri, v: ContentValues?): Uri? = null
    override fun update(uri: Uri, v: ContentValues?, s: String?, a: Array<out String>?) = 0
    override fun delete(uri: Uri, s: String?, a: Array<out String>?) = 0

    companion object {
        private val prestados = ConcurrentHashMap<String, Prestado>()

        fun prestar(contexto: Context, boveda: Boveda, e: Boveda.Elemento): Uri {
            olvidar()
            val id = UUID.randomUUID().toString()
            prestados[id] = Prestado(boveda.copia(), e.guardado!!, e.nombre, Abrir.mime(e.nombre))
            return Uri.Builder().scheme("content").authority("${contexto.packageName}.cifrado").appendPath(id).build()
        }

        /** Lo que ya se está leyendo sigue abierto, pero nadie puede volver a abrirlo. */
        fun olvidar() {
            prestados.values.forEach { it.boveda.cerrar() }
            prestados.clear()
        }
    }
}
