package com.gr4nt.aurabrowser.ui.theme

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.gr4nt.aurabrowser.R
import com.gr4nt.aurabrowser.data.settings.ThemeMode

val Inter = FontFamily(
    Font(R.font.inter_regular, FontWeight.Normal),
    Font(R.font.inter_medium, FontWeight.Medium),
    Font(R.font.inter_semibold, FontWeight.SemiBold),
    Font(R.font.inter_bold, FontWeight.Bold),
)

/** Colours for the custom Safari-style chrome. Material's scheme is only used for basics. */
@Immutable
data class AuraColors(
    val dark: Boolean,
    val accent: Color,
    val onAccent: Color,
    val background: Color,
    val surface: Color,
    val elevated: Color,
    val text: Color,
    val secondaryText: Color,
    val tertiaryText: Color,
    val separator: Color,
    val fill: Color,
    val glassTint: Color,
    val glassFallback: Color,
    val glassEdge: Color,
    val glassShadow: Color,
    val danger: Color,
    val privateTint: Color,
)

val LocalAuraColors = staticCompositionLocalOf { lightAura(Color(0xFF2F6BFF)) }

object Aura {
    val colors: AuraColors @Composable get() = LocalAuraColors.current
}

val AccentChoices = listOf(
    0xFF2F6BFF.toInt(), // blue
    0xFF7A5CFF.toInt(), // violet
    0xFFE0457B.toInt(), // pink
    0xFFF07A2B.toInt(), // orange
    0xFF1FA37A.toInt(), // green
    0xFF00A3BF.toInt(), // teal
    0xFF5E6573.toInt(), // graphite
)

private fun lightAura(accent: Color) = AuraColors(
    dark = false,
    accent = accent,
    onAccent = Color.White,
    background = Color(0xFFF2F2F6),
    surface = Color(0xFFFFFFFF),
    elevated = Color(0xFFFFFFFF),
    text = Color(0xFF111114),
    secondaryText = Color(0xFF6B6B73),
    tertiaryText = Color(0xFFA0A0A8),
    separator = Color(0x1F3C3C43),
    fill = Color(0x14787880),
    glassTint = Color(0x8CFFFFFF),
    glassFallback = Color(0xEBF7F7FA),
    glassEdge = Color(0xB3FFFFFF),
    glassShadow = Color(0x33000000),
    danger = Color(0xFFE5484D),
    privateTint = Color(0xFF2A2A35),
)

private fun darkAura(accent: Color) = AuraColors(
    dark = true,
    accent = accent,
    onAccent = Color.White,
    background = Color(0xFF000000),
    surface = Color(0xFF1C1C1F),
    elevated = Color(0xFF2A2A2E),
    text = Color(0xFFF5F5F7),
    secondaryText = Color(0xFF9A9AA3),
    tertiaryText = Color(0xFF63636B),
    separator = Color(0x33545458),
    fill = Color(0x2E767680),
    glassTint = Color(0x8C1E1E22),
    glassFallback = Color(0xF0222226),
    glassEdge = Color(0x40FFFFFF),
    glassShadow = Color(0x66000000),
    danger = Color(0xFFFF6369),
    privateTint = Color(0xFF14141B),
)

@Composable
fun AuraTheme(mode: ThemeMode, accentArgb: Int, forceDark: Boolean = false, content: @Composable () -> Unit) {
    val dark = forceDark || when (mode) {
        ThemeMode.System -> isSystemInDarkTheme()
        ThemeMode.Light -> false
        ThemeMode.Dark -> true
    }
    val context = LocalContext.current
    val accent = when {
        accentArgb != 0 -> Color(accentArgb)
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.S ->
            (if (dark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)).primary
        else -> Color(AccentChoices.first())
    }
    val aura = if (dark) darkAura(accent) else lightAura(accent)
    val scheme = if (dark) {
        darkColorScheme(primary = accent, background = aura.background, surface = aura.surface, onSurface = aura.text, onBackground = aura.text)
    } else {
        lightColorScheme(primary = accent, background = aura.background, surface = aura.surface, onSurface = aura.text, onBackground = aura.text)
    }
    val base = TextStyle(fontFamily = Inter, color = aura.text)
    val type = Typography(
        displaySmall = base.copy(fontSize = 34.sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.4).sp),
        headlineSmall = base.copy(fontSize = 22.sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.2).sp),
        titleLarge = base.copy(fontSize = 20.sp, fontWeight = FontWeight.SemiBold),
        titleMedium = base.copy(fontSize = 17.sp, fontWeight = FontWeight.SemiBold),
        titleSmall = base.copy(fontSize = 15.sp, fontWeight = FontWeight.SemiBold),
        bodyLarge = base.copy(fontSize = 17.sp),
        bodyMedium = base.copy(fontSize = 15.sp),
        bodySmall = base.copy(fontSize = 13.sp),
        labelLarge = base.copy(fontSize = 15.sp, fontWeight = FontWeight.Medium),
        labelMedium = base.copy(fontSize = 13.sp, fontWeight = FontWeight.Medium),
        labelSmall = base.copy(fontSize = 11.sp, fontWeight = FontWeight.Medium),
    )
    CompositionLocalProvider(LocalAuraColors provides aura) {
        MaterialTheme(colorScheme = scheme, typography = type, content = content)
    }
}
