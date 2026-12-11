package com.gr4nt.aurabrowser.ui.phone

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.gr4nt.aurabrowser.data.UrlInput
import com.gr4nt.aurabrowser.engine.PageState
import com.gr4nt.aurabrowser.ui.icons.AuraIcons
import com.gr4nt.aurabrowser.ui.theme.Aura
import com.gr4nt.aurabrowser.ui.theme.Springs

/** Lock + host name (or the placeholder on the start page), centred like Safari's address field. */
@Composable
fun AddressLabel(state: PageState, isStartPage: Boolean, isPrivate: Boolean, modifier: Modifier = Modifier, small: Boolean = false) {
    val c = Aura.colors
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        Spacer(Modifier.weight(1f))
        if (!isStartPage && state.secure) {
            Icon(AuraIcons.Lock, "Secure", Modifier.size(if (small) 10.dp else 13.dp), tint = c.secondaryText)
            Spacer(Modifier.width(5.dp))
        }
        if (isStartPage && !small) {
            Icon(AuraIcons.Search, null, Modifier.size(16.dp), tint = c.secondaryText)
            Spacer(Modifier.width(6.dp))
        }
        Text(
            text = when {
                isStartPage -> if (isPrivate) "Private search" else "Search or enter website"
                else -> UrlInput.displayHost(state.url)
            },
            style = if (small) MaterialTheme.typography.labelSmall else MaterialTheme.typography.bodyMedium,
            color = if (isStartPage) c.secondaryText else c.text,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Spacer(Modifier.weight(1f))
    }
}

/** A thin accent line that fills as the page loads, then fades. */
@Composable
fun LoadingLine(state: PageState, modifier: Modifier = Modifier, thickness: Dp = 2.dp) {
    val progress by animateFloatAsState(state.progress / 100f, Springs.smooth(), label = "progress")
    val alpha by animateFloatAsState(if (state.loading) 1f else 0f, Springs.smooth(), label = "progressAlpha")
    Box(modifier.fillMaxWidth().height(thickness).alpha(alpha)) {
        Box(Modifier.fillMaxHeight().fillMaxWidth(progress.coerceIn(0f, 1f)).background(Aura.colors.accent))
    }
}
