package dev.ktools.core

import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.runtime.remember
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.sp

private val FuentePuntos = FontFamily(Font(R.font.doto, FontWeight.Black))

@OptIn(ExperimentalTextApi::class)
private val FuenteRoboto = FontFamily(
    listOf(FontWeight.Normal, FontWeight.Medium, FontWeight.SemiBold, FontWeight.Bold).map {
        Font(R.font.roboto, it, variationSettings = FontVariation.Settings(FontVariation.weight(it.weight)))
    },
)
private val LocalLetra = staticCompositionLocalOf { Letra.PUNTOS }

/** Forma de las pantallas: la propia de la serie o la clásica de Material. */
val LocalEstilo = staticCompositionLocalOf { Estilo.ORIGINAL }

/** Colores de un tema. Todos los textos cumplen un contraste mínimo de 4.5:1 (WCAG AA). */
class Tonos(
    fondo: Long, tarjeta: Long, texto: Long, suave: Long,
    acento: Long, sobreAcento: Long, acentoTexto: Long, boton: Long, sobreBoton: Long,
) {
    val fondo = Color(fondo)
    val tarjeta = Color(tarjeta)
    val texto = Color(texto)
    val suave = Color(suave)
    val acento = Color(acento)
    val sobreAcento = Color(sobreAcento)
    val acentoTexto = Color(acentoTexto)
    val boton = Color(boton)
    val sobreBoton = Color(sobreBoton)
}

/** El nombre de cada tema se guarda en los ajustes: no cambiarlos. */
enum class Tema(val nombre: Int, val claro: Tonos?, val oscuro: Tonos?) {
    PUNTOS(
        R.string.tema_puntos,
        Tonos(0xFFFFFFFF, 0xFFF0F0F2, 0xFF0A0A0A, 0xFF5A5A60, 0xFFD71921, 0xFFFFFFFF, 0xFFC4141C, 0xFF0A0A0A, 0xFFFFFFFF),
        Tonos(0xFF000000, 0xFF1A1A1C, 0xFFFFFFFF, 0xFFB4B4BA, 0xFFD71921, 0xFFFFFFFF, 0xFFFF6B66, 0xFFFFFFFF, 0xFF000000),
    ),
    /** Azul y grises neutros, como las apps que ya vienen en el teléfono. */
    CLASICO(
        R.string.tema_clasico,
        Tonos(0xFFFFFFFF, 0xFFEEF1F6, 0xFF1F1F1F, 0xFF55595E, 0xFF0B57D0, 0xFFFFFFFF, 0xFF0B57D0, 0xFF0B57D0, 0xFFFFFFFF),
        Tonos(0xFF131314, 0xFF282A2C, 0xFFE3E3E3, 0xFFC4C7C5, 0xFFA8C7FA, 0xFF062E6F, 0xFFA8C7FA, 0xFFA8C7FA, 0xFF062E6F),
    ),
    MEDIANOCHE(
        R.string.tema_medianoche,
        Tonos(0xFFF5F8FF, 0xFFE4EBFA, 0xFF0E1A33, 0xFF4C5A78, 0xFF2F5FD0, 0xFFFFFFFF, 0xFF2450B8, 0xFF2F5FD0, 0xFFFFFFFF),
        Tonos(0xFF0A1020, 0xFF18223A, 0xFFE8EEFF, 0xFFA3B0CE, 0xFF7FA6FF, 0xFF0A1020, 0xFF93B4FF, 0xFF7FA6FF, 0xFF0A1020),
    ),
    BOSQUE(
        R.string.tema_bosque,
        Tonos(0xFFF6F9F4, 0xFFE3ECDF, 0xFF14211A, 0xFF4B5E50, 0xFF2E7D4F, 0xFFFFFFFF, 0xFF24683F, 0xFF2E7D4F, 0xFFFFFFFF),
        Tonos(0xFF0B130E, 0xFF18251C, 0xFFE6F1E8, 0xFFA2B5A6, 0xFF7CCB97, 0xFF0B130E, 0xFF8AD6A4, 0xFF7CCB97, 0xFF0B130E),
    ),
    ARENA(
        R.string.tema_arena,
        Tonos(0xFFFBF6EE, 0xFFF0E6D6, 0xFF2A1E14, 0xFF6B5746, 0xFFB5522B, 0xFFFFFFFF, 0xFF9C4320, 0xFFB5522B, 0xFFFFFFFF),
        Tonos(0xFF17110C, 0xFF281E16, 0xFFF7EBDD, 0xFFC4AE99, 0xFFF09A6C, 0xFF17110C, 0xFFF5A67C, 0xFFF09A6C, 0xFF17110C),
    ),
    LILA(
        R.string.tema_lila,
        Tonos(0xFFFAF6FD, 0xFFECE2F5, 0xFF22162E, 0xFF62516F, 0xFF8045B5, 0xFFFFFFFF, 0xFF6F38A2, 0xFF8045B5, 0xFFFFFFFF),
        Tonos(0xFF120C18, 0xFF231930, 0xFFF2E8FA, 0xFFB8A6C8, 0xFFC99BF0, 0xFF120C18, 0xFFD2AAF4, 0xFFC99BF0, 0xFF120C18),
    ),
    CEREZO(
        R.string.tema_cerezo,
        Tonos(0xFFFFF6F8, 0xFFFAE3E9, 0xFF301820, 0xFF74525D, 0xFFBF3B66, 0xFFFFFFFF, 0xFFA82E56, 0xFFBF3B66, 0xFFFFFFFF),
        Tonos(0xFF170C10, 0xFF2A181F, 0xFFFBE8ED, 0xFFC9A5B0, 0xFFFF8FB0, 0xFF170C10, 0xFFFF9DBA, 0xFFFF8FB0, 0xFF170C10),
    ),

