package com.ultron.assistant.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable

private val UltronColorScheme = darkColorScheme(
    primary = UltronRed,
    onPrimary = UltronWhite,
    primaryContainer = UltronDarkRed,
    onPrimaryContainer = UltronHotCore,
    secondary = UltronCrimson,
    onSecondary = UltronWhite,
    background = UltronBlack,
    onBackground = UltronWhite,
    surface = UltronBlack,
    onSurface = UltronWhite,
    surfaceVariant = UltronSurfaceElevated,
    onSurfaceVariant = UltronSilver,
    outline = UltronBorder,
    error = UltronRed,
    onError = UltronWhite
)

@Composable
fun UltronTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = UltronColorScheme,
        content = content
    )
}
