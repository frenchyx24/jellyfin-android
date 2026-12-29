package org.jellyfin.mobile.nflix.ui.screens

import org.jellyfin.mobile.nflix.ui.design.redGlow
import org.jellyfin.mobile.nflix.ui.design.rememberSectionExpansion
import org.jellyfin.mobile.nflix.ui.design.posterGridSection
import org.jellyfin.mobile.nflix.ui.design.cardListSection
import org.jellyfin.mobile.nflix.ui.design.GroupDivider
import org.jellyfin.mobile.nflix.ui.design.GroupRow
import org.jellyfin.mobile.nflix.ui.design.GroupCard
import org.jellyfin.mobile.nflix.ui.design.PillStyle
import org.jellyfin.mobile.nflix.ui.design.PillButton
import org.jellyfin.mobile.nflix.ui.design.RoundIconButton
import org.jellyfin.mobile.nflix.ui.design.PageHeader
import org.jellyfin.mobile.nflix.ui.design.FillChips
import org.jellyfin.mobile.nflix.ui.design.Ds
import androidx.compose.foundation.Canvas
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Storefront
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Leaderboard
import androidx.compose.material.icons.rounded.TaskAlt
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import org.jellyfin.mobile.nflix.i18n.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import androidx.compose.material.icons.rounded.Share
import kotlinx.coroutines.launch
import org.jellyfin.mobile.nflix.data.AchievementBadge
import org.jellyfin.mobile.nflix.data.AchievementPluginMissingException
import org.jellyfin.mobile.nflix.data.AchievementProfile
import org.jellyfin.mobile.nflix.data.AchievementRepository
import org.jellyfin.mobile.nflix.data.NflixHttpException
import org.jellyfin.mobile.nflix.ui.ContentBottomPadding
import org.jellyfin.mobile.nflix.ui.LocalDeps
import org.jellyfin.mobile.nflix.ui.LocalNavigator
import org.jellyfin.mobile.nflix.ui.Nflix
import org.jellyfin.mobile.nflix.ui.rememberAmbientMotionAllowed
import org.jellyfin.mobile.nflix.data.NflixAchievements
import java.time.OffsetDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AchievementsScreen() {
    val deps = LocalDeps.current
    val navigator = LocalNavigator.current
    val repository = remember(deps.api) { AchievementRepository(deps.api) }
    val scope = rememberCoroutineScope()
    var profile by remember { mutableStateOf<AchievementProfile?>(null) }
    var loading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }
    var revision by remember { mutableIntStateOf(0) }
    var tab by rememberSaveable { mutableStateOf(SuccessTab.Overview) }
    var showRecap by remember { mutableStateOf(false) }
    var familyMembers by remember { mutableStateOf<List<org.jellyfin.mobile.nflix.family.FamilyMemberInfo>>(emptyList()) }
    LaunchedEffect(tab) {
        if (tab == SuccessTab.Social && familyMembers.isEmpty()) familyMembers = runCatching { deps.family.me()?.family?.members }.getOrNull().orEmpty()
    }
    val browser = rememberBadgeBrowserState()
    val expansion = rememberSectionExpansion()
    // Bumped only after the server confirmed a purchase or a prestige.
    var party by remember { mutableIntStateOf(0) }
    // Swipe order of the full-screen badge sheet: the filtered grid when opened from it, else the badge alone.
    var selectedList by remember { mutableStateOf<List<AchievementBadge>>(emptyList()) }
    var selected by remember { mutableStateOf<AchievementBadge?>(null) }
    var saving by remember { mutableStateOf(false) }
    var actionError by remember { mutableStateOf<String?>(null) }
    val hub = remember(deps.api) { org.jellyfin.mobile.nflix.data.AchievementHub(deps.api) }
    val publicConfig = org.jellyfin.mobile.nflix.ui.rememberLoad("ab-config") { hub.publicConfig() }.let { (it as? org.jellyfin.mobile.nflix.ui.Load.Ready)?.value }
        ?: org.jellyfin.mobile.nflix.data.AchievementPublicConfig()
    var bank by remember { mutableStateOf<org.jellyfin.mobile.nflix.data.AchievementBank?>(null) }
    LaunchedEffect(hub, revision) { bank = runCatching { hub.bank() }.getOrNull() }
    LaunchedEffect(hub, revision) { runCatching { hub.secretHints() }.onSuccess { SecretHintStore.replace(it) } }
    var recommendations by remember { mutableStateOf<List<org.jellyfin.mobile.nflix.data.BadgeRecommendation>>(emptyList()) }
    LaunchedEffect(hub, revision) {
        recommendations = try {
            hub.recommendations()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            recommendations
        }
    }
    // Level, XP, streak, next/recent and seasonal data; null on older plugins (classic header then).
    var extra by remember { mutableStateOf<NflixAchievements?>(null) }
    LaunchedEffect(hub, revision) {
        extra = try {
            hub.nflix()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            extra
        }
    }
    val context = LocalContext.current
    val userKey = deps.session.userId.orEmpty()
    // Badges unlocked since the last visit: celebrated once, then tagged "Nouveau" for this session.
    var celebrate by remember { mutableStateOf<List<AchievementBadge>>(emptyList()) }
    var freshIds by remember { mutableStateOf<Set<String>>(emptySet()) }
    LaunchedEffect(profile) {
        val data = profile ?: return@LaunchedEffect
        val unlockedIds = data.badges.filter { it.unlocked }.map { it.id }.toSet()
        val previous = withContext(Dispatchers.IO) {
            runCatching { AchievementSeenStore.read(context, userKey) }.getOrNull().also {
                runCatching { AchievementSeenStore.write(context, userKey, unlockedIds) }
            }
        }
        val fresh = newlyUnlocked(previous, data.badges)
        if (fresh.isNotEmpty()) {
            freshIds = freshIds + fresh.map { it.id }
            celebrate = fresh
        }
    }

    LaunchedEffect(repository, revision) {
        loading = true
        error = null
        try {
            profile = repository.profile()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            error = achievementError(failure)
        } finally {
            loading = false
        }
    }


    val isAdmin = achievementAdmin(
        org.jellyfin.mobile.nflix.ui.rememberLoad("is-admin") { deps.admin.isAdmin(it) }.let { (it as? org.jellyfin.mobile.nflix.ui.Load.Ready)?.value } == true,
        deps.session.lastMethod, deps.session.miraGroups,
    )
    val catalog = rememberCosmeticCatalog(hub)
    var collections by remember { mutableStateOf<List<org.jellyfin.mobile.nflix.data.CollectionProgress>>(emptyList()) }
    LaunchedEffect(hub, revision) {
        runCatching { hub.collections() }.onSuccess { list -> collections = list.sortedWith(compareBy({ it.completed }, { -it.progress })) }
    }
    var myCosmetics by remember { mutableStateOf<org.jellyfin.mobile.nflix.data.Cosmetics?>(null) }
    LaunchedEffect(hub, revision, tab) { runCatching { hub.cosmetics() }.onSuccess { myCosmetics = it } }

    val openBadge: (AchievementBadge) -> Unit = { badge -> selected = badge; selectedList = emptyList(); actionError = null }

    Box(Modifier.fillMaxSize().background(Nflix.Night).redGlow()) {
        Column(Modifier.fillMaxSize()) {
            PageHeader("Succès", Modifier.statusBarsPadding(), onBack = { navigator.back() }) {
                if (loading) {
                    CircularProgressIndicator(Modifier.padding(10.dp).size(20.dp), color = Nflix.Red, strokeWidth = 2.dp)
                } else {
                    RoundIconButton(Icons.Rounded.Refresh, "Actualiser", { revision++ })
                }
                if (isAdmin) RoundIconButton(Icons.Rounded.AdminPanelSettings, "Gérer les succès", { navigator.open(org.jellyfin.mobile.nflix.ui.Route.AchievementAdmin) })
            }
            if (publicConfig.welcome.isNotBlank()) {
                Text(publicConfig.welcome, style = MaterialTheme.typography.bodySmall, color = Nflix.Muted, maxLines = 2, modifier = Modifier.padding(horizontal = 16.dp).padding(bottom = 6.dp))
            }
            val tabs = SuccessTab.entries.filter { t -> t != SuccessTab.Ranking || (publicConfig.leaderboard && !publicConfig.privacy) }
            FillChips(tabs, tab, { it.label }, { tab = it }, perRow = 4)
            Box(Modifier.weight(1f).padding(top = 6.dp)) {
                if (loading && profile == null && (tab == SuccessTab.Overview || tab == SuccessTab.Badges)) {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator(color = Nflix.Red) }
                } else when (tab) {
                    SuccessTab.Overview -> LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = ContentBottomPadding)) {
                        val data = profile
                        val nflix = extra
                        item("header") {
                            val heroContext = LocalContext.current
                            PlayerCard(
                                data, nflix, myCosmetics, catalog, deps.session.displayName, deps.api.userId,
                                onShare = if (data != null && nflix != null && data.badges.any { it.unlocked }) {
                                    {
                                        (data.equipped.firstOrNull() ?: data.badges.filter { it.unlocked }.maxByOrNull { rarityRank(it.rarity) })?.let { best ->
                                            shareBadge(heroContext, best, deps.session.displayName, "Niveau ${nflix.level.level} · ${nflix.level.title}")
                                        }
                                    }
                                } else null,
                                onCustomize = { tab = SuccessTab.Shop },
                            )
                        }
                        if (nflix != null) item("streak") { StreakAndSeason(nflix) }
                        error?.let { message -> item("error") { ErrorCard(message, loading) { revision++ } } }
                        if (data != null) {
                            item("showcase") {
                                val frame = myCosmetics?.equipped?.get("BadgeFrame")?.let { catalog[it] }
                                SectionTitle("Ma vitrine", "${data.equipped.size} exposé(s)")
                                if (data.equipped.isEmpty()) {
                                    Text(
                                        "Touchez un succès débloqué pour l'exposer ici.",
                                        color = Nflix.Muted, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(horizontal = 16.dp),
                                    )
                                } else {
                                    ChunkedGrid(data.equipped, 3) { badge ->
                                        val full = data.badges.find { it.id == badge.id } ?: badge
                                        HexBadgeCell(full, medal = { CosmeticFrame(frame, 82.dp) { Medallion(full, 58.dp) } }) { openBadge(full) }
                                    }
                                }
                            }
                            fun full(b: AchievementBadge) = data.badges.find { it.id == b.id }?.let { it.copy(rarityLabel = it.rarityLabel ?: b.rarityLabel) } ?: b
                            val next = nflix?.next.orEmpty().map(::full)
                            val almost = next.ifEmpty { data.badges.filter { !it.unlocked && it.targetValue > 0 && it.currentValue > 0 }.sortedByDescending { it.progress }.take(10) }
                            cardListSection("almost", if (next.isEmpty()) "Presque débloqués" else "Prochains succès", almost, { it.id }, expansion) { badge, _ ->
                                NextBadgeCard(badge) { openBadge(badge) }
                            }
                            posterGridSection("recent", "Débloqués récemment", nflix?.recent.orEmpty().map(::full), { it.id }, expansion, visible = 3) { badge, _ ->
                                HexBadgeCell(badge, caption = if (badge.id in freshIds) "Nouveau" else badge.unlockedAt?.let(::shortDate) ?: (badge.rarityLabel ?: rarityName(badge.rarity))) { openBadge(badge) }
                            }
                            posterGridSection("collections", "Collections", collections, { it.id }, expansion) { collection, _ ->
                                CollectionCard(collection) { navigator.open(org.jellyfin.mobile.nflix.ui.Route.Item(collection.id)) }
                            }
                            item("more") {
                                Spacer(Modifier.height(16.dp))
                                GroupCard {
                                    GroupRow(Icons.Rounded.AutoAwesome, "Mon bilan", subtitle = "L'année en un coup d'œil", onClick = { showRecap = true })
                                    GroupDivider()
                                    GroupRow(Icons.Rounded.AutoAwesome, "Wrapped", subtitle = "Votre année Nflix", onClick = { navigator.open(org.jellyfin.mobile.nflix.ui.Route.Wrapped) })
                                    GroupDivider()
                                    GroupRow(Icons.Rounded.EmojiEvents, "Quêtes et activité", subtitle = "Quêtes, activité et boutique", onClick = { navigator.open(org.jellyfin.mobile.nflix.ui.Route.AchievementHub("Quests")) })
                                }
                            }
                        }
                    }
                    SuccessTab.Badges -> LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = ContentBottomPadding)) {
                        val data = profile
                        if (data != null) {
                            val visible = browser.visible(data.badges)
                            achievementBadgeBrowser(
                                browser, data.badges, visible, "${data.summary.unlocked} sur ${data.summary.total}",
                                data.rarityStats, data.equipped.map { it.id }.toSet(), freshIds,
                            ) { badge -> selected = badge; selectedList = visible; actionError = null }
                        }
                        error?.let { message -> item("error") { ErrorCard(message, loading) { revision++ } } }
                    }
                    SuccessTab.Challenges -> ChallengesTab(hub, publicConfig, revision) { navigator.open(org.jellyfin.mobile.nflix.ui.Route.SeasonPass) }
                    SuccessTab.Ranking -> RankingTab(hub, publicConfig) { other -> navigator.open(org.jellyfin.mobile.nflix.ui.Route.AchievementCompare(other)) }
                    SuccessTab.Social -> AchievementSocialTab(hub, publicConfig, familyMembers, onOpenBadge = { id -> profile?.badges?.firstOrNull { it.id == id }?.let { selected = it } })
                    SuccessTab.Shop -> ShopTabV2(hub, publicConfig, deps.session.displayName, deps.api.userId, profile, extra, revision, onConfirmed = { party++; revision++ })
                    SuccessTab.Stats -> AchievementStatsContent(hub, onRecap = { showRecap = true })
                }
            }
        }
        if (party > 0 && !rememberAchievementReducedMotion()) {
            AchievementConfetti(trigger = party, colors = PartyColors, modifier = Modifier.fillMaxSize(), originY = 0.4f, count = 80)
        }
        if (showRecap) YearRecapScreen(hub, onClose = { showRecap = false })
    }

    if (celebrate.isNotEmpty()) {
        AchievementUnlockOverlay(
            celebrate,
            onOpen = { badge ->
                celebrate = emptyList()
                selected = profile?.badges?.find { it.id == badge.id } ?: badge
                selectedList = emptyList()
                actionError = null
            },
            onDismiss = { celebrate = emptyList() },
        )
    }

    selected?.let { start ->
        val list = (selectedList.takeIf { l -> l.any { it.id == start.id } } ?: listOf(start)).map { b -> profile?.badges?.find { it.id == b.id } ?: b }
        AchievementBadgeSheet(
            badges = list, startId = start.id, rarityStats = profile?.rarityStats.orEmpty(), recommendations = recommendations,
            onDismiss = { if (!saving) selected = null },
            onOpenItem = { id -> selected = null; navigator.open(org.jellyfin.mobile.nflix.ui.Route.Item(id)) },
            onPageChange = { actionError = null },
        ) { badge ->
            val equipped = profile?.equipped?.any { it.id == badge.id } == true
            val showcaseFull = !equipped && (profile?.equipped?.size ?: 0) >= 3
            val shareContext = LocalContext.current
            Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                actionError?.let { Spacer(Modifier.height(8.dp)); Text(it, color = MaterialTheme.colorScheme.error, textAlign = TextAlign.Center) }
                Spacer(Modifier.height(18.dp))
                if (badge.unlocked) {
                    Button(
                        enabled = !saving && !loading && !showcaseFull,
                        onClick = {
                            saving = true
                            scope.launch {
                                try {
                                    repository.setEquipped(badge, !equipped)
                                    org.jellyfin.mobile.nflix.data.BadgeShowcaseCache.invalidate()
                                    revision++
                                    selected = null
                                } catch (cancelled: CancellationException) {
                                    throw cancelled
                                } catch (failure: Exception) {
                                    actionError = achievementError(failure)
                                } finally {
                                    saving = false
                                }
                            }
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = if (equipped) Nflix.Surface else Nflix.Red, contentColor = Color.White),
                        shape = CircleShape,
                        modifier = Modifier.fillMaxWidth().height(50.dp),
                    ) {
                        Icon(Icons.Rounded.PushPin, null, Modifier.size(18.dp)); Spacer(Modifier.width(8.dp))
                        Text(
                            if (saving) "Enregistrement…" else if (equipped) "Retirer de la vitrine" else if (showcaseFull) "Vitrine pleine (3/3)" else "Exposer dans la vitrine",
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                    Spacer(Modifier.height(10.dp))
                    androidx.compose.material3.OutlinedButton(
                        onClick = { shareBadge(shareContext, badge, deps.session.displayName, extra?.level?.let { "Niveau ${it.level} · ${it.title}" }) },
                        shape = CircleShape,
                        modifier = Modifier.fillMaxWidth().height(50.dp),
                    ) {
                        Icon(Icons.Rounded.Share, null, Modifier.size(18.dp)); Spacer(Modifier.width(8.dp))
                        Text("Partager", fontWeight = FontWeight.SemiBold)
                    }
                    TextButton(onClick = { selected = null; celebrate = listOf(badge) }) { Text("Revoir l'animation", color = Nflix.Text) }
                }
                if (badge.unlocked) {
                    val pinned = bank?.pinned?.contains(badge.id) == true
                    val titled = bank?.titleBadgeId == badge.id
                    Row(Modifier.fillMaxWidth().padding(top = 6.dp), horizontalArrangement = Arrangement.SpaceEvenly) {
                        TextButton(enabled = !saving, onClick = {
                            saving = true
                            scope.launch {
                                val result = safeAction { hub.pin(badge.id, !pinned) }
                                if (result.success) { revision++ } else actionError = result.message
                                saving = false
                            }
                        }) { Text(if (pinned) "Désépingler" else "Épingler", color = Nflix.Red) }
                        TextButton(enabled = !saving, onClick = {
                            saving = true
                            scope.launch {
                                val result = safeAction { hub.setTitle(if (titled) null else badge.id) }
                                if (result.success) { revision++ } else actionError = result.message
                                saving = false
                            }
                        }) { Text(if (titled) "Retirer le titre" else "Utiliser comme titre", color = Nflix.Red) }
                    }
                } else {
                    val price = org.jellyfin.mobile.nflix.data.AchievementHub.badgePrice(badge.rarity)
                    var confirmBuy by remember(badge.id) { mutableStateOf(false) }
                    if (confirmBuy) AlertDialog(
                        onDismissRequest = { confirmBuy = false }, containerColor = Nflix.SurfaceHigh,
                        title = { Text("Débloquer « ${badge.title} » ?") },
                        text = { Text("$price points seront retirés de votre banque (${bank?.scoreBank ?: 0} disponibles).") },
                        confirmButton = {
                            TextButton(onClick = {
                                confirmBuy = false
                                saving = true
                                scope.launch {
                                    val result = safeAction { hub.buyBadge(badge.id) }
                                    if (result.success) { party++; revision++; selected = null } else actionError = result.message ?: "Achat impossible."
                                    saving = false
                                }
                            }) { Text("Débloquer", color = Nflix.Red) }
                        },
                        dismissButton = { TextButton(onClick = { confirmBuy = false }) { Text("Annuler") } },
                    )
                    Button(
                        enabled = !saving && !loading && (bank?.scoreBank ?: 0) >= price,
                        onClick = { confirmBuy = true },
                        colors = ButtonDefaults.buttonColors(containerColor = Nflix.Surface, contentColor = Color.White),
                        shape = CircleShape,
                        modifier = Modifier.fillMaxWidth().height(48.dp),
                    ) { Text("Débloquer pour $price pts (banque : ${bank?.scoreBank ?: 0})") }
                }
                Spacer(Modifier.height(12.dp))
            }
        }
    }
}



