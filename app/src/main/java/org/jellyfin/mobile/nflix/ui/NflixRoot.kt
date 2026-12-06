package org.jellyfin.mobile.nflix.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionLayout
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoStories
import androidx.compose.material.icons.rounded.Campaign
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.TravelExplore
import androidx.compose.material.icons.rounded.VideoLibrary
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.jellyfin.mobile.nflix.MiraAccountBridge
import org.jellyfin.mobile.nflix.MiraProfile
import org.jellyfin.mobile.nflix.family.MiraAvatars
import org.jellyfin.mobile.nflix.ui.screens.AchievementsScreen
import org.jellyfin.mobile.nflix.ui.screens.AlbumScreen
import org.jellyfin.mobile.nflix.ui.screens.ArtistScreen
import org.jellyfin.mobile.nflix.ui.screens.BooksScreen
import org.jellyfin.mobile.nflix.ui.screens.BrowseScreen
import org.jellyfin.mobile.nflix.ui.screens.DetailScreen
import org.jellyfin.mobile.nflix.ui.screens.HomeScreen
import org.jellyfin.mobile.nflix.ui.screens.HorusDetailScreen
import org.jellyfin.mobile.nflix.ui.screens.HorusRequestsScreen
import org.jellyfin.mobile.nflix.ui.screens.HorusScreen
import org.jellyfin.mobile.nflix.ui.screens.LibraryScreen
import org.jellyfin.mobile.nflix.ui.screens.MusicScreen
import org.jellyfin.mobile.nflix.ui.screens.MusicStatsScreen
import org.jellyfin.mobile.nflix.ui.screens.NoticeDetailScreen
import org.jellyfin.mobile.nflix.ui.screens.NoticesScreen
import org.jellyfin.mobile.nflix.ui.screens.NowPlayingScreen
import org.jellyfin.mobile.nflix.ui.screens.PersonScreen
import org.jellyfin.mobile.nflix.ui.screens.PlaylistScreen
import org.jellyfin.mobile.nflix.ui.screens.ProfileScreen
import org.jellyfin.mobile.nflix.ui.screens.ReaderScreen
import org.jellyfin.mobile.nflix.ui.screens.SearchScreen
import org.jellyfin.mobile.nflix.ui.tutorial.Tutorial
import org.jellyfin.mobile.nflix.ui.tutorial.TutorialHost
import androidx.compose.ui.semantics.clearAndSetSemantics

private data class TabSpec(val tab: Route.Tab, val label: String, val icon: ImageVector)

private val tabs = listOf(
    TabSpec(Route.Home, "Accueil", Icons.Rounded.Home),
    TabSpec(Route.Library, "Vidéos", Icons.Rounded.VideoLibrary),
    TabSpec(Route.Music, "Musique", Icons.Rounded.LibraryMusic),
    TabSpec(Route.Books, "Livres", Icons.Rounded.AutoStories),
    TabSpec(Route.Horus, "Horus", Icons.Rounded.TravelExplore),
)

internal object FamilyPickerRequest {
    var pending by mutableStateOf(false)
    var attempts by androidx.compose.runtime.mutableIntStateOf(0)
}

internal fun requestFamilyPicker() {
    FamilyPickerRequest.pending = true
    FamilyPickerRequest.attempts++
}

