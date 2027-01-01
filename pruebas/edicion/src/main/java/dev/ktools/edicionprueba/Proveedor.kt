package dev.ktools.edicionprueba

import android.content.ContentProvider
import android.content.ContentValues
import android.net.Uri
import android.os.ParcelFileDescriptor
import java.io.FileNotFoundException

/** Entrega un paquete con un tema inventado, como lo haría la edición de verdad. */
class Proveedor : ContentProvider() {
    override fun onCreate() = true
    override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor {
        if (uri.path != "/paquete.json" || mode != "r") throw FileNotFoundException()
        val datos = context!!.assets.open("paquete.json").readBytes()
        return openPipeHelper(uri, "application/json", null, datos) { fin, _, _, _, d -> ParcelFileDescriptor.AutoCloseOutputStream(fin).use { it.write(d!!) } }
    }
    override fun getType(uri: Uri) = "application/json"
    override fun query(uri: Uri, projection: Array<String>?, selection: String?, selectionArgs: Array<String>?, sortOrder: String?) = null
    override fun insert(uri: Uri, values: ContentValues?) = null
    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<String>?) = 0
    override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<String>?) = 0
}
