package com.gr4nt.aurabrowser.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color

val LocalDark = compositionLocalOf { false }

object Ink {
    val accent = Color(0xFF0A84FF)
    val danger = Color(0xFFFF453A)
    val green = Color(0xFF30D158)

    @Composable fun primary(): Color = if (LocalDark.current) Color.White else Color(0xFF1D2428)
    @Composable fun secondary(): Color = if (LocalDark.current) Color(0xFF8D8D93) else Color(0xFF5B6862)
    @Composable fun tertiary(): Color = if (LocalDark.current) Color(0xFF8D8D93) else Color(0xFF64736C)

    @Composable fun background(): Brush = Brush.linearGradient(listOf(solidBg(), solidBg()))

    @Composable fun solidBg(): Color = if (LocalDark.current) Color.Black else Color.White
}

@Composable
fun AuraTheme(content: @Composable () -> Unit) {
    val dark = isSystemInDarkTheme()
    CompositionLocalProvider(LocalDark provides dark) {
        MaterialTheme(colorScheme = if (dark) darkColorScheme(primary = Ink.accent) else lightColorScheme(primary = Ink.accent)) {
            content()
        }
    }
}
