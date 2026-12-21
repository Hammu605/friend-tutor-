package com.example.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

private val LightColorScheme = lightColorScheme(
    primary = TerracottaPrimary,
    onPrimary = Color.White,
    primaryContainer = TerracottaContainer,
    onPrimaryContainer = OnTerracottaContainer,
    secondary = BotanicalTeal,
    onSecondary = Color.White,
    secondaryContainer = BotanicalTealContainer,
    onSecondaryContainer = OnBotanicalTealContainer,
    tertiary = SaffronAmber,
    onTertiary = InkText,
    tertiaryContainer = SaffronContainer,
    onTertiaryContainer = OnSaffronContainer,
    background = LinenBackground,
    onBackground = InkText,
    surface = IvorySurface,
    onSurface = InkText,
    surfaceVariant = ParchmentSurfaceVariant,
    onSurfaceVariant = MutedInk,
    outline = WarmBorder,
    outlineVariant = ParchmentSurfaceVariant,
    error = DeepError,
    onError = Color.White,
    errorContainer = SoftErrorLight,
    onErrorContainer = Color(0xFF410002),
)

private val DarkColorScheme = darkColorScheme(
    primary = CoralLight,
    onPrimary = Color(0xFF3E1205),
    primaryContainer = Color(0xFF6B2813),
    onPrimaryContainer = Color(0xFFFFDBD0),
    secondary = TealLight,
    onSecondary = Color(0xFF003735),
    secondaryContainer = Color(0xFF144E4C),
    onSecondaryContainer = Color(0xFFB5EAE7),
    tertiary = AmberLight,
    onTertiary = Color(0xFF3F2800),
    tertiaryContainer = Color(0xFF5D3E09),
    onTertiaryContainer = Color(0xFFFFDEA8),
    background = MidnightBackground,
    onBackground = CreamText,
    surface = SlateSurface,
    onSurface = CreamText,
    surfaceVariant = SlateSurfaceVariant,
    onSurfaceVariant = MutedCreamText,
    outline = SlateBorder,
    outlineVariant = SlateSurfaceVariant,
    error = ErrorDark,
    onError = Color(0xFF690005),
    errorContainer = Color(0xFF93000A),
    onErrorContainer = Color(0xFFFFDAD6),
)

val LinguaSparkShapes = Shapes(
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(24.dp),
    extraLarge = RoundedCornerShape(32.dp)
)

@Composable
fun LinguaSparkTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit
) {
    val colorScheme = if (darkTheme) DarkColorScheme else LightColorScheme

    MaterialTheme(
        colorScheme = colorScheme,
        typography = LinguaSparkTypography,
        shapes = LinguaSparkShapes,
        content = content
    )
}