@Composable
internal fun SectionTitle(title: String, subtitle: String?) {
    Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 20.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(title, style = MaterialTheme.typography.titleLarge.copy(letterSpacing = (-0.5).sp), fontWeight = FontWeight.Black, modifier = Modifier.weight(1f))
        subtitle?.let { Text(it, style = MaterialTheme.typography.labelMedium, color = Nflix.Muted) }
    }
}

@Composable
internal fun StatTile(label: String, value: String, modifier: Modifier = Modifier, caption: String? = null) {
    Column(
        modifier.clip(RoundedCornerShape(14.dp)).background(Color.White.copy(alpha = 0.06f)).padding(vertical = 12.dp, horizontal = 10.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(value, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, maxLines = 1)
        Text(label, style = MaterialTheme.typography.labelMedium, color = Nflix.Text.copy(alpha = 0.85f), maxLines = 1)
        caption?.let { Text(it, style = MaterialTheme.typography.labelSmall, color = Nflix.Muted, maxLines = 1) }
    }
}

/** Hexagon medal by rarity. Locked ones are grey and dimmed, with a padlock. */
@Composable
internal fun Medallion(badge: AchievementBadge, size: androidx.compose.ui.unit.Dp, showLocked: Boolean = true) {
    val locked = !badge.unlocked && showLocked
    Box(Modifier.size(size, size * 1.1f), contentAlignment = Alignment.Center) {
        HexFrame(badge.rarity, size, locked, seed = badge.id.hashCode()) {
            MedalMotifArt(badge, locked, Modifier.size(size * 0.52f))
        }
        if (locked && badge.category != "Hidden") {
            Box(
                Modifier.align(Alignment.BottomEnd).size(size * 0.34f).clip(CircleShape).background(Color(0xFF222226)),
                contentAlignment = Alignment.Center,
            ) { Icon(Icons.Rounded.Lock, "Verrouillé", tint = Nflix.Muted, modifier = Modifier.size(size * 0.19f)) }
        }
    }
}

@Composable
internal fun RarityPill(rarity: String, label: String? = null) {
    val color = rarityColor(rarity)
    Text(
        (label ?: rarityName(rarity)).uppercase(Locale.FRANCE),
        style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold, color = color,
        modifier = Modifier.clip(CircleShape).background(color.copy(alpha = 0.15f)).padding(horizontal = 10.dp, vertical = 3.dp),
    )
}

/** Flame streak chip and, during a seasonal event, its banner. */
@Composable
private fun StreakAndSeason(extra: NflixAchievements) {
    val ambient = rememberAmbientMotionAllowed() && rememberMotionEnabled()
    val flame = if (ambient && extra.streak.current > 0) {
        rememberInfiniteTransition(label = "flame").animateFloat(
            0.9f, 1.12f, infiniteRepeatable(tween(900, easing = FastOutSlowInEasing), RepeatMode.Reverse), label = "flameScale",
        ).value
    } else 1f
    val fire = Nflix.Red
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp))
                .background(Brush.horizontalGradient(listOf(fire.copy(alpha = if (extra.streak.current > 0) 0.22f else 0.08f), Nflix.Surface)))
                .border(1.dp, fire.copy(alpha = if (extra.streak.current > 0) 0.45f else 0.15f), RoundedCornerShape(18.dp))
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                Icons.Rounded.LocalFireDepartment, null,
                tint = if (extra.streak.current > 0) fire else Nflix.Muted,
                modifier = Modifier.size(30.dp).graphicsLayer { scaleX = flame; scaleY = flame },
            )
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    "${extra.streak.current} ${if (extra.streak.current > 1) "jours" else "jour"}",
                    style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold,
                )
                Text(
                    if (extra.streak.current > 0) "Série en cours, continuez demain !" else "Regardez un titre pour lancer une série",
                    style = MaterialTheme.typography.labelSmall, color = Nflix.Muted,
                )
            }
            Text(
                "record ${extra.streak.best}",
                style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold, color = fire,
                modifier = Modifier.clip(CircleShape).background(fire.copy(alpha = 0.14f)).padding(horizontal = 10.dp, vertical = 4.dp),
            )
        }
        val season = extra.seasonal
        if (season.active && !season.name.isNullOrBlank()) {
            val icon = when (season.name.lowercase(Locale.FRANCE)) {
                "halloween" -> Icons.Rounded.NightsStay
                "noël", "noel" -> Icons.Rounded.AcUnit
                "été", "ete" -> Icons.Rounded.WbSunny
                else -> Icons.Rounded.Celebration
            }
            val tint = Nflix.Red
            val until = season.endsAt?.let { seasonEnd(it) }
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp))
                    .background(Brush.horizontalGradient(listOf(tint.copy(alpha = 0.30f), Nflix.RedDeep.copy(alpha = 0.25f), Nflix.Surface)))
                    .border(1.dp, tint.copy(alpha = 0.4f), RoundedCornerShape(18.dp))
                    .padding(horizontal = 14.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(icon, null, tint = tint, modifier = Modifier.size(28.dp))
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        "Saison ${season.name}${until?.let { " — jusqu'au $it" }.orEmpty()}",
                        style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold,
                    )
                    Text("Des succès saisonniers sont à débloquer en ce moment.", style = MaterialTheme.typography.labelSmall, color = Nflix.Text.copy(alpha = 0.75f))
                }
            }
        }
    }
}

