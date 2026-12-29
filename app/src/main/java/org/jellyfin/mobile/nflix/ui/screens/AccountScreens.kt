package org.jellyfin.mobile.nflix.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.rounded.Logout
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.AdminPanelSettings
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.Campaign
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.EmojiEvents
import androidx.compose.material.icons.rounded.Groups
import androidx.compose.material.icons.rounded.Inbox
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.Map
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.Report
import androidx.compose.material.icons.rounded.School
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.SyncAlt
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material.icons.rounded.Tv
import androidx.compose.material.icons.rounded.WorkspacePremium
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.jellyfin.mobile.BuildConfig
import org.jellyfin.mobile.nflix.MiraProfile
import org.jellyfin.mobile.nflix.data.Item
import org.jellyfin.mobile.nflix.data.NoticeFormat
import org.jellyfin.mobile.nflix.data.PatreonRepository
import org.jellyfin.mobile.nflix.data.PatreonState
import org.jellyfin.mobile.nflix.data.StreamLimit
import org.jellyfin.mobile.nflix.data.StreamLimits
import org.jellyfin.mobile.nflix.data.StreamScreen
import org.jellyfin.mobile.nflix.family.FamilyBadges
import org.jellyfin.mobile.nflix.i18n.I18n
import org.jellyfin.mobile.nflix.i18n.Text
import org.jellyfin.mobile.nflix.ui.ContentBottomPadding
import org.jellyfin.mobile.nflix.ui.LocalDeps
import org.jellyfin.mobile.nflix.ui.LocalNavigator
import org.jellyfin.mobile.nflix.ui.Nflix
import org.jellyfin.mobile.nflix.ui.PosterCard
import org.jellyfin.mobile.nflix.ui.ProfilePicture
import org.jellyfin.mobile.nflix.ui.Route
import org.jellyfin.mobile.nflix.ui.Toasts
import org.jellyfin.mobile.nflix.ui.ToastKind
import org.jellyfin.mobile.nflix.ui.design.Ds
import org.jellyfin.mobile.nflix.ui.design.GroupCard
import org.jellyfin.mobile.nflix.ui.design.GroupDivider
import org.jellyfin.mobile.nflix.ui.design.GroupRow
import org.jellyfin.mobile.nflix.ui.design.NflixCard
import org.jellyfin.mobile.nflix.ui.design.PageHeader
import org.jellyfin.mobile.nflix.ui.design.PillButton
import org.jellyfin.mobile.nflix.ui.design.PillStyle
import org.jellyfin.mobile.nflix.ui.design.RoundIconButton
import org.jellyfin.mobile.nflix.ui.design.SectionTitle
import org.jellyfin.mobile.nflix.ui.design.posterGridSection
import org.jellyfin.mobile.nflix.ui.design.redGlow
import org.jellyfin.mobile.nflix.ui.design.rememberSectionExpansion
import org.jellyfin.mobile.nflix.ui.rememberLoad
import org.jellyfin.mobile.nflix.ui.value

private const val MIRA_PACKAGE = "fr.miracloud.connect"

/** One row of a grouped card. */
internal class AccountRow(
    val icon: ImageVector,
    val title: String,
    val subtitle: String? = null,
    val badge: Int = 0,
    val external: Boolean = false,
    val onClick: () -> Unit,
)

/** What the server said about the screens of the account; [refresh] reads it again. */
private class Screens(val limit: StreamLimit?, val refresh: () -> Unit)

@Composable
private fun rememberScreens(pollMs: Long? = null): Screens {
    val deps = LocalDeps.current
    var limit by remember(deps.api) { mutableStateOf<StreamLimit?>(null) }
    var tick by remember { mutableIntStateOf(0) }
    LaunchedEffect(deps.api, tick) {
        while (true) {
            runCatching { StreamLimits.current(deps.api) }.onSuccess { limit = it }
            delay(pollMs ?: break)
        }
    }
    return Screens(limit) { tick++ }
}

/** Server plan name first, Mira groups otherwise; null when neither says anything. */
internal fun planName(limit: StreamLimit?, groups: Set<String>): String? =
    limit?.planLabel?.takeIf { it.isNotBlank() } ?: MiraPlan.fromGroups(groups).label.takeIf { it.isNotBlank() }

internal fun screensText(limit: StreamLimit): String = when {
    limit.limit <= 0 -> "${limit.used} en cours · écrans illimités"
    else -> "${limit.used} sur ${limit.limit} écrans utilisés"
}

