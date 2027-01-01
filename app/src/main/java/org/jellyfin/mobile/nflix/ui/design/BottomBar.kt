package org.jellyfin.mobile.nflix.ui.design

import androidx.compose.ui.unit.sp
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import org.jellyfin.mobile.nflix.i18n.Text
import org.jellyfin.mobile.nflix.ui.Nflix
import org.jellyfin.mobile.nflix.ui.NflixSeason

data class BarEntry(val label: String, val icon: ImageVector, val dot: Boolean = false)

/** Flat opaque bar across the whole width, icon and label for every entry; covers the navigation inset. */
@Composable
fun FlatBottomBar(entries: List<BarEntry>, selected: Int, onSelect: (Int) -> Unit, modifier: Modifier = Modifier) {
    val season = NflixSeason.theme
    val seasonal = season.isSeasonal && NflixSeason.decorations
    Column(modifier.fillMaxWidth().background(if (seasonal) season.barSurface else Color.Black).navigationBarsPadding()) {
        Row(Modifier.fillMaxWidth().height(56.dp), verticalAlignment = Alignment.CenterVertically) {
            entries.forEachIndexed { index, entry ->
                val active = index == selected
                val tint = if (active) Color.White else Ds.Secondary
                Column(
                    Modifier.weight(1f).fillMaxHeight()
                        .selectable(selected = active, interactionSource = remember { MutableInteractionSource() }, indication = null, role = Role.Tab) { onSelect(index) },
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                ) {
                    Box {
                        Icon(entry.icon, null, tint = if (active && seasonal) season.accent else tint, modifier = Modifier.size(24.dp))
                        if (entry.dot) Box(Modifier.align(Alignment.TopEnd).offset(x = 3.dp, y = (-2).dp).size(7.dp).clip(CircleShape).background(Nflix.Red))
                    }
                    Spacer(Modifier.height(3.dp))
                    Text(entry.label, color = tint, fontSize = 10.sp, fontWeight = if (active) FontWeight.Bold else FontWeight.Medium, maxLines = 1, softWrap = false)
                }
            }
        }
    }
}
