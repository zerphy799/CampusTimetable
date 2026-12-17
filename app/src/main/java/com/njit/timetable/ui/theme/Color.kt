package com.njit.timetable.ui.theme

import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.graphics.Color

internal val LightColors = lightColorScheme(
    primary = Color(0xFF00695F), onPrimary = Color.White,
    primaryContainer = Color(0xFFC8F2E7), onPrimaryContainer = Color(0xFF063E36),
    secondary = Color(0xFF41665F), onSecondary = Color.White,
    secondaryContainer = Color(0xFFD9EFE9), onSecondaryContainer = Color(0xFF08473F),
    tertiary = Color(0xFF88500C), tertiaryContainer = Color(0xFFFFE5C2),
    onTertiaryContainer = Color(0xFF583003),
    background = Color(0xFFF3F6F6), onBackground = Color(0xFF142B2B),
    surface = Color.White, onSurface = Color(0xFF142B2B),
    surfaceVariant = Color(0xFFE8EFEE), onSurfaceVariant = Color(0xFF506361),
    outline = Color(0xFF708481), outlineVariant = Color(0xFFD9E3E1),
    surfaceContainerLowest = Color.White, surfaceContainerLow = Color(0xFFF7FAFA),
    surfaceContainer = Color(0xFFEEF4F3), surfaceContainerHigh = Color(0xFFE6EFED),
    surfaceContainerHighest = Color(0xFFDEE9E7)
)

internal val DarkColors = darkColorScheme(
    primary = Color(0xFF82DBCB), onPrimary = Color(0xFF00382F),
    primaryContainer = Color(0xFF124F48), onPrimaryContainer = Color(0xFFB9F6E7),
    secondary = Color(0xFFA9CDC6), onSecondary = Color(0xFF0B3630),
    secondaryContainer = Color(0xFF284841), onSecondaryContainer = Color(0xFFC1F6E8),
    tertiary = Color(0xFFFFC47D), tertiaryContainer = Color(0xFF5A3712),
    onTertiaryContainer = Color(0xFFFFE5C2),
    background = Color(0xFF0D1516), onBackground = Color(0xFFE0ECEA),
    surface = Color(0xFF192324), onSurface = Color(0xFFE0ECEA),
    surfaceVariant = Color(0xFF263535), onSurfaceVariant = Color(0xFFB3C6C3),
    outline = Color(0xFF8DA7A2), outlineVariant = Color(0xFF354645),
    surfaceContainerLowest = Color(0xFF0D1516), surfaceContainerLow = Color(0xFF162121),
    surfaceContainer = Color(0xFF1F2B2C), surfaceContainerHigh = Color(0xFF243232),
    surfaceContainerHighest = Color(0xFF2D3D3C)
)
