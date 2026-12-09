package com.example.ui.theme

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp

private val DarkColorScheme = darkColorScheme(
    primary = Vermilion,
    onPrimary = Color.White,
    primaryContainer = VermilionContainerDark,
    onPrimaryContainer = Color(0xFFFFDAD2),
    secondary = AmberGold,
    onSecondary = InkBlack,
    secondaryContainer = AmberContainerDark,
    onSecondaryContainer = Color(0xFFFFE5BE),
    tertiary = CobaltTint,
    onTertiary = Color.White,
    tertiaryContainer = CobaltContainerDark,
    onTertiaryContainer = Color(0xFFDCE5FF),
    background = InkCharcoal,
    onBackground = PaperWhite,
    surface = InkSurface,
    onSurface = PaperWhite,
    surfaceVariant = InkSurfaceHigh,
    onSurfaceVariant = MutedSlate,
    outline = InkOutline,
    outlineVariant = Color(0xFF272C38)
)

private val LightColorScheme = lightColorScheme(
    primary = VermilionDark,
    onPrimary = Color.White,
    primaryContainer = VermilionContainerLight,
    onPrimaryContainer = Color(0xFF410B00),
    secondary = AmberGoldDark,
    onSecondary = Color.White,
    secondaryContainer = AmberContainerLight,
    onSecondaryContainer = Color(0xFF2B1800),
    tertiary = CobaltTint,
    onTertiary = Color.White,
    tertiaryContainer = CobaltContainerLight,
    onTertiaryContainer = Color(0xFF0A1D4D),
    background = WarmPaper,
    onBackground = InkBlack,
    surface = WarmPaperSurface,
    onSurface = InkBlack,
    surfaceVariant = WarmPaperSurfaceHigh,
    onSurfaceVariant = MutedSepia,
    outline = WarmPaperOutline,
    outlineVariant = Color(0xFFDAD2C5)
)

private val EInkDarkColorScheme = darkColorScheme(
    primary = Color.White,
    onPrimary = Color.Black,
    primaryContainer = Color(0xFF262626),
    onPrimaryContainer = Color.White,
    secondary = Color.White,
    onSecondary = Color.Black,
    secondaryContainer = Color(0xFF1E1E1E),
    onSecondaryContainer = Color.White,
    tertiary = Color(0xFFE0E0E0),
    onTertiary = Color.Black,
    tertiaryContainer = Color(0xFF282828),
    onTertiaryContainer = Color.White,
    background = Color.Black,
    onBackground = Color.White,
    surface = Color.Black,
    onSurface = Color.White,
    surfaceVariant = Color(0xFF141414),
    onSurfaceVariant = Color(0xFFD4D4D4),
    outline = Color.White,
    outlineVariant = Color(0xFF707070)
)

private val EInkLightColorScheme = lightColorScheme(
    primary = Color.Black,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFD8D8D8),
    onPrimaryContainer = Color.Black,
    secondary = Color.Black,
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFEDEDED),
    onSecondaryContainer = Color.Black,
    tertiary = Color(0xFF222222),
    onTertiary = Color.White,
    tertiaryContainer = Color(0xFFE0E0E0),
    onTertiaryContainer = Color.Black,
    background = Color.White,
    onBackground = Color.Black,
    surface = Color.White,
    onSurface = Color.Black,
    surfaceVariant = Color(0xFFF2F2F2),
    onSurfaceVariant = Color(0xFF2A2A2A),
    outline = Color.Black,
    outlineVariant = Color(0xFF888888)
)

val PanelFlowShapes = Shapes(
    extraSmall = RoundedCornerShape(6.dp),
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(14.dp),
    large = RoundedCornerShape(20.dp),
    extraLarge = RoundedCornerShape(26.dp)
)

@Composable
fun PanelFlowTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    dynamicColor: Boolean = true,
    eInkMode: Boolean = false,
    content: @Composable () -> Unit,
) {
    val colorScheme = when {
        eInkMode && darkTheme -> EInkDarkColorScheme
        eInkMode && !darkTheme -> EInkLightColorScheme
        dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
            val context = LocalContext.current
            if (darkTheme) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        }
        darkTheme -> DarkColorScheme
        else -> LightColorScheme
    }

    MaterialTheme(
        colorScheme = colorScheme,
        typography = PanelFlowTypography,
        shapes = PanelFlowShapes,
        content = content
    )
}
