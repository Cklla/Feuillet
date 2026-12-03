package fr.cklla.feuillet.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable

// Thème sombre uniquement : pas de variante claire ni de couleur dynamique (Material You), qui
// casseraient l'identité visuelle commune aux trois applications.
private val FeuilletColorScheme = darkColorScheme(
    primary = AccentPurple,
    secondary = AccentPurpleLight,
    tertiary = SuccessGreen,
    background = BackgroundDark,
    surface = SurfaceCard,
    onPrimary = TextPrimary,
    onSecondary = TextPrimary,
    onBackground = TextPrimary,
    onSurface = TextPrimary,
    error = ErrorCoral,
)

@Composable
fun FeuilletTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = FeuilletColorScheme,
        typography = Typography,
        content = content,
    )
}
