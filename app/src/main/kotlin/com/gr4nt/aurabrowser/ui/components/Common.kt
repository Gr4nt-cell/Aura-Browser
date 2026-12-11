package com.gr4nt.aurabrowser.ui.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.gr4nt.aurabrowser.ui.theme.Aura
import com.gr4nt.aurabrowser.ui.theme.Springs
import kotlin.math.absoluteValue

/** A borderless icon button that shrinks slightly on press, with a haptic tick. */
@Composable
fun ChromeButton(
    icon: ImageVector,
    contentDescription: String,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    tint: Color = Aura.colors.accent,
    size: Dp = 44.dp,
    iconSize: Dp = 23.dp,
    onLongClick: (() -> Unit)? = null,
    onClick: () -> Unit,
) {
    val haptics = LocalHaptics.current
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val scale by animateFloatAsState(if (pressed) 0.86f else 1f, Springs.bouncy(), label = "press")
    Box(
        modifier
            .size(size)
            .scale(scale)
            .clip(CircleShape)
            .combinedClickable(
                interactionSource = source,
                indication = null,
                enabled = enabled,
                role = Role.Button,
                onClickLabel = contentDescription,
                onLongClick = onLongClick?.let { lc -> { haptics?.longPress(); lc() } },
                onClick = { haptics?.tap(); onClick() },
            ),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, contentDescription, Modifier.size(iconSize).alpha(if (enabled) 1f else 0.32f), tint = tint)
    }
}

/** The tabs button shows the number of open tabs inside its outline. */
@Composable
fun TabCountButton(count: Int, onClick: () -> Unit, modifier: Modifier = Modifier, onLongClick: (() -> Unit)? = null, tint: Color = Aura.colors.accent) {
    val haptics = LocalHaptics.current
    Box(
        modifier
            .size(44.dp)
            .clip(CircleShape)
            .combinedClickable(
                onClickLabel = "Show tabs",
                onLongClick = onLongClick?.let { lc -> { haptics?.longPress(); lc() } },
                onClick = { haptics?.tap(); onClick() },
            ),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            Modifier
                .size(22.dp)
                .background(Color.Transparent, RoundedCornerShape(6.dp))
                .then(Modifier.padding(0.dp)),
            contentAlignment = Alignment.Center,
        ) {
            androidx.compose.foundation.Canvas(Modifier.size(22.dp)) {
                drawRoundRect(
                    color = tint,
                    cornerRadius = androidx.compose.ui.geometry.CornerRadius(6.dp.toPx()),
                    style = androidx.compose.ui.graphics.drawscope.Stroke(width = 1.8.dp.toPx()),
                )
            }
            Text(
                text = if (count > 99) ":)" else count.toString(),
                color = tint,
                fontSize = 11.sp,
                fontWeight = FontWeight.SemiBold,
                textAlign = TextAlign.Center,
            )
        }
    }
}

@Composable
fun SectionHeader(text: String, modifier: Modifier = Modifier, trailing: (@Composable RowScope.() -> Unit)? = null) {
    Row(modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(text, style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
        trailing?.invoke(this)
    }
}

/** A coloured rounded square with the site's initial, used where a favicon would go. */
@Composable
fun SiteTile(label: String, url: String, modifier: Modifier = Modifier, size: Dp = 56.dp) {
    val host = com.gr4nt.aurabrowser.data.UrlInput.displayHost(url)
    val palette = listOf(0xFF5B7CFA, 0xFFEF6C57, 0xFF2BB673, 0xFF9B6BF2, 0xFFF2A93B, 0xFF1FB0C8, 0xFFE2588F, 0xFF6C7A89)
    val color = Color(palette[host.hashCode().absoluteValue % palette.size])
    val letter = (label.ifBlank { host }).firstOrNull { it.isLetterOrDigit() }?.uppercaseChar()?.toString() ?: "•"
    Box(
        modifier.size(size).clip(RoundedCornerShape(size * 0.26f)).background(color.copy(alpha = 0.16f)),
        contentAlignment = Alignment.Center,
    ) {
        Text(letter, color = color, fontWeight = FontWeight.Bold, fontSize = (size.value * 0.42f).sp)
    }
}

@Composable
fun PillButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, filled: Boolean = false) {
    val c = Aura.colors
    Box(
        modifier
            .height(36.dp)
            .clip(RoundedCornerShape(18.dp))
            .background(if (filled) c.accent else c.fill)
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(text, color = if (filled) c.onAccent else c.accent, style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
fun SegmentedControl(options: List<String>, selected: Int, onSelect: (Int) -> Unit, modifier: Modifier = Modifier) {
    val c = Aura.colors
    val haptics = LocalHaptics.current
    Row(
        modifier.clip(RoundedCornerShape(10.dp)).background(c.fill).padding(2.dp),
        horizontalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        options.forEachIndexed { i, label ->
            val on = i == selected
            Box(
                Modifier
                    .weight(1f)
                    .height(32.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(if (on) c.elevated else Color.Transparent)
                    .clickable { haptics?.tick(); onSelect(i) },
                contentAlignment = Alignment.Center,
            ) {
                Text(label, style = MaterialTheme.typography.labelMedium, color = if (on) c.text else c.secondaryText, maxLines = 1)
            }
        }
    }
}