@Composable
private fun miraInstalled(): Boolean {
    val context = LocalContext.current
    return remember { runCatching { context.packageManager.getPackageInfo(MIRA_PACKAGE, 0) }.isSuccess }
}

@Composable
private fun openMiraConnect(): () -> Unit {
    val context = LocalContext.current
    return { context.packageManager.getLaunchIntentForPackage(MIRA_PACKAGE)?.let { context.startActivity(it) } }
}

@Composable
private fun accountName(): String {
    val deps = LocalDeps.current
    val me = rememberLoad("me") { deps.jellyfin.me() }.value
    return deps.session.miraName?.takeIf { it.isNotBlank() } ?: me?.name ?: deps.session.userName.orEmpty()
}

@Composable
private fun AccountAvatar(name: String, size: Dp) {
    val deps = LocalDeps.current
    val userId = deps.session.userId
    ProfileFrame(userId, size) {
        Box(Modifier.size(size).clip(CircleShape).background(Ds.Chip), contentAlignment = Alignment.Center) {
            ProfilePicture(userId, MiraProfile.safeAvatar(deps.session.miraAvatar), Modifier.size(size).clip(CircleShape)) {
                Text(MiraProfile.initials(name), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Black)
            }
        }
    }
}

@Composable
private fun PlanBadge(label: String) {
    Text(
        label, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.ExtraBold, color = Color.White,
        modifier = Modifier.clip(CircleShape).background(Ds.redBrush).padding(horizontal = 10.dp, vertical = 3.dp),
    )
}

/** One segment per allowed screen; nothing for unlimited or very large plans. */
@Composable
private fun ScreensBar(limit: StreamLimit) {
    if (limit.limit !in 1..8) return
    Row(Modifier.fillMaxWidth().padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
        repeat(limit.limit) { index ->
            Box(Modifier.weight(1f).height(6.dp).clip(CircleShape).background(if (index < limit.used) Nflix.Red else Ds.Chip))
        }
    }
}

@Composable
internal fun RowsCard(rows: List<AccountRow>) {
    if (rows.isEmpty()) return
    GroupCard {
        rows.forEachIndexed { index, row ->
            if (index > 0) GroupDivider()
            GroupRow(
                row.icon, row.title, subtitle = row.subtitle, onClick = row.onClick,
                trailing = when {
                    row.badge > 0 -> { { PlanBadge(row.badge.toString()) } }
                    row.external -> { { Icon(Icons.AutoMirrored.Rounded.OpenInNew, null, tint = Ds.Secondary, modifier = Modifier.size(18.dp)) } }
                    else -> null
                },
            )
        }
    }
}

private fun LazyListScope.rows(title: String, rows: List<AccountRow>) {
    if (rows.isEmpty()) return
    item(key = "title-$title") { SectionTitle(title) }
    item(key = "rows-$title") { RowsCard(rows) }
}

@Composable
private fun AccountPage(content: LazyListScope.() -> Unit) {
    Box(Modifier.fillMaxSize().redGlow()) {
        LazyColumn(Modifier.fillMaxSize().statusBarsPadding(), contentPadding = PaddingValues(bottom = ContentBottomPadding), content = content)
    }
}

