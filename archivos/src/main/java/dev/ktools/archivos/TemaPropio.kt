package dev.ktools.archivos

import dev.ktools.core.TemaCampo

/** El campo con los colores de cualquier tema de la app. Con el de Puntos en oscuro sale exactamente el del prototipo. */
class TemaPropio(
    override val id: String, override val nombre: String, override val fondo: Int, override val tinta: Int, override val sobreTinta: Int,
    override val pieza: Int, override val suave: Int, private val acento: Int, override val rotulo: Int,
) : TemaCampo {
    override val media = mezclar(suave, tinta, .27f)
    override val claro = mezclar(suave, tinta, .55f)
    override val linea = mezclar(fondo, suave, .65f)
    // Sobre un fondo claro, la trama necesita algo más de cuerpo para verse igual.
    override val base = if (luz(fondo) > .5f) .17f else .13f
    override val roto = false
    override val aurora = false
    override fun titulo(x: Float, y: Float, t: Float) = tinta
    override fun ac(t: Float) = acento
    override fun vivo(t: Float) = acento
    override fun ico(x: Float, y: Float, t: Float) = tinta
    override fun malla(x: Float, y: Float, t: Float, w: Float, q: Float, oy: Float) = tinta
    override fun archivo(tipo: String, i: Int, n: Int, x: Float, y: Float, t: Float) = tinta
    override fun trama(x: Int, y: Int, b: Float, t: Float) = tinta
    override fun canal(cual: String, x: Float, y: Float, t: Float) = when (cual) {
        "choque", "marea", "estrella", "pc" -> acento
        "linea" -> linea
        else -> tinta
    }

    companion object {
        fun mezclar(a: Int, b: Int, t: Float): Int {
            fun c(d: Int) = ((a shr d and 255) + ((b shr d and 255) - (a shr d and 255)) * t + .5f).toInt()
            return (0xFF shl 24) or (c(16) shl 16) or (c(8) shl 8) or c(0)
        }

        fun luz(c: Int) = ((c shr 16 and 255) * .3f + (c shr 8 and 255) * .59f + (c and 255) * .11f) / 255
    }
}
