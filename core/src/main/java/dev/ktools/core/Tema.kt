package dev.ktools.core

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.sp

private val Rojo = Color(0xFFD71921)
private val FuentePuntos = FontFamily(Font(R.font.doto, FontWeight.Black))

private val Oscuro = darkColorScheme(
    primary = Color.White,
    onPrimary = Color.Black,
    secondary = Rojo,
    onSecondary = Color.White,
    tertiary = Rojo,
    background = Color.Black,
    onBackground = Color.White,
    surface = Color.Black,
    onSurface = Color.White,
    surfaceVariant = Color(0xFF1B1B1D),
    onSurfaceVariant = Color(0xFFB4B4B8),
    surfaceContainerHigh = Color(0xFF1B1B1D),
    outline = Color(0xFF6A6A6E),
)

private val Claro = lightColorScheme(
    primary = Color.Black,
    onPrimary = Color.White,
    secondary = Rojo,
    onSecondary = Color.White,
    tertiary = Rojo,
    background = Color.White,
    onBackground = Color.Black,
    surface = Color.White,
    onSurface = Color.Black,
    surfaceVariant = Color(0xFFF0F0F1),
    onSurfaceVariant = Color(0xFF55555A),
    surfaceContainerHigh = Color(0xFFF0F0F1),
    outline = Color(0xFF8A8A8E),
)

/** Tema compartido por todas las apps de Ktools. */
@Composable
fun KtoolsTema(oscuro: Boolean = isSystemInDarkTheme(), contenido: @Composable () -> Unit) {
    MaterialTheme(colorScheme = if (oscuro) Oscuro else Claro, content = contenido)
}

/** Título con tipografía de puntos. Solo para encabezados: en texto corrido cansa la vista. */
@Composable
fun TituloPuntos(texto: String, modifier: Modifier = Modifier, tamano: TextUnit = 28.sp) {
    Text(
        text = texto,
        modifier = modifier,
        fontFamily = FuentePuntos,
        fontWeight = FontWeight.Black,
        fontSize = tamano,
        lineHeight = tamano * 1.15f,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
    )
}