/** « Mon Nflix »: the bar page of the account. */
@Composable
fun ProfileScreen() {
    val deps = LocalDeps.current
    val navigator = LocalNavigator.current
    val scope = rememberCoroutineScope()
    // Shown only to Jellyfin administrators; the server checks the right again on every admin call.
    val isAdmin = rememberLoad("is-admin") { deps.admin.isAdmin(it) }.value == true
    val notices by deps.plugins.notices.collectAsState()
    val readIds by deps.plugins.read.collectAsState()
    val dismissed by deps.plugins.dismissed.collectAsState()
    val unread = NoticeFormat.unread(notices, readIds, dismissed)
    val screens = rememberScreens()
    val userData by deps.jellyfin.userDataChanges.collectAsState()
    val myList = rememberLoad("my-list", deps.session.userId) { deps.jellyfin.myList(limit = 30, force = it) }.value.orEmpty()
        .filter { (userData[it.id] ?: it.userData)?.inMyList != false }
    val expansion = rememberSectionExpansion()
    val name = accountName()
    val viaMira = deps.session.lastMethod == "mira"
    val plan = planName(screens.limit, deps.session.miraGroups)
    val miraInstalled = miraInstalled()
    val openMira = openMiraConnect()
    val serverHost = remember { BuildConfig.NFLIX_SERVER_URL.substringAfter("://").substringBefore('/').ifBlank { "Nflix" } }

    val space = buildList {
        val waiting = listOfNotNull(
            FamilyBadges.unread.takeIf { it > 0 }?.let { "$it message(s) non lu(s)" },
            FamilyBadges.pending.takeIf { it > 0 }?.let { "$it demande(s) en attente" },
        ).joinToString(" · ")
        add(AccountRow(Icons.Rounded.Groups, "Famille et profils", waiting.ifEmpty { "Profils, demandes, amis et messages" }, FamilyBadges.total) { navigator.open(Route.Family) })
        add(AccountRow(Icons.Rounded.SyncAlt, "Comptes et playlists", "Importer vos playlists musicales") { navigator.open(Route.SyncAccounts) })
        add(AccountRow(Icons.Rounded.CalendarMonth, "Calendrier des sorties", "Épisodes et films à venir") { navigator.open(Route.Releases) })
        add(AccountRow(Icons.Rounded.AutoAwesome, "Bilan de l'année", "Votre année Nflix") { navigator.open(Route.Wrapped) })
        add(AccountRow(Icons.Rounded.Map, "Plan d'évolution", "Les prochaines nouveautés de Nflix, phase par phase") { navigator.open(Route.Roadmap) })
    }
    val news = listOf(
        AccountRow(Icons.Rounded.Campaign, "Annonces", "Les nouvelles de Nflix", unread) { navigator.open(Route.Notices) },
        AccountRow(Icons.Rounded.Report, "Mes signalements", "Problèmes et idées envoyés à Mira") { navigator.open(Route.Support) },
        AccountRow(Icons.Rounded.NotificationsActive, "Notifications", "Demandes, séries suivies, succès") { navigator.open(Route.AlertSettings) },
    )
    val app = buildList {
        add(AccountRow(Icons.Rounded.Settings, "Réglages", "Lecteur, musique, téléchargements, application") { navigator.open(Route.Settings) })
        add(AccountRow(Icons.Rounded.Tv, "Connecter une TV", "Rechercher les TV Nflix sur votre Wi-Fi, ou saisir leur code") { org.jellyfin.mobile.nflix.tv.TvLink.openDiscovery() })
        if (BuildConfig.STORE_UPDATES) add(AccountRow(Icons.Rounded.SystemUpdate, "Mises à jour", "Version ${BuildConfig.VERSION_NAME}") { scope.launch { deps.updater.check(force = true) } })
        if (miraInstalled) add(AccountRow(Icons.Rounded.Key, "Mira Connect", "Gérer votre compte Mira", external = true, onClick = openMira))
        add(AccountRow(Icons.Rounded.Language, "Version web", "Administration et pages des plugins", external = true) { deps.onOpenWeb() })
        add(AccountRow(Icons.Rounded.School, "Didacticiel", "Revoir la présentation de Nflix") { org.jellyfin.mobile.nflix.ui.tutorial.Tutorial.open() })
        if (isAdmin) add(AccountRow(Icons.Rounded.AdminPanelSettings, "Administration", "Distributeurs, demandes à valider, activité, bibliothèques") { navigator.open(Route.Admin) })
    }
    val shortcuts = listOf(
        AccountRow(Icons.Rounded.EmojiEvents, "Succès") { navigator.open(Route.Badges) },
        AccountRow(Icons.Rounded.Download, "Hors ligne") { deps.openDownloads() },
        AccountRow(Icons.Rounded.Inbox, "Demandes") { navigator.open(Route.HorusRequests) },
    )

    AccountPage {
        item(key = "header") {
            PageHeader("Mon Nflix") {
                RoundIconButton(Icons.Rounded.Notifications, "Annonces", { navigator.open(Route.Notices) }, badge = unread > 0)
                RoundIconButton(Icons.Rounded.Settings, "Réglages", { navigator.open(Route.Settings) })
            }
        }
        if (deps.switcher.isSwitched) item(key = "switch-back") { SwitchBackBanner() }
        item(key = "account") {
            NflixCard(Modifier.padding(horizontal = Ds.Gutter, vertical = 6.dp).fillMaxWidth(), onClick = { navigator.open(Route.MiraAccount) }) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                    AccountAvatar(name, 60.dp)
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(name, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Black, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        ProfileTitleLine(deps.session.userId)
                        ShowcaseMedals(deps.session.userId)
                        val line = listOfNotNull(deps.session.miraEmail?.takeIf { it.isNotBlank() }, if (viaMira) "Mira Connect" else null).joinToString(" · ")
                        if (line.isNotEmpty()) Text(line, style = MaterialTheme.typography.bodySmall, color = Ds.Secondary, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        if (plan != null) PlanBadge(plan)
                    }
                    Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null, tint = Ds.Secondary)
                }
            }
        }
        if (plan != null || screens.limit != null) item(key = "subscription") {
            NflixCard(Modifier.padding(horizontal = Ds.Gutter, vertical = 6.dp).fillMaxWidth(), onClick = { navigator.open(Route.Subscription) }) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(plan?.let { "Mon abonnement $it" } ?: "Mon abonnement", style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                    Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null, tint = Ds.Secondary)
                }
                screens.limit?.let {
                    Text(screensText(it), style = MaterialTheme.typography.bodySmall, color = Ds.Secondary)
                    ScreensBar(it)
                }
            }
        }
        item(key = "shortcuts") {
            Row(Modifier.fillMaxWidth().padding(horizontal = Ds.Gutter, vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(Ds.GridGap)) {
                shortcuts.forEach { entry ->
                    NflixCard(Modifier.weight(1f), onClick = entry.onClick, padding = PaddingValues(vertical = 14.dp, horizontal = 4.dp)) {
                        Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(7.dp)) {
                            Icon(entry.icon, null, tint = Color.White, modifier = Modifier.size(24.dp))
                            Text(entry.title, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
            }
        }
        posterGridSection("mylist", "Ma liste", myList, Item::id, expansion, onOpenAll = { navigator.open(Route.Browse(MY_LIST, "Ma liste", "Movie,Series")) }) { item, _ ->
            val merged = userData[item.id]?.let { item.copy(userData = it) } ?: item
            val origin = "profile/${item.id}"
            PosterCard(item = merged, imageUrl = deps.jellyfin.primary(merged, 300), origin = origin, onClick = { navigator.open(Route.Item(merged.id, origin)) }, modifier = Modifier.fillMaxWidth(), width = Dp.Unspecified)
        }
        rows("Mon espace", space)
        rows("Actualités", news)
        rows("Application", app)
        item(key = "sign-out") {
            PillButton("Se déconnecter", { deps.onSignOut() }, Modifier.fillMaxWidth().padding(horizontal = Ds.Gutter).padding(top = 20.dp), icon = Icons.AutoMirrored.Rounded.Logout, style = PillStyle.Tonal)
        }
        item(key = "footer") {
            Text(
                "Nflix ${BuildConfig.VERSION_NAME} · $serverHost · ${if (viaMira) "Mira Connect" else "identifiants"}",
                style = MaterialTheme.typography.labelSmall, color = Ds.Secondary, textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth().padding(vertical = 12.dp),
            )
        }
    }
}

/** « Mon compte Mira » : who is signed in, and where to manage the account. */
@Composable
fun MiraAccountScreen() {
    val deps = LocalDeps.current
    val navigator = LocalNavigator.current
    val screens = rememberScreens()
    val name = accountName()
    val viaMira = deps.session.lastMethod == "mira"
    val plan = planName(screens.limit, deps.session.miraGroups)
    val installed = miraInstalled()
    val openMira = openMiraConnect()
    val links = buildList {
        add(AccountRow(Icons.Rounded.WorkspacePremium, "Mon abonnement", "Formule, écrans, Patreon") { navigator.open(Route.Subscription) })
        if (installed) {
            add(AccountRow(Icons.Rounded.Key, "Modifier le compte", "Nom, photo et mot de passe dans Mira Connect", external = true, onClick = openMira))
            add(AccountRow(Icons.Rounded.Security, "Sécurité", "Double authentification et appareils", external = true, onClick = openMira))
        }
    }
    AccountPage {
        item { PageHeader(if (viaMira) "Mon compte Mira" else "Mon compte", onBack = { navigator.back() }) }
        item {
            Column(Modifier.fillMaxWidth().padding(Ds.Gutter), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                AccountAvatar(name, 92.dp)
                Text(name, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Black, textAlign = TextAlign.Center)
                deps.session.miraEmail?.takeIf { it.isNotBlank() }?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = Ds.Secondary) }
                Text(if (viaMira) "Connecté avec Mira Connect" else "Connecté avec vos identifiants", style = MaterialTheme.typography.bodySmall, color = Ds.Secondary)
                if (plan != null) PlanBadge(plan)
            }
        }
        item { RowsCard(links) }
    }
}

