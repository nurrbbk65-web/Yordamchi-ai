package uz.yordamchi.quyon.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

/** Pastel palette of the app, shared by Compose UI and 3D scene accents. */
object QuyonColors {
    val Ink = Color(0xFF2B2A4C)
    val MutedInk = Color(0xFF6F6B90)
    val Teal = Color(0xFF2FB8B0)
    val TealDark = Color(0xFF1F9C95)
    val Coral = Color(0xFFFF7E93)
    val CoralDark = Color(0xFFF0607C)
    val Lavender = Color(0xFFEDE7FF)
    val Card = Color(0xFFFFFBF7)
    val Amber = Color(0xFFF5A524)
    val SoftCream = Color(0xFFFFF7EC)
}

private val LightColors = lightColorScheme(
    primary = QuyonColors.Teal,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFC9F3EF),
    onPrimaryContainer = QuyonColors.Ink,
    secondary = QuyonColors.Coral,
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFFFE1E6),
    onSecondaryContainer = QuyonColors.Ink,
    tertiary = QuyonColors.Amber,
    onTertiary = QuyonColors.Ink,
    background = QuyonColors.SoftCream,
    onBackground = QuyonColors.Ink,
    surface = QuyonColors.Card,
    onSurface = QuyonColors.Ink,
    surfaceVariant = QuyonColors.Lavender,
    onSurfaceVariant = QuyonColors.MutedInk,
    outline = Color(0xFFB8B3D1),
    error = Color(0xFFD6455D),
    onError = Color.White
)

@Composable
fun QuyonTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = LightColors,
        typography = Typography(),
        content = content
    )
}
