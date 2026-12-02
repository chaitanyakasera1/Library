package com.cny.library.ui.theme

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
    primary = WalnutLight,
    onPrimary = WalnutDark,
    primaryContainer = Color(0xFF5A4036),
    onPrimaryContainer = Color(0xFFF3E0D3),
    secondaryContainer = Color(0xFF4A3B2C),
    onSecondaryContainer = Color(0xFFF5DDBB),
    secondary = AmberLight,
    tertiary = SageLight,
    background = Ink,
    surface = Ink,
    surfaceVariant = InkVariant,
    surfaceContainerLowest = Color(0xFF15120F),
    surfaceContainerLow = Color(0xFF221E1A),
    surfaceContainer = Color(0xFF26221E),
    surfaceContainerHigh = Color(0xFF312C27),
    surfaceContainerHighest = Color(0xFF3C3631),
)

private val LightColorScheme = lightColorScheme(
    primary = Walnut,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFEFDFD3),
    onPrimaryContainer = WalnutDark,
    secondaryContainer = Color(0xFFF6E3C6),
    onSecondaryContainer = Color(0xFF4A3214),
    secondary = Amber,
    tertiary = Sage,
    background = Parchment,
    surface = Parchment,
    surfaceVariant = ParchmentDim,
    surfaceContainerLowest = Color.White,
    surfaceContainerLow = Color(0xFFF7F0E8),
    surfaceContainer = Color(0xFFF3EBE2),
    surfaceContainerHigh = Color(0xFFEEE4D9),
    surfaceContainerHighest = Color(0xFFE8DDD1),
)

@Composable
fun LibraryTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    // Off by default so the app keeps its own warm palette.
    dynamicColor: Boolean = false,
    content: @Composable () -> Unit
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
