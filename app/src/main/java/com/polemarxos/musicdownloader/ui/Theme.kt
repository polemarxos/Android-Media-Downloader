package com.polemarxos.musicdownloader.ui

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

private val Dark = darkColorScheme(
    primary = Color(0xFFB7A6FF),
    onPrimary = Color(0xFF24145E),
    primaryContainer = Color(0xFF3B2C8A),
    onPrimaryContainer = Color(0xFFE7DEFF),
    background = Color(0xFF121218),
    surface = Color(0xFF121218),
    surfaceContainer = Color(0xFF1D1D25),
    surfaceContainerHigh = Color(0xFF25252F),
)

private val Light = lightColorScheme(
    primary = Color(0xFF5A3FD8),
    primaryContainer = Color(0xFFE7DEFF),
    onPrimaryContainer = Color(0xFF1B0B5C),
)

@Composable
fun AppTheme(content: @Composable () -> Unit) {
    val dark = isSystemInDarkTheme()
    val ctx = LocalContext.current
    val scheme = when {
        Build.VERSION.SDK_INT >= 31 -> if (dark) dynamicDarkColorScheme(ctx) else dynamicLightColorScheme(ctx)
        dark -> Dark
        else -> Light
    }
    MaterialTheme(colorScheme = scheme, content = content)
}
