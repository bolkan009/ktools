package dev.ktools.archivos

import java.io.File

/** Reparte una pantalla en rectángulos: cuanto más ocupa algo, más grande es el suyo. */
object Mapa {
    class Parte(val entrada: Entrada, val bytes: Long)
    class Caja(val indice: Int, val x: Float, val y: Float, val ancho: Float, val alto: Float)

    /** Lo que hay en [carpeta], de mayor a menor y también lo oculto. Lo que no ocupa nada no se dibuja. */
    fun de(carpeta: File, tamanos: Map<String, Long>): List<Parte>? = carpeta.listFiles()
        ?.filter { it.name != Papelera.NOMBRE }
        ?.map { f -> Entrada.de(f).let { Parte(it, if (it.esCarpeta) tamanos[it.ruta] ?: 0 else it.tamano) } }
        ?.filter { it.bytes > 0 }?.sortedByDescending { it.bytes }

    /** Cuántos caben sin volverse motas: los que ocupan al menos [minimo] del total, y nunca más de [maximo]. */
    fun visibles(partes: List<Parte>, minimo: Float = .004f, maximo: Int = 40): Int {
        val total = partes.sumOf { it.bytes }
        return partes.take(maximo).count { it.bytes >= total * minimo.toDouble() }
    }

    /**
     * Rectángulos lo más cuadrados posible («squarified treemap», de Bruls, Huizing y Van Wijk).
     * [pesos] va de mayor a menor y todos son positivos.
     */
    fun repartir(pesos: List<Long>, ancho: Float, alto: Float): List<Caja> {
        val total = pesos.sumOf { it.toDouble() }
        if (total <= 0 || ancho <= 0 || alto <= 0) return emptyList()
        val areas = pesos.map { it / total * ancho * alto }
        val cajas = ArrayList<Caja>()
        var x = 0.0
        var y = 0.0
        var w = ancho.toDouble()
        var h = alto.toDouble()
        var i = 0
        while (i < areas.size) {
            val lado = minOf(w, h)
            var fin = i + 1
            var suma = areas[i]
            // Se llena una fila mientras la forma de sus rectángulos mejore.
            while (fin < areas.size && peor(areas[i], areas[fin], suma + areas[fin], lado) <= peor(areas[i], areas[fin - 1], suma, lado)) suma += areas[fin++]
            val grosor = if (lado > 0) suma / lado else 0.0
            var avance = 0.0
            for (k in i until fin) {
                val largo = if (grosor > 0) areas[k] / grosor else 0.0
                cajas += if (w >= h) Caja(k, x.toFloat(), (y + avance).toFloat(), grosor.toFloat(), largo.toFloat())
                else Caja(k, (x + avance).toFloat(), y.toFloat(), largo.toFloat(), grosor.toFloat())
                avance += largo
            }
            if (w >= h) { x += grosor; w = (w - grosor).coerceAtLeast(0.0) } else { y += grosor; h = (h - grosor).coerceAtLeast(0.0) }
            i = fin
        }
        return cajas
    }

    /** La proporción más alargada de una fila; 1 sería un cuadrado. */
    private fun peor(mayor: Double, menor: Double, suma: Double, lado: Double): Double {
        val l = lado * lado
        val s = suma * suma
        return maxOf(l * mayor / s, s / (l * menor))
    }
}
