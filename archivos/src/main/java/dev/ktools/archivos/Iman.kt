package dev.ktools.archivos

import java.util.Calendar

/** Entiende una frase de búsqueda aquí mismo, sin red: meses, tipos, «hoy», «lo más pesado», «repetidos»… y si no, palabras del nombre. */
class Iman private constructor(
    private val pruebas: List<(Entrada) -> Boolean>, val ideas: List<Idea>, val pesado: Boolean, val repetidos: Boolean, val papelera: Boolean,
) {
    /** Lo que se entendió, para enseñarlo: una clave conocida, un mes (de 0 a 11) o la palabra tal cual. */
    sealed interface Idea {
        data class Conocida(val clave: String) : Idea
        data class Mes(val n: Int) : Idea
        data class Palabra(val texto: String) : Idea
    }

    fun vale(e: Entrada) = pruebas.all { it(e) }

    /** Lo más nuevo primero, o lo más grande si se pidió. */
    fun buscar(todos: List<Entrada>): List<Entrada> = todos.filter(::vale)
        .let { l -> if (pesado) l.sortedByDescending { it.tamano }.take(12) else l.sortedByDescending { it.fecha }.take(MAXIMO) }

    companion object {
        const val MAXIMO = 150
        private const val DIA = 86_400_000L
        private val MESES = listOf(
            "enero febrero marzo abril mayo junio julio agosto septiembre octubre noviembre diciembre".split(' '),
            "january february march april may june july august september october november december".split(' '),
        )
        private val NADA = ("esta este estas estos lo this these de del la las los el lo mis mi en con que mas y a un una unos unas por para mes archivo archivos busca buscar encuentra muestra " +
            "the of my from in on and for with most file files find show month").split(' ').toSet()

        private class Tema(patron: String, val clave: String, val vale: (Entrada, Long, Long) -> Boolean) { val patron = Regex(patron) }

        // [ahora] y [hoy], el comienzo de este día.
        private val TEMAS = listOf(
            Tema("^(foto|imagen|image|photo|picture)", "imagen") { e, _, _ -> e.tipo == Tipo.IMAGEN },
            Tema("^video", "video") { e, _, _ -> e.tipo == Tipo.VIDEO },
            Tema("^(musica|cancion|audio|music|song)", "audio") { e, _, _ -> e.tipo == Tipo.AUDIO },
            Tema("^document", "documento") { e, _, _ -> e.tipo == Tipo.DOCUMENTO },
            Tema("^(zips?$|comprimid|compress)", "comprimido") { e, _, _ -> e.tipo == Tipo.COMPRIMIDO },
            Tema("^(apks?|apps?)$", "apk") { e, _, _ -> e.tipo == Tipo.APK },
            Tema("^(hoy|today)$", "hoy") { e, _, hoy -> e.fecha >= hoy },
            Tema("^(ayer|yesterday)$", "ayer") { e, _, hoy -> e.fecha in diaAntes(hoy) until hoy },
            Tema("^(semana|week)$", "semana") { e, ahora, _ -> ahora - e.fecha < 7 * DIA },
            Tema("^(reciente|recent|nuev[oa]s?$|new$)", "reciente") { e, ahora, _ -> ahora - e.fecha < 14 * DIA },
        )

        private fun diaAntes(hoy: Long) = Calendar.getInstance().apply { timeInMillis = hoy; add(Calendar.DAY_OF_MONTH, -1) }.timeInMillis

        /** null si no se pidió nada. */
        fun entender(frase: String, ahora: Long = System.currentTimeMillis()): Iman? {
            val pruebas = ArrayList<(Entrada) -> Boolean>()
            val ideas = ArrayList<Idea>()
            var pesado = false
            var repetidos = false
            var papelera = false
            val hoy = Campo.diaDe(ahora).first
            val c = Calendar.getInstance()
            // Una sola palabra se busca siempre también por el nombre: «mayo» puede ser el mes o «Mayordomo.pdf».
            for (t in sinTildes(frase.trim()).lowercase().split(SEPARA)) {
                if (t.isEmpty() || t in NADA) continue
                val mes = if (t.length > 2) MESES.firstNotNullOfOrNull { l -> l.indexOfFirst { it.startsWith(t) }.takeIf { it >= 0 } } else null
                val tema = TEMAS.firstOrNull { it.patron.containsMatchIn(t) }
                when {
                    mes != null -> {
                        pruebas += { e -> c.timeInMillis = e.fecha; c.get(Calendar.MONTH) == mes || sinTildes(e.nombre).lowercase().contains(t) }
                        ideas += Idea.Mes(mes)
                    }
                    t.startsWith("pesad") || t.startsWith("grande") || t in PESADO -> { pesado = true; ideas += Idea.Conocida("pesado") }
                    t.startsWith("papelera") || t == "trash" -> { papelera = true; ideas += Idea.Conocida("papelera") }
                    t.startsWith("repetid") || t.startsWith("duplica") -> { repetidos = true; ideas += Idea.Conocida("repetidos") }
                    tema != null -> { pruebas += { e -> tema.vale(e, ahora, hoy) }; ideas += Idea.Conocida(tema.clave) }
                    else -> {
                        // «facturas» encuentra «Factura luz.pdf», y también vale el nombre de la carpeta.
                        val raiz = if (t.length > 4) t.removeSuffix("s") else t
                        pruebas += { e -> e.nombre.let { sinTildes(it).lowercase().contains(raiz) } || sinTildes(e.ruta.substringBeforeLast('/').substringAfterLast('/')).lowercase().contains(raiz) }
                        ideas += Idea.Palabra(t)
                    }
                }
            }
            return if (ideas.isEmpty()) null else Iman(pruebas, ideas, pesado, repetidos, papelera)
        }

        private val SEPARA = Regex("[^\\p{L}\\p{N}]+")
        private val PESADO = setOf("biggest", "largest", "heaviest", "large", "big")

        /** Lo que más se parece: mismo tipo, y cerca en fecha, tamaño, carpeta y nombre. */
        fun parecidos(a: Entrada, todos: List<Entrada>): List<Entrada> {
            fun carpeta(e: Entrada) = e.ruta.substringBeforeLast('/')
            fun inicio(e: Entrada) = e.nombre.split(' ', '_', '-').first()
            return todos.filter { it.tipo == a.tipo && it.ruta != a.ruta }.map { o ->
                val lejos = kotlin.math.abs(o.fecha - a.fecha) / DIA / 30f + kotlin.math.abs(kotlin.math.ln((o.tamano + 1f) / (a.tamano + 1f))) +
                    (if (carpeta(o) == carpeta(a)) 0 else 1) - if (inicio(o) == inicio(a)) 2 else 0
                o to lejos
            }.sortedBy { it.second }.take(7).map { it.first }.let { listOf(a) + it.take(6) }
        }
    }
}
