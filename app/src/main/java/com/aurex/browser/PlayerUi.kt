package com.aurex.browser

import android.app.PictureInPictureParams
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ActivityInfo
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.media.AudioManager
import android.net.Uri
import android.os.Build
import android.os.Looper
import android.os.Handler
import android.os.Bundle
import android.os.SystemClock
import android.webkit.WebSettings
import android.view.WindowManager
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.animation.SizeTransform
import android.view.SurfaceView
import android.view.PixelCopy
import android.graphics.Bitmap
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.window.layout.WindowInfoTracker
import androidx.window.layout.FoldingFeature
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.TrackSelectionOverride
import androidx.media3.common.Tracks
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.exoplayer.source.MediaSource
import androidx.media3.exoplayer.source.MergingMediaSource
import androidx.media3.exoplayer.source.ProgressiveMediaSource
import androidx.media3.extractor.Extractor
import androidx.media3.extractor.ExtractorsFactory
import java.io.File
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Single source of truth for all player control sizes, proportions, thresholds, and colors.
 * Every dimension derives from `S = min(windowWidth, windowHeight)` of the CURRENT window.
 */
private object PlayerSizing {
    const val OUTER_MARGIN_PCT = 0.04f
    const val OUTER_MARGIN_MIN = 12f
    const val OUTER_MARGIN_MAX = 24f

    const val GAP_PCT = 0.02f
    const val GAP_MIN = 8f
    const val GAP_MAX = 12f

    const val BUTTON_PCT = 0.115f
    const val BUTTON_MIN = 44f
    const val BUTTON_MAX = 48f

    const val PLAY_PCT = 0.185f
    const val PLAY_MIN = 56f
    const val PLAY_MAX = 88f

    const val TIME_SP_PCT = 0.031f
    const val TIME_SP_MIN = 12f
    const val TIME_SP_MAX = 14f

    const val TITLE_SP_PCT = 0.038f
    const val TITLE_SP_MIN = 14f
    const val TITLE_SP_MAX = 18f

    const val ICON_FRACTION = 0.45f
    const val PILL_HEIGHT_FRACTION = 0.75f
    const val PILL_HEIGHT_MIN = 32f
    const val PILL_HEIGHT_MAX = 36f
    const val PILL_MIN_WIDTH_FRACTION = 1.26f
    const val PILL_MIN_WIDTH_MIN = 56f
    const val PILL_MIN_WIDTH_MAX = 62f
    const val PILL_HPAD_FRACTION = 1.35f
    const val PILL_HPAD_MIN = 11f
    const val PILL_HPAD_MAX = 14f
    const val SEEK_MIN_ROW_FRACTION = 0.30f
    const val TITLE_MIN_ROW_FRACTION = 0.20f

    val BORDER_WIDTH = 1.dp
    val ROTATE_ICON_SIZE = 24.dp

    val BUTTON_BG = Color(0xD1181C26)            // rgba(24, 28, 38, 0.82)
    val BUTTON_BORDER = Color.White.copy(alpha = 0.16f)
    val SPEED_BG = Color(0xFF1C3558)
    val SPEED_TEXT = Color(0xFFB5D8FF)
    val TOP_BAR_GRADIENT = Brush.verticalGradient(
        listOf(Color.Black.copy(alpha = 0.72f), Color.Black.copy(alpha = 0.28f), Color.Transparent)
    )
    val BOTTOM_BAR_GRADIENT = Brush.verticalGradient(
        listOf(Color.Transparent, Color.Black.copy(alpha = 0.28f), Color.Black.copy(alpha = 0.72f))
    )
}

@Immutable
private data class PlayerMetrics(
    val outerMargin: Dp,
    val gap: Dp,
    val button: Dp,
    val icon: Dp,
    val playButton: Dp,
    val playMin: Dp,
    val timeText: TextUnit,
    val titleText: TextUnit,
    val pillHeight: Dp,
    val pillMinWidth: Dp,
    val pillHorizontalPadding: Dp
) {
    val buttonShape: RoundedCornerShape get() = RoundedCornerShape(button * 0.5f)
    val pillShape: RoundedCornerShape get() = RoundedCornerShape(pillHeight * 0.5f)
    fun iconFor(buttonSize: Dp): Dp = buttonSize * PlayerSizing.ICON_FRACTION

    companion object {
        fun fromWindow(windowWidth: Dp, windowHeight: Dp): PlayerMetrics {
            val s = minOf(windowWidth.value, windowHeight.value).coerceAtLeast(1f)
            val margin = (s * PlayerSizing.OUTER_MARGIN_PCT)
                .coerceIn(PlayerSizing.OUTER_MARGIN_MIN, PlayerSizing.OUTER_MARGIN_MAX).dp
            val gap = (s * PlayerSizing.GAP_PCT)
                .coerceIn(PlayerSizing.GAP_MIN, PlayerSizing.GAP_MAX).dp
            val btn = (s * PlayerSizing.BUTTON_PCT)
                .coerceIn(PlayerSizing.BUTTON_MIN, PlayerSizing.BUTTON_MAX).dp
            val play = (s * PlayerSizing.PLAY_PCT)
                .coerceIn(PlayerSizing.PLAY_MIN, PlayerSizing.PLAY_MAX).dp
            val timeSp = (s * PlayerSizing.TIME_SP_PCT)
                .coerceIn(PlayerSizing.TIME_SP_MIN, PlayerSizing.TIME_SP_MAX).sp
            val titleSp = (s * PlayerSizing.TITLE_SP_PCT)
                .coerceIn(PlayerSizing.TITLE_SP_MIN, PlayerSizing.TITLE_SP_MAX).sp
            val pillH = (btn.value * PlayerSizing.PILL_HEIGHT_FRACTION)
                .coerceIn(PlayerSizing.PILL_HEIGHT_MIN, PlayerSizing.PILL_HEIGHT_MAX).dp
            val pillMinW = (btn.value * PlayerSizing.PILL_MIN_WIDTH_FRACTION)
                .coerceIn(PlayerSizing.PILL_MIN_WIDTH_MIN, PlayerSizing.PILL_MIN_WIDTH_MAX).dp
            val pillHPad = (gap.value * PlayerSizing.PILL_HPAD_FRACTION)
                .coerceIn(PlayerSizing.PILL_HPAD_MIN, PlayerSizing.PILL_HPAD_MAX).dp
            return PlayerMetrics(
                outerMargin = margin,
                gap = gap,
                button = btn,
                icon = btn * PlayerSizing.ICON_FRACTION,
                playButton = play,
                playMin = PlayerSizing.PLAY_MIN.dp,
                timeText = timeSp,
                titleText = titleSp,
                pillHeight = pillH,
                pillMinWidth = pillMinW,
                pillHorizontalPadding = pillHPad
            )
        }
    }
}



// ----------------------------------------------------------------------------------------------
// UI
// ----------------------------------------------------------------------------------------------

private const val AUTO_HIDE_MS = 3_200L
private const val SPEED_STEP = 0.25f
private const val SPEED_MIN = 0.25f
private val PLAYER_SPEEDS = listOf(0.5f, 1f, 1.25f, 1.5f, 1.75f, 2f)
private val SLEEP_OPTIONS = listOf(0, 5, 10, 15, 30, 45, 60, 90)
/**
 * Picture resize modes cycled by the top-right resize button and selectable in the More menu:
 *  - Fit: whole video inside screen (letterbox/pillarbox as needed)
 *  - Crop: fills screen preserving aspect ratio (trims edges)
 *  - Fill (Stretch): stretches edge-to-edge to fill 100% of the screen
 */
private const val RESIZE_FIT = 0
private const val RESIZE_ZOOM = 1
private const val RESIZE_FILL = 2
private val ASPECTS = listOf(
    "Fit" to RESIZE_FIT,
    "Crop" to RESIZE_ZOOM,
    "Fill" to RESIZE_FILL
)


// ── In-app fullscreen player UI (standalone PlayerActivity removed) ─────────

private fun aspectIcon(mode: Int) = when (mode) {
    RESIZE_ZOOM -> AppleIcons.Crop
    RESIZE_FILL -> AppleIcons.FillScreen
    else -> AppleIcons.FitScreen
}

private enum class PlayerPanel { SPEED, QUALITY, AUDIO, SUBS, SLEEP, MORE }

private class TrackOpt(val label: String, val group: Tracks.Group, val index: Int, val selected: Boolean, val sort: Int)

private fun snapSpeed(s: Float): Float =
    ((s / SPEED_STEP).roundToInt() * SPEED_STEP).coerceAtLeast(SPEED_MIN)

private fun speedLabel(s: Float): String {
    val q = (s * 100f).roundToInt()
    return when {
        q % 100 == 0 -> "${q / 100}x"
        q % 10 == 0 -> "${q / 100}.${(q / 10) % 10}x"
        else -> "${q / 100}.${(q % 100).toString().padStart(2, '0')}x"
    }
}

private fun trackOptions(tracks: Tracks, type: Int): List<TrackOpt> {
    val out = ArrayList<TrackOpt>()
    tracks.groups.forEach { g ->
        if (g.type != type) return@forEach
        for (i in 0 until g.length) {
            if (!g.isTrackSupported(i)) continue
            val f = g.getTrackFormat(i)
            val tier = if (type == C.TRACK_TYPE_VIDEO) DeviceCaps.tierOf(f.width, f.height) else 0
            if (type == C.TRACK_TYPE_VIDEO && tier > 0 && !DeviceCaps.supportsHeight(tier)) continue
            val label = if (type == C.TRACK_TYPE_VIDEO) {
                if (tier > 0) MediaTools.heightText(tier)
                else "Video ${out.size + 1}"
            } else {
                f.label?.takeIf { it.isNotBlank() }
                    ?: f.language?.let { l -> runCatching { java.util.Locale(l).displayLanguage }.getOrNull() }?.takeIf { it.isNotBlank() }
                    ?: "Track ${out.size + 1}"
            }
            out.add(TrackOpt(label, g, i, g.isTrackSelected(i), if (tier > 0) tier else f.height))
        }
    }
    return if (type == C.TRACK_TYPE_VIDEO) {
        out.groupBy { it.sort }
            .map { (_, list) -> list.firstOrNull { it.selected } ?: list.first() }
            .sortedByDescending { it.sort }
    } else out
}

private fun applyTrack(player: Player, type: Int, opt: TrackOpt?) {
    val b = player.trackSelectionParameters.buildUpon()
    if (type == C.TRACK_TYPE_VIDEO) {
        // Clear any previous per-website cap so Auto or a higher manual pick takes effect immediately.
        b.clearVideoSizeConstraints()
        b.setForceHighestSupportedBitrate(false)
    }
    if (opt == null) {
        b.clearOverridesOfType(type)
        if (type == C.TRACK_TYPE_TEXT) b.setTrackTypeDisabled(type, true)
    } else {
        b.setTrackTypeDisabled(type, false)
        b.setOverrideForType(TrackSelectionOverride(opt.group.mediaTrackGroup, opt.index))
    }
    player.trackSelectionParameters = b.build()
}

private fun Modifier.glassTouchShield(onTouch: () -> Unit): Modifier = composed {
    if (!LocalWindowInteractive.current) return@composed this
    this
        .pointerInput(Unit) {
            awaitPointerEventScope {
                while (true) {
                    val event = awaitPointerEvent(PointerEventPass.Initial)
                    if (event.changes.any { it.pressed || it.previousPressed }) onTouch()
                }
            }
        }
        .pointerInput(Unit) { detectTapGestures { } }
}

/**
 * Simple, consistent Apple iOS 27 Liquid Glass surface for all video player buttons & pills:
 * uses the exact same `.liquidGlass(...)` material, live blur radius, and subtle specular edge
 * as the 3-dot Menu and Download Quality windows (no extra cyan glow or thick borders).
 */
private fun Modifier.playerLiquidGlass(
    shape: Shape = Capsule,
    active: Boolean = false,
    level: Float = 1.05f
): Modifier = composed {
    val accent = LocalGlassStyle.current.accent
    this
        .liquidGlass(
            shape = shape,
            level = level,
            extraOpacity = 0.04f,
            reactive = false,
            optical = true
        )
        .then(if (active) Modifier.background(accent.copy(alpha = 0.20f), shape) else Modifier)
}

private fun Modifier.playerControlSurface(
    shape: Shape = CircleShape,
    background: Color = PlayerSizing.BUTTON_BG
): Modifier = this
    .clip(shape)
    .background(background, shape)
    .border(PlayerSizing.BORDER_WIDTH, PlayerSizing.BUTTON_BORDER, shape)

/** Circular player control button scaled from [PlayerMetrics] (icon = 45% of button). */
@Composable
private fun PlayerGlassOrb(
    icon: ImageVector,
    contentDescription: String,
    active: Boolean = false,
    size: Dp,
    iconSize: Dp = size * PlayerSizing.ICON_FRACTION,
    haptic: Boolean = true,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    val iconTint = if (active) PlayerSizing.SPEED_TEXT else Color.White
    PlayerRoundButton(
        onClick = onClick,
        size = size,
        active = active,
        haptic = haptic,
        modifier = modifier
    ) {
        Icon(icon, contentDescription, tint = iconTint, modifier = Modifier.size(iconSize))
    }
}

/** Unified round player control button: rgba(24,28,38,0.82) fill + 1dp rgba(255,255,255,0.16) border, centered content. */
@Composable
private fun PlayerRoundButton(
    onClick: () -> Unit,
    size: Dp,
    active: Boolean = false,
    haptic: Boolean = true,
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit
) {
    val bg = if (active) PlayerSizing.SPEED_BG else PlayerSizing.BUTTON_BG
    GlowPress(
        onClick = onClick,
        haptic = haptic,
        shape = CircleShape,
        contentAlignment = Alignment.Center,
        modifier = modifier
            .size(size)
            .playerControlSurface(CircleShape, bg),
        content = content
    )
}

/** Sleek capsule pill button for Speed and Quality (true pill aspect ratio, never circular). */
@Composable
private fun PlayerPillButton(
    text: String,
    metrics: PlayerMetrics,
    background: Color = PlayerSizing.BUTTON_BG,
    textColor: Color = Color.White,
    haptic: Boolean = true,
    onClick: () -> Unit
) {
    val shape = metrics.pillShape
    GlowPress(
        onClick = onClick,
        haptic = haptic,
        shape = shape,
        modifier = Modifier
            .defaultMinSize(minWidth = metrics.pillMinWidth)
            .height(metrics.pillHeight)
            .playerControlSurface(shape, background)
            .padding(horizontal = metrics.pillHorizontalPadding)
    ) {
        Text(
            text = text,
            color = textColor,
            fontSize = metrics.timeText,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            softWrap = false,
            textAlign = TextAlign.Center
        )
    }
}

/** One option inside the player's floating menu. [sub] is a small value shown on the right. */
@Composable
private fun PlayerStaggerRow(index: Int, content: @Composable () -> Unit) {
    if (PerfTier.low) { content(); return }
    val p = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        delay((index.coerceAtMost(6) * 10L))
        p.animateTo(1f, spring(dampingRatio = 0.82f, stiffness = 680f))
    }
    Box(
        Modifier.graphicsLayer {
            val v = p.value
            alpha = v.coerceIn(0f, 1f)
            translationY = (1f - v) * 8.dp.toPx()
        }
    ) { content() }
}

/** Short resolution tag matching QualityUi.kt (8K / UHD / QHD / FHD / HD / SD / Low). */
private fun playerQualityTag(label: String): String {
    val clean = label.trim().uppercase()
    if (clean == "AUTO") return "SMART"
    val base = clean.substringBefore(' ')
    val h = base.removeSuffix("P").toIntOrNull() ?: when {
        base == "8K" -> 4320
        base == "4K" -> 2160
        base == "2K" -> 1440
        else -> 0
    }
    return when {
        h >= 4320 -> "8K"
        h >= 2160 -> "UHD"
        h >= 1440 -> "QHD"
        h >= 1080 -> "FHD"
        h >= 720 -> "HD"
        h >= 480 -> "SD"
        h > 0 -> "Low"
        else -> ""
    }
}

