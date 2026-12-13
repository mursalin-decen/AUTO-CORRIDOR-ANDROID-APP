package com.example.ui.theme

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext

private val DarkColorScheme = darkColorScheme(
    primary = CorridorEmeraldBright,
    onPrimary = Color(0xFF042F22),
    primaryContainer = CorridorEmeraldDark,
    onPrimaryContainer = CorridorEmeraldSoft,
    secondary = EmergencyCrimsonBright,
    onSecondary = Color.White,
    secondaryContainer = EmergencyCrimsonDark,
    onSecondaryContainer = EmergencyCrimsonSoft,
    tertiary = WarningAmberBright,
    onTertiary = Color(0xFF2B1300),
    tertiaryContainer = WarningAmberDark,
    onTertiaryContainer = WarningAmberSoft,
    background = DispatchNavy,
    onBackground = TextPrimaryDark,
    surface = DispatchSurfaceDark,
    onSurface = TextPrimaryDark,
    surfaceVariant = DispatchSurfaceVariantDark,
    onSurfaceVariant = TextSecondaryDark,
    outline = DispatchBorderDark,
    error = EmergencyCrimsonBright,
    onError = Color.White,
)

private val LightColorScheme = lightColorScheme(
    primary = CorridorEmerald,
    onPrimary = Color.White,
    primaryContainer = CorridorEmeraldSoft,
    onPrimaryContainer = CorridorEmeraldDark,
    secondary = EmergencyCrimson,
    onSecondary = Color.White,
    secondaryContainer = EmergencyCrimsonSoft,
    onSecondaryContainer = EmergencyCrimsonDark,
    tertiary = WarningAmber,
    onTertiary = Color.White,
    tertiaryContainer = WarningAmberSoft,
    onTertiaryContainer = WarningAmberDark,
    background = DispatchSurfaceLight,
    onBackground = TextPrimaryLight,
    surface = DispatchCardLight,
    onSurface = TextPrimaryLight,
    surfaceVariant = DispatchSurfaceVariantLight,
    onSurfaceVariant = TextSecondaryLight,
    outline = DispatchBorderLight,
    error = EmergencyCrimson,
    onError = Color.White,
)

@Composable
fun AutoCorridorTheme(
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
        typography = Typography,
        content = content
    )
}
