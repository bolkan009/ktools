package dev.ktools.archivos

/** A qué velocidad va una operación y cuánto le queda. Los tiempos van en milisegundos. */
class Ritmo(var total: Long, private val inicio: Long) {
    var hechos = 0L
        private set
    private val muestras = ArrayDeque<LongArray>() // cuándo, cuánto iba

    init { muestras += longArrayOf(inicio, 0) }

    fun sumar(bytes: Long) { hechos += bytes }

    /** Bytes por segundo de los últimos segundos. 0 mientras no haya bastante para decir algo cierto. */
    fun porSegundo(ahora: Long): Long {
        if (ahora - muestras.last()[0] >= 200) muestras += longArrayOf(ahora, hechos)
        while (muestras.size > 2 && ahora - muestras[1][0] >= VENTANA) muestras.removeFirst()
        val (cuando, iba) = muestras.first()
        return if (ahora - cuando < 1000) 0 else (hechos - iba) * 1000 / (ahora - cuando)
    }

    /** Segundos que faltan, o -1 si aún no se sabe. */
    fun restan(ahora: Long): Long {
        val v = porSegundo(ahora)
        return if (total <= 0 || v <= 0 || ahora - inicio < 2000) -1 else ((total - hechos).coerceAtLeast(0) + v - 1) / v
    }

    /** La media de toda la operación, o 0 si duró tan poco que no dice nada. */
    fun media(ahora: Long): Long = if (ahora - inicio < 1500) 0 else hechos * 1000 / (ahora - inicio)

    private companion object {
        const val VENTANA = 4000
    }
}
