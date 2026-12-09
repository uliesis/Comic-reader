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
    dynamicColor: Boolean = false,
    content: @Composable () -> Unit,
) {
    val colorScheme = when {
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
