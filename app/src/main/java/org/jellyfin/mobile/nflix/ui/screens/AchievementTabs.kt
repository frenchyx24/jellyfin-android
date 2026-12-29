package org.jellyfin.mobile.nflix.ui.screens

import androidx.compose.material.icons.rounded.LocalFireDepartment
import androidx.compose.material.icons.rounded.Movie
import org.jellyfin.mobile.nflix.data.NflixAchievements
import org.jellyfin.mobile.nflix.data.AchievementProfile
import org.jellyfin.mobile.nflix.ui.design.FillChips
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.CompareArrows
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.EmojiEvents
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Toll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import org.jellyfin.mobile.nflix.i18n.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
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
import org.jellyfin.mobile.nflix.data.AchievementPublicConfig
import org.jellyfin.mobile.nflix.data.ChallengeView
import org.jellyfin.mobile.nflix.data.CosmeticSet
import org.jellyfin.mobile.nflix.data.ShopItem
import org.jellyfin.mobile.nflix.family.ProfileNames
import org.jellyfin.mobile.nflix.ui.ContentBottomPadding
import org.jellyfin.mobile.nflix.ui.LocalDeps
import org.jellyfin.mobile.nflix.ui.Nflix
import org.jellyfin.mobile.nflix.ui.ProfilePicture
import org.jellyfin.mobile.nflix.ui.rememberLoad
import org.jellyfin.mobile.nflix.ui.rememberReloader
import org.jellyfin.mobile.nflix.ui.value
import java.time.Duration
import java.time.OffsetDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale

/*
 * Achievements 3.3 tabs of the Succès screen: Défis (server challenges + quests), Classement
 * (rankings + head-to-head) and Boutique (cosmetics shown on the member's own card before buying).
 */

// ------------------------------------------------------------------------------------- Défis

@Composable
internal fun ChallengesTab(hub: AchievementHub, config: AchievementPublicConfig, revision: Int, onOpenSeasonPass: () -> Unit) {
    val reloader = rememberReloader()
    val challenges = rememberLoad("ab-challenges-board", revision, reloader = reloader) { hub.challengeBoard() }
    val quests = rememberLoad("ab-quests", revision, reloader = reloader) { if (config.quests) hub.quests() else null }
    val (busy, message, run) = rememberActionRunner { reloader.reload() }
    var openBoard by remember { mutableStateOf<ChallengeView?>(null) }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = ContentBottomPadding)) {
        item("msg") { Banner(message) }
        item("daily") { DailyChallengeSection(hub, revision) }
        challenges.value?.let { list ->
            val running = list.filter { it.status == "active" }
            val upcoming = list.filter { it.status == "upcoming" }
            val ended = list.filter { it.status == "ended" }
            item("ch-title") { SectionTitle("Défis du moment", if (running.isEmpty()) "Aucun défi en cours" else "${running.size} en cours · progression comptée depuis le début") }
            itemsIndexed(running, key = { i, c -> "run-$i-${c.id}" }) { i, c -> ChallengeCard(c, Modifier.achievementAppear(i)) { openBoard = c } }
            if (upcoming.isNotEmpty()) {
                item("up-title") { SectionTitle("Bientôt", "Les prochains défis") }
                itemsIndexed(upcoming, key = { i, c -> "up-$i-${c.id}" }) { _, c -> ChallengeCard(c, Modifier) { openBoard = c } }
            }
            if (ended.isNotEmpty()) {
                item("end-title") { SectionTitle("Terminés", "Les 30 derniers jours") }
                itemsIndexed(ended, key = { i, c -> "end-$i-${c.id}" }) { _, c -> ChallengeCard(c, Modifier) { openBoard = c } }
            }
        }
        quests.value?.let { board ->
            item("q-daily") { QuestHeader("Quêtes du jour", board.dailyRerolls, busy) { run { hub.reroll(weekly = false) } } }
            if (board.daily.isEmpty()) item("q-d-empty") { EmptyLine("Aucune quête aujourd'hui.") }
            itemsIndexed(board.daily, key = { i, q -> "qd-$i-${q.id}" }) { i, q -> QuestCard(q, Modifier.achievementAppear(i)) }
            item("q-weekly") { QuestHeader("Quêtes de la semaine", board.weeklyRerolls, busy) { run { hub.reroll(weekly = true) } } }
            if (board.weekly.isEmpty()) item("q-w-empty") { EmptyLine("Aucune quête cette semaine.") }
            itemsIndexed(board.weekly, key = { i, q -> "qw-$i-${q.id}" }) { i, q -> QuestCard(q, Modifier.achievementAppear(i)) }
        }
        item("season") { SeasonPassSection(hub, revision, onOpenSeasonPass) }
        loadingState(challenges) { reloader.reload() }
    }
    openBoard?.let { ChallengeBoardSheet(it) { openBoard = null } }
}