/** Root of the native Nflix app. */
@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
fun NflixRoot(deps: AppDeps, navigator: Navigator, backEnabled: Boolean = true) {
    val castRemoteOpen = remember { mutableStateOf(false) }
    val holder = rememberSaveableStateHolder()
    val context = androidx.compose.ui.platform.LocalContext.current.applicationContext
    val music by deps.music.state.collectAsState()
    remember { NflixSeason.init(context) }
    LaunchedEffect(Unit) {
        // Festive themes switch on and off with the date, even if the app stays open overnight.
        while (true) {
            delay(15 * 60_000L)
            NflixSeason.refreshDate()
        }
    }
    LaunchedEffect(Unit) {
        deps.music.connect()
        deps.plugins.refreshConfigs()
    }
    // Mira Connect pictures of every account (the Nflix Auth plugin keeps them): shown on every avatar.
    // Keyed on the account, so a profile switch reloads the map and its own picture.
    LaunchedEffect(deps.session.userId) {
        MiraAvatars.remember(deps.session.userId, deps.session.miraAvatar)
        MiraAvatars.load(deps.api, force = true)
    }
    LaunchedEffect(Unit) {
        // Secondary startup work waits for the first frame plus a beat, so it never competes with the home load.
        androidx.compose.runtime.withFrameNanos { }
        delay(1_500)
        deps.plugins.refreshNotices()
        // If the app crashed since the last start, send the stored trace to the server log.
        runCatching { org.jellyfin.mobile.nflix.CrashLog.upload(deps.api) }
        if (deps.session.lastMethod == "mira" && deps.session.miraAvatar.isNullOrBlank()) {
            val account = withContext(Dispatchers.IO) { MiraAccountBridge(context).account() }
            account?.let { miraAccount ->
                MiraProfile.fromAcceptedToken(miraAccount.idToken)?.let { claims ->
                    deps.session.setMiraProfile(
                        claims.copy(
                            name = miraAccount.name.takeIf(String::isNotBlank) ?: claims.name,
                            email = miraAccount.email.takeIf(String::isNotBlank) ?: claims.email,
                            avatar = MiraProfile.safeAvatar(miraAccount.avatar) ?: claims.avatar,
                            groups = miraAccount.groups.toSet().ifEmpty { claims.groups },
                        ),
                    )
                }
            }
        }
    }

    // « Regarder » from a notification: plays through the normal path (kid rules, resume, queue).
    val pendingPlay by org.jellyfin.mobile.nflix.alerts.PendingPlay.request.collectAsState()
    val playScope = rememberCoroutineScope()
    LaunchedEffect(pendingPlay) {
        val id = org.jellyfin.mobile.nflix.alerts.PendingPlay.take() ?: return@LaunchedEffect
        runCatching { deps.jellyfin.item(id) }.getOrNull()?.let { item ->
            if (item.isPlayableVideo) deps.play(playScope, item, navigator = navigator)
        }
    }
    CompositionLocalProvider(LocalDeps provides deps, LocalNavigator provides navigator) {
        BackHandler(enabled = backEnabled && (navigator.stack.size > 1 || navigator.current != Route.Home)) { navigator.back() }
        Box(Modifier.fillMaxSize().background(Nflix.Night).seasonBackdrop()) {
            // While the tutorial covers the app, screen readers only see the tutorial.
            val hiddenUnderTutorial = if (Tutorial.covering) Modifier.clearAndSetSemantics { } else Modifier
            SharedTransitionLayout(Modifier.fillMaxSize().then(hiddenUnderTutorial)) {
                AnimatedContent(
                    targetState = navigator.current,
                    transitionSpec = {
                        val tabSwitch = initialState.isTab && targetState.isTab
                        when {
                            tabSwitch -> fadeIn(tween(240, delayMillis = 60)) togetherWith fadeOut(tween(160))
                            targetState == Route.NowPlaying ->
                                slideInVertically(tween(420, easing = FastOutSlowInEasing)) { it } + fadeIn() togetherWith fadeOut(tween(300))
                            initialState == Route.NowPlaying ->
                                fadeIn(tween(250)) togetherWith slideOutVertically(tween(360, easing = FastOutSlowInEasing)) { it } + fadeOut()
                            navigator.forward ->
                                (slideInHorizontally(tween(380, easing = FastOutSlowInEasing)) { it / 5 } + fadeIn(tween(300))) togetherWith
                                    (slideOutHorizontally(tween(380, easing = FastOutSlowInEasing)) { -it / 10 } + fadeOut(tween(260)))
                            else ->
                                (slideInHorizontally(tween(380, easing = FastOutSlowInEasing)) { -it / 10 } + fadeIn(tween(300))) togetherWith
                                    (slideOutHorizontally(tween(380, easing = FastOutSlowInEasing)) { it / 5 } + fadeOut(tween(260)))
                        }
                    },
                    label = "nflix-nav",
                ) { route ->
                    CompositionLocalProvider(LocalSharedScope provides this@SharedTransitionLayout, LocalScreenScope provides this) {
                        holder.SaveableStateProvider(route.key) {
                            Screen(route)
                        }
                    }
                }
            }

            val showChrome = navigator.current != Route.NowPlaying && navigator.current !is Route.Reader && navigator.current !is Route.FamilyChat
            // Season ambient layer over every screen (draws only, never takes touches).
            if (navigator.current !is Route.Reader && navigator.current != Route.NowPlaying) SeasonAmbience(Modifier.fillMaxSize(), strength = 0.6f, topGlow = false)
            Column(Modifier.align(Alignment.BottomCenter).fillMaxWidth().then(hiddenUnderTutorial)) {
                CastRemoteBar(deps.cast, onExpand = { castRemoteOpen.value = true })
                AnimatedVisibility(
                    visible = showChrome && music.current != null,
                    enter = slideInVertically { it } + fadeIn(),
                    exit = slideOutVertically { it } + fadeOut(),
                ) {
                    MiniPlayer(onOpen = { navigator.open(Route.NowPlaying) })
                }
                AnimatedVisibility(
                    visible = showChrome,
                    enter = slideInVertically { it },
                    exit = slideOutVertically { it },
                ) {
                    BottomBar(navigator)
                }
            }
            // Announcement popups wait until the tutorial is closed.
            if (!Tutorial.covering) NoticePopup()
            ItemMenuHost()
            org.jellyfin.mobile.nflix.ui.screens.ItemPreviewSheetHost()
            // Nflix Android TV sign-in: TV found on the Wi-Fi, scanned QR code or typed code
            org.jellyfin.mobile.nflix.tv.TvLinkHost()
            ToastHost()
            if (castRemoteOpen.value) CastRemoteSheet(deps.cast) { castRemoteOpen.value = false }
            TrailerHost()
            TutorialHost(backEnabled = backEnabled)
            FamilyHost()
        }
    }
}

