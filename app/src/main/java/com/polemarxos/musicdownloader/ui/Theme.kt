package com.polemarxos.musicdownloader.ui

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext

/** An accent: main colour, its container and the text on the container, for dark and light mode. */
private data class Accent(
    val dark: Triple<Long, Long, Long>,
    val light: Triple<Long, Long, Long>,
    val tertiaryDark: Long,
    val tertiaryLight: Long,
)

private val accents = mapOf(
    "purple" to Accent(Triple(0xFFB7A6FF, 0xFF3B2C8A, 0xFFE7DEFF), Triple(0xFF5A3FD8, 0xFFE7DEFF, 0xFF1B0B5C), 0xFFFFB1C8, 0xFF9C3F64),
    "blue" to Accent(Triple(0xFF9FCAFF, 0xFF004A7F, 0xFFD1E4FF), Triple(0xFF1565C0, 0xFFD1E4FF, 0xFF001D36), 0xFFC4B3FF, 0xFF6750A4),
    "green" to Accent(Triple(0xFF7EDB8F, 0xFF005322, 0xFF99F8A9), Triple(0xFF1B7A3A, 0xFFA6F5B4, 0xFF002109), 0xFFA0CFD6, 0xFF3A6A70),
    "orange" to Accent(Triple(0xFFFFB68A, 0xFF7A3000, 0xFFFFDBC8), Triple(0xFFB45309, 0xFFFFDBC8, 0xFF331200), 0xFFD8C58D, 0xFF6B5D2F),
    "red" to Accent(Triple(0xFFFFB3AE, 0xFF8C1D18, 0xFFFFDAD6), Triple(0xFFC62828, 0xFFFFDAD6, 0xFF410002), 0xFFE7C08D, 0xFF7A5A2A),
    "pink" to Accent(Triple(0xFFFFB0CF, 0xFF85234F, 0xFFFFD9E4), Triple(0xFFC2185B, 0xFFFFD9E4, 0xFF3E001D), 0xFFB9C8FF, 0xFF4A5C92),
    "teal" to Accent(Triple(0xFF6FD8CB, 0xFF005048, 0xFF8EF4E6), Triple(0xFF00796B, 0xFF9CF1E3, 0xFF00201C), 0xFFB5C6FF, 0xFF4A5F91),
)

/** The accents offered in Settings ("dynamic" = colours from the wallpaper, Android 12+). */
val accentNames = listOf("dynamic", "purple", "blue", "green", "orange", "red", "pink", "teal")

fun accentPreview(name: String): Color = Color(accents[name]?.light?.first ?: 0xFF5A3FD8)

private fun scheme(accent: Accent, dark: Boolean): ColorScheme {
    val (p, pc, opc) = if (dark) accent.dark else accent.light
    return if (dark) darkColorScheme(
        primary = Color(p), onPrimary = Color(0xFF1A1A1A), primaryContainer = Color(pc), onPrimaryContainer = Color(opc),
        secondaryContainer = Color(pc).copy(alpha = 0.55f).compositeOverDark(), onSecondaryContainer = Color(opc),
        tertiary = Color(accent.tertiaryDark),
        background = Color(0xFF121218), surface = Color(0xFF121218),
        surfaceContainer = Color(0xFF1D1D25), surfaceContainerHigh = Color(0xFF25252F),
    ) else lightColorScheme(
        primary = Color(p), primaryContainer = Color(pc), onPrimaryContainer = Color(opc),
        secondaryContainer = Color(pc), onSecondaryContainer = Color(opc),
        tertiary = Color(accent.tertiaryLight),
    )
}

private fun Color.compositeOverDark(): Color {
    val bg = Color(0xFF1D1D25)
    return Color(red * alpha + bg.red * (1 - alpha), green * alpha + bg.green * (1 - alpha), blue * alpha + bg.blue * (1 - alpha))
}

/**
 * [mode]: "system", "light" or "dark". [accent]: one of [accentNames].
 */
@Composable
fun AppTheme(mode: String = "system", accent: String = "dynamic", content: @Composable () -> Unit) {
    val dark = when (mode) {
        "light" -> false
        "dark" -> true
        else -> isSystemInDarkTheme()
    }
    val ctx = LocalContext.current
    val scheme = when {
        accent == "dynamic" && Build.VERSION.SDK_INT >= 31 -> if (dark) dynamicDarkColorScheme(ctx) else dynamicLightColorScheme(ctx)
        else -> scheme(accents[accent] ?: accents.getValue("purple"), dark)
    }
    MaterialTheme(colorScheme = scheme, content = content)
}