    OCEANO(
        R.string.tema_oceano,
        Tonos(0xFFF3FAFB, 0xFFDDEEF1, 0xFF0C2227, 0xFF47626A, 0xFF00697A, 0xFFFFFFFF, 0xFF005F6E, 0xFF00697A, 0xFFFFFFFF),
        Tonos(0xFF071316, 0xFF13262B, 0xFFE1F3F6, 0xFF9DB9BF, 0xFF5CD0E3, 0xFF071316, 0xFF74D8E8, 0xFF5CD0E3, 0xFF071316),
    ),
    /** Solo grises, sin color de acento. */
    GRAFITO(
        R.string.tema_grafito,
        Tonos(0xFFF7F7F8, 0xFFE6E7EA, 0xFF17181A, 0xFF54575D, 0xFF3A3D42, 0xFFFFFFFF, 0xFF3A3D42, 0xFF26282C, 0xFFFFFFFF),
        Tonos(0xFF121315, 0xFF232528, 0xFFECEDEF, 0xFFAEB1B7, 0xFFD5D8DD, 0xFF17181A, 0xFFD5D8DD, 0xFFECEDEF, 0xFF17181A),
    ),
    /** Para leer mejor: textos por encima de 9:1 (WCAG AAA). */
    CONTRASTE(
        R.string.tema_contraste,
        Tonos(0xFFFFFFFF, 0xFFEDEDED, 0xFF000000, 0xFF262626, 0xFF0033A0, 0xFFFFFFFF, 0xFF0033A0, 0xFF000000, 0xFFFFFFFF),
        Tonos(0xFF000000, 0xFF1F1F1F, 0xFFFFFFFF, 0xFFE6E6E6, 0xFFFFE14D, 0xFF000000, 0xFFFFE14D, 0xFFFFE14D, 0xFF000000),
    ),

    /** Colores del fondo de pantalla. Android 12 o posterior. */
    TELEFONO(R.string.tema_telefono, null, null);

    companion object {
        val disponibles: List<Tema>
            get() = entries.filter { it != TELEFONO || Build.VERSION.SDK_INT >= Build.VERSION_CODES.S }
    }
}

enum class Modo(val nombre: Int) {
    AUTOMATICO(R.string.modo_automatico),
    CLARO(R.string.modo_claro),
    OSCURO(R.string.modo_oscuro),
}

/** PUNTOS solo cambia los títulos: en textos pequeños costaría leerla. */
enum class Letra(val nombre: Int) {
    PUNTOS(R.string.letra_puntos),
    SISTEMA(R.string.letra_sistema),
    ROBOTO(R.string.letra_roboto),
}

/** Cada estilo trae sus colores y su letra, que después se pueden cambiar por separado. */
enum class Estilo(val nombre: Int, val tema: Tema, val letra: Letra) {
    ORIGINAL(R.string.estilo_original, Tema.PUNTOS, Letra.PUNTOS),
    CLASICO(R.string.estilo_clasico, Tema.CLASICO, Letra.ROBOTO),
}

/** Apariencia elegida. Se guarda solo en el teléfono. */
class Apariencia(contexto: Context) {
    private val prefs = contexto.applicationContext.getSharedPreferences("apariencia", Context.MODE_PRIVATE)