private val DayFormat = DateTimeFormatter.ofPattern("d MMM", org.jellyfin.mobile.nflix.i18n.I18n.locale)

/** "il reste 3 j 4 h", "commence dans 2 j", "terminé le 4 déc." */
internal fun challengeTiming(c: ChallengeView, now: OffsetDateTime = OffsetDateTime.now()): String {
    fun parse(v: String?) = v?.let { runCatching { OffsetDateTime.parse(it) }.getOrNull() }
    fun span(d: Duration): String {
        val days = d.toDays()
        val hours = d.minusDays(days).toHours()
        return when {
            days >= 1 -> "$days j" + if (hours > 0 && days < 3) " $hours h" else ""
            hours >= 1 -> "$hours h"
            else -> "${d.toMinutes().coerceAtLeast(1)} min"
        }
    }
    val start = parse(c.start)
    val end = parse(c.end)
    return when (c.status) {
        "upcoming" -> start?.let { "Commence dans ${span(Duration.between(now, it))}" } ?: "Bientôt"
        "ended" -> end?.let { "Terminé le ${it.format(DayFormat)}" } ?: "Terminé"
        else -> end?.let { "Il reste ${span(Duration.between(now, it).coerceAtLeast(Duration.ZERO))}" } ?: "Sans date de fin"
    }
}

private fun Duration.coerceAtLeast(min: Duration): Duration = if (this < min) min else this

