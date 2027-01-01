package dev.ktools.galeria

import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import androidx.compose.material3.ColorScheme
import androidx.compose.ui.graphics.toArgb
import dev.ktools.core.Paquete
import dev.ktools.core.Tema
import dev.ktools.core.TemaCampo
import dev.ktools.core.leerPaquete
import java.io.ByteArrayOutputStream

/**
 * Alkoba, edición K: una app aparte que solo trae temas y que también usa Alkoba Archivos. Sin ella, la galería lleva el tema oscuro y el claro;
 * con ella, todos. Solo son datos: se leen, nunca se ejecutan, y solo si los firmó quien firmó esta app.
 * Ante cualquier problema la galería sigue con lo suyo.
 */
class EdicionK(val temas: List<TemaCampo>) {
    companion object {
        private const val APP = "io.github.bolkan009.alkoba.edicionk"

        /** null si no está instalada o no es la auténtica. */
        fun buscar(contexto: Context): EdicionK? = try {
            if (contexto.packageManager.checkSignatures(contexto.packageName, APP) != PackageManager.SIGNATURE_MATCH) null
            else EdicionK(leer(contexto)?.let { leerPaquete(it, contexto.resources.configuration.locales[0].language) }?.temas.orEmpty())
        } catch (e: Exception) {
            null
        }

        private fun leer(contexto: Context): String? = runCatching {
            contexto.contentResolver.openInputStream(Uri.parse("content://$APP.paquete/paquete.json"))?.use { e ->
                val salida = ByteArrayOutputStream()
                val trozo = ByteArray(8192)
                while (true) {
                    val n = e.read(trozo)
                    if (n < 0) break
                    if (salida.size() + n > Paquete.MAX_JSON) return@use null
                    salida.write(trozo, 0, n)
                }
                salida.toByteArray().decodeToString()
            }
        }.getOrNull()
    }
}

/** El tema con el que se pinta: sin Edición K, siempre el de la app. Lo elegido no se olvida, por si vuelve a instalarse. */
fun temaQueToca(elegido: Tema, edicion: EdicionK?): Tema = if (edicion != null) elegido else Tema.PUNTOS

/** Los colores del campo de puntos cuando el tema es de los de la app. */
fun temaDelCampo(tema: Tema, oscura: Boolean, c: ColorScheme): TemaCampo =
    if (tema == Tema.PUNTOS && oscura) TemaPropio("PUNTOS-oscuro", 0xFF000000.toInt(), -1, 0xFF000000.toInt(), 0xFF1B1B1D.toInt(), 0xFFB4B4B4.toInt(), 0xFFFF2B2B.toInt(), 0xFFFF6B66.toInt())
    else TemaPropio(
        "${tema.name}-$oscura", c.background.toArgb(), c.onBackground.toArgb(), c.background.toArgb(), c.surfaceVariant.toArgb(), c.onSurfaceVariant.toArgb(),
        c.secondary.toArgb(), c.tertiary.toArgb(),
    )

private class TemaPropio(
    override val id: String, override val fondo: Int, override val tinta: Int, override val sobreTinta: Int,
    override val pieza: Int, override val suave: Int, private val acento: Int, override val rotulo: Int,
) : TemaCampo {
    override val nombre = id
    override val media = mezclar(suave, tinta, .27f)
    override val claro = mezclar(suave, tinta, .55f)
    override val linea = mezclar(fondo, suave, .65f)
    // Sobre un fondo claro, la trama necesita algo más de cuerpo para verse igual.
    override val base = if (luz(fondo) > .5f) .2f else .15f
    override val roto = false
    override val aurora = false
    override fun titulo(x: Float, y: Float, t: Float) = tinta
    override fun ac(t: Float) = acento
    override fun vivo(t: Float) = acento
    override fun ico(x: Float, y: Float, t: Float) = tinta
    override fun malla(x: Float, y: Float, t: Float, w: Float, q: Float, oy: Float) = tinta
    override fun archivo(tipo: String, i: Int, n: Int, x: Float, y: Float, t: Float) = tinta
    override fun trama(x: Int, y: Int, b: Float, t: Float) = tinta
    override fun canal(cual: String, x: Float, y: Float, t: Float) = if (cual == "linea") linea else if (cual == "bolsillo") tinta else acento
}

fun mezclar(a: Int, b: Int, t: Float): Int {
    fun c(d: Int) = ((a shr d and 255) + ((b shr d and 255) - (a shr d and 255)) * t + .5f).toInt()
    return (0xFF shl 24) or (c(16) shl 16) or (c(8) shl 8) or c(0)
}

fun luz(c: Int) = ((c shr 16 and 255) * .3f + (c shr 8 and 255) * .59f + (c and 255) * .11f) / 255

/** El color del punto de una foto, a partir de sus píxeles: pesan más los vivos, para que un atardecer no salga gris. */
fun colorDe(px: IntArray): Int {
    var r = 0.0; var g = 0.0; var b = 0.0; var total = 0.0
    for (c in px) {
        val cr = c shr 16 and 255; val cg = c shr 8 and 255; val cb = c and 255
        val peso = .15 + (maxOf(cr, cg, cb) - minOf(cr, cg, cb)) / 255.0
        r += cr * peso; g += cg * peso; b += cb * peso; total += peso
    }
    if (total == 0.0) return 0xFF808080.toInt()
    val media = (0xFF shl 24) or ((r / total).toInt() shl 16) or ((g / total).toInt() shl 8) or (b / total).toInt()
    // Ni tan oscuro ni tan claro que se pierda en el fondo.
    val l = luz(media)
    return if (l < .42f) mezclar(media, -1, (.42f - l) / (1 - l)) else if (l > .78f) mezclar(media, 0xFF000000.toInt(), (l - .78f) / l) else media
}
