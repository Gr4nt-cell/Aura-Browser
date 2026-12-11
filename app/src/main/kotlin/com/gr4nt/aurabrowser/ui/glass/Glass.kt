package com.gr4nt.aurabrowser.ui.glass

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.gr4nt.aurabrowser.ui.theme.Aura
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.HazeStyle
import dev.chrisbanes.haze.HazeTint
import dev.chrisbanes.haze.hazeEffect

/** The backdrop that glass surfaces blur. Set once per screen by the layout that owns the page. */
val LocalGlassBackdrop = staticCompositionLocalOf<HazeState?> { null }

enum class GlassWeight { Regular, Thick, Clear }

/**
 * "Liquid glass": a blurred, tinted copy of what is behind (RenderEffect on Android 12+, a tinted
 * translucent fill below that), a thin bright rim that fades downward, a faint inner sheen and a
 * soft shadow. This is an original approximation of the style, not Apple's renderer.
 */
@Composable
fun Modifier.glass(
    shape: Shape,
    elevation: Dp = 10.dp,
    weight: GlassWeight = GlassWeight.Regular,
    tint: Color? = null,
): Modifier {
    val c = Aura.colors
    val backdrop = LocalGlassBackdrop.current
    val baseTint = tint ?: c.glassTint
    val tintColor = when (weight) {
        GlassWeight.Regular -> baseTint
        GlassWeight.Thick -> baseTint.copy(alpha = (baseTint.alpha + 0.18f).coerceAtMost(0.95f))
        GlassWeight.Clear -> baseTint.copy(alpha = baseTint.alpha * 0.45f)
    }
    val style = HazeStyle(
        backgroundColor = c.background,
        tints = listOf(HazeTint(tintColor)),
        blurRadius = if (weight == GlassWeight.Clear) 14.dp else 26.dp,
        noiseFactor = 0.06f,
        fallbackTint = HazeTint(tint?.copy(alpha = 0.94f) ?: c.glassFallback),
    )
    val rim = Brush.verticalGradient(listOf(c.glassEdge, c.glassEdge.copy(alpha = c.glassEdge.alpha * 0.15f), c.glassEdge.copy(alpha = c.glassEdge.alpha * 0.45f)))
    val sheen = Color.White.copy(alpha = if (c.dark) 0.05f else 0.22f)
    return this
        .shadow(elevation, shape, clip = false, ambientColor = c.glassShadow, spotColor = c.glassShadow)
        .clip(shape)
        .then(if (backdrop != null) Modifier.hazeEffect(backdrop, style) else Modifier.background(c.glassFallback))
        .drawWithContent {
            drawContent()
            // Light catching the top half of the glass.
            drawRect(
                brush = Brush.verticalGradient(listOf(sheen, Color.Transparent), startY = 0f, endY = size.height * 0.55f),
                topLeft = Offset.Zero,
            )
        }
        .border(BorderStroke(0.8.dp, rim), shape)
}