@Composable
internal fun ChallengeCard(c: ChallengeView, modifier: Modifier, onClick: () -> Unit) {
    val accent = rarityColor(c.rarity)
    val shape = RoundedCornerShape(20.dp)
    val done = c.completed
    Column(
        modifier.padding(horizontal = 16.dp, vertical = 6.dp).fillMaxWidth().clip(shape)
            .background(Brush.linearGradient(listOf(accent.copy(alpha = 0.16f), Nflix.Surface, Nflix.Surface)))
            .border(1.dp, accent.copy(alpha = if (c.status == "active") 0.45f else 0.15f), shape)
            .clickable(onClick = onClick).padding(16.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier.size(48.dp).clip(CircleShape).background(if (done) Color.White.copy(alpha = 0.2f) else accent.copy(alpha = 0.18f)),
                contentAlignment = Alignment.Center,
            ) { Icon(if (done) Icons.Rounded.CheckCircle else achievementIcon(c.icon), null, tint = if (done) Color.White else accent) }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(c.title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.Schedule, null, Modifier.size(13.dp), tint = Nflix.Muted)
                    Spacer(Modifier.width(4.dp))
                    Text(challengeTiming(c), style = MaterialTheme.typography.labelSmall, color = Nflix.Muted)
                }
            }
            if (c.reward > 0) {
                Row(
                    Modifier.clip(RoundedCornerShape(50)).background(Color.White.copy(alpha = 0.16f)).padding(horizontal = 10.dp, vertical = 5.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(Icons.Rounded.Toll, null, Modifier.size(14.dp), tint = Color.White)
                    Spacer(Modifier.width(4.dp))
                    Text("+${c.reward}", style = MaterialTheme.typography.labelLarge, color = Color.White, fontWeight = FontWeight.Black)
                }
            }
        }
        if (c.description.isNotBlank()) {
            Spacer(Modifier.height(8.dp))
            Text(c.description, style = MaterialTheme.typography.bodySmall, color = Nflix.Muted, maxLines = 3, overflow = TextOverflow.Ellipsis)
        }
        if (c.status != "upcoming") {
            Spacer(Modifier.height(12.dp))
            AchievementProgressBar(c.fraction, if (done) Color.White else accent)
            Spacer(Modifier.height(6.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    if (done) "Réussi !" else "${c.progress} / ${c.target} ${c.unit}".trim(),
                    style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold, color = if (done) Color.White else Nflix.Text,
                    modifier = Modifier.weight(1f),
                )
                Text(
                    listOfNotNull(c.rank?.let { "${if (it == 1) "1er" else "${it}ᵉ"} sur ${c.participants}" }, c.finishers.takeIf { it > 0 }?.let { "$it réussi${if (it > 1) "s" else ""}" }).joinToString(" · "),
                    style = MaterialTheme.typography.labelSmall, color = Nflix.Muted,
                )
            }
            if (c.board.size > 1) {
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy((-8).dp)) {
                    c.board.take(5).forEach { row ->
                        Box(Modifier.size(28.dp).clip(CircleShape).border(2.dp, Nflix.Surface, CircleShape).background(profileAvatarColor(row.userId)), contentAlignment = Alignment.Center) {
                            Text(row.name.take(1).uppercase(), fontSize = 12.sp, fontWeight = FontWeight.Bold, color = Color.White)
                            ProfilePicture(row.userId, null, Modifier.size(28.dp).clip(CircleShape))
                        }
                    }
                }
            }
        } else {
            Spacer(Modifier.height(8.dp))
            Text("Objectif : ${c.target} ${c.unit} · ${c.metricLabel}${c.parameter?.let { " ($it)" } ?: ""}".trim(), style = MaterialTheme.typography.labelMedium, color = Nflix.Text)
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ChallengeBoardSheet(c: ChallengeView, onDismiss: () -> Unit) {
    ModalBottomSheet(onDismissRequest = onDismiss, containerColor = Nflix.Surface, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).padding(bottom = 32.dp)) {
            Text(c.title, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Black)
            Text(listOf(challengeTiming(c), "${c.metricLabel}${c.parameter?.let { " ($it)" } ?: ""} : ${c.target} ${c.unit}".trim()).joinToString(" · "), style = MaterialTheme.typography.bodySmall, color = Nflix.Muted)
            if (c.description.isNotBlank()) {
                Spacer(Modifier.height(10.dp))
                Text(c.description, style = MaterialTheme.typography.bodyMedium)
            }
            Spacer(Modifier.height(10.dp))
            Text(
                buildString {
                    append("Seul ce qui est fait pendant le défi compte.")
                    if (c.reward > 0) append(" Récompense : ${c.reward} crédits pour chaque membre qui le réussit.")
                },
                style = MaterialTheme.typography.bodySmall, color = Nflix.Muted,
            )
            Spacer(Modifier.height(18.dp))
            Text("Classement du défi", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(8.dp))
            if (c.board.isEmpty()) Text("Personne n'a encore progressé.", color = Nflix.Muted, style = MaterialTheme.typography.bodySmall)
            c.board.forEach { row ->
                val fraction = (row.progress.toFloat() / c.target).coerceIn(0f, 1f)
                Row(
                    Modifier.fillMaxWidth().padding(vertical = 4.dp).clip(RoundedCornerShape(14.dp))
                        .background(if (row.isMe) Nflix.Red.copy(alpha = 0.16f) else Nflix.SurfaceHigh).padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("${row.position}", fontWeight = FontWeight.Black, modifier = Modifier.width(26.dp), color = if (row.position <= 3) Color.White else Nflix.Muted)
                    Box(Modifier.size(32.dp).clip(CircleShape).background(profileAvatarColor(row.userId)), contentAlignment = Alignment.Center) {
                        Text(row.name.take(1).uppercase(), fontWeight = FontWeight.Bold, color = Color.White)
                        ProfilePicture(row.userId, null, Modifier.size(32.dp).clip(CircleShape))
                    }
                    Spacer(Modifier.width(10.dp))
                    Column(Modifier.weight(1f)) {
                        Text(ProfileNames.pretty(row.name) + if (row.isMe) " (vous)" else "", fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Spacer(Modifier.height(4.dp))
                        AchievementProgressBar(fraction, if (row.completed) Color.White else Nflix.Red)
                    }
                    Spacer(Modifier.width(10.dp))
                    Text(if (row.completed) "✓" else "${row.progress}", fontWeight = FontWeight.Bold, color = if (row.completed) Color.White else Nflix.Text)
                }
            }
        }
    }
}

// ------------------------------------------------------------------------------------- Classement

