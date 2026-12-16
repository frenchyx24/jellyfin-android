package org.jellyfin.mobile.nflix.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import org.jellyfin.mobile.nflix.i18n.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.jellyfin.mobile.nflix.data.AchievementHub
import org.jellyfin.mobile.nflix.data.CompareDetail
import org.jellyfin.mobile.nflix.data.CompareSideV4
import org.jellyfin.mobile.nflix.data.MiniBadge
import org.jellyfin.mobile.nflix.family.ProfileNames
import org.jellyfin.mobile.nflix.ui.ContentBottomPadding
import org.jellyfin.mobile.nflix.ui.LocalDeps
import org.jellyfin.mobile.nflix.ui.Nflix
import org.jellyfin.mobile.nflix.ui.ProfilePicture
import org.jellyfin.mobile.nflix.ui.rememberLoad
import org.jellyfin.mobile.nflix.ui.rememberReloader
import org.jellyfin.mobile.nflix.ui.value
import java.text.NumberFormat
import java.util.Locale

private val MeColor = Color(0xFFE50914)
private val ThemColor = Color(0xFF6CB6FF)

/** Achievements 3.3: head-to-head with another member (figures, categories, badges only one has). */
@Composable
fun AchievementCompareScreen(otherUserId: String) {
    val deps = LocalDeps.current
    val hub = remember(deps.api) { AchievementHub(deps.api) }
    val catalog = rememberCosmeticCatalog(hub)
    val reloader = rememberReloader()
    val load = rememberLoad("ab-compare", otherUserId, reloader = reloader) { hub.compareDetail(otherUserId) }
    Box(Modifier.fillMaxSize().background(Nflix.Night)) {
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = ContentBottomPadding)) {
            item("title") {
                Text(
                    "Duel de stats", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Black,
                    modifier = Modifier.statusBarsPadding().padding(start = 64.dp, top = 14.dp, bottom = 8.dp),
                )
            }
            val pair = load.value
            val detail = pair?.first
            if (pair != null && detail == null) {
                item("error") { EmptyLine(pair.second ?: "Comparaison impossible.") }
            }
            if (detail != null) {
                item("cards") {
                    Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        SideCard(detail.me, "Vous", MeColor, catalog)
                        SideCard(detail.them, null, ThemColor, catalog)
                    }
                }
                item("score") { Scoreline(detail) }
                item("stats-title") { SectionTitle("Chiffres", "Le plus haut l'emporte") }
                itemsIndexed(detail.stats, key = { i, s -> "st-$i-${s.label}" }) { _, s -> DuelBar(s.label, s.me, s.them, s.unit) }
                if (detail.categories.isNotEmpty()) {
                    item("cat-title") { SectionTitle("Catégories de badges", "Badges débloqués par catégorie") }
                    itemsIndexed(detail.categories, key = { i, c -> "cat-$i-${c.category}" }) { _, c -> DuelBar(categoryName(c.category).ifBlank { c.label }, c.me.toLong(), c.them.toLong(), "/ ${c.total}") }
                }
                if (detail.onlyMe.isNotEmpty()) item("only-me") { BadgeStrip("Que vous avez", detail.onlyMe) }
                if (detail.onlyThem.isNotEmpty()) item("only-them") { BadgeStrip("Que ${ProfileNames.pretty(detail.them.name)} a", detail.onlyThem) }
            }
            loadingState(load) { reloader.reload() }
        }
        BackButton()
    }
}

@Composable
private fun SideCard(side: CompareSideV4, label: String?, color: Color, catalog: Map<String, org.jellyfin.mobile.nflix.data.ShopItem>) {
    val name = ProfileNames.pretty(side.name)
    CosmeticProfileCard(
        name = label?.let { "$name ($it)" } ?: name,
        subtitle = "${side.unlocked} / ${side.total} badges · ${NumberFormat.getIntegerInstance(org.jellyfin.mobile.nflix.i18n.I18n.locale).format(side.xp)} XP",
        set = side.look,
        catalog = catalog,
        height = 128.dp,
        picture = {
            Box(Modifier.matchParentSize().background(color), contentAlignment = Alignment.Center) {
                Text(name.take(1).uppercase(), fontSize = 28.sp, fontWeight = FontWeight.Black, color = Color.White)
            }
            ProfilePicture(side.userId, null, Modifier.matchParentSize())
        },
    )
}

@Composable
internal fun Scoreline(d: CompareDetail) {
    val verdict = when {
        d.wins > d.losses -> "Vous menez ${d.wins} à ${d.losses}"
        d.losses > d.wins -> "${ProfileNames.pretty(d.them.name)} mène ${d.losses} à ${d.wins}"
        else -> "Égalité ${d.wins} partout"
    }
    Column(
        Modifier.padding(16.dp).fillMaxWidth().clip(RoundedCornerShape(18.dp))
            .background(Brush.horizontalGradient(listOf(MeColor.copy(alpha = 0.25f), Nflix.Surface, ThemColor.copy(alpha = 0.25f)))).padding(16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(verdict, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Black, textAlign = TextAlign.Center)
        Text("${d.both} badges en commun", style = MaterialTheme.typography.bodySmall, color = Nflix.Muted)
    }
}

@Composable
internal fun DuelBar(label: String, me: Long, them: Long, unit: String) {
    val format = NumberFormat.getIntegerInstance(org.jellyfin.mobile.nflix.i18n.I18n.locale)
    val total = (me + them).coerceAtLeast(1)
    val share = me.toFloat() / total
    Column(Modifier.padding(horizontal = 16.dp, vertical = 6.dp).fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(format.format(me), fontWeight = if (me >= them) FontWeight.Black else FontWeight.Normal, color = if (me > them) MeColor else Nflix.Text, modifier = Modifier.width(72.dp))
            Text(label, style = MaterialTheme.typography.labelLarge, color = Nflix.Muted, textAlign = TextAlign.Center, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                format.format(them) + if (unit.isNotBlank()) " $unit" else "", fontWeight = if (them >= me) FontWeight.Black else FontWeight.Normal,
                color = if (them > me) ThemColor else Nflix.Text, textAlign = TextAlign.End, modifier = Modifier.width(84.dp),
            )
        }
        Spacer(Modifier.height(4.dp))
        Row(Modifier.fillMaxWidth().height(8.dp).clip(RoundedCornerShape(50))) {
            if (me + them == 0L) {
                Box(Modifier.fillMaxSize().background(Nflix.SurfaceHigh))
            } else {
                if (share > 0f) Box(Modifier.weight(share).fillMaxSize().background(MeColor))
                if (share < 1f) Box(Modifier.weight(1f - share).fillMaxSize().background(ThemColor))
            }
        }
    }
}

@Composable
private fun BadgeStrip(title: String, badges: List<MiniBadge>) {
    Column(Modifier.padding(top = 10.dp)) {
        SectionTitle(title, "${badges.size} badge${if (badges.size > 1) "s" else ""}")
        LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            itemsIndexed(badges, key = { i, b -> "b-$i-${b.id}" }) { _, b ->
                Column(Modifier.width(92.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Box(Modifier.size(58.dp).clip(CircleShape).background(rarityColor(b.rarity).copy(alpha = 0.2f)), contentAlignment = Alignment.Center) {
                        Icon(achievementIcon(b.icon), null, tint = rarityColor(b.rarity))
                    }
                    Spacer(Modifier.height(4.dp))
                    Text(b.title, style = MaterialTheme.typography.labelSmall, maxLines = 2, textAlign = TextAlign.Center, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }
}