/** EndsAt is the first instant after the event: show the previous day. */
private fun seasonEnd(value: String): String? = runCatching {
    OffsetDateTime.parse(value).minusDays(1).format(DateTimeFormatter.ofPattern("d MMMM", org.jellyfin.mobile.nflix.i18n.I18n.locale))
}.getOrNull()

@Composable
private fun NextBadgeCard(badge: AchievementBadge, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val color = rarityColor(badge.rarity)
    val percent = (badge.progress * 100).toInt()
    Column(
        modifier.fillMaxWidth().clip(Ds.CardShape).background(Ds.Card)
            .clickable(onClick = onClick).padding(14.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Medallion(badge, 44.dp)
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text(badge.title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text(badge.rarityLabel ?: rarityName(badge.rarity), style = MaterialTheme.typography.labelSmall, color = color, maxLines = 1)
            }
        }
        Spacer(Modifier.height(12.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            AchievementProgressBar(badge.progress, color, Modifier.weight(1f), height = 7.dp)
            Spacer(Modifier.width(8.dp))
            Text("$percent %", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold, color = color)
        }
        if (badge.targetValue > 0) {
            Spacer(Modifier.height(4.dp))
            Text(
                "${badge.currentValue} / ${badge.targetValue} · encore ${(badge.targetValue - badge.currentValue).coerceAtLeast(0)}",
                style = MaterialTheme.typography.labelSmall, color = Nflix.Muted, maxLines = 1,
            )
        }
    }
}

private fun shortDate(value: String): String? = runCatching {
    OffsetDateTime.parse(value).format(DateTimeFormatter.ofPattern("d MMM", org.jellyfin.mobile.nflix.i18n.I18n.locale))
}.getOrNull()

private val PartyColors = listOf(Color(0xFFE50914), Color.White, Color(0xFF8F050D), Color(0xFFFF5A62))

internal fun rarityColor(value: String): Color = when (value) {
    "Uncommon" -> Color(0xFFC9CBD3)
    "Rare" -> Color(0xFFE4E6EE)
    "Epic" -> Color(0xFFE50914)
    "Legendary" -> Color(0xFFFF3B43)
    "Mythic" -> Color(0xFFFF6B70)
    else -> Color(0xFF9A9AA2)
}

internal fun tierColor(value: String): Color = runCatching { Color(android.graphics.Color.parseColor(value)) }.getOrDefault(Nflix.Red)
internal fun achievementDate(value: String): String = runCatching { OffsetDateTime.parse(value).format(DateTimeFormatter.ofPattern("d MMMM yyyy", org.jellyfin.mobile.nflix.i18n.I18n.locale)) }.getOrDefault(value)
internal fun achievementError(error: Exception): String = when (error) {
    is AchievementPluginMissingException -> error.message.orEmpty()
    is NflixHttpException -> when (error.code) {
        401, 403 -> "Votre session ne permet pas d’accéder aux succès. Reconnectez-vous."
        400 -> "Ce badge ne peut pas être équipé. Vérifiez les règles et la limite de votre vitrine."
        429 -> "Trop de demandes. Patientez puis réessayez."
        else -> "Le serveur ne peut pas charger les succès. Réessayez."
    }
    else -> "Impossible de charger les succès. Vérifiez votre connexion puis réessayez."
}
internal fun rarityName(value: String): String = when (value) {
    "Common" -> "Commun"
    "Uncommon" -> "Peu commun"
    "Rare" -> "Rare"
    "Epic" -> "Épique"
    "Legendary" -> "Légendaire"
    "Mythic" -> "Mythique"
    else -> value
}
internal fun categoryName(value: String): String = when (value) {
    "Getting Started" -> "Premiers pas"
    "Afternoon Watching" -> "Visionnage l’après-midi"
    "Morning Watching" -> "Visionnage le matin"
    "Night Watching" -> "Visionnage nocturne"
    "Weekend Watching" -> "Visionnage le week-end"
    "Best Streaks" -> "Records de régularité"
    "Binge" -> "Marathons"
    "Combos" -> "Combinaisons"
    "Decades" -> "Décennies"
    "Discography" -> "Discographie"
    "Endurance" -> "Endurance"
    "Episode Marathons" -> "Marathons d’épisodes"
    "Film Marathons" -> "Marathons de films"
    "Eras" -> "Époques"
    "Exploration" -> "Exploration"
    "Games" -> "Jeux"
    "Genre Specialist" -> "Spécialiste de genre"
    "Genres" -> "Genres"
    "Hidden" -> "Secrets"
    "Holidays" -> "Fêtes"
    "Languages" -> "Langues"
    "Library Completion" -> "Bibliothèque complétée"
    "Loyalty" -> "Fidélité"
    "Meta" -> "Collection de succès"
    "People" -> "Personnalités"
    "Pilot vs Completer" -> "Du pilote au final"
    "Prestige" -> "Prestige"
    "Prime Time" -> "Première partie de soirée"
    "Rewatch" -> "Revoir ses favoris"
    "Runtime" -> "Durée"
    "Score Economy" -> "Points"
    "Studio Specialist" -> "Spécialiste de studio"
    "Total Time" -> "Temps total"
    "Weekdays" -> "Jours de semaine"
    "World" -> "Cinéma du monde"
    "Challenge" -> "Défis"
    "Custom" -> "Personnalisés"
    "General" -> "Général"
    "Movies", "Movie" -> "Films"
    "Series", "TV", "Episodes" -> "Séries"
    "Music" -> "Musique"
    "Books", "Reading" -> "Lecture"
    "Streak", "Streaks" -> "Régularité"
    "Time", "WatchTime" -> "Temps de visionnage"
    "Social" -> "Communauté"
    "Special" -> "Spécial"
    else -> value
}
internal fun achievementIcon(value: String?): ImageVector = badgeIconFor(value)


/** Runs a hub action; cancellation propagates, any other failure becomes a refused result. */
internal suspend fun safeAction(block: suspend () -> org.jellyfin.mobile.nflix.data.ActionResult): org.jellyfin.mobile.nflix.data.ActionResult = try {
    block()
} catch (cancelled: kotlinx.coroutines.CancellationException) {
    throw cancelled
} catch (error: Exception) {
    org.jellyfin.mobile.nflix.data.ActionResult(false, achievementError(error))
}

/** Tabs of the Succès screen (Achievements 3.3). */
internal enum class SuccessTab(val label: String) {
    Overview("Aperçu"), Badges("Badges"), Challenges("Défis"), Ranking("Classement"), Social("Social"), Shop("Boutique"), Stats("Stats"),
}

/**
 * The member's card: equipped shop cosmetics (animated), level ring and XP, then tier, badges,
 * streak and credits. Server values only; a missing one is not shown.
 */
@Composable
internal fun PlayerCard(
    data: AchievementProfile?,
    extra: NflixAchievements?,
    cosmetics: org.jellyfin.mobile.nflix.data.Cosmetics?,
    catalog: Map<String, org.jellyfin.mobile.nflix.data.ShopItem>,
    name: String,
    userId: String?,
    onShare: (() -> Unit)?,
    onCustomize: (() -> Unit)?,
) {
    val level = extra?.level
    val set = org.jellyfin.mobile.nflix.data.CosmeticSet.from(cosmetics?.equipped.orEmpty())
    val ring = rememberAchievementProgress(level?.progress ?: 0f, delayMs = 250, durationMs = 1200)
    Column(Modifier.padding(horizontal = 16.dp, vertical = 6.dp).fillMaxWidth().clip(Ds.CardShape).background(Ds.Card).padding(10.dp)) {
        CosmeticProfileCard(
            name = name,
            subtitle = level?.let { "Niveau ${it.level} · ${it.title}" } ?: data?.rank?.tier?.frenchName,
            set = set,
            catalog = catalog,
            height = 176.dp,
            picture = {
                Box(Modifier.matchParentSize().background(Nflix.Red), contentAlignment = Alignment.Center) {
                    Text(name.trim().take(1).uppercase(), fontSize = 32.sp, fontWeight = FontWeight.Black, color = Color.White)
                }
                org.jellyfin.mobile.nflix.ui.ProfilePicture(userId, null, Modifier.matchParentSize())
                if (level != null) {
                    Canvas(Modifier.matchParentSize().padding(2.dp)) {
                        drawArc(Color.Black.copy(alpha = 0.55f), 0f, 360f, false, style = Stroke(4.dp.toPx()))
                        drawArc(Color.White, -90f, 360f * ring.value, false, style = Stroke(4.dp.toPx(), cap = StrokeCap.Round))
                    }
                }
            },
        ) {
            if (level != null) {
                Spacer(Modifier.height(6.dp))
                Box(Modifier.fillMaxWidth().height(7.dp).clip(CircleShape).background(Color.White.copy(alpha = 0.18f))) {
                    Box(Modifier.fillMaxWidth(ring.value).height(7.dp).clip(CircleShape).background(Color.White))
                }
                Text(
                    "${level.xpIntoLevel} / ${level.xpForNextLevel} XP",
                    color = Color.White.copy(alpha = 0.85f), fontSize = 11.sp, fontWeight = FontWeight.SemiBold,
                )
            }
        }
        val total = extra?.total?.takeIf { it > 0 } ?: data?.summary?.total ?: 0
        val unlocked = if ((extra?.total ?: 0) > 0) extra!!.unlocked else data?.summary?.unlocked ?: 0
        val tier = extra?.tierLabel ?: data?.rank?.tier?.frenchName
        Row(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            if (tier != null) HeaderStat(tier, data?.rank?.score?.let { "$it pts" } ?: "rang", Modifier.weight(1f))
            if (data != null || extra != null) HeaderStat("$unlocked/$total", "badges", Modifier.weight(1f))
            (extra?.streak?.current ?: data?.summary?.currentWatchStreak)?.let { HeaderStat("$it j", "série", Modifier.weight(1f)) }
            cosmetics?.let { HeaderStat("${it.scoreBank}", "crédits", Modifier.weight(1f), onClick = onCustomize) }
        }
        if (onCustomize != null || onShare != null) {
            Row(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (onCustomize != null) PillButton("Personnaliser", onCustomize, Modifier.weight(1f), Icons.Rounded.Palette, PillStyle.Tonal)
                if (onShare != null) PillButton("Partager", onShare, Modifier.weight(1f), Icons.Rounded.Share, PillStyle.Tonal)
            }
        }
    }
}

@Composable
private fun HeaderStat(value: String, caption: String, modifier: Modifier = Modifier, onClick: (() -> Unit)? = null) {
    Column(
        modifier.clip(RoundedCornerShape(12.dp)).background(Color.White.copy(alpha = 0.07f))
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier).padding(vertical = 9.dp, horizontal = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(value, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Black, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(caption, style = MaterialTheme.typography.labelSmall, color = Nflix.Muted, maxLines = 1)
    }
}

@Composable
private fun ErrorCard(message: String, loading: Boolean, onRetry: () -> Unit) {
    Surface(color = Nflix.Surface, shape = RoundedCornerShape(16.dp), modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
        Column(Modifier.fillMaxWidth().padding(16.dp)) {
            Text(message)
            androidx.compose.material3.TextButton(onClick = onRetry, enabled = !loading) { Text("Réessayer", color = Nflix.Red) }
        }
    }
}
