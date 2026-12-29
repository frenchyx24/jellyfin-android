package org.jellyfin.mobile.nflix.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.FlowRowScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.GenericShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.jellyfin.mobile.nflix.data.AchievementBadge
import org.jellyfin.mobile.nflix.i18n.Text
import org.jellyfin.mobile.nflix.ui.Nflix
import org.jellyfin.mobile.nflix.ui.ProfilePicture
import org.jellyfin.mobile.nflix.ui.design.Ds

/* Shared pieces of the redesigned Succès screens: hexagon medals, podium, wrapping rows. */

// ------------------------------------------------------------------------------------- Hexagon

/** Pointy-top hexagon filling the given rectangle. */
internal fun Path.hexagon(left: Float, top: Float, width: Float, height: Float) {
    moveTo(left + width / 2f, top)
    lineTo(left + width, top + height * 0.25f)
    lineTo(left + width, top + height * 0.75f)
    lineTo(left + width / 2f, top + height)
    lineTo(left, top + height * 0.75f)
    lineTo(left, top + height * 0.25f)
    close()
}

internal val HexShape = GenericShape { size, _ -> hexagon(0f, 0f, size.width, size.height) }

private const val HEX_RATIO = 1.1f
private val HexInner = Color(0xFF17171A)

/** Rim of a medal by rarity: grey, silver, red, shining red. */
internal fun medalRim(rarity: String, locked: Boolean): Brush = Brush.linearGradient(
    when {
        locked -> listOf(Color(0xFF45454B), Color(0xFF26262B))
        rarityRank(rarity) <= 1 -> listOf(Color(0xFF9A9AA2), Color(0xFF3C3C43))
        rarityRank(rarity) <= 2 -> listOf(Color(0xFFFFFFFF), Color(0xFF8D909C), Color(0xFFD9DBE3))
        rarityRank(rarity) == 3 -> listOf(Color(0xFFE50914), Color(0xFF6E040B))
        rarityRank(rarity) == 4 -> listOf(Color(0xFFFF2B36), Color(0xFF8F050D))
        else -> listOf(Color(0xFFFF8A90), Color(0xFFE50914), Color(0xFF8F050D), Color(0xFFFF3B43))
    },
)

/** Hexagon medal frame: [content] on a dark inset, rim by [rarity]; the two top tiers shine. */
@Composable
internal fun HexFrame(rarity: String, size: Dp, locked: Boolean, modifier: Modifier = Modifier, seed: Int = 0, content: @Composable () -> Unit) {
    val shine = !locked && rarityRank(rarity) >= 4 && !rememberAchievementReducedMotion()
    Box(
        modifier.size(size, size * HEX_RATIO).clip(HexShape).background(medalRim(rarity, locked)).achievementShine(shine, seed, 3200),
        contentAlignment = Alignment.Center,
    ) {
        val rim = size * 0.07f
        Box(
            Modifier.size(size - rim * 2, size * HEX_RATIO - rim * 2).clip(HexShape).background(
                if (!locked && rarityRank(rarity) >= 4) Brush.verticalGradient(listOf(Color(0xFF3A0206), HexInner)) else Brush.verticalGradient(listOf(HexInner, HexInner)),
            ),
            contentAlignment = Alignment.Center,
        ) { content() }
    }
}

/** Medal with its title and one caption line; three of them share a row. */
@Composable
internal fun HexBadgeCell(
    badge: AchievementBadge,
    modifier: Modifier = Modifier,
    caption: String = badge.rarityLabel ?: rarityName(badge.rarity),
    medal: @Composable () -> Unit = { Medallion(badge, 68.dp) },
    onClick: () -> Unit,
) {
    Column(
        modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).clickable(onClick = onClick).padding(vertical = 8.dp, horizontal = 2.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        medal()
        Spacer(Modifier.height(6.dp))
        Text(
            badge.title, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold,
            maxLines = 2, minLines = 2, textAlign = TextAlign.Center, overflow = TextOverflow.Ellipsis,
        )
        Text(caption, style = MaterialTheme.typography.labelSmall, color = Ds.Secondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

// ------------------------------------------------------------------------------------- Layout

/** Chips of any number and length: they wrap on several lines, never scroll sideways. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun WrapRow(modifier: Modifier = Modifier, gap: Dp = 8.dp, content: @Composable FlowRowScope.() -> Unit) {
    FlowRow(modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(gap), verticalArrangement = Arrangement.spacedBy(gap), content = content)
}

/** Non-lazy grid for a short list already inside a lazy item. */
@Composable
internal fun <T> ChunkedGrid(items: List<T>, columns: Int, modifier: Modifier = Modifier, cell: @Composable (T) -> Unit) {
    Column(modifier.fillMaxWidth().padding(horizontal = Ds.Gutter), verticalArrangement = Arrangement.spacedBy(Ds.GridGap)) {
        items.chunked(columns).forEach { line ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(Ds.GridGap), verticalAlignment = Alignment.Top) {
                line.forEach { Box(Modifier.weight(1f)) { cell(it) } }
                repeat(columns - line.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}

// ------------------------------------------------------------------------------------- Podium

internal data class PodiumEntry(val userId: String, val name: String, val value: String, val mine: Boolean, val onClick: () -> Unit)

/** The first three of a ranking ([entries] in rank order): second, first, third. */
@Composable
internal fun Podium(entries: List<PodiumEntry>, modifier: Modifier = Modifier) {
    if (entries.isEmpty()) return
    Row(
        modifier.fillMaxWidth().padding(horizontal = Ds.Gutter, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.Bottom,
    ) {
        listOf(1, 0, 2).forEach { place ->
            val entry = entries.getOrNull(place)
            if (entry == null) {
                Spacer(Modifier.weight(1f))
                return@forEach
            }
            Column(
                Modifier.weight(1f).clip(RoundedCornerShape(12.dp)).clickable(onClick = entry.onClick),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Box(Modifier.size(46.dp).clip(CircleShape).background(Nflix.Red), contentAlignment = Alignment.Center) {
                    Text(entry.name.trim().take(1).uppercase(), color = Color.White, fontWeight = FontWeight.Black, fontSize = 18.sp)
                    ProfilePicture(entry.userId, null, Modifier.size(46.dp).clip(CircleShape))
                }
                Spacer(Modifier.height(5.dp))
                Text(entry.name, style = MaterialTheme.typography.labelLarge, fontWeight = if (entry.mine) FontWeight.Black else FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(entry.value, style = MaterialTheme.typography.labelSmall, color = Ds.Secondary, maxLines = 1)
                Spacer(Modifier.height(6.dp))
                Box(
                    Modifier.fillMaxWidth().height(listOf(104.dp, 74.dp, 54.dp)[place]).clip(RoundedCornerShape(topStart = 12.dp, topEnd = 12.dp))
                        .background(
                            Brush.verticalGradient(
                                if (place == 0) listOf(Nflix.Red, Nflix.RedDeep) else listOf(Color(0xFF3A3A41), Color(0xFF17171A)),
                            ),
                        ),
                    contentAlignment = Alignment.TopCenter,
                ) { Text("${place + 1}", fontSize = 26.sp, fontWeight = FontWeight.Black, modifier = Modifier.padding(top = 8.dp)) }
            }
        }
    }
}