@Composable
internal fun RankingTab(hub: AchievementHub, config: AchievementPublicConfig, onCompare: (String) -> Unit) {
    val deps = LocalDeps.current
    var prestige by rememberSaveable { mutableStateOf(false) }
    val reloader = rememberReloader()
    val load = rememberLoad("leaderboard", prestige, reloader = reloader) { if (prestige) hub.prestigeLeaderboard() else hub.leaderboard() }
    val me = deps.session.userId?.replace("-", "")
    val stats = rememberLoad("ab-stats") { hub.serverStats() }.value
    if (!config.leaderboard || config.privacy) {
        Box(Modifier.fillMaxSize().padding(32.dp), contentAlignment = Alignment.Center) {
            Text("Le classement est désactivé sur ce serveur.", color = Nflix.Muted, textAlign = TextAlign.Center)
        }
        return
    }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = ContentBottomPadding)) {
        if (config.prestige) item("mode") {
            FillChips(listOf(false, true), prestige, { if (it) "Prestige" else "Score" }, { prestige = it }, Modifier.padding(vertical = 4.dp))
        }
        load.value?.let { all ->
            val rows = all.map { it.copy(name = ProfileNames.pretty(it.name)) }
            fun mine(userId: String) = userId.replace("-", "").equals(me, true)
            fun compare(userId: String) { if (config.compare && !mine(userId)) onCompare(userId) }
            if (rows.isEmpty()) item("empty") { EmptyLine("Personne au classement pour l'instant.") }
            else item("podium") {
                Podium(rows.take(3).map { r -> PodiumEntry(r.userId, r.name, if (prestige) "Prestige ${r.prestige}" else "${r.score} pts", mine(r.userId)) { compare(r.userId) } })
            }
            itemsIndexed(rows.drop(3), key = { i, r -> "lb-$i-${r.userId}" }) { i, row ->
                LeaderRow(i + 4, row, mine(row.userId), prestige, Modifier.achievementAppear(i)) { compare(row.userId) }
            }
        }
        loadingState(load) { reloader.reload() }
        if (config.compare && !load.value.isNullOrEmpty()) item("compare-hint") { EmptyLine("Touchez un membre pour comparer vos chiffres, vos catégories et vos badges.") }
        stats?.let { s ->
            item("stats") {
                Row(Modifier.padding(horizontal = 16.dp, vertical = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    AchievementStatTile("Membres", s.users, Modifier.weight(1f))
                    AchievementStatTile("Succès", s.unlocked, Modifier.weight(1f), "débloqués au total")
                    AchievementStatTile("Titres vus", s.itemsWatched, Modifier.weight(1f))
                }
            }
        }
        if (config.compare) item("compare-pick") { ComparePicker(hub) { onCompare(it) } }
    }
}

// ------------------------------------------------------------------------------------- Boutique

private val ShopKinds = listOf("ProfileTheme", "Background", "ProfileBorder", "Avatar", "RankTitle", "BadgeFrame", "PowerUp")

