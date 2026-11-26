package com.example.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable

private val DarkColorScheme = darkColorScheme(
    primary = SchoolRed,
    secondary = SchoolDarkRed,
    tertiary = SchoolRedContainer,
    background = SchoolTextDark,
    surface = SchoolTextDark,
    onPrimary = SchoolOnPrimary
)

private val LightColorScheme = lightColorScheme(
    primary = SchoolRed,
    secondary = SchoolDarkRed,
    tertiary = SchoolLightRed,
    background = SchoolBackground,
    surface = SchoolSurface,
    onPrimary = SchoolOnPrimary,
    onBackground = SchoolTextDark,
    onSurface = SchoolTextDark,
    primaryContainer = SchoolLightRed,
    onPrimaryContainer = SchoolDarkRed
)

@Composable
fun MyApplicationTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    dynamicColor: Boolean = false, // Use our custom white and red school branding by default
    content: @Composable () -> Unit
) {
    val colorScheme = if (darkTheme) DarkColorScheme else LightColorScheme

    MaterialTheme(
        colorScheme = colorScheme,
        typography = Typography,
        content = content
    )
}
