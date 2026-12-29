package org.jellyfin.mobile.nflix.ui.design

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import org.jellyfin.mobile.nflix.i18n.Text
import org.jellyfin.mobile.nflix.ui.Nflix
import org.jellyfin.mobile.nflix.ui.NflixSeason
import org.jellyfin.mobile.nflix.ui.seasonGlow

data class BarEntry(val label: String, val icon: ImageVector, val dot: Boolean = false)

private val BarShape = RoundedCornerShape(34.dp)

/**
 * Floating rounded bar: the active entry is a red pill with its label, the others only show their icon.
 * Blur is not used: a near-opaque dark fill works on every Android version.
 */
@Composable
fun FloatingBottomBar(entries: List<BarEntry>, selected: Int, onSelect: (Int) -> Unit, modifier: Modifier = Modifier) {
    val season = NflixSeason.theme
    val seasonal = season.isSeasonal && NflixSeason.decorations
    Row(
        modifier.padding(horizontal = 14.dp).fillMaxWidth().height(64.dp).clip(BarShape)
            .background(if (seasonal) season.barSurface.copy(alpha = 0.95f) else Color(0xF2161618))
            .border(1.dp, Color.White.copy(alpha = 0.14f), BarShape)
            .padding(horizontal = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        entries.forEachIndexed { index, entry ->
            val active = index == selected
            val share by animateFloatAsState(if (active) 2.4f else 1f, tween(260), label = "bar-share")
            Row(
                Modifier.weight(share).height(50.dp)
                    .then(if (seasonal && active) Modifier.seasonGlow(1f, CircleShape, season.accent) else Modifier)
                    .clip(CircleShape)
                    .then(if (active) Modifier.background(Ds.redBrush) else Modifier)
                    .selectable(selected = active, interactionSource = remember { MutableInteractionSource() }, indication = null, role = Role.Tab) { onSelect(index) },
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center,
            ) {
                Box {
                    Icon(entry.icon, entry.label, tint = if (active) Color.White else Ds.Secondary, modifier = Modifier.size(22.dp))
                    if (entry.dot && !active) Box(Modifier.align(Alignment.TopEnd).offset(x = 3.dp, y = (-2).dp).size(7.dp).clip(CircleShape).background(Nflix.Red))
                }
                if (active) {
                    Spacer(Modifier.width(6.dp))
                    Text(entry.label, color = Color.White, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.ExtraBold, maxLines = 1, softWrap = false, overflow = TextOverflow.Clip)
                }
            }
        }
    }
}