/**
 * Unified floating popover header matching QualitySheetHost (QualityUi.kt) pixel-for-pixel:
 * glossy 25dp tinted orb (or back orb) + bold 13sp title + 10sp subtitle + 24dp close orb.
 */
@Composable
private fun PlayerSheetHeader(
    title: String,
    subtitle: String,
    icon: ImageVector,
    onClose: () -> Unit,
    onBack: (() -> Unit)? = null
) {
    val accent = LocalGlassStyle.current.accent
    Row(
        Modifier.fillMaxWidth().padding(bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (onBack != null) {
            GlassIconButton(
                AppleIcons.ArrowBack, "Back",
                onClick = onBack,
                size = 25.dp, iconSize = 13.5.dp
            )
        } else {
            Box(
                Modifier
                    .size(25.dp)
                    .tintedGlass(CircleShape, accent, swell = 0.06f),
                contentAlignment = Alignment.Center
            ) {
                Icon(icon, null, tint = Color.White, modifier = Modifier.size(13.5.dp))
            }
        }
        Spacer(Modifier.width(7.dp))
        Column(Modifier.weight(1f)) {
            Text(
                title,
                color = TextPrimary, fontSize = 13.sp, fontWeight = FontWeight.Bold,
                letterSpacing = (-0.2).sp, maxLines = 1, overflow = TextOverflow.Ellipsis
            )
            Text(
                subtitle,
                color = TextSecondary, fontSize = 10.sp,
                maxLines = 1, overflow = TextOverflow.Ellipsis
            )
        }
        Spacer(Modifier.width(5.dp))
        GlassIconButton(
            AppleIcons.Close, "Close",
            onClick = onClose,
            size = 24.dp, iconSize = 12.dp
        )
    }
}

/**
 * Compact 2-column smoked Liquid Glass option chip matching QualityGridChip (QualityUi.kt):
 * smoked dark glassTile when unselected; vibrant accent glass + crisp rim when selected.
 */
@Composable
private fun PlayerOptionChip(
    label: String,
    tag: String = "",
    selected: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    val accent = LocalGlassStyle.current.accent
    val brightAccent = androidx.compose.ui.graphics.lerp(accent, Color.White, 0.38f)
    val shape = RoundedCornerShape(13.dp)
    val rim = Brush.verticalGradient(
        0f to accent.copy(alpha = 0.72f),
        1f to accent.copy(alpha = 0.25f)
    )
    GlowPress(
        onClick = onClick,
        shape = shape,
        modifier = modifier.then(
            if (selected) {
                Modifier
                    .clip(shape)
                    .background(Color(0xFF0A0D16).copy(alpha = 0.50f), shape)
                    .background(
                        Brush.linearGradient(listOf(accent.copy(alpha = 0.34f), accent.copy(alpha = 0.16f))),
                        shape
                    )
                    .border(0.95.dp, rim, shape)
            } else {
                Modifier.glassTile(shape, 0.11f)
            }
        )
    ) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                label,
                color = Color.White,
                fontSize = 12.5.sp,
                fontWeight = if (selected) FontWeight.Bold else FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false)
            )
            if (selected) {
                Spacer(Modifier.width(4.dp))
                Box(
                    Modifier.size(16.dp).background(accent, CircleShape),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(AppleIcons.Check, null, tint = Color.White, modifier = Modifier.size(10.5.dp))
                }
            } else if (tag.isNotEmpty()) {
                Spacer(Modifier.width(4.dp))
                Text(
                    tag,
                    color = brightAccent,
                    fontSize = 9.5.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1
                )
            }
        }
    }
}

/**
 * Menu row matching BrowserMenu's MenuRow (Ui.kt) 1-for-1:
 * 30dp CircleShape smoked glassTile icon orb, luminous sky-blue tint, 13.5sp label, dark-backed Capsule badge.
 */
@Composable
private fun PanelRow(
    label: String,
    selected: Boolean,
    sub: String? = null,
    icon: ImageVector? = null,
    chevron: Boolean = false,
    onClick: () -> Unit
) {
    val accent = LocalGlassStyle.current.accent
    val brightAccent = androidx.compose.ui.graphics.lerp(accent, Color.White, 0.34f)
    val rowShape = RoundedCornerShape(13.dp)
    Row(
        Modifier
            .fillMaxWidth()
            .clip(rowShape)
            .then(
                if (selected && !chevron) Modifier
                    .background(accent.copy(alpha = 0.22f), rowShape)
                    .border(0.75.dp, brightAccent.copy(alpha = 0.45f), rowShape)
                else Modifier
            )
            .clickableHaptic(onClick = onClick)
            .padding(horizontal = 7.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (icon != null) {
            PanelIconTile(icon, selected || !chevron)
            Spacer(Modifier.width(10.dp))
        } else {
            Spacer(Modifier.width(4.dp))
        }
        Text(
            label,
            color = TextPrimary,
            fontSize = 13.5.sp,
            fontWeight = if (selected && !chevron) FontWeight.SemiBold else FontWeight.Medium,
            maxLines = 1, overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )
        if (sub != null) {
            Spacer(Modifier.width(6.dp))
            Box(
                Modifier
                    .clip(Capsule)
                    .background(
                        if (selected) accent else Color(0xFF0A0D16).copy(alpha = 0.56f),
                        Capsule
                    )
                    .padding(horizontal = 7.dp, vertical = 2.5.dp)
            ) {
                Text(
                    sub,
                    color = if (selected) Color.White else TextPrimary,
                    fontSize = 11.sp, fontWeight = FontWeight.SemiBold, maxLines = 1
                )
            }
        }
        if (chevron) {
            Spacer(Modifier.width(4.dp))
            Icon(AppleIcons.ChevronRight, null, tint = TextSecondary, modifier = Modifier.size(15.dp))
        } else if (selected && icon == null) {
            Spacer(Modifier.width(6.dp))
            Box(
                Modifier.size(18.dp).background(accent, CircleShape),
                contentAlignment = Alignment.Center
            ) {
                Icon(AppleIcons.Check, null, tint = Color.White, modifier = Modifier.size(11.5.dp))
            }
        }
    }
}

@Composable
private fun PanelIconTile(icon: ImageVector, active: Boolean) {
    val accent = LocalGlassStyle.current.accent
    val brightAccent = androidx.compose.ui.graphics.lerp(accent, Color.White, 0.48f)
    Box(
        Modifier.size(31.dp).glassTile(CircleShape, 0.20f, if (active) accent else Color.White),
        contentAlignment = Alignment.Center
    ) {
        Icon(icon, null, tint = if (active) brightAccent else TextPrimary, modifier = Modifier.size(17.dp))
    }
}

/** Thin separator matching QualityUi.kt & BrowserMenu. */
@Composable
private fun PanelDivider() {
    Box(Modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 3.dp).height(0.5.dp).background(Separator))
}