@Composable
private fun Screen(route: Route) {
    val deps = LocalDeps.current
    val context = androidx.compose.ui.platform.LocalContext.current
    val kid = org.jellyfin.mobile.nflix.family.KidProfileCache.status(context, deps.api.userId) == true
    val allowedForKid = route == Route.Home || route == Route.Search || route is Route.Item ||
        route is Route.KidsCatalog || route == Route.KidRequests || route == Route.NowPlaying ||
        route == Route.Settings || route == Route.Family
    if (kid && !allowedForKid) {
        org.jellyfin.mobile.nflix.ui.screens.KidsHomeScreen()
        return
    }
    when (route) {
        Route.Home -> HomeScreen()
        Route.Library -> LibraryScreen()
        Route.Music -> MusicScreen()
        Route.Books -> BooksScreen()
        Route.Horus -> HorusScreen()
        is Route.Item -> DetailScreen(route.id, route.origin)
        is Route.Person -> PersonScreen(route.id, route.name)
        is Route.Album -> AlbumScreen(route.id)
        is Route.Artist -> ArtistScreen(route.id)
        is Route.Playlist -> PlaylistScreen(route.id)
        is Route.Reader -> ReaderScreen(route.id)
        is Route.HorusDetail -> HorusDetailScreen(route.type, route.id)
        is Route.Browse -> BrowseScreen(route)
        Route.Search -> SearchScreen()
        is Route.KidsCatalog -> org.jellyfin.mobile.nflix.ui.screens.KidsCatalogScreen(category = route.category)
        Route.KidRequests -> org.jellyfin.mobile.nflix.ui.screens.KidRequestsScreen(heads = false)
        Route.FamilyKidRequests -> org.jellyfin.mobile.nflix.ui.screens.KidRequestsScreen(heads = true)
        Route.NowPlaying -> NowPlayingScreen()
        Route.MusicStats -> MusicStatsScreen()
        Route.Notices -> NoticesScreen()
        is Route.NoticeDetail -> NoticeDetailScreen(route.id)
        Route.Support -> org.jellyfin.mobile.nflix.ui.screens.SupportScreen()
        Route.Profile -> ProfileScreen()
        Route.History -> org.jellyfin.mobile.nflix.ui.screens.HistoryScreen()
        Route.HorusRequests -> HorusRequestsScreen()
        Route.Releases -> org.jellyfin.mobile.nflix.ui.screens.ReleasesScreen()
        Route.AlertSettings -> org.jellyfin.mobile.nflix.ui.screens.AlertSettingsScreen()
        Route.Notifications -> org.jellyfin.mobile.nflix.ui.screens.NotificationsScreen()
        is Route.AchievementHub -> org.jellyfin.mobile.nflix.ui.screens.AchievementHubScreen(route.tab)
        Route.AchievementStats -> org.jellyfin.mobile.nflix.ui.screens.AchievementStatsScreen()
        Route.AchievementAdmin -> org.jellyfin.mobile.nflix.ui.screens.AchievementAdminScreen()
        Route.Roadmap -> org.jellyfin.mobile.nflix.ui.screens.RoadmapScreen()
        is Route.AchievementCompare -> org.jellyfin.mobile.nflix.ui.screens.AchievementCompareScreen(route.userId)
        Route.SeasonPass -> org.jellyfin.mobile.nflix.ui.screens.SeasonPassScreen()
        Route.Badges -> AchievementsScreen()
        is Route.Distributor -> org.jellyfin.mobile.nflix.ui.screens.DistributorScreen(route.id)
        Route.Admin -> org.jellyfin.mobile.nflix.ui.screens.AdminScreen()
        Route.AdminDistributors -> org.jellyfin.mobile.nflix.ui.screens.AdminDistributorsScreen()
        is Route.AdminDistributorEdit -> org.jellyfin.mobile.nflix.ui.screens.AdminDistributorEditScreen(route.id)
        Route.AdminRequests -> org.jellyfin.mobile.nflix.ui.screens.AdminRequestsScreen()
        Route.AdminActivity -> org.jellyfin.mobile.nflix.ui.screens.AdminActivityScreen()
        Route.AdminButler -> org.jellyfin.mobile.nflix.ui.screens.ButlerScreen()
        Route.SyncAccounts -> org.jellyfin.mobile.nflix.ui.screens.SyncAccountsScreen()
        Route.Settings -> org.jellyfin.mobile.nflix.ui.screens.SettingsScreen()
        Route.Family -> org.jellyfin.mobile.nflix.ui.screens.FamilyScreen()
        Route.Wrapped -> org.jellyfin.mobile.nflix.ui.screens.WrappedScreen()
        is Route.FamilyChat -> org.jellyfin.mobile.nflix.ui.screens.FamilyChatScreen(route.id, route.title, route.peer)
        Route.SeasonalSettings -> org.jellyfin.mobile.nflix.ui.screens.SeasonalSettingsScreen()
        Route.SeasonalCalendar -> org.jellyfin.mobile.nflix.ui.screens.SeasonalCalendarScreen()
        is Route.YtArtist -> org.jellyfin.mobile.nflix.ui.screens.OnlineArtistScreen(null, route.name)
        is Route.OnlineArtist -> org.jellyfin.mobile.nflix.ui.screens.OnlineArtistScreen(route.id, route.name)
        is Route.OnlineAlbum -> org.jellyfin.mobile.nflix.ui.screens.OnlineAlbumScreen(route.id)
        is Route.YtAlbum -> org.jellyfin.mobile.nflix.ui.screens.YtAlbumScreen(route.browseId, route.title)
        Route.LikedSongs -> org.jellyfin.mobile.nflix.ui.screens.LikedSongsScreen()
        is Route.Audiobook -> org.jellyfin.mobile.nflix.ui.screens.AudiobookScreen(route.id)
        is Route.Saga -> org.jellyfin.mobile.nflix.ui.screens.SagaScreen(route.name, route.audio)
        is Route.CollectionSaga -> org.jellyfin.mobile.nflix.ui.screens.SagaScreen(route.id)
        Route.Decades -> org.jellyfin.mobile.nflix.ui.screens.DecadesScreen()
    }
}