    var tema by mutableStateOf(
        Tema.disponibles.firstOrNull { it.name == prefs.getString("tema", null) } ?: Tema.PUNTOS,
    )
        private set
    var modo by mutableStateOf(Modo.entries.firstOrNull { it.name == prefs.getString("modo", null) } ?: Modo.AUTOMATICO)
        private set
    var negroPuro by mutableStateOf(prefs.getBoolean("negro", false))
        private set
    var estilo by mutableStateOf(Estilo.entries.firstOrNull { it.name == prefs.getString("estilo", null) } ?: Estilo.ORIGINAL)
        private set
    var letra by mutableStateOf(
        Letra.entries.firstOrNull { it.name == prefs.getString("letra", null) }
            ?: if (prefs.getBoolean("puntos", true)) Letra.PUNTOS else Letra.SISTEMA, // así se guardaba hasta la 0.9
    )
        private set

    /** false hasta que la persona pasa por la bienvenida. */
    var configurada by mutableStateOf(prefs.getBoolean("configurada", false))
        private set

    /** Los colores y la letra solo cambian si eran los del estilo anterior: lo elegido a mano se respeta. */
    fun elegir(nuevo: Estilo) {
        val anterior = estilo
        estilo = nuevo
        prefs.edit().putString("estilo", nuevo.name).apply()
        if (tema == anterior.tema) elegir(nuevo.tema)
        if (letra == anterior.letra) elegir(nuevo.letra)
    }

    fun elegir(nueva: Letra) {
        letra = nueva
        prefs.edit().putString("letra", nueva.name).apply()
    }

    fun terminarBienvenida() {
        configurada = true
        prefs.edit().putBoolean("configurada", true).apply()
    }

    fun elegir(nuevo: Tema) {
        tema = nuevo
        prefs.edit().putString("tema", nuevo.name).apply()
    }

    fun elegir(nuevo: Modo) {
        modo = nuevo
        prefs.edit().putString("modo", nuevo.name).apply()
    }

    fun usarNegroPuro(si: Boolean) {
        negroPuro = si
        prefs.edit().putBoolean("negro", si).apply()
    }

    /** Para que otra app de Alkoba se abra con el mismo aspecto. */
    fun ponerEn(i: Intent): Intent = i.putExtra("tema", tema.name).putExtra("modo", modo.name).putExtra("estilo", estilo.name)
        .putExtra("letra", letra.name).putExtra("negro", negroPuro)

    /** Solo con un intent de otra app de Alkoba. Lo que no se reconoce se deja como estaba. */
    fun tomarDe(i: Intent) {
        Estilo.entries.firstOrNull { it.name == i.getStringExtra("estilo") }?.let(::elegir)
        Tema.disponibles.firstOrNull { it.name == i.getStringExtra("tema") }?.let(::elegir)
        Letra.entries.firstOrNull { it.name == i.getStringExtra("letra") }?.let(::elegir)
        Modo.entries.firstOrNull { it.name == i.getStringExtra("modo") }?.let(::elegir)
        usarNegroPuro(i.getBooleanExtra("negro", negroPuro))
    }

    @Composable
    fun esOscura(): Boolean = when (modo) {
        Modo.AUTOMATICO -> isSystemInDarkTheme()
        Modo.CLARO -> false
        Modo.OSCURO -> true
    }
}

fun colores(contexto: Context, tema: Tema, oscuro: Boolean, negroPuro: Boolean): ColorScheme {
    val tonos = if (oscuro) tema.oscuro else tema.claro
    val base = when {
        tonos != null -> esquema(tonos, oscuro)
        Build.VERSION.SDK_INT < Build.VERSION_CODES.S -> esquema((if (oscuro) Tema.PUNTOS.oscuro else Tema.PUNTOS.claro)!!, oscuro)
        else -> {
            val d = if (oscuro) dynamicDarkColorScheme(contexto) else dynamicLightColorScheme(contexto)
            d.copy(secondary = d.primary, onSecondary = d.onPrimary, tertiary = d.primary, onTertiary = d.onPrimary, surfaceVariant = d.surfaceContainerHigh)
        }
    }
    return if (oscuro && negroPuro) base.copy(background = Color.Black, surface = Color.Black) else base
}