@Composable
internal fun PlayerScreen(
    player: Player,
    title: String,
    pageUrl: String?,
    playUrl: String,
    pipMode: Boolean,
    resolving: Boolean,
    knownDurationMs: Long = 0L,
    resolveError: String?,
    canResolve: Boolean,
    isLocal: Boolean,
    choices: List<YtDlpEngine.StreamChoice>,
    choiceIndex: Int,
    onChoice: (Int) -> Unit,
    onRetry: () -> Unit,
    onOpenInBrowser: (() -> Unit)? = null,
    onClose: () -> Unit,
    onPip: () -> Unit,
    onDownload: () -> Unit,
    isVaultVideo: Boolean = false,
    isPrivate: Boolean = false,
    isReclaimed: Boolean = false,
    // true from the tap on a quality until the new stream's first picture: spinner at once, last frame dimmed, no jitter
    switching: Boolean = false,
    // overlay = drawn over the page's own <video> (WebVideoPlayer): transparent, no SurfaceView, fit / zoom go to the page
    overlay: Boolean = false,
    onFit: ((Int, Float) -> Unit)? = null,
    onSurfaceReady: ((SurfaceView?) -> Unit)? = null,
    extSubCues: List<Subtitles.Cue> = emptyList(),
    extSubName: String = "",
    onPickSubFile: (() -> Unit)? = null,
    onClearExtSub: (() -> Unit)? = null,
    externalSubTracks: List<Subtitles.SubtitleOption> = emptyList(),
    externalSubIndex: Int = -1,
    externalSubLoading: Boolean = false,
    liveCaptionLines: List<String> = emptyList(),
    onSelectExternalSub: ((Int) -> Unit)? = null,
    externalAudioTracks: List<String> = emptyList(),
    externalAudioIndex: Int = 0,
    onSelectExternalAudio: ((Int) -> Unit)? = null,
    sponsorBlockEnabled: Boolean = true,
    externalSkipEvent: InlineSkipEvent? = null,
    topLeftPip: Boolean = false
) {
    // A seamless quality switch hands the screen to another ExoPlayer: every handler / loop below reads the current one.
    @Suppress("NAME_SHADOWING")
    val player by rememberUpdatedState(player)
    val context = LocalContext.current
    val activity = context as? ComponentActivity
    val audio = remember { context.getSystemService(AudioManager::class.java) }
    val maxVolume = remember { audio?.getStreamMaxVolume(AudioManager.STREAM_MUSIC)?.coerceAtLeast(1) ?: 1 }
    val accent = LocalGlassStyle.current.accent

    var isPlaying by remember { mutableStateOf(player.isPlaying) }
    var playWhenReady by remember { mutableStateOf(player.playWhenReady) }
    val knownDur = rememberUpdatedState(knownDurationMs)
    var duration by remember {
        mutableLongStateOf(player.duration.takeIf { it != C.TIME_UNSET && it > 0 } ?: knownDurationMs)
    }
    // A quality switch opens at the second the page was paused on: the time and the bar are right from the first frame
    // (they started at 0 and the thumb swept across the bar to catch up).
    var position by remember {
        mutableLongStateOf(
            if (overlay) 0L
            else (context as? android.app.Activity)?.intent?.getLongExtra("startMs", 0L)?.coerceAtLeast(0L) ?: 0L
        )
    }
    var bufferedPosition by remember { mutableLongStateOf(0L) }
    var dragging by remember { mutableStateOf(false) }
    var speed by remember { mutableFloatStateOf(player.playbackParameters.speed) }
    var holding by remember { mutableStateOf(false) }
    var buffering by remember { mutableStateOf(player.playbackState == Player.STATE_BUFFERING) }
    var error by remember { mutableStateOf<String?>(null) }
    var controlsVisible by remember { mutableStateOf(true) }
    var locked by remember { mutableStateOf(false) }
    var unlockVisible by remember { mutableStateOf(false) }
    // Where the lock button is on screen: the unlock button appears exactly there, so it does not jump to the side.
    var lockAt by remember { mutableStateOf<androidx.compose.ui.geometry.Offset?>(null) }
    var rootAt by remember { mutableStateOf(androidx.compose.ui.geometry.Offset.Zero) }
    // Quality switch from the in-app player: that player's picture sat lower on screen (its page starts under the status
    // bar). The full player used to show it dead-centre, so the picture jumped up the moment 4K / 2K was picked. Now it
    // starts exactly where the old picture was and STAYS there: a quality switch changes the quality and nothing else
    // (no jump, no glide to the centre afterwards).
    val srcCenterY = remember {
        if (overlay) -1f else (context as? android.app.Activity)?.intent?.getFloatExtra("srcCenterY", -1f) ?: -1f
    }
    val hostView = LocalView.current
    var shiftPx by remember { mutableFloatStateOf(0f) }
    var shiftSet by remember { mutableStateOf(false) }
    // screen shape (wide / tall) when the shift was taken, and now: a different shape (rotation) or the small picture-in-picture
    // window cannot use that pixel offset
    var shiftWide by remember { mutableStateOf(false) }
    var rootWide by remember { mutableStateOf(false) }
    var hud by remember { mutableStateOf<String?>(null) }
    var zoom by remember { mutableFloatStateOf(1f) }
    // Fit / Crop is remembered SEPARATELY for landscape and for portrait (and kept for the next video too):
    // choosing Crop in landscape does not touch the portrait choice, and coming back to landscape restores Crop.
    val aspectPrefs = remember { context.getSharedPreferences("liquid", android.content.Context.MODE_PRIVATE) }
    val pCfg = remember(PlayerPrefs.version) { PlayerPrefs.config(context) }
    var aspectLand by remember { mutableIntStateOf(aspectPrefs.getInt("aspectLand", 0).coerceIn(0, ASPECTS.lastIndex)) }
    var aspectPort by remember { mutableIntStateOf(aspectPrefs.getInt("aspectPort", 0).coerceIn(0, ASPECTS.lastIndex)) }
    val screenLandscape = LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE
    val aspectIndex = if (screenLandscape) aspectLand else aspectPort
    var sleepMinutes by remember { mutableIntStateOf(0) }
    var panel by remember { mutableStateOf<PlayerPanel?>(null) }
    var nightMode by remember { mutableStateOf(aspectPrefs.getBoolean("playerNightMode", false)) }
    var showRemaining by remember { mutableStateOf(false) }
    var dblTapSide by remember { mutableIntStateOf(0) } // -1 left, +1 right, 0 hidden
    var dblTapAccSec by remember { mutableIntStateOf(0) }
    var dblTapToken by remember { mutableIntStateOf(0) }

    LaunchedEffect(dblTapToken) {
        if (dblTapToken == 0) return@LaunchedEffect
        delay(680)
        dblTapSide = 0
        dblTapAccSec = 0
    }

    // The picture the in-app player showed when it handed over to this one (a quality switch such as 4K): it stays on
    // screen until the new stream renders its first frame, so the swap never shows a black screen ('player opens again').
    val bridge = remember { if (overlay) null else PlayerSync.takeBridge() }
    val bridgeImage = remember(bridge) { bridge?.asImageBitmap() }
    var bridgeUp by remember { mutableStateOf(bridge != null) }
    LaunchedEffect(bridgeUp) {
        // backstop: never stuck on a frozen picture (first-frame callback missed, or the stream never starts)
        var waited = 0L
        while (bridgeUp && waited < 30_000L) {
            delay(250L); waited += 250L
            if (player.isPlaying && player.videoSize.width > 0) bridgeUp = false
        }
        bridgeUp = false
    }
    LaunchedEffect(resolveError) { if (resolveError != null) bridgeUp = false }
    var tracks by remember { mutableStateOf(player.currentTracks) }
    var videoH by remember { mutableIntStateOf(player.videoSize.height) }
    var subtitleLines by remember { mutableStateOf<List<String>>(emptyList()) }
    var extSubLines by remember { mutableStateOf<List<String>>(emptyList()) }
    var subOffsetMs by remember { mutableLongStateOf(0L) }
    var subSizeIdx by remember { mutableIntStateOf(Subtitles.textSizeIdx(context)) }
    var subColorIdx by remember { mutableIntStateOf(Subtitles.colorIdx(context)) }
    var subBgIdx by remember { mutableIntStateOf(Subtitles.bgIdx(context)) }
    val sbCfg = remember(SponsorBlock.version, sponsorBlockEnabled) {
        SponsorBlock.config(context).let { if (sponsorBlockEnabled) it else it.copy(enabled = false) }
    }
    var sbSegments by remember(pageUrl, sbCfg.enabled) { mutableStateOf<List<SponsorBlock.Segment>>(emptyList()) }
    val sbSkipped = remember(pageUrl) { HashSet<Int>() }
    var sbManualSeg by remember(pageUrl) { mutableStateOf<SponsorBlock.Segment?>(null) }
    var sbUndoSeg by remember(pageUrl) { mutableStateOf<SponsorBlock.Segment?>(null) }
    var videoW by remember { mutableIntStateOf(player.videoSize.width) }
    var lastTouchAt by remember { mutableLongStateOf(SystemClock.uptimeMillis()) }
    fun touch() { lastTouchAt = SystemClock.uptimeMillis() }

    val resolvingNow by rememberUpdatedState(resolving)
    DisposableEffect(player) {
        val l = object : Player.Listener {
            override fun onIsPlayingChanged(p: Boolean) {
                isPlaying = p
                if (p) error = null
            }
            override fun onPlayWhenReadyChanged(play: Boolean, reason: Int) { playWhenReady = play }
            override fun onPlaybackStateChanged(state: Int) {
                player.duration.takeIf { it != C.TIME_UNSET && it > 0 }?.let { duration = it }   // keep the old length while the new stream loads
                buffering = state == Player.STATE_BUFFERING
                if (state == Player.STATE_ENDED) controlsVisible = true
                if (state == Player.STATE_READY || (state == Player.STATE_BUFFERING && resolvingNow)) error = null
            }
            override fun onTracksChanged(t: Tracks) { tracks = t }
            // a new stream was set (automatic step down after a decoder error, quality switch): the old error no longer applies
            override fun onTimelineChanged(timeline: androidx.media3.common.Timeline, reason: Int) {
                if (reason == Player.TIMELINE_CHANGE_REASON_PLAYLIST_CHANGED && !timeline.isEmpty) error = null
            }
            override fun onVideoSizeChanged(v: androidx.media3.common.VideoSize) { videoH = v.height; videoW = v.width }
            override fun onCues(cueGroup: androidx.media3.common.text.CueGroup) {
                subtitleLines = cueGroup.cues.mapNotNull { it.text?.toString()?.trim()?.takeIf { s -> s.isNotEmpty() } }
            }
            override fun onRenderedFirstFrame() { bridgeUp = false }
            override fun onPlayerError(e: PlaybackException) {
                // If PlayerActivity already engaged silent auto-recovery (re-resolve, header retry, seek clamp),
                // keep the spinner up instead of flashing an error popup over a recovering video!
                if (resolvingNow) {
                    error = null
                    buffering = true
                    return
                }
                buffering = false
                error = when (e.errorCode) {
                    PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS ->
                        "The site refused this stream (it is protected or has expired)."
                    PlaybackException.ERROR_CODE_PARSING_CONTAINER_UNSUPPORTED,
                    PlaybackException.ERROR_CODE_PARSING_MANIFEST_UNSUPPORTED ->
                        "This link is not a playable video file."
                    PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED,
                    PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT ->
                        "Network problem. Check the connection and retry."
                    PlaybackException.ERROR_CODE_DECODER_INIT_FAILED,
                    PlaybackException.ERROR_CODE_DECODING_FAILED,
                    PlaybackException.ERROR_CODE_DECODING_FORMAT_EXCEEDS_CAPABILITIES,
                    PlaybackException.ERROR_CODE_DECODING_FORMAT_UNSUPPORTED ->
                        "This phone can't decode this video (an unsupported codec, or too sharp). " +
                            "Play a lower quality, such as 4K or FHD."
                    else -> e.errorCodeName
                }
            }
        }
        val pl = player
        pl.addListener(l)
        // a swapped-in player is already playing: catch the controls up with it
        isPlaying = pl.isPlaying; playWhenReady = pl.playWhenReady
        buffering = pl.playbackState == Player.STATE_BUFFERING
        tracks = pl.currentTracks; videoH = pl.videoSize.height; videoW = pl.videoSize.width
        speed = pl.playbackParameters.speed
        onDispose { pl.removeListener(l) }
    }
    LaunchedEffect(resolving, resolveError) { if (resolving) error = null }
    LaunchedEffect(sleepMinutes) {
        if (sleepMinutes <= 0) return@LaunchedEffect
        delay(sleepMinutes * 60_000L)
        player.pause(); hud = "Sleep timer - paused"; sleepMinutes = 0
    }
    LaunchedEffect(hud) {
        val h = hud ?: return@LaunchedEffect
        val ms = if (h.startsWith("Skipped") || h.startsWith("Undo")) 2_400L else 1_100L
        delay(ms)
        hud = null
    }
    LaunchedEffect(externalSkipEvent?.id) {
        val ev = externalSkipEvent ?: return@LaunchedEffect
        if (android.os.SystemClock.uptimeMillis() - ev.id > 5_000L) return@LaunchedEffect
        Haptics.fire(hostView, Hx.TICK)
        if (ev.showToast) hud = "Skipped ${ev.label}"
        val sec = ev.backToMs / 1000.0
        sbUndoSeg = SponsorBlock.Segment(sec, sec + 1.0, "sponsor")
    }
    LaunchedEffect(unlockVisible) { if (unlockVisible) { delay(2500); unlockVisible = false } }
    LaunchedEffect(controlsVisible, isPlaying, locked, buffering, error, dragging, panel) {
        if (!controlsVisible || locked || !isPlaying || buffering || error != null || dragging || panel != null) return@LaunchedEffect
        lastTouchAt = SystemClock.uptimeMillis()
        while (isActive) {
            val left = AUTO_HIDE_MS - (SystemClock.uptimeMillis() - lastTouchAt)
            if (left <= 0L) { controlsVisible = false; break }
            delay(left)
        }
    }

    fun brightnessNow(): Float {
        val b = activity?.window?.attributes?.screenBrightness ?: -1f
        return if (b < 0f) 0.5f else b
    }
    fun setBrightness(v: Float) {
        val w = activity?.window ?: return
        val a = w.attributes; a.screenBrightness = v.coerceIn(0.02f, 1f); w.attributes = a
    }
    fun volumeNow(): Float = (audio?.getStreamVolume(AudioManager.STREAM_MUSIC) ?: 0).toFloat() / maxVolume
    fun setVolume(v: Float) {
        val am = audio ?: return
        val i = (v.coerceIn(0f, 1f) * maxVolume).roundToInt().coerceIn(0, maxVolume)
        runCatching { am.setStreamVolume(AudioManager.STREAM_MUSIC, i, 0) }
        if (i > 0 && player.volume < 0.01f) player.volume = 1f
    }
    LaunchedEffect(Unit) {
        if (pCfg.rememberSpeed && abs(pCfg.savedSpeed - 1f) > 0.01f && abs(player.playbackParameters.speed - 1f) < 0.01f) {
            speed = pCfg.savedSpeed
            runCatching { player.setPlaybackSpeed(pCfg.savedSpeed) }
        }
        if (pCfg.rememberBrightness && pCfg.savedBrightness >= 0.02f) {
            setBrightness(pCfg.savedBrightness)
        }
        if (!isReclaimed && pCfg.rememberVolume && pCfg.savedVolume >= 0f) {
            setVolume(pCfg.savedVolume)
        }
    }
    LaunchedEffect(pCfg.autoPlayNext, player) {
        runCatching { (player as? ExoPlayer)?.pauseAtEndOfMediaItems = !pCfg.autoPlayNext }
    }
    fun seekBy(delta: Long) {
        val d = player.duration
        var t = player.currentPosition + delta
        t = if (d != C.TIME_UNSET && d > 0L) t.coerceIn(0L, d) else t.coerceAtLeast(0L)
        player.seekTo(t); position = t
    }
    fun togglePlay() {
        val wants = player.playWhenReady && player.playbackState != Player.STATE_ENDED
        if (wants) player.pause()
        else {
            if (!overlay) {
                MediaCoordinator.claim(MediaOwner.PLAYER_VIDEO, context.applicationContext, suppressCard = isVaultVideo)
            }
            if (player.playbackState == Player.STATE_ENDED) player.seekTo(0)
            player.play()
        }
    }

    // Clean rotation & controls choreography (token-guarded so rapid double-taps never race)
    val uiScope = rememberCoroutineScope()
    var rotateHidingControls by remember { mutableStateOf(false) }
    var rotateToken by remember { mutableIntStateOf(0) }
    var didInitialPlayMorph by remember { mutableStateOf(PerfTier.low) }
    var lastOrientLand by remember { mutableStateOf(screenLandscape) }
    var manualRotatePending by remember { mutableStateOf(false) }
    LaunchedEffect(screenLandscape) {
        if (screenLandscape == lastOrientLand) return@LaunchedEffect
        lastOrientLand = screenLandscape
        val wasManual = manualRotatePending
        manualRotatePending = false
        rotateHidingControls = false
        if (wasManual) Haptics.fire(hostView, Hx.TICK)
    }
    fun performSmoothRotate() {
        touch()
        Haptics.fire(hostView, Hx.PRESS)
        if (PerfTier.low) {
            rotate(activity)
            return
        }
        val tok = ++rotateToken
        manualRotatePending = true
        rotateHidingControls = true
        uiScope.launch {
            delay(75L)
            if (tok != rotateToken) return@launch
            rotate(activity)
            delay(440L)
            if (tok == rotateToken) {
                rotateHidingControls = false
                manualRotatePending = false
            }
        }
    }
    val barsVisible = controlsVisible && !rotateHidingControls && !locked && error == null && !resolving
    // Poll timeline ONLY while bars are visible (0 recompositions/sec while watching full-screen video!)
    LaunchedEffect(barsVisible, pipMode) {
        if (!barsVisible || pipMode) return@LaunchedEffect
        while (isActive) {
            if (!dragging) {
                val d = player.duration
                if (d != C.TIME_UNSET && d > 0) duration = d
                else if (duration <= 0L && knownDur.value > 0L) duration = knownDur.value
                val p = player.currentPosition.coerceAtLeast(0)
                if (!(p == 0L && position > 1_000L && player.playbackState != Player.STATE_READY)) position = p
            }
            bufferedPosition = player.bufferedPosition.coerceAtLeast(0)
            delay(250)
        }
    }
    LaunchedEffect(extSubName, extSubCues) { subOffsetMs = 0L }
    // Lightweight 120ms ticker ONLY when an external SRT / VTT file is loaded (0 overhead otherwise!)
    LaunchedEffect(extSubCues, subOffsetMs, isPlaying) {
        if (extSubCues.isEmpty()) {
            extSubLines = emptyList()
            return@LaunchedEffect
        }
        while (isActive) {
            extSubLines = Subtitles.activeLinesAt(extSubCues, player.currentPosition.coerceAtLeast(0L), subOffsetMs)
            delay(if (isPlaying) 120L else 400L)
        }
    }
    // SponsorBlock for BOTH standalone PlayerActivity AND in-app fullscreen InlinePlayer (colored seekbar + pills)
    LaunchedEffect(pageUrl, playUrl, sbCfg) {
        if (!sbCfg.enabled) {
            sbSegments = emptyList()
            sbManualSeg = null
            sbUndoSeg = null
            return@LaunchedEffect
        }
        val vid = YtThumb.idOf(pageUrl) ?: YtThumb.idOf(playUrl)
            ?: run { sbSegments = emptyList(); return@LaunchedEffect }
        SponsorBlock.fetch(context, vid) { segs -> sbSegments = segs }
    }
    LaunchedEffect(sbUndoSeg) {
        if (sbUndoSeg != null) {
            delay(4_500L)
            sbUndoSeg = null
        }
    }
    LaunchedEffect(sbSegments, isPlaying, overlay, sbCfg) {
        if (sbSegments.isEmpty() || !isPlaying) {
            sbManualSeg = null
            return@LaunchedEffect
        }
        while (isActive) {
            val posMs = player.currentPosition
            var foundManual: SponsorBlock.Segment? = null
            for (i in sbSegments.indices) {
                val seg = sbSegments[i]
                if (seg.action == SbAction.SHOW || seg.action == SbAction.OFF) continue
                if (posMs in seg.startMs until (seg.endMs - 350L)) {
                    if (seg.action == SbAction.SKIP && !overlay) {
                        if (sbCfg.skipOnce && i in sbSkipped) continue
                        sbSkipped.add(i)
                        val savedSec = ((seg.endMs - posMs).coerceAtLeast(0L)) / 1000.0
                        player.seekTo(seg.endMs)
                        SponsorBlock.recordSkip(context, savedSec)
                        Haptics.fire(hostView, Hx.TICK)
                        if (sbCfg.showToast) hud = "Skipped ${seg.label()}"
                        sbUndoSeg = seg
                        sbManualSeg = null
                        break
                    } else if (seg.action == SbAction.MANUAL) {
                        foundManual = seg
                        break
                    }
                }
            }
            sbManualSeg = foundManual
            delay(300L)
        }
    }
    val videoOpts = remember(tracks) { trackOptions(tracks, C.TRACK_TYPE_VIDEO) }
    val audioOpts = remember(tracks) { trackOptions(tracks, C.TRACK_TYPE_AUDIO) }
    val isYoutubeVideo = remember(pageUrl, playUrl) {
        YtDlpEngine.isYoutubeUrl(pageUrl) || YtDlpEngine.isYoutubeUrl(playUrl)
    }
    val hasYtAudioTracks = isYoutubeVideo && (externalAudioTracks.size > 1 || audioOpts.size > 1)
    val textOpts = remember(tracks) { trackOptions(tracks, C.TRACK_TYPE_TEXT) }
    val embeddedSubsOff = player.trackSelectionParameters.disabledTrackTypes.contains(C.TRACK_TYPE_TEXT) || textOpts.none { it.selected }
    val extSubActive = extSubCues.isNotEmpty() || externalSubIndex >= 0 || liveCaptionLines.isNotEmpty()
    val subsOff = !extSubActive && embeddedSubsOff
    val hasVideoSubtitles = externalSubTracks.isNotEmpty() || textOpts.isNotEmpty() || extSubActive
    val curChoice = choices.getOrNull(choiceIndex)
    val qualityLabel = when {
        choices.size > 1 && curChoice != null ->
            if (curChoice.height > 0) MediaTools.heightText(DeviceCaps.tier(curChoice))
            else MediaTools.playerText(curChoice.label)
        videoH > 0 -> MediaTools.heightText(DeviceCaps.tierOf(videoW, videoH))
        else -> "Auto"
    }
    val isAutoQuality = qualityLabel.startsWith("Auto", ignoreCase = true)
    // Single canonical resolution class (identical in Quality sheet, Current header & bottom badge!):
    // - Manual pick: always matches the picked StreamChoice tier (2K -> 2K, 4K -> 4K)
    // - Auto mode: reflects the live playing frame's canonical tier via DeviceCaps.tierOf(videoW, videoH)
    val activeTier = when {
        !isAutoQuality && curChoice != null && curChoice.height > 0 -> DeviceCaps.tier(curChoice)
        videoH > 0 -> DeviceCaps.tierOf(videoW, videoH)
        curChoice != null && curChoice.height > 0 -> DeviceCaps.tier(curChoice)
        else -> 0
    }
    val qualityPillText = if (activeTier > 0) MediaTools.heightText(activeTier)
                          else qualityLabel.removePrefix("Auto").trim().ifBlank { "Auto" }
    // Live foldable hinge tracking (updates immediately on fold/unfold/rotate without restarting playback)
    var foldingFeature by remember { mutableStateOf<FoldingFeature?>(null) }
    LaunchedEffect(activity) {
        val act = activity ?: return@LaunchedEffect
        runCatching {
            WindowInfoTracker.getOrCreate(act).windowLayoutInfo(act).collect { info ->
                foldingFeature = info.displayFeatures.filterIsInstance<FoldingFeature>().firstOrNull()
            }
        }
    }

    LaunchedEffect(aspectIndex, zoom) { if (overlay) onFit?.invoke(aspectIndex, zoom) }

    val fitMode = ASPECTS[aspectIndex.coerceIn(0, ASPECTS.lastIndex)].second == RESIZE_FIT
    val ownedPlayerBackdrop = remember { GlassBackdrop() }
    var videoSurfaceRef by remember { mutableStateOf<SurfaceView?>(null) }
    val copyHandler = remember { Handler(Looper.getMainLooper()) }
    val copyLoc = remember { IntArray(2) }
    val copyPool = remember { arrayOfNulls<Bitmap>(2) }
    var copySlot by remember { mutableIntStateOf(0) }
    var copyInFlight by remember { mutableStateOf(false) }
    val hudActive = hud != null
    val errActive = resolveError != null || error != null

    DisposableEffect(ownedPlayerBackdrop) {
        onDispose {
            ownedPlayerBackdrop.setCustomFrame(null)
            copyPool[0] = null
            copyPool[1] = null
        }
    }

    fun requestVideoGlassFrame() {
        if (copyInFlight || PerfTier.low || Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return
        if (!overlay) {
            val vs = videoSurfaceRef
            if (vs != null && vs.holder.surface.isValid && vs.width > 16 && vs.height > 16) {
                runCatching {
                    val aspect = vs.width.toFloat() / vs.height.toFloat().coerceAtLeast(1f)
                    val bw = if (aspect >= 1f) 200 else (200f * aspect).roundToInt().coerceIn(80, 200)
                    val bh = if (aspect >= 1f) (200f / aspect).roundToInt().coerceIn(80, 200) else 200
                    val slot = copySlot and 1
                    copySlot = slot xor 1
                    val existing = copyPool[slot]
                    val bmp = if (existing != null && !existing.isRecycled && existing.width == bw && existing.height == bh) {
                        existing
                    } else {
                        Bitmap.createBitmap(bw, bh, Bitmap.Config.RGB_565).also { copyPool[slot] = it }
                    }
                    vs.getLocationInWindow(copyLoc)
                    val bounds = androidx.compose.ui.geometry.Rect(
                        copyLoc[0].toFloat(), copyLoc[1].toFloat(),
                        (copyLoc[0] + vs.width).toFloat(), (copyLoc[1] + vs.height).toFloat()
                    )
                    copyInFlight = true
                    PixelCopy.request(vs, bmp, { res ->
                        copyInFlight = false
                        if (res == PixelCopy.SUCCESS) {
                            ownedPlayerBackdrop.setCustomFrame(bmp, bounds)
                        }
                    }, copyHandler)
                }.onFailure { copyInFlight = false }
            }
        } else {
            val win = activity?.window ?: return
            val decor = win.decorView
            val vw = decor.width
            val vh = decor.height
            if (vw < 32 || vh < 32) return
            runCatching {
                val aspect = vw.toFloat() / vh.toFloat().coerceAtLeast(1f)
                val bw = if (aspect >= 1f) 240 else (240f * aspect).roundToInt().coerceIn(80, 240)
                val bh = if (aspect >= 1f) (240f / aspect).roundToInt().coerceIn(80, 240) else 240
                val slot = copySlot and 1
                copySlot = slot xor 1
                val existing = copyPool[slot]
                val bmp = if (existing != null && !existing.isRecycled && existing.width == bw && existing.height == bh) {
                    existing
                } else {
                    Bitmap.createBitmap(bw, bh, Bitmap.Config.RGB_565).also { copyPool[slot] = it }
                }
                val bounds = androidx.compose.ui.geometry.Rect(0f, 0f, vw.toFloat(), vh.toFloat())
                PixelCopy.request(win, bmp, { res ->
                    if (res == PixelCopy.SUCCESS) {
                        ownedPlayerBackdrop.setCustomFrame(bmp, bounds)
                    }
                }, copyHandler)
            }
        }
    }

    // Live video glass pump:
    //  - Standalone PlayerActivity: ~5 Hz live video refraction while panel/HUD/error is open, 1 frame when bars open, 0 Hz idle!
    //  - InlinePlayer: captures clean hardware video frame whenever bars are up and panel is closed (0 feedback loop!).
    LaunchedEffect(barsVisible, panel, hudActive, dblTapSide, errActive, overlay, pipMode) {
        if (pipMode || PerfTier.low || PerfTier.thermalWarm || Build.VERSION.SDK_INT < Build.VERSION_CODES.S) {
            ownedPlayerBackdrop.setAmbientVideoFrame(null)
            return@LaunchedEffect
        }
        val panelOpenNow = panel != null
        val anyOverlay = panelOpenNow || hudActive || dblTapSide != 0 || errActive
        if (!overlay) {
            if (!barsVisible && !anyOverlay) return@LaunchedEffect
            requestVideoGlassFrame()
            if (!panelOpenNow && !errActive) return@LaunchedEffect
            val liveMs = if (PerfTier.balanced) 650L else 420L
            while (isActive && !PerfTier.thermalWarm && (panelOpenNow || errActive)) {
                delay(liveMs)
                requestVideoGlassFrame()
            }
        } else {
            // InlinePlayer: 0 Hz PixelCopy while controls are hidden (prevents GPU heating during movies!).
            if (!barsVisible && !anyOverlay) {
                ownedPlayerBackdrop.setAmbientVideoFrame(null)
                return@LaunchedEffect
            } else {
                if (ownedPlayerBackdrop.customBitmap == null) requestVideoGlassFrame()
                val win = activity?.window ?: return@LaunchedEffect
                val decor = win.decorView
                val ambPool = arrayOfNulls<Bitmap>(2)
                var ambSlot = 0
                var ambInFlight = false
                val liveMs = if (PerfTier.balanced) 750L else 520L
                try {
                    while (isActive && !PerfTier.thermalWarm) {
                        val vw = decor.width
                        val vh = decor.height
                        if (!ambInFlight && vw > 100 && vh > 100) {
                            runCatching {
                                // Strictly unobstructed video strip (below top bar, above center Play orb, left of right popover!)
                                val rightEdge = if (panelOpenNow) {
                                    (vw - (256f * context.resources.displayMetrics.density).toInt()).coerceIn((vw * 0.28f).toInt(), (vw * 0.62f).toInt())
                                } else {
                                    (vw * 0.86f).toInt()
                                }
                                val leftEdge = if (panelOpenNow) 0 else (vw * 0.14f).toInt()
                                val srcRect = android.graphics.Rect(leftEdge, (vh * 0.20f).toInt(), rightEdge, (vh * 0.36f).toInt())
                                val bw = 120
                                val bh = 72
                                val slot = ambSlot and 1
                                ambSlot = slot xor 1
                                val ex = ambPool[slot]
                                val bmp = if (ex != null && !ex.isRecycled && ex.width == bw && ex.height == bh) ex
                                          else Bitmap.createBitmap(bw, bh, Bitmap.Config.RGB_565).also { ambPool[slot] = it }
                                ambInFlight = true
                                PixelCopy.request(win, srcRect, bmp, { res ->
                                    ambInFlight = false
                                    if (res == PixelCopy.SUCCESS) ownedPlayerBackdrop.setAmbientVideoFrame(bmp)
                                }, copyHandler)
                            }.onFailure { ambInFlight = false }
                        }
                        delay(liveMs)
                    }
                } finally {
                    ownedPlayerBackdrop.setAmbientVideoFrame(null)
                }
            }
        }
    }

    val shownShift = if (fitMode && !pipMode && rootWide == shiftWide) shiftPx else 0f
    val skipInnerBloom = PerfTier.low || pipMode || overlay || isReclaimed || bridgeImage != null
    val cinemaBloom = remember { Animatable(if (skipInnerBloom) 1f else 0f) }
    LaunchedEffect(Unit) {
        if (!skipInnerBloom) {
            cinemaBloom.animateTo(1f, tween(175, easing = AurexMotion.EaseApple))
        }
    }
    CompositionLocalProvider(LocalGlassBackdrop provides ownedPlayerBackdrop) {
    BoxWithConstraints(Modifier.fillMaxSize().graphicsLayer {
        val p = cinemaBloom.value
        if (p < 0.999f && !pipMode) {
            alpha = p.coerceIn(0f, 1f)
            val sc = 0.962f + 0.038f * p
            scaleX = sc
            scaleY = sc
        }
    }.onGloballyPositioned {
        rootAt = it.positionInRoot()
        rootWide = it.size.width > it.size.height
        if (!shiftSet && srcCenterY >= 0f && it.size.height > 0) {
            shiftSet = true
            shiftWide = rootWide
            val loc = IntArray(2)
            hostView.getLocationOnScreen(loc)
            val mine = loc[1] + rootAt.y + it.size.height / 2f
            shiftPx = (srcCenterY - mine).coerceIn(-it.size.height * 0.1f, it.size.height * 0.1f)
        }
    }.then(if (overlay) Modifier else Modifier.background(Color.Black))) {
        val winW = maxWidth
        val winH = maxHeight
        val metrics = remember(winW, winH) { PlayerMetrics.fromWindow(winW, winH) }
        val density = LocalDensity.current
        val layoutDir = LocalLayoutDirection.current
        val safeInsets = WindowInsets.systemBars.union(WindowInsets.displayCutout)
        val safeStart = with(density) { safeInsets.getLeft(density, layoutDir).toDp() }
        val safeEnd = with(density) { safeInsets.getRight(density, layoutDir).toDp() }
        val safeTop = with(density) { safeInsets.getTop(density).toDp() }
        val safeBottom = with(density) { safeInsets.getBottom(density).toDp() }

        // Foldable hinge geometry in current-window dp coordinates
        val fold = foldingFeature
        val foldLeftDp = if (fold != null) with(density) { (fold.bounds.left - rootAt.x).coerceAtLeast(0f).toDp() } else 0.dp
        val foldTopDp = if (fold != null) with(density) { (fold.bounds.top - rootAt.y).coerceAtLeast(0f).toDp() } else 0.dp
        val foldRightDp = if (fold != null) with(density) { (fold.bounds.right - rootAt.x).coerceIn(0f, winW.toPx()).toDp() } else 0.dp
        val foldBottomDp = if (fold != null) with(density) { (fold.bounds.bottom - rootAt.y).coerceIn(0f, winH.toPx()).toDp() } else 0.dp

        val isTabletop = !pipMode && fold != null &&
            fold.orientation == FoldingFeature.Orientation.HORIZONTAL &&
            fold.state == FoldingFeature.State.HALF_OPENED &&
            foldTopDp > 48.dp && (winH - foldBottomDp) > 48.dp
        val isFlatHorizHinge = !pipMode && !isTabletop && fold != null &&
            fold.orientation == FoldingFeature.Orientation.HORIZONTAL &&
            fold.isSeparating &&
            foldTopDp > 0.dp && foldBottomDp < winH
        val isVertHinge = !pipMode && fold != null &&
            fold.orientation == FoldingFeature.Orientation.VERTICAL &&
            (fold.isSeparating || fold.state == FoldingFeature.State.HALF_OPENED) &&
            foldLeftDp > 48.dp && (winW - foldRightDp) > 48.dp

        val useRightHalf = isVertHinge && (winW - foldRightDp) >= foldLeftDp
        val ctrlBoxOffsetX = if (isVertHinge && useRightHalf) foldRightDp else 0.dp
        val ctrlBoxOffsetY = if (isTabletop) foldBottomDp else 0.dp
        val ctrlBoxW = when {
            isVertHinge -> if (useRightHalf) (winW - foldRightDp).coerceAtLeast(0.dp) else foldLeftDp
            else -> winW
        }
        val ctrlBoxH = when {
            isTabletop -> (winH - foldBottomDp).coerceAtLeast(0.dp)
            else -> winH
        }
        val ctrlSafeStart = if (isVertHinge && useRightHalf) 0.dp else safeStart
        val ctrlSafeEnd = if (isVertHinge && !useRightHalf) 0.dp else safeEnd
        val ctrlSafeTop = if (isTabletop) 0.dp else safeTop
        val ctrlSafeBottom = safeBottom

        // Include status bar / cutout INSIDE the outer margin & mirror horizontal margins
        // so left and right controls stay perfectly symmetrical in landscape and portrait.
        val maxHorizInset = maxOf(ctrlSafeStart, ctrlSafeEnd)
        val symHorizEdge = if (maxHorizInset > 0.dp) maxOf(metrics.outerMargin, maxHorizInset + 4.dp) else metrics.outerMargin
        val edgeStart = if (isVertHinge) {
            if (ctrlSafeStart > 0.dp) maxOf(metrics.outerMargin, ctrlSafeStart + 4.dp) else metrics.outerMargin
        } else symHorizEdge
        val edgeEnd = if (isVertHinge) {
            if (ctrlSafeEnd > 0.dp) maxOf(metrics.outerMargin, ctrlSafeEnd + 4.dp) else metrics.outerMargin
        } else symHorizEdge
        val edgeTop = if (ctrlSafeTop > 0.dp) maxOf(metrics.outerMargin, ctrlSafeTop + 4.dp) else metrics.outerMargin
        val edgeBottom = if (ctrlSafeBottom > 0.dp) maxOf(metrics.outerMargin, ctrlSafeBottom + 4.dp) else metrics.outerMargin

        // Content measurement (respects user fontScale automatically via rememberTextMeasurer)
        val textMeasurer = rememberTextMeasurer()
        val timeTextStyle = remember(metrics.timeText) {
            TextStyle(
                fontSize = metrics.timeText,
                fontWeight = FontWeight.Medium,
                fontFeatureSettings = "tnum"
            )
        }
        val pillTextStyle = remember(metrics.timeText) {
            TextStyle(
                fontSize = metrics.timeText,
                fontWeight = FontWeight.SemiBold
            )
        }
        val speedText = remember(speed) { speedLabel(speed) }
        val durDisplay = when {
            duration <= 0L -> "0:00"
            showRemaining -> "-" + formatDuration((duration - position).coerceAtLeast(0L))
            else -> formatDuration(duration)
        }
        val curDisplayWhenNoTotal = if (showRemaining && duration > 0L) {
            "-" + formatDuration((duration - position).coerceAtLeast(0L))
        } else {
            formatDuration(position)
        }

        val availRowW = (ctrlBoxW - edgeStart - edgeEnd).coerceAtLeast(0.dp)
        val availCtrlH = (ctrlBoxH - edgeTop - edgeBottom).coerceAtLeast(0.dp)

        // Bottom-row adaptation: hide total time if seek bar would get < 30% of bottom row
        val timeTemplate = when {
            duration >= 36_000_000L -> "88:88:88"
            duration >= 3_600_000L -> "8:88:88"
            else -> "88:88"
        }
        val curSample = if (showRemaining) "-$timeTemplate" else timeTemplate
        val curTextW = remember(curSample, timeTextStyle, density) {
            with(density) {
                textMeasurer.measure(curSample, style = timeTextStyle, maxLines = 1).size.width.toDp()
            }
        }
        val totTextW = remember(timeTemplate, timeTextStyle, density) {
            with(density) {
                textMeasurer.measure(timeTemplate, style = timeTextStyle, maxLines = 1).size.width.toDp()
            }
        }
        val speedPillW = remember(speedText, pillTextStyle, metrics.pillMinWidth, metrics.pillHorizontalPadding, density) {
            with(density) {
                val tw = textMeasurer.measure(speedText, style = pillTextStyle, maxLines = 1).size.width.toDp()
                maxOf(metrics.pillMinWidth, tw + metrics.pillHorizontalPadding * 2)
            }
        }
        val qualityPillW = remember(isLocal, qualityPillText, pillTextStyle, metrics.pillMinWidth, metrics.pillHorizontalPadding, density) {
            if (!isLocal) {
                with(density) {
                    val tw = textMeasurer.measure(qualityPillText, style = pillTextStyle, maxLines = 1).size.width.toDp()
                    maxOf(metrics.pillMinWidth, tw + metrics.pillHorizontalPadding * 2)
                }
            } else 0.dp
        }
        val fullBottomGaps = metrics.gap * (if (!isLocal) 4 else 3)
        val seekWWithTotal = availRowW - curTextW - totTextW - speedPillW - qualityPillW - fullBottomGaps
        val hideTotalTime = duration <= 0L || seekWWithTotal < availRowW * PlayerSizing.SEEK_MIN_ROW_FRACTION

        // Top-row adaptation: move Fit and Lock into More if title would get < 20% of top row
        val titleWWithFullPill = availRowW - metrics.button - (metrics.button * 4) - (metrics.gap * 2)
        val moveFitLockToMore = titleWWithFullPill < availRowW * PlayerSizing.TITLE_MIN_ROW_FRACTION

        // Center overlap adaptation: hide Rotate first, then shrink Play to minimum
        val clearCenterH = availCtrlH - (metrics.button * 2) - (metrics.gap * 2)
        val rowsOverlapNominalPlay = clearCenterH < metrics.playButton
        val effectivePlaySize = if (rowsOverlapNominalPlay) metrics.playMin else metrics.playButton
        val effectivePlayIcon = metrics.iconFor(effectivePlaySize)
        val effTopPad = if (clearCenterH < effectivePlaySize) {
            (edgeTop - (effectivePlaySize - clearCenterH) * 0.5f).coerceIn(ctrlSafeTop, edgeTop)
        } else edgeTop
        val effBottomPad = if (clearCenterH < effectivePlaySize) {
            (edgeBottom - (effectivePlaySize - clearCenterH) * 0.5f).coerceIn(ctrlSafeBottom, edgeBottom)
        } else edgeBottom
        val hasPlaylist = !overlay && player.mediaItemCount > 1
        val showPlaylistBtns = hasPlaylist &&
            availRowW >= effectivePlaySize + (metrics.button * 2) + (metrics.gap * 2)
        val centerClusterHalfW = if (showPlaylistBtns) {
            effectivePlaySize * 0.5f + metrics.gap + metrics.button
        } else {
            effectivePlaySize * 0.5f
        }
        val rotateOverlapsCenter = (ctrlBoxW * 0.5f) + centerClusterHalfW + metrics.gap >
            (ctrlBoxW - edgeEnd - metrics.button)
        val showRotateButton = !rowsOverlapNominalPlay &&
            clearCenterH >= metrics.button &&
            !rotateOverlapsCenter

        val centerOffsetY = if (isFlatHorizHinge) {
            val midY = ctrlBoxH * 0.5f
            val halfH = maxOf(effectivePlaySize, metrics.button) * 0.5f
            val hitsHinge = (midY + halfH) > (foldTopDp - metrics.gap) && (midY - halfH) < (foldBottomDp + metrics.gap)
            if (!hitsHinge) 0.dp
            else {
                val topSpace = (foldTopDp - effTopPad - metrics.button - metrics.gap).coerceAtLeast(0.dp)
                val botSpace = (ctrlBoxH - effBottomPad - metrics.button - metrics.gap - foldBottomDp).coerceAtLeast(0.dp)
                if (botSpace >= topSpace) {
                    val targetY = foldBottomDp + metrics.gap + halfH
                    (targetY - midY).coerceAtLeast(0.dp)
                } else {
                    val targetY = foldTopDp - metrics.gap - halfH
                    (targetY - midY).coerceAtMost(0.dp)
                }
            }
        } else 0.dp

        if (!overlay) {
            DisposableEffect(Unit) {
                onDispose {
                    val sv = videoSurfaceRef
                    if (sv != null) {
                        runCatching { (sv.tag as? Player)?.clearVideoSurfaceView(sv) }
                        sv.tag = null
                    }
                    videoSurfaceRef = null
                    onSurfaceReady?.invoke(null)
                }
            }
            BoxWithConstraints(
                Modifier
                    .then(
                        if (isTabletop) Modifier.align(Alignment.TopCenter).fillMaxWidth().height(foldTopDp)
                        else Modifier.fillMaxSize()
                    )
                    .clipToBounds(),
                contentAlignment = Alignment.Center
            ) {
                val resizeMode = ASPECTS[aspectIndex.coerceIn(0, ASPECTS.lastIndex)].second
                val surfaceModifier = if (resizeMode == RESIZE_FILL) {
                    Modifier.fillMaxSize()
                } else if (videoW > 0 && videoH > 0 && maxWidth > 0.dp && maxHeight > 0.dp) {
                    val vAr = videoW.toFloat() / videoH.toFloat()
                    val sAr = maxWidth.value / maxHeight.value
                    val (tw, th) = if (resizeMode == RESIZE_FIT) {
                        if (vAr > sAr) maxWidth to (maxWidth / vAr) else (maxHeight * vAr) to maxHeight
                    } else {
                        if (vAr > sAr) (maxHeight * vAr) to maxHeight else maxWidth to (maxWidth / vAr)
                    }
                    Modifier.requiredSize(tw, th)
                } else {
                    Modifier.fillMaxSize()
                }
                AndroidView(
                    factory = { ctx ->
                        SurfaceView(ctx).apply {
                            videoSurfaceRef = this
                            onSurfaceReady?.invoke(this)
                            player.setVideoSurfaceView(this)
                            tag = player
                        }
                    },
                    modifier = surfaceModifier.graphicsLayer {
                        scaleX = zoom; scaleY = zoom
                        translationY = shownShift
                    },
                    update = { sv ->
                        videoSurfaceRef = sv
                        onSurfaceReady?.invoke(sv)
                        if (sv.tag !== player) {
                            runCatching { (sv.tag as? Player)?.clearVideoSurfaceView(sv) }
                            player.setVideoSurfaceView(sv)
                            sv.tag = player
                        }
                    }
                )
            }
        }

        val bridgeAlphaState = animateFloatAsState(
            targetValue = if (!overlay && bridgeUp && bridgeImage != null) 1f else 0f,
            animationSpec = tween(durationMillis = if (PerfTier.low) 60 else 140, easing = AurexMotion.EaseEmphasizedStd),
            label = "playerBridgeFade"
        )
        val showBridge by remember { derivedStateOf { bridgeAlphaState.value > 0.005f } }
        if (!overlay && bridgeImage != null && showBridge) Image(
            bitmap = bridgeImage,
            contentDescription = null,
            contentScale = when (ASPECTS[aspectIndex.coerceIn(0, ASPECTS.lastIndex)].second) {
                RESIZE_ZOOM -> ContentScale.Crop
                RESIZE_FILL -> ContentScale.FillBounds
                else -> ContentScale.Fit
            },
            modifier = (if (isTabletop) Modifier.align(Alignment.TopCenter).fillMaxWidth().height(foldTopDp) else Modifier.fillMaxSize())
                .graphicsLayer {
                    alpha = bridgeAlphaState.value.coerceIn(0f, 1f)
                    scaleX = zoom; scaleY = zoom
                    translationY = shownShift
                }
        )

        val shownSubLines = when {
            extSubCues.isNotEmpty() -> extSubLines
            liveCaptionLines.isNotEmpty() -> liveCaptionLines
            !embeddedSubsOff -> subtitleLines
            else -> emptyList()
        }
        if (shownSubLines.isNotEmpty()) {
            val subBgA = Subtitles.bgAlpha(subBgIdx)
            val subTextColor = Subtitles.textColor(subColorIdx)
            val subSp = Subtitles.fontSizeSp(subSizeIdx).sp
            Column(
                Modifier
                    .align(if (isTabletop) Alignment.TopCenter else Alignment.BottomCenter)
                    .then(
                        if (isTabletop) Modifier
                            .padding(top = (foldTopDp - 56.dp).coerceAtLeast(safeTop))
                            .padding(horizontal = metrics.outerMargin)
                        else Modifier
                            .padding(start = edgeStart, end = edgeEnd)
                            .padding(bottom = if (pipMode) 8.dp else if (barsVisible) effBottomPad + metrics.button + metrics.gap else edgeBottom)
                    ),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                shownSubLines.forEach { line ->
                    Text(
                        line,
                        color = subTextColor,
                        fontSize = subSp,
                        fontWeight = FontWeight.SemiBold,
                        textAlign = TextAlign.Center,
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .then(
                                if (subBgA > 0f) Modifier.background(Color.Black.copy(alpha = subBgA), RoundedCornerShape(8.dp))
                                else Modifier
                            )
                            .padding(horizontal = 10.dp, vertical = 4.dp)
                    )
                }
            }
        }

        if (!pipMode) {
            // ---- gesture surface: tap / double-tap / long-press, swipe seek-brightness-volume, pinch ----
            Box(
                Modifier
                    .fillMaxSize()
                    .pointerInput(locked, pCfg.swipeGestures) {
                        awaitEachGesture {
                            val down = awaitFirstDown(requireUnconsumed = false)
                            if (locked) return@awaitEachGesture
                            val startX = down.position.x
                            val startY = down.position.y
                            val edgeX = 36.dp.toPx()
                            val edgeTop = 36.dp.toPx()
                            val edgeBottom = 48.dp.toPx()
                            if (startX < edgeX || startX > size.width - edgeX ||
                                startY < edgeTop || startY > size.height - edgeBottom
                            ) return@awaitEachGesture
                            var mode = 0 // 1 seek, 2 brightness, 3 volume, 4 pinch
                            var tx = 0f; var ty = 0f
                            val slop = viewConfiguration.touchSlop
                            val startPos = player.currentPosition
                            val dur = player.duration
                            val startB = brightnessNow(); val startV = volumeNow()
                            var target = startPos
                            val seekStepMs = if (dur != C.TIME_UNSET && dur in 1L..30_000L) 1_000L else 2_500L
                            var lastStep = Int.MIN_VALUE
                            do {
                                val ev = awaitPointerEvent()
                                val pressed = ev.changes.count { it.pressed }
                                if (pressed >= 2) {
                                    mode = 4
                                    val z = ev.calculateZoom()
                                    if (z != 1f) zoom = (zoom * z).coerceIn(1f, 4f)
                                    ev.changes.forEach { it.consume() }
                                    continue
                                }
                                val c = ev.changes.firstOrNull() ?: break
                                if (mode == 4) continue
                                val d = c.positionChange()
                                tx += d.x; ty += d.y
                                if (mode == 0 && pCfg.swipeGestures && (abs(tx) > slop * 2 || abs(ty) > slop * 2)) {
                                    mode = if (abs(tx) > abs(ty)) 1 else if (startX < size.width / 2f) 2 else 3
                                    dragging = mode == 1
                                    if (mode == 1) lastStep = (startPos / seekStepMs).toInt()
                                    Haptics.fire(null, Hx.DRAG_START)
                                }
                                when (mode) {
                                    1 -> if (dur != C.TIME_UNSET && dur > 0) {
                                        target = (startPos + (tx / size.width * 90_000f).toLong()).coerceIn(0L, dur)
                                        position = target
                                        hud = "${formatDuration(target)}  (${if (target >= startPos) "+" else "-"}${abs(target - startPos) / 1000}s)"
                                        val st = (target / seekStepMs).toInt()
                                        if (st != lastStep) {
                                            lastStep = st
                                            Haptics.fire(null, if (target <= 0L || target >= dur) Hx.THRESHOLD else Hx.TICK)
                                        }
                                    }
                                    2 -> {
                                        val v = (startB - ty / size.height * 1.4f).coerceIn(0.02f, 1f); setBrightness(v); hud = "Brightness ${(v * 100).roundToInt()}%"
                                        val st = (v * 20f).roundToInt()
                                        if (st != lastStep) { lastStep = st; Haptics.fire(null, if (v <= 0.02f || v >= 1f) Hx.THRESHOLD else Hx.TICK) }
                                    }
                                    3 -> {
                                        val v = (startV - ty / size.height * 1.4f).coerceIn(0f, 1f); setVolume(v); hud = "Volume ${(v * 100).roundToInt()}%"
                                        val st = (v * 20f).roundToInt()
                                        if (st != lastStep) { lastStep = st; Haptics.fire(null, if (v <= 0f || v >= 1f) Hx.THRESHOLD else Hx.TICK) }
                                    }
                                }
                                if (mode in 1..3) c.consume()
                            } while (ev.changes.any { it.pressed })
                            when (mode) {
                                1 -> if (dur != C.TIME_UNSET && dur > 0) {
                                    player.seekTo(target)
                                    Haptics.fire(null, Hx.DRAG_END)
                                }
                                2 -> PlayerPrefs.saveBrightnessIfEnabled(context, brightnessNow())
                                3 -> PlayerPrefs.saveVolumeIfEnabled(context, volumeNow())
                            }
                            dragging = false
                        }
                    }
                    .pointerInput(locked, speed, pCfg.doubleTapSeekSec, pCfg.holdSpeed) {
                        var lastTapAt = 0L
                        var lastTapX = 0f
                        var before = controlsVisible
                        val stepSec = pCfg.doubleTapSeekSec
                        val stepMs = stepSec * 1_000L
                        val holdSpd = pCfg.holdSpeed
                        val holdLbl = PlayerPrefs.holdSpeedLabel(holdSpd)
                        detectTapGestures(
                            onTap = { o ->
                                if (locked) { unlockVisible = true; return@detectTapGestures }
                                val now = SystemClock.uptimeMillis()
                                if (lastTapAt != 0L && now - lastTapAt < 280L && abs(o.x - lastTapX) < 140f) {
                                    lastTapAt = 0L; controlsVisible = before
                                    if (player.duration > 0) {
                                        val left = o.x < size.width / 2f
                                        val side = if (left) -1 else 1
                                        Haptics.fire(null, Hx.TAP)
                                        seekBy(if (left) -stepMs else stepMs)
                                        dblTapAccSec = if (dblTapSide == side) dblTapAccSec + stepSec else stepSec
                                        dblTapSide = side
                                        dblTapToken++
                                    }
                                } else {
                                    before = controlsVisible
                                    controlsVisible = !controlsVisible; panel = null
                                    Haptics.fire(null, Hx.TICK)
                                    lastTapAt = now; lastTapX = o.x
                                }
                            },
                            onLongPress = {
                                if (!locked && error == null) { Haptics.fire(null, Hx.HOLD); player.setPlaybackSpeed(holdSpd); holding = true; hud = "$holdLbl - release for normal" }
                            },
                            onPress = {
                                tryAwaitRelease()
                                if (holding) { Haptics.fire(null, Hx.DRAG_END); player.setPlaybackSpeed(speed); holding = false; hud = null }
                            }
                        )
                    }
            )

            // ---- HUD (Mirror Liquid Glass Pill + Fluid Spring Pop) ----
            AnimatedVisibility(
                hud != null,
                Modifier.align(Alignment.TopCenter).statusBarsPadding().padding(top = 56.dp),
                enter = fadeIn(tween(120)) + scaleIn(spring(dampingRatio = 0.66f, stiffness = 520f), initialScale = 0.84f),
                exit = fadeOut(tween(160)) + scaleOut(tween(160), targetScale = 0.90f)
            ) {
                val hudText = hud.orEmpty()
                val isSbHud = hudText.startsWith("Skipped") || hudText.startsWith("Undo")
                Row(
                    Modifier
                        .liquidGlass(Capsule, 1.15f, 0.02f, reactive = false)
                        .padding(horizontal = 15.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (isSbHud) {
                        Box(Modifier.size(8.dp).background(Color(0xFF00D400), CircleShape))
                    }
                    Text(hudText, color = TextPrimary, fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold)
                }
            }

            // ---- Double-Tap Side Seek Pill (positioned cleanly above center so it NEVER overlaps Rotate or Play/Pause) ----
            AnimatedVisibility(
                visible = dblTapSide != 0 && dblTapAccSec > 0,
                modifier = Modifier
                    .align(if (dblTapSide < 0) Alignment.CenterStart else Alignment.CenterEnd)
                    .padding(
                        start = if (dblTapSide < 0) 40.dp else 0.dp,
                        end = if (dblTapSide > 0) 40.dp else 0.dp,
                        bottom = 132.dp
                    ),
                enter = fadeIn(tween(110)) + scaleIn(spring(dampingRatio = 0.66f, stiffness = 540f), initialScale = 0.80f),
                exit = fadeOut(tween(160)) + scaleOut(tween(160), targetScale = 0.88f)
            ) {
                Row(
                    Modifier
                        .playerLiquidGlass(Capsule, level = 1.16f)
                        .padding(horizontal = 16.dp, vertical = 9.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    if (dblTapSide < 0) {
                        Icon(AppleIcons.ArrowBack, null, tint = Color.White, modifier = Modifier.size(16.dp))
                    }
                    Text(
                        if (dblTapSide < 0) "-${dblTapAccSec}s" else "+${dblTapAccSec}s",
                        color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.Bold
                    )
                    if (dblTapSide > 0) {
                        Icon(AppleIcons.ArrowForward, null, tint = Color.White, modifier = Modifier.size(16.dp))
                    }
                }
            }

            // Quality switch: the buffer screen is there in the same frame as the tap (last picture stays, slightly dimmed,
            // spinner on top). Any other wait still shows the spinner only once it is noticeable.
            var showSpin by remember { mutableStateOf(false) }
            LaunchedEffect(buffering, resolving, switching) {
                if (switching || resolving) showSpin = true
                else if (buffering) { delay(550); showSpin = true }
                else showSpin = false
            }
            val dimState = animateFloatAsState(if (switching) 0.38f else 0f, tween(if (switching) 90 else 160), label = "switchDim")
            Box(Modifier.fillMaxSize().drawBehind {
                val d = dimState.value.coerceIn(0f, 1f)
                if (d > 0.001f) drawRect(Color.Black.copy(alpha = d))
            })
            // `switching` shows the spinner in the SAME frame (no wait for the effect above to run first)
            var showSlowOpenBtn by remember(resolving) { mutableStateOf(false) }
            LaunchedEffect(resolving, overlay) {
                showSlowOpenBtn = false
                if (resolving && overlay && onOpenInBrowser != null) {
                    delay(10_000L)
                    showSlowOpenBtn = true
                }
            }
            if (switching || (showSpin && (buffering || resolving))) {
                Column(
                    Modifier.align(Alignment.Center),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    CircularProgressIndicator(color = accent, strokeWidth = 2.5.dp, modifier = Modifier.size(34.dp))
                    if (resolving) {
                        Text(
                            "Loading stream…",
                            color = Color.White.copy(alpha = 0.85f),
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium
                        )
                        if (showSlowOpenBtn && onOpenInBrowser != null) {
                            Spacer(Modifier.height(4.dp))
                            PlayerPillButton(
                                text = "Open website",
                                metrics = metrics,
                                background = PlayerSizing.BUTTON_BG,
                                textColor = Color.White
                            ) { onOpenInBrowser() }
                        }
                    }
                }
            }
            // ---- Hinge-safe, window-adaptive controls container ----
            Box(
                Modifier
                    .align(Alignment.TopStart)
                    .offset(x = ctrlBoxOffsetX, y = ctrlBoxOffsetY)
                    .size(width = ctrlBoxW, height = ctrlBoxH)
            ) {
                if (resolving && !barsVisible) {
                    Box(
                        Modifier
                            .align(Alignment.TopStart)
                            .padding(start = edgeStart, top = effTopPad)
                    ) {
                        PlayerGlassOrb(
                            icon = AppleIcons.Close,
                            contentDescription = "Close",
                            size = metrics.button,
                            iconSize = metrics.icon
                        ) { onClose() }
                    }
                }

                // ---- TOP ROW: Ultra-snappy 145ms EaseEmphasizedStd (0ms stagger) ----
                val exitDur = if (rotateHidingControls) 65 else if (PerfTier.low) 70 else 105
                AnimatedVisibility(
                    barsVisible,
                    Modifier.align(Alignment.TopCenter),
                    enter = fadeIn(tween(if (PerfTier.low) 75 else 145, easing = AurexMotion.EaseEmphasizedStd)) +
                        slideInVertically(tween(if (PerfTier.low) 75 else 145, easing = AurexMotion.EaseEmphasizedStd)) { -it / 6 },
                    exit = fadeOut(tween(exitDur, easing = AurexMotion.EaseEmphasizedStd)) +
                        slideOutVertically(tween(exitDur, easing = AurexMotion.EaseEmphasizedStd)) { -it / 6 }
                ) {
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .background(PlayerSizing.TOP_BAR_GRADIENT)
                            .glassTouchShield { touch() }
                    ) {
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .padding(
                                    start = edgeStart,
                                    end = edgeEnd,
                                    top = effTopPad,
                                    bottom = metrics.gap * 2
                                ),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(metrics.gap)
                        ) {
                            val topLeftIsPip = ((!overlay && !isVaultVideo) || topLeftPip) && playWhenReady && error == null
                            PlayerGlassOrb(
                                icon = if (topLeftIsPip) AppleIcons.PictureInPictureAlt else AppleIcons.Close,
                                contentDescription = if (topLeftIsPip) "Minimize to PiP" else "Close",
                                size = metrics.button,
                                iconSize = metrics.icon
                            ) { onClose() }

                            Text(
                                text = title,
                                color = Color.White,
                                fontSize = metrics.titleText,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                softWrap = false,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )

                            Row(
                                Modifier
                                    .height(metrics.button)
                                    .playerControlSurface(metrics.buttonShape, PlayerSizing.BUTTON_BG),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                if (!moveFitLockToMore) {
                                    GlowPress(
                                        onClick = {
                                            touch()
                                            val next = (aspectIndex + 1) % ASPECTS.size
                                            if (screenLandscape) { aspectLand = next; aspectPrefs.edit().putInt("aspectLand", next).apply() }
                                            else { aspectPort = next; aspectPrefs.edit().putInt("aspectPort", next).apply() }
                                            zoom = 1f
                                            panel = null
                                            hud = ASPECTS[next].first
                                        },
                                        shape = CircleShape,
                                        modifier = Modifier
                                            .size(metrics.button)
                                            .then(if (aspectIndex != 0) Modifier.background(PlayerSizing.SPEED_BG.copy(alpha = 0.72f), CircleShape) else Modifier)
                                    ) {
                                        Icon(
                                            aspectIcon(ASPECTS[aspectIndex.coerceIn(0, ASPECTS.lastIndex)].second),
                                            "Aspect mode",
                                            tint = if (aspectIndex != 0) PlayerSizing.SPEED_TEXT else Color.White,
                                            modifier = Modifier.size(metrics.icon)
                                        )
                                    }
                                    Box(Modifier.onGloballyPositioned { lockAt = it.positionInRoot() }) {
                                        GlowPress(
                                            onClick = {
                                                Haptics.fire(null, Hx.TOGGLE_ON)
                                                locked = true; unlockVisible = true; controlsVisible = false; panel = null; hud = "Locked"
                                            },
                                            shape = CircleShape,
                                            haptic = false,
                                            modifier = Modifier.size(metrics.button)
                                        ) {
                                            Icon(AppleIcons.Lock, "Lock screen", tint = Color.White, modifier = Modifier.size(metrics.icon))
                                        }
                                    }
                                }
                                val ccLit = panel == PlayerPanel.SUBS || !subsOff
                                GlowPress(
                                    onClick = {
                                        touch()
                                        panel = if (panel == PlayerPanel.SUBS) null else PlayerPanel.SUBS
                                    },
                                    shape = CircleShape,
                                    modifier = Modifier
                                        .size(metrics.button)
                                        .then(if (ccLit) Modifier.background(PlayerSizing.SPEED_BG.copy(alpha = 0.72f), CircleShape) else Modifier)
                                ) {
                                    Icon(
                                        AppleIcons.ClosedCaption,
                                        "Subtitles",
                                        tint = when {
                                            ccLit -> PlayerSizing.SPEED_TEXT
                                            hasVideoSubtitles || onPickSubFile != null -> Color.White
                                            else -> Color.White.copy(alpha = 0.50f)
                                        },
                                        modifier = Modifier.size(metrics.icon)
                                    )
                                }
                                val moreLit = panel == PlayerPanel.MORE ||
                                    ((hasYtAudioTracks || audioOpts.size > 1) && panel == PlayerPanel.AUDIO) ||
                                    sleepMinutes > 0 || nightMode || (moveFitLockToMore && aspectIndex != 0)
                                GlowPress(
                                    onClick = { panel = if (panel == PlayerPanel.MORE) null else PlayerPanel.MORE },
                                    shape = CircleShape,
                                    modifier = Modifier
                                        .size(metrics.button)
                                        .then(if (moreLit) Modifier.background(PlayerSizing.SPEED_BG.copy(alpha = 0.72f), CircleShape) else Modifier)
                                ) {
                                    Icon(
                                        AppleIcons.MoreVert,
                                        "More options",
                                        tint = if (moreLit) PlayerSizing.SPEED_TEXT else Color.White,
                                        modifier = Modifier.size(metrics.icon)
                                    )
                                }
                            }
                        }
                    }
                }

                // ---- CENTER: Play/Pause circle (centered inside safe area, off hinge, shrinks to min if tight) ----
                AnimatedVisibility(
                    barsVisible && !buffering && !switching,
                    Modifier
                        .align(Alignment.Center)
                        .padding(
                            start = edgeStart,
                            end = edgeEnd,
                            top = effTopPad,
                            bottom = effBottomPad
                        )
                        .offset(y = centerOffsetY),
                    enter = fadeIn(tween(if (PerfTier.low) 75 else 145, delayMillis = if (PerfTier.low) 0 else 45, easing = AurexMotion.EaseEmphasizedStd)) +
                        scaleIn(initialScale = 0.90f, animationSpec = tween(if (PerfTier.low) 75 else 145, delayMillis = if (PerfTier.low) 0 else 45, easing = AurexMotion.EaseEmphasizedStd)),
                    exit = fadeOut(tween(exitDur, easing = AurexMotion.EaseEmphasizedStd)) +
                        scaleOut(targetScale = 0.88f, animationSpec = tween(exitDur, easing = AurexMotion.EaseEmphasizedStd))
                ) {
                    val on = playWhenReady && player.playbackState != Player.STATE_ENDED
                    if (showPlaylistBtns) {
                        val canPrev = player.hasPreviousMediaItem()
                        val canNext = player.hasNextMediaItem()
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(metrics.gap * 2)
                        ) {
                            PlayerGlassOrb(
                                icon = AppleIcons.SkipPrevious,
                                contentDescription = "Previous",
                                active = false,
                                size = metrics.button,
                                iconSize = metrics.icon,
                                modifier = Modifier.graphicsLayer { alpha = if (canPrev) 1f else 0.36f }
                            ) {
                                touch()
                                if (canPrev) {
                                    player.seekToPreviousMediaItem()
                                    player.play()
                                } else {
                                    player.seekTo(0L)
                                }
                            }
                            PlayPauseDisc(
                                on = on,
                                accent = accent,
                                diameter = effectivePlaySize,
                                iconSize = effectivePlayIcon,
                                runInitialMorph = !didInitialPlayMorph,
                                onInitialMorphDone = { didInitialPlayMorph = true }
                            ) { touch(); togglePlay() }
                            PlayerGlassOrb(
                                icon = AppleIcons.SkipNext,
                                contentDescription = "Next",
                                active = false,
                                size = metrics.button,
                                iconSize = metrics.icon,
                                modifier = Modifier.graphicsLayer { alpha = if (canNext) 1f else 0.36f }
                            ) {
                                touch()
                                if (canNext) {
                                    player.seekToNextMediaItem()
                                    player.play()
                                }
                            }
                        }
                    } else {
                        PlayPauseDisc(
                            on = on,
                            accent = accent,
                            diameter = effectivePlaySize,
                            iconSize = effectivePlayIcon,
                            runInitialMorph = !didInitialPlayMorph,
                            onInitialMorphDone = { didInitialPlayMorph = true }
                        ) { touch(); togglePlay() }
                    }
                }

                // ---- CENTER RIGHT: Rotate button (hidden first if rows/center would overlap) ----
                AnimatedVisibility(
                    barsVisible && showRotateButton,
                    Modifier
                        .align(Alignment.CenterEnd)
                        .padding(
                            end = edgeEnd,
                            top = effTopPad,
                            bottom = effBottomPad
                        )
                        .offset(y = centerOffsetY),
                    enter = fadeIn(tween(if (PerfTier.low) 75 else 145, delayMillis = if (PerfTier.low) 0 else 45, easing = AurexMotion.EaseEmphasizedStd)) +
                        scaleIn(initialScale = 0.90f, animationSpec = tween(if (PerfTier.low) 75 else 145, delayMillis = if (PerfTier.low) 0 else 45, easing = AurexMotion.EaseEmphasizedStd)),
                    exit = fadeOut(tween(exitDur, easing = AurexMotion.EaseEmphasizedStd)) +
                        scaleOut(targetScale = 0.88f, animationSpec = tween(exitDur, easing = AurexMotion.EaseEmphasizedStd))
                ) {
                    PlayerRoundButton(
                        onClick = { performSmoothRotate() },
                        size = metrics.button,
                        haptic = false
                    ) {
                        RotateToggleIcon(tint = Color.White, iconSize = PlayerSizing.ROTATE_ICON_SIZE)
                    }
                }

                // ---- BOTTOM ROW: Stagger +60ms · 240ms EaseEmphasizedStd · translateY(+12dp -> 0) ----
                AnimatedVisibility(
                    barsVisible,
                    Modifier.align(Alignment.BottomCenter),
                    enter = fadeIn(tween(if (PerfTier.low) 75 else 145, delayMillis = if (PerfTier.low) 0 else 25, easing = AurexMotion.EaseEmphasizedStd)) +
                        slideInVertically(tween(if (PerfTier.low) 75 else 145, delayMillis = if (PerfTier.low) 0 else 25, easing = AurexMotion.EaseEmphasizedStd)) { it / 6 },
                    exit = fadeOut(tween(exitDur, easing = AurexMotion.EaseEmphasizedStd)) +
                        slideOutVertically(tween(exitDur, easing = AurexMotion.EaseEmphasizedStd)) { it / 6 }
                ) {
                    val sliderSbSegments = remember(sbSegments, duration, sbCfg.showSeekbar) {
                        if (!sbCfg.showSeekbar || sbSegments.isEmpty() || duration <= 0L) emptyList()
                        else sbSegments.map { seg ->
                            Triple(
                                (seg.startMs.toFloat() / duration.toFloat()).coerceIn(0f, 1f),
                                (seg.endMs.toFloat() / duration.toFloat()).coerceIn(0f, 1f),
                                Color(seg.colorArgb)
                            )
                        }
                    }
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .background(PlayerSizing.BOTTOM_BAR_GRADIENT)
                            .glassTouchShield { touch() }
                    ) {
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .padding(
                                    start = edgeStart,
                                    end = edgeEnd,
                                    top = metrics.gap * 2,
                                    bottom = effBottomPad
                                ),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(metrics.gap)
                        ) {
                            Text(
                                text = if (hideTotalTime) curDisplayWhenNoTotal else formatDuration(position),
                                color = Color.White,
                                style = timeTextStyle,
                                maxLines = 1,
                                softWrap = false,
                                modifier = if (duration > 0L) Modifier.clickableHaptic { showRemaining = !showRemaining } else Modifier
                            )
                            GlassSlider(
                                value = if (duration > 0L) position.toFloat().coerceIn(0f, duration.toFloat()) else 0f,
                                onValueChange = { if (duration > 0L) { dragging = true; position = it.toLong() }; touch() },
                                modifier = Modifier.weight(1f),
                                valueRange = 0f..duration.coerceAtLeast(1L).toFloat(),
                                bufferedFraction = if (duration > 0) (bufferedPosition.toFloat() / duration).coerceIn(0f, 1f) else 0f,
                                segments = sliderSbSegments,
                                touchHeight = metrics.button,
                                onValueChangeFinished = { player.seekTo(position); dragging = false },
                                onValueChangeCancelled = { dragging = false; position = player.currentPosition }
                            )
                            if (!hideTotalTime) {
                                Text(
                                    text = durDisplay,
                                    color = Color.White,
                                    style = timeTextStyle,
                                    maxLines = 1,
                                    softWrap = false,
                                    modifier = Modifier.clickableHaptic { showRemaining = !showRemaining }
                                )
                            }
                            PlayerPillButton(
                                text = speedText,
                                metrics = metrics,
                                background = PlayerSizing.SPEED_BG,
                                textColor = PlayerSizing.SPEED_TEXT
                            ) {
                                panel = if (panel == PlayerPanel.SPEED) null else PlayerPanel.SPEED
                            }
                            if (!isLocal) {
                                PlayerPillButton(
                                    text = qualityPillText,
                                    metrics = metrics,
                                    background = if (panel == PlayerPanel.QUALITY) PlayerSizing.SPEED_BG else PlayerSizing.BUTTON_BG,
                                    textColor = if (panel == PlayerPanel.QUALITY) PlayerSizing.SPEED_TEXT else Color.White
                                ) {
                                    panel = if (panel == PlayerPanel.QUALITY) null else PlayerPanel.QUALITY
                                }
                            }
                        }
                    }
                }

                // ---- SponsorBlock Floating Pill (Manual Skip OR 4.5s Undo Skip) ----
                val activeSbManual = sbManualSeg
                val activeSbUndo = if (activeSbManual == null) sbUndoSeg else null
                AnimatedVisibility(
                    visible = !pipMode && !locked && (activeSbManual != null || activeSbUndo != null),
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(
                            end = edgeEnd,
                            bottom = if (barsVisible) effBottomPad + metrics.button + metrics.gap else edgeBottom
                        ),
                    enter = fadeIn(tween(140)) + scaleIn(initialScale = 0.90f),
                    exit = fadeOut(tween(120)) + scaleOut(targetScale = 0.92f)
                ) {
                    val seg = activeSbManual ?: activeSbUndo
                    if (seg != null) {
                        val isManualPill = activeSbManual != null
                        val dotC = Color(seg.colorArgb)
                        Row(
                            Modifier
                                .clip(metrics.buttonShape)
                                .background(PlayerSizing.BUTTON_BG, metrics.buttonShape)
                                .border(PlayerSizing.BORDER_WIDTH, dotC.copy(alpha = 0.65f), metrics.buttonShape)
                                .clickableHaptic(kind = Hx.TAP) {
                                    if (isManualPill) {
                                        val savedSec = ((seg.endMs - player.currentPosition).coerceAtLeast(0L)) / 1000.0
                                        player.seekTo(seg.endMs)
                                        SponsorBlock.recordSkip(context, savedSec)
                                        sbManualSeg = null
                                        if (sbCfg.showToast) hud = "Skipped ${seg.label()}"
                                    } else {
                                        player.seekTo(seg.startMs)
                                        sbUndoSeg = null
                                        hud = "Undo skip"
                                    }
                                }
                                .padding(horizontal = metrics.pillHorizontalPadding, vertical = metrics.gap),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(metrics.gap)
                        ) {
                            Box(Modifier.size(8.dp).background(dotC, CircleShape))
                            Text(
                                if (isManualPill) "Skip ${seg.label()}" else "Undo ${seg.label()}",
                                color = Color.White,
                                fontSize = metrics.timeText,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1
                            )
                        }
                    }
                }
            }

            // ---- options panel (100% unified LiquidFloatingWindow — exact same look, size, animation & feel as outside!) ----
            var lastPanel by remember { mutableStateOf<PlayerPanel?>(null) }
            if (panel != null) lastPanel = panel
            LaunchedEffect(panel) {
                if (panel == null && lastPanel != null) {
                    delay(105)
                    lastPanel = null
                }
            }
            val shownPanel = panel ?: lastPanel
            val panelOpen = panel != null
            val fromTop = shownPanel == PlayerPanel.MORE || shownPanel == PlayerPanel.SLEEP || shownPanel == PlayerPanel.SUBS || (hasYtAudioTracks && shownPanel == PlayerPanel.AUDIO)
            val endMargin = edgeEnd

            if (shownPanel != null) {
                LiquidFloatingWindow(
                    visible = panelOpen,
                    onDismiss = { panel = null },
                    fromTop = fromTop,
                    edgeMargin = endMargin,
                    anchorOffset = (if (fromTop) effTopPad else effBottomPad) + metrics.button + metrics.gap,
                    sheenKey = shownPanel,
                    immersive = screenLandscape,
                    contentModifier = Modifier.glassTouchShield { touch() }
                ) {
                    AnimatedContent(
                        targetState = shownPanel,
                        transitionSpec = {
                            ((fadeIn(tween(180, delayMillis = 25)) + scaleIn(tween(180), initialScale = 0.96f)) togetherWith
                                (fadeOut(tween(100)) + scaleOut(tween(100), targetScale = 0.97f))).using(
                                SizeTransform(clip = true) { _, _ -> spring(dampingRatio = 0.82f, stiffness = 480f) })
                        },
                        label = "playerPanelMorph",
                        modifier = Modifier.fillMaxWidth().weight(1f, fill = false)
                    ) { curPanel ->
                        Column(Modifier.fillMaxWidth()) {
                            when (curPanel) {
                                PlayerPanel.QUALITY -> {
                                    val qSubtitle = if (isAutoQuality && !qualityPillText.equals("Auto", true)) "Auto ($qualityPillText)" else qualityPillText
                                    PlayerSheetHeader("Quality", "Current · $qSubtitle", AppleIcons.HighQuality, onClose = { panel = null })
                                    Column(
                                        Modifier.fillMaxWidth().heightIn(max = 220.dp).verticalScroll(rememberScrollState()),
                                        verticalArrangement = Arrangement.spacedBy(5.dp)
                                    ) {
                                        if (choices.size > 1) {
                                            choices.withIndex().toList().chunked(2).forEachIndexed { rIdx, pair ->
                                                PlayerStaggerRow(rIdx) {
                                                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                                                        pair.forEach { (i, c) ->
                                                            val lbl = if (c.height > 0) MediaTools.heightText(DeviceCaps.tier(c)) else MediaTools.playerText(c.label)
                                                            PlayerOptionChip(
                                                                label = lbl,
                                                                tag = playerQualityTag(lbl),
                                                                selected = i == choiceIndex,
                                                                modifier = Modifier.weight(1f)
                                                            ) { onChoice(i); panel = null }
                                                        }
                                                        if (pair.size == 1) Spacer(Modifier.weight(1f))
                                                    }
                                                }
                                            }
                                        } else {
                                            val allOpts = listOf<TrackOpt?>(null) + videoOpts
                                            allOpts.chunked(2).forEachIndexed { rIdx, pair ->
                                                PlayerStaggerRow(rIdx) {
                                                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                                                        pair.forEach { o ->
                                                            val lbl = o?.label ?: "Auto"
                                                            val isSel = if (o == null) (videoOpts.none { it.selected } || videoOpts.size < 2)
                                                                        else (o.selected && videoOpts.size > 1)
                                                            PlayerOptionChip(
                                                                label = lbl,
                                                                tag = playerQualityTag(lbl),
                                                                selected = isSel,
                                                                modifier = Modifier.weight(1f)
                                                            ) {
                                                                if (!isLocal && !isPrivate) {
                                                                    SiteQualityPrefs.setForHost(context, pageUrl ?: playUrl, o?.sort ?: 0)
                                                                }
                                                                applyTrack(player, C.TRACK_TYPE_VIDEO, o)
                                                                panel = null
                                                            }
                                                        }
                                                        if (pair.size == 1) Spacer(Modifier.weight(1f))
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                                PlayerPanel.SPEED -> {
                                    val accent = LocalGlassStyle.current.accent
                                    val canDec = speed > SPEED_MIN + 0.01f
                                    fun applySpeed(target: Float, closeAfter: Boolean = false) {
                                        val next = snapSpeed(target)
                                        speed = next
                                        runCatching { player.setPlaybackSpeed(next) }
                                        PlayerPrefs.saveSpeedIfEnabled(context, next)
                                        touch()
                                        if (closeAfter) panel = null
                                    }
                                    PlayerSheetHeader("Playback speed", "Step ±0.25x · ${speedLabel(speed)}", AppleIcons.Speed, onClose = { panel = null })
                                    Column(
                                        Modifier.fillMaxWidth(),
                                        verticalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        // Fine stepper row: [- 0.25x]  [ Current Speed (tap to reset 1x) ]  [+ 0.25x]
                                        PlayerStaggerRow(0) {
                                            Row(
                                                Modifier
                                                    .fillMaxWidth()
                                                    .glassTile(RoundedCornerShape(14.dp), 0.13f)
                                                    .padding(4.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                                            ) {
                                                GlowPress(
                                                    onClick = {
                                                        Haptics.fire(hostView, Hx.TICK)
                                                        applySpeed(speed - SPEED_STEP)
                                                    },
                                                    enabled = canDec,
                                                    haptic = false,
                                                    shape = RoundedCornerShape(10.dp),
                                                    modifier = Modifier
                                                        .size(34.dp)
                                                        .graphicsLayer { alpha = if (canDec) 1f else 0.34f }
                                                        .glassTile(RoundedCornerShape(10.dp), 0.18f)
                                                ) {
                                                    Icon(AppleIcons.Remove, "Decrease speed by 0.25x", tint = Color.White, modifier = Modifier.size(16.dp))
                                                }
                                                GlowPress(
                                                    onClick = {
                                                        Haptics.fire(hostView, Hx.TAP)
                                                        applySpeed(1f)
                                                    },
                                                    enabled = abs(speed - 1f) > 0.01f,
                                                    haptic = false,
                                                    shape = RoundedCornerShape(10.dp),
                                                    modifier = Modifier.weight(1f).height(34.dp)
                                                ) {
                                                    AnimatedContent(
                                                        targetState = speedLabel(speed),
                                                        transitionSpec = {
                                                            (fadeIn(tween(110)) + scaleIn(initialScale = 0.88f)) togetherWith
                                                                (fadeOut(tween(80)) + scaleOut(targetScale = 0.90f))
                                                        },
                                                        label = "speedStepperVal"
                                                    ) { lbl ->
                                                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                                            Text(
                                                                lbl,
                                                                color = if (abs(speed - 1f) > 0.01f) accent else Color.White,
                                                                fontSize = 14.sp,
                                                                fontWeight = FontWeight.Bold,
                                                                maxLines = 1
                                                            )
                                                            if (abs(speed - 1f) > 0.01f) {
                                                                Text(
                                                                    "Tap for 1x",
                                                                    color = TextSecondary,
                                                                    fontSize = 8.5.sp,
                                                                    maxLines = 1
                                                                )
                                                            }
                                                        }
                                                    }
                                                }
                                                GlowPress(
                                                    onClick = {
                                                        Haptics.fire(hostView, Hx.TICK)
                                                        applySpeed(speed + SPEED_STEP)
                                                    },
                                                    haptic = false,
                                                    shape = RoundedCornerShape(10.dp),
                                                    modifier = Modifier
                                                        .size(34.dp)
                                                        .glassTile(RoundedCornerShape(10.dp), 0.18f)
                                                ) {
                                                    Icon(AppleIcons.Add, "Increase speed by 0.25x", tint = Color.White, modifier = Modifier.size(16.dp))
                                                }
                                            }
                                        }
                                        // Most usable presets (6 clean chips in 3 compact rows, zero scrolling)
                                        PLAYER_SPEEDS.chunked(2).forEachIndexed { rIdx, pair ->
                                            PlayerStaggerRow(rIdx + 1) {
                                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                                                    pair.forEach { v ->
                                                        PlayerOptionChip(
                                                            label = speedLabel(v),
                                                            tag = if (v == 1f) "Normal" else "",
                                                            selected = abs(speed - v) < 0.01f,
                                                            modifier = Modifier.weight(1f)
                                                        ) { applySpeed(v, closeAfter = true) }
                                                    }
                                                    if (pair.size == 1) Spacer(Modifier.weight(1f))
                                                }
                                            }
                                        }
                                    }
                                }
                                PlayerPanel.AUDIO -> {
                                    val useExtAudio = externalAudioTracks.size > 1 && onSelectExternalAudio != null
                                    val audioCount = if (useExtAudio) externalAudioTracks.size else audioOpts.size
                                    PlayerSheetHeader(
                                        "Audio track",
                                        "$audioCount available",
                                        AppleIcons.Audiotrack,
                                        onClose = { panel = null },
                                        onBack = if (hasYtAudioTracks) ({ panel = PlayerPanel.MORE }) else null
                                    )
                                    Column(
                                        Modifier.fillMaxWidth().heightIn(max = 220.dp).verticalScroll(rememberScrollState()),
                                        verticalArrangement = Arrangement.spacedBy(2.dp)
                                    ) {
                                        if (useExtAudio) {
                                            externalAudioTracks.forEachIndexed { i, lbl ->
                                                PlayerStaggerRow(i) {
                                                    PanelRow(lbl, i == externalAudioIndex) {
                                                        Haptics.fire(hostView, Hx.TICK)
                                                        if (i != externalAudioIndex) {
                                                            onSelectExternalAudio?.invoke(i)
                                                            hud = "Audio · $lbl"
                                                        }
                                                        panel = null
                                                    }
                                                }
                                            }
                                        } else {
                                            audioOpts.forEachIndexed { i, o ->
                                                PlayerStaggerRow(i) {
                                                    PanelRow(o.label, o.selected) { applyTrack(player, C.TRACK_TYPE_AUDIO, o); panel = null }
                                                }
                                            }
                                        }
                                    }
                                }
                                PlayerPanel.SUBS -> {
                                    val activeWebSub = externalSubTracks.getOrNull(externalSubIndex)
                                    val subStatus = when {
                                        externalSubLoading -> "Loading…"
                                        activeWebSub != null -> activeWebSub.label
                                        extSubCues.isNotEmpty() -> extSubName.ifBlank { "External" }
                                        !embeddedSubsOff -> "On"
                                        else -> "Off"
                                    }
                                    PlayerSheetHeader("Subtitles", subStatus, AppleIcons.ClosedCaption, onClose = { panel = null })
                                    Column(
                                        Modifier.fillMaxWidth().heightIn(max = 268.dp).verticalScroll(rememberScrollState()),
                                        verticalArrangement = Arrangement.spacedBy(5.dp)
                                    ) {
                                        var rowIdx = 0
                                        if (onPickSubFile != null) {
                                            PlayerStaggerRow(rowIdx++) {
                                                val isLocalExt = extSubCues.isNotEmpty() && externalSubIndex < 0
                                                PanelRow(
                                                    if (isLocalExt) "Change .srt / .vtt" else "Load .srt / .vtt",
                                                    isLocalExt,
                                                    if (isLocalExt) "${extSubCues.size}" else null,
                                                    icon = AppleIcons.Article
                                                ) { onPickSubFile(); panel = null }
                                            }
                                        }
                                        PlayerStaggerRow(rowIdx++) {
                                            PanelRow("Off", subsOff) {
                                                onClearExtSub?.invoke()
                                                applyTrack(player, C.TRACK_TYPE_TEXT, null)
                                                panel = null
                                            }
                                        }
                                        if (onSelectExternalSub != null) {
                                            externalSubTracks.forEachIndexed { i, opt ->
                                                val sel = i == externalSubIndex
                                                PlayerStaggerRow(rowIdx++) {
                                                    PanelRow(
                                                        opt.label,
                                                        sel,
                                                        if (sel && externalSubLoading) "…" else if (opt.isAuto) "CC" else null
                                                    ) {
                                                        applyTrack(player, C.TRACK_TYPE_TEXT, null)
                                                        onSelectExternalSub(i)
                                                        panel = null
                                                    }
                                                }
                                            }
                                        }
                                        textOpts.forEach { o ->
                                            PlayerStaggerRow(rowIdx++) {
                                                PanelRow(o.label, !extSubActive && !embeddedSubsOff && o.selected) {
                                                    onClearExtSub?.invoke()
                                                    applyTrack(player, C.TRACK_TYPE_TEXT, o)
                                                    panel = null
                                                }
                                            }
                                        }
                                        if (externalSubTracks.isEmpty() && textOpts.isEmpty() && onPickSubFile == null) {
                                            Text(
                                                "No captions available for this video",
                                                color = TextSecondary,
                                                fontSize = 12.sp,
                                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp)
                                            )
                                        }
                                        // Sync offset controls for external SRT/VTT files
                                        if (extSubCues.isNotEmpty()) {
                                            PanelDivider()
                                            Row(
                                                Modifier.fillMaxWidth().padding(horizontal = 4.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.SpaceBetween
                                            ) {
                                                Text("Sync", color = TextSecondary, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                                                Text(Subtitles.formatOffset(subOffsetMs), color = accent, fontSize = 11.5.sp, fontWeight = FontWeight.Bold)
                                            }
                                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                                listOf("-0.5s" to -500L, "-0.1s" to -100L, "0s" to 0L, "+0.1s" to 100L, "+0.5s" to 500L).forEach { (lbl, delta) ->
                                                    GlowPress(
                                                        onClick = {
                                                            Haptics.fire(hostView, Hx.TICK)
                                                            subOffsetMs = if (delta == 0L) 0L else (subOffsetMs + delta).coerceIn(-60_000L, 60_000L)
                                                            touch()
                                                        },
                                                        haptic = false,
                                                        shape = RoundedCornerShape(9.dp),
                                                        modifier = Modifier.weight(1f).glassTile(RoundedCornerShape(9.dp), 0.14f)
                                                    ) {
                                                        Text(
                                                            lbl,
                                                            color = Color.White,
                                                            fontSize = 10.sp,
                                                            fontWeight = FontWeight.SemiBold,
                                                            maxLines = 1,
                                                            modifier = Modifier.padding(vertical = 6.dp)
                                                        )
                                                    }
                                                }
                                            }
                                        }
                                        // Subtitle appearance customization (Size, Color, Background)
                                        PanelDivider()
                                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                            listOf("S", "M", "L", "XL").forEachIndexed { idx, lbl ->
                                                PlayerOptionChip(
                                                    label = lbl,
                                                    selected = subSizeIdx == idx,
                                                    modifier = Modifier.weight(1f)
                                                ) {
                                                    subSizeIdx = idx
                                                    Subtitles.setTextSizeIdx(context, idx)
                                                    touch()
                                                }
                                            }
                                        }
                                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                            listOf("White", "Yellow", "Cyan").forEachIndexed { idx, lbl ->
                                                PlayerOptionChip(
                                                    label = lbl,
                                                    selected = subColorIdx == idx,
                                                    modifier = Modifier.weight(1f)
                                                ) {
                                                    subColorIdx = idx
                                                    Subtitles.setColorIdx(context, idx)
                                                    touch()
                                                }
                                            }
                                        }
                                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                            listOf("Dark", "Soft", "Clear").forEachIndexed { idx, lbl ->
                                                PlayerOptionChip(
                                                    label = lbl,
                                                    selected = subBgIdx == idx,
                                                    modifier = Modifier.weight(1f)
                                                ) {
                                                    subBgIdx = idx
                                                    Subtitles.setBgIdx(context, idx)
                                                    touch()
                                                }
                                            }
                                        }
                                    }
                                }
                                PlayerPanel.SLEEP -> {
                                    PlayerSheetHeader(
                                        "Sleep timer",
                                        if (sleepMinutes > 0) "$sleepMinutes min active" else "Auto pause playback",
                                        AppleIcons.Bedtime,
                                        onClose = { panel = null },
                                        onBack = { panel = PlayerPanel.MORE }
                                    )
                                    Column(
                                        Modifier.fillMaxWidth().heightIn(max = 220.dp).verticalScroll(rememberScrollState()),
                                        verticalArrangement = Arrangement.spacedBy(5.dp)
                                    ) {
                                        SLEEP_OPTIONS.chunked(2).forEachIndexed { rIdx, pair ->
                                            PlayerStaggerRow(rIdx) {
                                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                                                    pair.forEach { m ->
                                                        PlayerOptionChip(
                                                            label = if (m == 0) "Off" else "${m}m",
                                                            tag = if (m == 0) "" else "min",
                                                            selected = sleepMinutes == m,
                                                            modifier = Modifier.weight(1f)
                                                        ) { sleepMinutes = m; panel = null }
                                                    }
                                                    if (pair.size == 1) Spacer(Modifier.weight(1f))
                                                }
                                            }
                                        }
                                    }
                                }
                                PlayerPanel.MORE -> {
                                    Column(
                                        Modifier.fillMaxWidth().heightIn(max = 276.dp).verticalScroll(rememberScrollState()),
                                        verticalArrangement = Arrangement.spacedBy(2.dp)
                                    ) {
                                        var idx = 0
                                        if (moveFitLockToMore) {
                                            PlayerStaggerRow(idx++) {
                                                PanelRow(
                                                    "Aspect ratio",
                                                    aspectIndex != 0,
                                                    ASPECTS[aspectIndex.coerceIn(0, ASPECTS.lastIndex)].first,
                                                    icon = aspectIcon(ASPECTS[aspectIndex.coerceIn(0, ASPECTS.lastIndex)].second)
                                                ) {
                                                    touch()
                                                    val next = (aspectIndex + 1) % ASPECTS.size
                                                    if (screenLandscape) { aspectLand = next; aspectPrefs.edit().putInt("aspectLand", next).apply() }
                                                    else { aspectPort = next; aspectPrefs.edit().putInt("aspectPort", next).apply() }
                                                    zoom = 1f
                                                    panel = null
                                                    hud = ASPECTS[next].first
                                                }
                                            }
                                            PlayerStaggerRow(idx++) {
                                                PanelRow(
                                                    "Lock screen",
                                                    false,
                                                    icon = AppleIcons.Lock
                                                ) {
                                                    Haptics.fire(null, Hx.TOGGLE_ON)
                                                    locked = true; unlockVisible = true; controlsVisible = false; panel = null; hud = "Locked"
                                                }
                                            }
                                        }
                                        if (!showRotateButton) {
                                            PlayerStaggerRow(idx++) {
                                                PanelRow(
                                                    "Rotate screen",
                                                    false,
                                                    icon = if (screenLandscape) AppleIcons.RotateToPortrait else AppleIcons.RotateToLandscape
                                                ) {
                                                    panel = null
                                                    performSmoothRotate()
                                                }
                                            }
                                        }
                                        if (hasYtAudioTracks || audioOpts.size > 1) {
                                            val curAudioLbl = if (externalAudioTracks.size > 1) {
                                                externalAudioTracks.getOrNull(externalAudioIndex).orEmpty()
                                            } else {
                                                audioOpts.firstOrNull { it.selected }?.label.orEmpty()
                                            }
                                            PlayerStaggerRow(idx++) {
                                                PanelRow(
                                                    "Audio track", false,
                                                    curAudioLbl.ifBlank { "Default" },
                                                    icon = AppleIcons.Audiotrack, chevron = true
                                                ) { panel = PlayerPanel.AUDIO }
                                            }
                                        }
                                        PlayerStaggerRow(idx++) {
                                            PanelRow(
                                                "Night mode", nightMode, if (nightMode) "On" else "Off",
                                                icon = AppleIcons.DarkMode
                                            ) {
                                                nightMode = !nightMode
                                                aspectPrefs.edit().putBoolean("playerNightMode", nightMode).apply()
                                                hud = if (nightMode) "Night mode on · Extra dim" else "Night mode off"
                                                panel = null
                                            }
                                        }
                                        PlayerStaggerRow(idx++) {
                                            PanelRow(
                                                "Sleep timer", sleepMinutes > 0, if (sleepMinutes > 0) "$sleepMinutes min" else "Off",
                                                icon = AppleIcons.Bedtime, chevron = true
                                            ) { panel = PlayerPanel.SLEEP }
                                        }
                                        if (!isLocal || overlay) {
                                            PanelDivider()
                                            PlayerStaggerRow(idx++) {
                                                PanelRow("Download", false, icon = AppleIcons.Download) { panel = null; onDownload() }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // ---- locked: one small unlock button ----
            // The unlock button takes the place of the lock button (same spot, same size, lit), so a locked player
            // keeps its one button exactly where the finger just was.
            val at = lockAt
            AnimatedVisibility(
                locked && unlockVisible,
                (if (at != null) Modifier.align(Alignment.TopStart)
                    .offset { IntOffset((at.x - rootAt.x).roundToInt(), (at.y - rootAt.y).roundToInt()) }
                else Modifier.align(Alignment.CenterStart).padding(start = edgeStart)),
                enter = fadeIn(tween(140)), exit = fadeOut(tween(200))
            ) {
                PlayerGlassOrb(AppleIcons.LockOpen, "Unlock screen", active = true, size = metrics.button, iconSize = metrics.icon, haptic = false) {
                    Haptics.fire(null, Hx.TOGGLE_OFF)
                    locked = false; controlsVisible = true; hud = "Unlocked"
                }
            }

            // ---- Night mode: warm extra-dim optical veil for dark-room viewing (0 touch interception!) ----
            val nightDimState = animateFloatAsState(
                targetValue = if (nightMode) 1f else 0f,
                animationSpec = tween(260),
                label = "playerNightDim"
            )
            Box(
                Modifier
                    .fillMaxSize()
                    .drawBehind {
                        val a = nightDimState.value.coerceIn(0f, 1f)
                        if (a > 0.004f) {
                            drawRect(Color(0xFF0A0602).copy(alpha = 0.50f * a))
                        }
                    }
            )

            // ---- error / resolver failure (Mirror Liquid Glass) ----
            val problem = resolveError ?: error
            if (problem != null && !resolving) {
                Column(
                    Modifier.align(Alignment.Center).padding(28.dp).widthIn(max = 320.dp)
                        .liquidWindowDrag(maxPullDp = 44.dp)
                        .liquidGlass(FloatingPopoverShape, 1.18f, 0.02f, reactive = true)
                        .liquidEntranceSheen(problem)
                        .padding(18.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Icon(AppleIcons.ErrorOutline, null, tint = Bad, modifier = Modifier.size(30.dp))
                    Text("Can't play this video", color = TextPrimary, fontSize = 14.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 8.dp))
                    Text(problem, color = TextSecondary, fontSize = 11.sp, textAlign = TextAlign.Center, modifier = Modifier.padding(top = 6.dp, bottom = 14.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        GlassPillButton("Retry", { error = null; onRetry() }, icon = AppleIcons.Refresh, accent = true)
                        if (onOpenInBrowser != null) {
                            GlassPillButton("Browser", onOpenInBrowser, icon = AppleIcons.Language)
                        } else {
                            GlassPillButton("Close", onClose)
                        }
                    }
                }
            }
        }
    }
    }
}

/**
 * Rotation toggle symbol: it shows the orientation a tap switches TO (sideways phone in portrait, upright phone in
 * landscape). When the orientation flips, the old symbol spins out and the new one spins in (about half a second).
 */
/** The main button: accent-tinted glass, the icon morphs between play and pause with a little pop. */
@Composable
private fun PlayPauseDisc(
    on: Boolean,
    accent: Color,
    diameter: Dp,
    iconSize: Dp = diameter * PlayerSizing.ICON_FRACTION,
    runInitialMorph: Boolean = false,
    onInitialMorphDone: () -> Unit = {},
    onClick: () -> Unit
) {
    @Suppress("UNUSED_EXPRESSION")
    accent
    val view = LocalView.current
    val pop = remember { Animatable(1f) }
    val morph = remember { Animatable(if (on && !runInitialMorph) 1f else 0f) }
    var initialized by remember { mutableStateOf(false) }
    LaunchedEffect(on) {
        val target = if (on) 1f else 0f
        if (!initialized) {
            initialized = true
            if (on && runInitialMorph && !PerfTier.low) {
                onInitialMorphDone()
                delay(140L)
                morph.animateTo(1f, tween(durationMillis = 180, easing = AurexMotion.EaseEmphasizedStd))
            } else {
                morph.snapTo(target)
            }
        } else {
            pop.snapTo(0.90f)
            pop.animateTo(1f, spring(dampingRatio = 0.52f, stiffness = 560f))
        }
    }
    LaunchedEffect(on, initialized) {
        if (!initialized) return@LaunchedEffect
        val target = if (on) 1f else 0f
        if (morph.targetValue != target && morph.value != target) {
            morph.animateTo(
                target,
                tween(durationMillis = if (PerfTier.low) 80 else 180, easing = AurexMotion.EaseEmphasizedStd)
            )
        }
    }
    val shape = RoundedCornerShape(diameter * 0.5f)
    GlowPress(
        onClick = { performToggle(view, !on); onClick() },
        modifier = Modifier
            .size(diameter)
            .graphicsLayer { scaleX = pop.value; scaleY = pop.value }
            .playerControlSurface(shape, PlayerSizing.BUTTON_BG),
        shape = shape,
        haptic = false,
        glassBody = false
    ) {
        val showPlayIcon by remember { derivedStateOf { morph.value < 0.995f } }
        val showPauseIcon by remember { derivedStateOf { morph.value > 0.005f } }
        Box(Modifier.size(iconSize), contentAlignment = Alignment.Center) {
            if (showPlayIcon) {
                Icon(
                    AppleIcons.PlayArrow,
                    "Play",
                    tint = Color.White,
                    modifier = Modifier
                        .size(iconSize)
                        .padding(start = 2.dp)
                        .graphicsLayer {
                            val t = morph.value.coerceIn(0f, 1f)
                            alpha = (1f - t).coerceIn(0f, 1f)
                            val sc = 1f - 0.6f * t
                            scaleX = sc
                            scaleY = sc
                            rotationZ = 60f * t
                        }
                )
            }
            if (showPauseIcon) {
                Icon(
                    AppleIcons.Pause,
                    "Pause",
                    tint = Color.White,
                    modifier = Modifier
                        .size(iconSize)
                        .graphicsLayer {
                            val t = morph.value.coerceIn(0f, 1f)
                            alpha = t
                            val sc = 0.4f + 0.6f * t
                            scaleX = sc
                            scaleY = sc
                            rotationZ = -60f * (1f - t)
                        }
                )
            }
        }
    }
}

@Composable
private fun RotateToggleIcon(tint: Color = Color.White, iconSize: Dp = PlayerSizing.ROTATE_ICON_SIZE) {
    val landscape = LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE
    var prev by remember { mutableStateOf(landscape) }
    val swap = remember { Animatable(1f) }
    LaunchedEffect(landscape) {
        if (landscape == prev) { swap.snapTo(1f); return@LaunchedEffect }
        swap.snapTo(0f)
        swap.animateTo(1f, tween(if (PerfTier.low) 100 else 260, easing = AurexMotion.EaseEmphasizedStd))
        prev = landscape
    }
    val showPrev by remember { derivedStateOf { swap.value < 0.995f } }
    val s = if (landscape) -1f else 1f
    fun symbol(l: Boolean) = if (l) AppleIcons.RotateToPortrait else AppleIcons.RotateToLandscape
    Box(Modifier.size(iconSize), contentAlignment = Alignment.Center) {
        if (showPrev) Icon(
            symbol(prev), null, tint = tint,
            modifier = Modifier.size(iconSize).graphicsLayer {
                val e = swap.value.coerceIn(0f, 1f)
                rotationZ = s * 90f * e
                alpha = (1f - e * 1.4f).coerceIn(0f, 1f)
                val sc = 1f - 0.25f * e
                scaleX = sc; scaleY = sc
            }
        )
        Icon(
            symbol(landscape), if (landscape) "Switch to portrait" else "Switch to landscape", tint = tint,
            modifier = Modifier.size(iconSize).graphicsLayer {
                val e = swap.value.coerceIn(0f, 1f)
                rotationZ = -s * 90f * (1f - e)
                alpha = ((e - 0.15f) / 0.85f).coerceIn(0f, 1f)
                val sc = 0.75f + 0.25f * e
                scaleX = sc; scaleY = sc
            }
        )
    }
}

private fun rotate(activity: ComponentActivity?) {
    val a = activity ?: return
    a.requestedOrientation = if (a.resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE)
        ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
    else ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
}

private fun formatDuration(ms: Long): String {
    if (ms <= 0 || ms == C.TIME_UNSET) return "00:00"
    val total = ms / 1000
    val h = total / 3600
    val m = (total % 3600) / 60
    val s = total % 60
    return if (h > 0) String.format(java.util.Locale.US, "%d:%02d:%02d", h, m, s) else String.format(java.util.Locale.US, "%02d:%02d", m, s)
}