@Composable
internal fun ShopTabV2(
    hub: AchievementHub,
    config: AchievementPublicConfig,
    name: String,
    userId: String?,
    profile: AchievementProfile?,
    extra: NflixAchievements?,
    revision: Int,
    onConfirmed: () -> Unit,
) {
    val reloader = rememberReloader()
    val power = rememberLoad("powerups", revision, reloader = reloader) { hub.powerUps() }.value
    var prestigeAsk by remember { mutableStateOf(false) }
    val shop = rememberLoad("ab-shop", revision, reloader = reloader) { hub.shop().also { CosmeticCatalog.put(it.cosmetics) } }
    val mine = rememberLoad("ab-cosmetics", revision, reloader = reloader) { hub.cosmetics() }
    val (busy, message, run) = rememberActionRunner { reloader.reload() }
    var kind by rememberSaveable { mutableStateOf("ProfileTheme") }
    var preview by remember { mutableStateOf<ShopItem?>(null) }
    val catalog = shop.value
    val owned = mine.value
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = ContentBottomPadding)) {
        item("msg") { Banner(message) }
        owned?.let { o ->
            item("card") { PlayerCard(profile, extra, o, CosmeticCatalog.items, name, userId, onShare = null, onCustomize = null) }
            item("bank") { EmptyLine("${o.scoreBank} crédits, gagnés avec les badges, les quêtes et les défis. ${o.owned.size} objets possédés.") }
        }
        item("profile-cosmetics") { ProfileCosmeticsStrip(hub, userId, name, revision) }
        item("kinds") {
            FillChips(ShopKinds, kind, { AchievementHub.cosmeticKindName(it) }, { kind = it }, Modifier.padding(vertical = 8.dp), perRow = 3)
        }
        if (kind == "PowerUp") power?.inventory?.takeIf { it.isNotEmpty() }?.let { inventory ->
            item("inventory") { PowerUpInventory(inventory, busy) { type -> run { hub.usePowerUp(type) } } }
        }
        if (catalog != null && owned != null) {
            val list = if (kind == "PowerUp") catalog.powerUps else catalog.cosmetics.filter { it.kind == kind }
            if (kind != "PowerUp") item("hint") { EmptyLine("Touchez un objet pour le voir sur votre profil avant de l'acheter.") }
            itemsIndexed(list.sortedWith(compareBy({ it.id !in owned.owned && it.price > 0 }, { it.price })), key = { _, it -> "shop-${it.id}" }) { i, item ->
                val have = item.id in owned.owned || (item.price == 0 && item.milestone == null && !item.isPowerUp)
                val equipped = owned.equipped[item.kind] == item.id
                ShopRowV2(item, have, equipped, owned.scoreBank, Modifier.achievementAppear(i)) { preview = item }
            }
        }
        loadingState(shop) { reloader.reload() }
        if (shop is org.jellyfin.mobile.nflix.ui.Load.Ready) loadingState(mine) { reloader.reload() }
        if (config.prestige) item("prestige") { PrestigeCard(busy) { prestigeAsk = true } }
    }
    if (prestigeAsk) {
        ConfirmDialog(
            "Passer au prestige ?", "Vos succès repartent de zéro. Votre niveau de prestige augmente et multiplie vos futurs scores. Cette action est définitive.",
            "Confirmer", { prestigeAsk = false },
        ) { run { hub.prestige().also { if (it.success) onConfirmed() } } }
    }
    val current = owned
    preview?.let { item ->
        ShopPreviewSheet(
            item = item,
            name = name,
            userId = userId,
            equipped = current?.equipped.orEmpty(),
            owned = item.id in current?.owned.orEmpty() || (item.price == 0 && item.milestone == null && !item.isPowerUp),
            bank = current?.scoreBank ?: 0,
            busy = busy,
            onDismiss = { preview = null },
            onBuy = { run { hub.purchase(item.id).also { if (it.success) onConfirmed() } } },
            onEquip = { run { hub.equip(item.id) } },
            onUnequip = { run { hub.unequip(item.kind) } },
        )
    }
}

