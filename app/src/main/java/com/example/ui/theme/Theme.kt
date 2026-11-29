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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp

private val AuraDarkColorScheme = darkColorScheme(
    primary = ElectricCyan,
    onPrimary = ObsidianNight,
    primaryContainer = CyanContainer,
    onPrimaryContainer = OnCyanContainer,
    secondary = StudioAmber,
    onSecondary = ObsidianNight,
    secondaryContainer = AmberContainer,
    onSecondaryContainer = OnAmberContainer,
    tertiary = EmeraldLive,
    onTertiary = ObsidianNight,
    background = ObsidianNight,
    onBackground = TextPrimaryDark,
    surface = ObsidianSurface,
    onSurface = TextPrimaryDark,
    surfaceVariant = ObsidianSurfaceVariant,
    onSurfaceVariant = TextSecondaryDark,
    surfaceContainerHigh = ObsidianCardElevated,
    outline = ObsidianOutline,
    error = CoralAlert,
    onError = ObsidianNight,
    errorContainer = CoralContainer,
    onErrorContainer = TextPrimaryDark
)

private val AuraLightColorScheme = lightColorScheme(
    primary = DeepCyanLight,
    onPrimary = StudioLightSurface,
    primaryContainer = OnCyanContainer,
    onPrimaryContainer = ObsidianNight,
    secondary = DeepAmberLight,
    onSecondary = StudioLightSurface,
    secondaryContainer = OnAmberContainer,
    onSecondaryContainer = ObsidianNight,
    tertiary = EmeraldLive,
    background = StudioIvory,
    onBackground = TextPrimaryLight,
    surface = StudioLightSurface,
    onSurface = TextPrimaryLight,
    surfaceVariant = StudioLightVariant,
    onSurfaceVariant = TextSecondaryLight,
    error = CoralAlert
)

val AuraShapes = Shapes(
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(22.dp)
)

@Composable
fun AuraTheme(
    darkTheme: Boolean = true, // Broadcast Studio defaults to dark Obsidian aesthetic; supports dynamic/light override
    dynamicColor: Boolean = false,
    content: @Composable () -> Unit
) {
    val systemDark = isSystemInDarkTheme()
    val useDark = darkTheme || systemDark
    val colorScheme = when {
        dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
            val context = LocalContext.current
            if (useDark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        }
        useDark -> AuraDarkColorScheme
        else -> AuraLightColorScheme
    }

    MaterialTheme(
        colorScheme = colorScheme,
        typography = AuraTypography,
        shapes = AuraShapes,
        content = content
    )
}