/** Los colores de las pantallas a partir de los de un tema. */
fun esquema(t: Tonos, oscuro: Boolean): ColorScheme {
    val borde = lerp(t.fondo, t.suave, 0.7f)
    return (if (oscuro) darkColorScheme() else lightColorScheme()).copy(
        primary = t.boton,
        onPrimary = t.sobreBoton,
        primaryContainer = t.tarjeta,
        onPrimaryContainer = t.texto,
        secondary = t.acento,
        onSecondary = t.sobreAcento,
        secondaryContainer = t.tarjeta,
        onSecondaryContainer = t.texto,
        tertiary = t.acentoTexto,
        background = t.fondo,
        onBackground = t.texto,
        surface = t.fondo,
        onSurface = t.texto,
        surfaceVariant = t.tarjeta,
        onSurfaceVariant = t.suave,
        surfaceContainerLowest = t.fondo,
        surfaceContainerLow = t.tarjeta,
        surfaceContainer = t.tarjeta,
        surfaceContainerHigh = t.tarjeta,
        surfaceContainerHighest = t.tarjeta,
        outline = borde,
        outlineVariant = lerp(t.fondo, t.suave, 0.3f),
    )
}

/** Tema compartido por todas las apps de Alkoba. */
@Composable
fun KtoolsTema(esquema: ColorScheme, estilo: Estilo, letra: Letra, contenido: @Composable () -> Unit) {
    CompositionLocalProvider(LocalEstilo provides estilo, LocalLetra provides letra) {
        MaterialTheme(colorScheme = esquema, typography = if (letra == Letra.ROBOTO) TextosRoboto else TextosSistema, content = contenido)
    }
}

private val TextosSistema = Typography()
private val TextosRoboto = Typography().run {
    fun TextStyle.roboto() = copy(fontFamily = FuenteRoboto)
    Typography(
        displayLarge.roboto(), displayMedium.roboto(), displaySmall.roboto(),
        headlineLarge.roboto(), headlineMedium.roboto(), headlineSmall.roboto(),
        titleLarge.roboto(), titleMedium.roboto(), titleSmall.roboto(),
        bodyLarge.roboto(), bodyMedium.roboto(), bodySmall.roboto(),
        labelLarge.roboto(), labelMedium.roboto(), labelSmall.roboto(),
    )
}

fun Letra.familia(): FontFamily = when (this) {
    Letra.PUNTOS -> FuentePuntos
    Letra.SISTEMA -> FontFamily.Default
    Letra.ROBOTO -> FuenteRoboto
}

/** El color de la franja en [t], de 0 a 1. */
fun colorDeFranja(franja: IntArray, t: Float): Int {
    val p = t.coerceIn(0f, 1f) * (franja.size - 1)
    val i = p.toInt().coerceAtMost(franja.size - 2)
    fun c(d: Int): Int { val a = franja[i] shr d and 255; return (a + ((franja[i + 1] shr d and 255) - a) * (p - i) + .5f).toInt() }
    return (0xFF shl 24) or (c(16) shl 16) or (c(8) shl 8) or c(0)
}

/**
 * El texto con la franja de un tema, un color liso por letra. Con menos de dos colores queda como estaba.
 * Con un degradado de verdad sobre el texto, el emulador de Android 15 se caía a veces (causa sin confirmar).
 */
fun enFranja(texto: String, franja: IntArray) = buildAnnotatedString {
    append(texto)
    if (franja.size < 2) return@buildAnnotatedString
    val total = texto.codePointCount(0, texto.length)
    var i = 0
    repeat(total) { n ->
        val fin = texto.offsetByCodePoints(i, 1)
        addStyle(SpanStyle(color = Color(colorDeFranja(franja, (n + .5f) / total))), i, fin)
        i = fin
    }
}

/** Título con la letra elegida. Solo para encabezados. */
@Composable
fun TituloPuntos(texto: String, modifier: Modifier = Modifier, tamano: TextUnit = 28.sp, franja: IntArray = SIN_FRANJA) {
    TituloCon(texto, LocalLetra.current, LocalEstilo.current, modifier, tamano, franja)
}

@Composable
fun TituloCon(texto: String, letra: Letra, estilo: Estilo, modifier: Modifier = Modifier, tamano: TextUnit = 28.sp, franja: IntArray = SIN_FRANJA) {
    val puntos = letra == Letra.PUNTOS
    val medida = if (estilo == Estilo.CLASICO && !puntos) tamano * 0.8f else tamano
    Text(
        text = remember(texto, franja) { enFranja(texto, franja) },
        modifier = modifier,
        fontFamily = letra.familia(),
        fontWeight = if (puntos) FontWeight.Black else if (estilo == Estilo.CLASICO) FontWeight.Medium else FontWeight.SemiBold,
        fontSize = medida,
        lineHeight = medida * 1.15f,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
    )
}