@Composable
private fun ShopRowV2(item: ShopItem, owned: Boolean, equipped: Boolean, bank: Int, modifier: Modifier, onClick: () -> Unit) {
    Row(
        modifier.padding(horizontal = 16.dp, vertical = 5.dp).fillMaxWidth().clip(RoundedCornerShape(16.dp))
            .background(if (equipped) Nflix.Red.copy(alpha = 0.14f) else Nflix.Surface).clickable(onClick = onClick).padding(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (item.isPowerUp) {
            Box(Modifier.size(56.dp).clip(RoundedCornerShape(14.dp)).background(Color.White.copy(alpha = 0.16f)), contentAlignment = Alignment.Center) {
                Icon(Icons.Rounded.EmojiEvents, null, tint = Color.White)
            }
        } else {
            CosmeticSwatch(item)
        }
        Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
            Text(item.name + if (item.bundle > 1) " ×${item.bundle}" else "", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(item.description, style = MaterialTheme.typography.bodySmall, color = Nflix.Muted, maxLines = 2, overflow = TextOverflow.Ellipsis)
            if (!item.isPowerUp) Text(rarityName(item.rarity), style = MaterialTheme.typography.labelSmall, color = rarityColor(item.rarity), fontWeight = FontWeight.Bold)
        }
        when {
            equipped -> Text("Équipé", style = MaterialTheme.typography.labelMedium, color = Nflix.Red, fontWeight = FontWeight.Bold)
            owned -> Text("Possédé", style = MaterialTheme.typography.labelMedium, color = Color.White, fontWeight = FontWeight.Bold)
            item.milestone != null && item.price == 0 -> Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.Lock, null, Modifier.size(14.dp), tint = Nflix.Muted)
                Text(" ${item.milestone} pts", style = MaterialTheme.typography.labelMedium, color = Nflix.Muted)
            }
            else -> Text("${item.price}", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Black, color = if (bank >= item.price) Color.White else Nflix.Muted)
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ShopPreviewSheet(
    item: ShopItem,
    name: String,
    userId: String?,
    equipped: Map<String, String?>,
    owned: Boolean,
    bank: Int,
    busy: Boolean,
    onDismiss: () -> Unit,
    onBuy: () -> Unit,
    onEquip: () -> Unit,
    onUnequip: () -> Unit,
) {
    val catalog = CosmeticCatalog.items
    val current = CosmeticSet.from(equipped)
    val tried = current.with(item.kind, item.id)
    val isEquipped = equipped[item.kind] == item.id
    var showBefore by remember(item.id) { mutableStateOf(false) }
    ModalBottomSheet(onDismissRequest = onDismiss, containerColor = Nflix.Night, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).padding(bottom = 28.dp)) {
            Text(item.name, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Black)
            Text("${AchievementHub.cosmeticKindName(item.kind)} · ${rarityName(item.rarity)}", style = MaterialTheme.typography.labelLarge, color = rarityColor(item.rarity))
            Spacer(Modifier.height(4.dp))
            Text(item.description, style = MaterialTheme.typography.bodyMedium, color = Nflix.Muted)
            Spacer(Modifier.height(16.dp))
            if (!item.isPowerUp) {
                Text(if (showBefore) "Votre profil aujourd'hui" else "Aperçu sur votre profil", style = MaterialTheme.typography.labelLarge, color = Nflix.Muted)
                Spacer(Modifier.height(8.dp))
                CosmeticProfileCard(
                    name = name,
                    subtitle = if (showBefore) "Sans cet objet" else "Avec « ${item.name} »",
                    set = if (showBefore) current else tried,
                    catalog = catalog,
                    picture = {
                        Box(Modifier.matchParentSize().background(profileAvatarColor(userId)), contentAlignment = Alignment.Center) {
                            Text(name.take(1).uppercase(), fontSize = 30.sp, fontWeight = FontWeight.Black, color = Color.White)
                        }
                        ProfilePicture(userId, null, Modifier.matchParentSize())
                    },
                )
                if (item.kind == "BadgeFrame") {
                    Spacer(Modifier.height(12.dp))
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                        listOf(Icons.Rounded.EmojiEvents, Icons.Rounded.Movie, Icons.Rounded.LocalFireDepartment).forEach { icon ->
                            CosmeticFrame(item, 72.dp) { HexFrame("Epic", 48.dp, locked = false) { Icon(icon, null, tint = Color.White) } }
                        }
                    }
                    Text("Le cadre entoure les badges de votre vitrine.", style = MaterialTheme.typography.labelSmall, color = Nflix.Muted, modifier = Modifier.padding(top = 6.dp))
                }
                Spacer(Modifier.height(8.dp))
                OutlinedButton(onClick = { showBefore = !showBefore }, modifier = Modifier.fillMaxWidth()) {
                    Text(if (showBefore) "Voir avec l'objet" else "Comparer avec mon profil actuel", color = Nflix.Text)
                }
            }
            Spacer(Modifier.height(12.dp))
            when {
                item.isPowerUp -> Button(
                    onClick = onBuy, enabled = !busy && bank >= item.price, modifier = Modifier.fillMaxWidth(),
                    colors = ButtonDefaults.buttonColors(containerColor = Nflix.Red),
                ) { Text(if (bank >= item.price) "Acheter pour ${item.price} crédits" else "Il vous manque ${item.price - bank} crédits") }
                isEquipped -> OutlinedButton(onClick = onUnequip, enabled = !busy && item.price > 0, modifier = Modifier.fillMaxWidth()) { Text("Retirer", color = Nflix.Text) }
                owned -> Button(onClick = onEquip, enabled = !busy, modifier = Modifier.fillMaxWidth(), colors = ButtonDefaults.buttonColors(containerColor = Nflix.Red)) { Text("Équiper") }
                item.milestone != null && item.price == 0 -> Text("Se débloque à ${item.milestone} points de score.", color = Nflix.Muted)
                else -> Button(
                    onClick = onBuy, enabled = !busy && bank >= item.price, modifier = Modifier.fillMaxWidth(),
                    colors = ButtonDefaults.buttonColors(containerColor = Nflix.Red),
                ) { Text(if (bank >= item.price) "Acheter pour ${item.price} crédits" else "Il vous manque ${item.price - bank} crédits") }
            }
            if (busy) CircularProgressIndicator(Modifier.align(Alignment.CenterHorizontally).padding(top = 10.dp).size(22.dp), color = Nflix.Red, strokeWidth = 2.dp)
        }
    }
}
