package com.example.elsewhere.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable

// The app is dusk-themed only; it does not follow the system light/dark setting.
private val DuskColorScheme = darkColorScheme(
    primary = EchoAmber,
    onPrimary = Ground,
    secondary = BeaconTeal,
    onSecondary = Ground,
    background = Ground,
    onBackground = WarmText,
    surface = Surface,
    onSurface = WarmText,
    surfaceVariant = Line,
    onSurfaceVariant = MutedText,
    surfaceContainer = Surface,
    surfaceContainerHigh = Line,
    outline = Line,
    outlineVariant = Line,
    error = Danger,
    onError = Ground,
)

@Composable
fun ElsewhereTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = DuskColorScheme,
        typography = Typography,
        content = content,
    )
}
