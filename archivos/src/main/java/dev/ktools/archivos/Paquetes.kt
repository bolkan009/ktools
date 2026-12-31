package dev.ktools.archivos

import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import dev.ktools.core.Paquete
import dev.ktools.core.TemaCampo
import dev.ktools.core.leerPaquete
import java.io.ByteArrayOutputStream

/** Un paquete de temas instalado aparte, ya leído y comprobado. */
class PaqueteLeido(val temas: List<TemaCampo>, val marcos: Marcos, val carta: String?)

/**
 * Busca el paquete de temas. Solo son datos: se leen, nunca se ejecutan, y solo si lo firmó quien firmó esta app.
 * Ante cualquier problema la app sigue con lo suyo, como si no hubiera paquete.
 */
object Paquetes {
    private const val APP = "io.github.bolkan009.alkoba.edicionk"

    /** true si [paquete] está instalado y lleva la misma firma que esta app. */
    fun deCasa(contexto: Context, paquete: String): Boolean =
        contexto.packageManager.checkSignatures(contexto.packageName, paquete) == PackageManager.SIGNATURE_MATCH

    fun buscar(contexto: Context): PaqueteLeido? = try {
        if (!deCasa(contexto, APP)) null else leer(contexto)
    } catch (e: Exception) {
        null
    } catch (e: OutOfMemoryError) {
        null
    }

    private fun leer(contexto: Context): PaqueteLeido? {
        val idioma = contexto.resources.configuration.locales[0].language
        val p = leerPaquete(pedir(contexto, "paquete.json", Paquete.MAX_JSON)?.decodeToString() ?: return null, idioma) ?: return null
        val dibujos = Paquete.PIEZAS.associateWith { pieza -> (1..Paquete.VERSIONES).mapNotNull { dibujo(contexto, Paquete.dibujo(pieza, it)) } }.filterValues { it.isNotEmpty() }
        return PaqueteLeido(p.temas, Marcos(dibujos), pedir(contexto, Paquete.CARTA, Paquete.MAX_CARTA)?.decodeToString()?.trim()?.ifEmpty { null })
    }

    /** null si no está o si se pasa de [tope]. */
    private fun pedir(contexto: Context, ruta: String, tope: Int): ByteArray? = runCatching {
        contexto.contentResolver.openInputStream(Uri.parse("content://$APP.paquete/$ruta"))?.use { e ->
            val salida = ByteArrayOutputStream()
            val trozo = ByteArray(8192)
            while (true) {
                val n = e.read(trozo)
                if (n < 0) break
                if (salida.size() + n > tope) return@use null
                salida.write(trozo, 0, n)
            }
            salida.toByteArray()
        }
    }.getOrNull()

    private fun dibujo(contexto: Context, ruta: String): Bitmap? {
        val datos = pedir(contexto, ruta, Paquete.MAX_PNG) ?: return null
        val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(datos, 0, datos.size, o)
        if (o.outWidth !in 2..Paquete.MAX_LADO || o.outHeight !in 2..Paquete.MAX_LADO) return null
        return BitmapFactory.decodeByteArray(datos, 0, datos.size)
    }
}