private fun openLink(context: android.content.Context, url: String) {
    runCatching { context.startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse(url))) }
}

internal fun patreonStatusText(state: PatreonState): String = when {
    !state.linked -> "Aucun compte Patreon lié"
    state.status == "active_patron" -> "Abonnement actif"
    state.status == "declined_patron" -> "Paiement refusé"
    state.status == "former_patron" -> "Abonnement terminé"
    else -> "Compte Patreon lié"
}

/** « Mon abonnement » : plan, screens in use (with stop) and Patreon. */
@Composable
fun SubscriptionScreen() {
    val deps = LocalDeps.current
    val navigator = LocalNavigator.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val screens = rememberScreens(pollMs = 10_000)
    val patreon = rememberLoad("patreon", deps.session.userId) {
        if (deps.session.lastMethod == "mira") PatreonRepository(deps.api, context.applicationContext).me() else null
    }.value
    val plan = planName(screens.limit, deps.session.miraGroups)
    var stopping by remember { mutableStateOf<String?>(null) }
    val date = remember { DateTimeFormatter.ofPattern("d MMMM yyyy", I18n.locale) }

    fun stop(screen: StreamScreen) {
        val id = screen.sessionId ?: return
        stopping = id
        scope.launch {
            runCatching { StreamLimits.stop(deps.api, id) }
                .onSuccess { Toasts.show("Lecture arrêtée.", ToastKind.Success) }
                .onFailure { Toasts.show("Impossible d'arrêter cette lecture.", ToastKind.Warning) }
            stopping = null
            screens.refresh()
        }
    }

    AccountPage {
        item { PageHeader("Mon abonnement", onBack = { navigator.back() }) }
        if (plan != null) item {
            NflixCard(Modifier.padding(horizontal = Ds.Gutter, vertical = 6.dp).fillMaxWidth()) {
                PlanBadge(plan)
                Text("Formule $plan", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Black, modifier = Modifier.padding(top = 8.dp))
                patreon?.paidUntil?.let {
                    Text("Payé jusqu'au ${date.format(Instant.ofEpochSecond(it).atZone(ZoneId.systemDefault()))}", style = MaterialTheme.typography.bodySmall, color = Ds.Secondary)
                }
            }
        }
        screens.limit?.let { limit ->
            item {
                NflixCard(Modifier.padding(horizontal = Ds.Gutter, vertical = 6.dp).fillMaxWidth()) {
                    Text("Écrans Nflix", style = MaterialTheme.typography.titleSmall)
                    Text(screensText(limit), style = MaterialTheme.typography.bodySmall, color = Ds.Secondary)
                    ScreensBar(limit)
                }
            }
            if (limit.screens.isNotEmpty()) {
                item { SectionTitle("En ce moment") }
                item {
                    GroupCard {
                        limit.screens.forEachIndexed { index, screen ->
                            if (index > 0) GroupDivider()
                            GroupRow(
                                Icons.Rounded.Tv, screen.device, subtitle = screen.detail, subtitleLines = 3,
                                trailing = {
                                    when {
                                        screen.current -> Text("Cet appareil", style = MaterialTheme.typography.labelSmall, color = Ds.Secondary)
                                        screen.canStop -> PillButton("Arrêter", { stop(screen) }, style = PillStyle.Tonal, enabled = stopping != screen.sessionId)
                                    }
                                },
                            )
                        }
                    }
                }
            }
        }
        item { SectionTitle("Patreon") }
        item {
            RowsCard(
                listOf(
                    AccountRow(Icons.Rounded.WorkspacePremium, "Gérer sur Patreon", "Changer ou arrêter la formule", external = true) {
                        openLink(context, patreon?.manageUrl ?: PatreonState.MANAGE_URL)
                    },
                ),
            )
        }
        patreon?.let { state ->
            item {
                GroupCard(Modifier.padding(top = 10.dp)) {
                    GroupRow(Icons.Rounded.Key, patreonStatusText(state))
                }
            }
        }
    }
}