/** Bottom padding every scrolling screen keeps free for the bar and the mini player. */
val ContentBottomPadding = 150.dp

@Composable
private fun BottomBar(navigator: Navigator) {
    val selected = navigator.currentTab
    val deps = LocalDeps.current
    val notices by deps.plugins.notices.collectAsState()
    val readIds by deps.plugins.read.collectAsState()
    val dismissed by deps.plugins.dismissed.collectAsState()
    val unread = org.jellyfin.mobile.nflix.data.NoticeFormat.unread(notices, readIds, dismissed)
    val context = androidx.compose.ui.platform.LocalContext.current
    val kid = org.jellyfin.mobile.nflix.family.KidProfileCache.status(context, deps.api.userId) == true
    val visibleTabs = if (kid) tabs.filter { it.tab == Route.Home } else tabs
    Box(
        Modifier
            .fillMaxWidth()
            .background(Brush.verticalGradient(listOf(Color.Transparent, Nflix.Night.copy(alpha = 0.92f), Nflix.Night)))
            .navigationBarsPadding()
            .padding(top = 8.dp),
    ) {
        // Themed silhouette (graveyard, firs, city…) resting on the bar; drawn outside the bar's
        // bounds so the bar keeps its height, and never takes touches.
        SeasonGround(Modifier.align(Alignment.TopCenter).offset(y = (-30).dp).fillMaxWidth().height(40.dp))
        val season = NflixSeason.theme
        val seasonal = season.isSeasonal && NflixSeason.decorations
        Surface(color = Nflix.Surface, shape = RoundedCornerShape(0.dp), tonalElevation = 0.dp, shadowElevation = 0.dp) {
            Row(Modifier.fillMaxWidth().padding(4.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                    visibleTabs.forEach { spec ->
                        val active = spec.tab == selected
                        val background by animateFloatAsState(if (active) 1f else 0f, tween(220), label = "tab-bg")
                        Column(
                            Modifier
                                .weight(1f)
                                .height(64.dp)
                                .then(if (seasonal) Modifier.seasonGlow(background, RoundedCornerShape(16.dp), season.accent) else Modifier)
                                .clip(RoundedCornerShape(16.dp))
                                .background(Nflix.Red.copy(alpha = (if (seasonal) 0.24f else 0.16f) * background))
                                .then(if (seasonal && background > 0.01f) Modifier.border(1.dp, season.accent.copy(alpha = 0.8f * background), RoundedCornerShape(16.dp)) else Modifier)
                                .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { navigator.selectTab(spec.tab) }
                                .padding(vertical = 5.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center,
                        ) {
                            val iconScale by animateFloatAsState(if (active) 1.06f else 1f, spring(dampingRatio = 0.7f), label = "icon")
                            Box {
                                Icon(spec.icon, spec.label, tint = if (active) Nflix.Red else Nflix.Muted, modifier = Modifier.size(21.dp).graphicsLayer { scaleX = iconScale; scaleY = iconScale })
                                if (spec.tab == Route.Home && unread > 0) {
                                    Box(Modifier.align(Alignment.TopEnd).offset(x = 3.dp, y = (-2).dp).size(7.dp).clip(CircleShape).background(Nflix.Red))
                                }
                            }
                            Text(
                                spec.label,
                                style = MaterialTheme.typography.labelSmall,
                                color = if (active) Nflix.Text else Nflix.Muted,
                                maxLines = 1,
                                softWrap = false,
                                overflow = TextOverflow.Clip,
                                modifier = Modifier.padding(top = 2.dp),
                            )
                        }
                    }
                }
            }
        }
    }

@Composable
private fun MiniPlayer(onOpen: () -> Unit) {
    val deps = LocalDeps.current
    val state by deps.music.state.collectAsState()
    val track = state.current ?: return
    var progress by androidx.compose.runtime.remember { androidx.compose.runtime.mutableFloatStateOf(0f) }
    LaunchedEffect(track.id, state.isPlaying) {
        while (true) {
            val duration = deps.music.duration()
            progress = if (duration > 0) deps.music.position().toFloat() / duration else 0f
            delay(500)
        }
    }
    val corner by animateDpAsState(if (state.isPlaying) 18.dp else 22.dp, label = "mini-corner")
    Surface(
        color = Nflix.SurfaceHigh,
        shape = RoundedCornerShape(corner),
        shadowElevation = 10.dp,
        modifier = Modifier.padding(horizontal = 14.dp).fillMaxWidth().pressable(onOpen, { ItemMenu.showPlayer() }),
    ) {
        Column {
            Row(Modifier.padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
                NImage(track.artwork, Modifier.size(44.dp).clip(RoundedCornerShape(10.dp)).sharedPoster("now-playing-art"))
                Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                    Text(track.title, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(track.artist, style = MaterialTheme.typography.bodySmall, color = Nflix.Muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                IconButton(onClick = { deps.music.toggle() }) {
                    AnimatedContent(state.isPlaying, label = "mini-play") { playing ->
                        Icon(if (playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, "Lecture", tint = Nflix.Text)
                    }
                }
                IconButton(onClick = { deps.music.next() }) { Icon(Icons.Rounded.SkipNext, "Suivant", tint = Nflix.Text) }
            }
            Box(Modifier.fillMaxWidth().height(2.dp).background(Color.White.copy(alpha = 0.08f))) {
                Box(Modifier.fillMaxWidth(progress.coerceIn(0f, 1f)).height(2.dp).background(Nflix.Red))
            }
        }
    }
}

/** Popup for NflixNotice announcements flagged "ShowPopup", once per notice. */
@Composable
private fun NoticePopup() {
    val deps = LocalDeps.current
    val navigator = LocalNavigator.current
    val notices by deps.plugins.notices.collectAsState()
    val dismissed by deps.plugins.dismissed.collectAsState()
    val shownThisSession = remember { mutableSetOf<String>() }
    val popup = notices.firstOrNull { it.showPopup && it.id !in dismissed && it.id !in shownThisSession } ?: return
    // A small toast instead of a blocking dialog: it hides by itself and stays readable in Annonces.
    LaunchedEffect(popup.id) {
        shownThisSession += popup.id
        Toasts.show(ToastMessage(
            text = popup.message.replace('\n', ' '),
            title = popup.title,
            actionLabel = if (popup.actionUrl.isNotBlank()) popup.actionLabel.ifBlank { "Ouvrir" } else "Voir",
            durationMs = 7000,
            onAction = {
                deps.plugins.dismiss(popup)
                if (popup.actionUrl.isNotBlank()) deps.openUrl(popup.actionUrl) else navigator.open(Route.Notices)
            },
            onDismiss = { if (popup.dismissible) deps.plugins.dismiss(popup) },
        ))
    }
}

@Suppress("unused")
@Composable
private fun CloseButton(onClick: () -> Unit) = IconButton(onClick = onClick) { Icon(Icons.Rounded.Close, "Fermer") }

/**
 * Nflix Family at app level: refreshes the badges, and shows "Qui regarde ?" once per start to a
 * family head using their own profile.
 */
@Composable
private fun FamilyHost() {
    val deps = LocalDeps.current
    val context = androidx.compose.ui.platform.LocalContext.current
    val store = deps.switcher.store
    org.jellyfin.mobile.nflix.family.KidProfileCache.attach(context)
    val json = remember { kotlinx.serialization.json.Json { ignoreUnknownKeys = true } }
    val skip = remember { store.skipPickerOnce.also { store.skipPickerOnce = false } }
    // Shown from the cached family at the very first frame, before the home page; refreshed once
    // the server answers.
    var picker by remember {
        val cached = store.cachedMe?.let { raw ->
            runCatching { json.decodeFromString(org.jellyfin.mobile.nflix.family.FamilyMe.serializer(), raw) }.getOrNull()
        }
        val show = cached != null && (cached.family?.members?.size ?: 0) > 1 &&
            org.jellyfin.mobile.nflix.family.ProfileSwitchLogic.shouldShowPicker(
                isHead = store.lastKnownHead,
                state = deps.switcher.state,
                enabled = store.pickerEnabled,
                alreadyShown = FamilyPickerFlag.shown,
                skipOnce = skip,
            )
        if (show) FamilyPickerFlag.shown = true
        mutableStateOf(if (show) cached else null)
    }
    LaunchedEffect(Unit) {
        var first = !FamilyPickerFlag.shown
        while (true) {
            val me = runCatching { deps.family.me() }.getOrNull()
            if (me != null) {
                val isKid = me.family?.members
                    ?.firstOrNull { org.jellyfin.mobile.nflix.family.ProfileSwitchLogic.sameUser(it.userId, me.userId) }
                    ?.isKid
                // No matching member (left the family, no family): not a kid any more.
                org.jellyfin.mobile.nflix.family.KidProfileCache.record(context, me.userId, isKid ?: false)
            }
            if (me != null && deps.switcher.state == null) {
                store.lastKnownHead = me.isHead
                runCatching { store.cachedMe = json.encodeToString(org.jellyfin.mobile.nflix.family.FamilyMe.serializer(), me) }
            }
            // Already open from the cache: show the fresh members (or close if no longer a family).
            if (picker != null && me != null) picker = me.takeIf { (it.family?.members?.size ?: 0) > 1 && it.isHead }
            if (first && me != null) {
                first = false
                val show = org.jellyfin.mobile.nflix.family.ProfileSwitchLogic.shouldShowPicker(
                    isHead = me.isHead,
                    state = deps.switcher.state,
                    enabled = store.pickerEnabled,
                    alreadyShown = FamilyPickerFlag.shown,
                    skipOnce = skip,
                )
                FamilyPickerFlag.shown = true
                if (show && (me.family?.members?.size ?: 0) > 1) picker = me
            }
            kotlinx.coroutines.delay(120_000)
        }
    }
    val pickerRequested = FamilyPickerRequest.pending
    val pickerAttempts = FamilyPickerRequest.attempts
    LaunchedEffect(pickerRequested, pickerAttempts) {
        if (pickerRequested) {
            runCatching { deps.family.me() }
                .onSuccess {
                    FamilyPickerRequest.pending = false
                    picker = it
                }
                .onFailure {
                    org.jellyfin.mobile.nflix.ui.Toasts.show("Impossible de charger les profils. Réessayez.", org.jellyfin.mobile.nflix.ui.ToastKind.Warning)
                }
        }
    }
    picker?.let { me -> org.jellyfin.mobile.nflix.ui.screens.WhoIsWatchingScreen(me) { picker = null } }
}

/** "Qui regarde ?" shows at most once per process. */
private object FamilyPickerFlag {
    var shown = false
}
