package org.jellyfin.mobile.nflix.ui.screens

import androidx.compose.material.icons.rounded.AutoAwesome
import org.jellyfin.mobile.nflix.data.HeroBadge
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Casino
import androidx.compose.material.icons.rounded.CollectionsBookmark
import androidx.compose.material.icons.rounded.Inbox
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.unit.Dp
import org.jellyfin.mobile.nflix.data.UserData
import org.jellyfin.mobile.nflix.data.VideoCatalog
import org.jellyfin.mobile.nflix.ui.Navigator
import org.jellyfin.mobile.nflix.ui.sharedPoster
import org.jellyfin.mobile.nflix.ui.design.ArtworkCard
import org.jellyfin.mobile.nflix.ui.design.Billboard
import org.jellyfin.mobile.nflix.ui.design.Ds
import org.jellyfin.mobile.nflix.ui.design.FillChips
import org.jellyfin.mobile.nflix.ui.design.NflixCard
import org.jellyfin.mobile.nflix.ui.design.PillButton
import org.jellyfin.mobile.nflix.ui.design.PillStyle
import org.jellyfin.mobile.nflix.ui.design.RankCard
import org.jellyfin.mobile.nflix.ui.design.RoundIconButton
import org.jellyfin.mobile.nflix.ui.design.SectionExpansion
import org.jellyfin.mobile.nflix.ui.design.cardListSection
import org.jellyfin.mobile.nflix.ui.design.posterGridSection
import org.jellyfin.mobile.nflix.ui.design.redGlow
import org.jellyfin.mobile.nflix.ui.design.rememberMotionAllowed
import org.jellyfin.mobile.nflix.ui.design.rememberSectionExpansion
import org.jellyfin.mobile.nflix.data.Billboard as BillboardData
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.Campaign
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import org.jellyfin.mobile.nflix.i18n.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import org.jellyfin.mobile.nflix.ui.seasonGlow
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import android.content.Context
import coil3.SingletonImageLoader
import coil3.request.ImageRequest
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.async
import kotlinx.coroutines.withTimeoutOrNull
import org.jellyfin.mobile.nflix.data.CachedHome
import org.jellyfin.mobile.nflix.data.CachedHomeRow
import org.jellyfin.mobile.nflix.data.HomeCache
import timber.log.Timber
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.jellyfin.mobile.nflix.data.HorusMedia
import org.jellyfin.mobile.nflix.data.HorusRequest
import org.jellyfin.mobile.nflix.data.HorusStatus
import org.jellyfin.mobile.nflix.data.HorusType
import org.jellyfin.mobile.nflix.data.Item
import org.jellyfin.mobile.nflix.data.LibrarySort
import org.jellyfin.mobile.nflix.data.LibraryFilter
import org.jellyfin.mobile.nflix.ui.AppDeps
import org.jellyfin.mobile.nflix.ui.ContentBottomPadding
import org.jellyfin.mobile.nflix.ui.EmptyState
import org.jellyfin.mobile.nflix.ui.HorusCard
import org.jellyfin.mobile.nflix.ui.HorusStatusBadge
import org.jellyfin.mobile.nflix.ui.Load
import org.jellyfin.mobile.nflix.ui.LocalDeps
import org.jellyfin.mobile.nflix.ui.LocalNavigator
import org.jellyfin.mobile.nflix.ui.NImage
import org.jellyfin.mobile.nflix.ui.Nflix
import org.jellyfin.mobile.nflix.ui.PosterCard
import org.jellyfin.mobile.nflix.ui.Route
import org.jellyfin.mobile.nflix.ui.Skeleton
import org.jellyfin.mobile.nflix.ui.formatRuntime
import org.jellyfin.mobile.nflix.ui.pressable
import org.jellyfin.mobile.nflix.ui.rememberLoad
import org.jellyfin.mobile.nflix.ui.rememberReloader
import org.jellyfin.mobile.nflix.ui.value
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

private enum class RowStyle { Poster, Wide, Square, Top10 }

private data class HomeRow(
    val key: String,
    val title: String,
    val items: List<Item>,
    val style: RowStyle = RowStyle.Poster,
    val viewId: String? = null,
    val types: String? = null,
)

private data class HomeData(
    val hero: List<Item>,
    val rows: List<HomeRow>,
    val requests: List<HorusRequest>,
    val upcoming: List<HorusMedia>,
    val trending: List<HorusMedia>,
    val distributors: List<Pair<org.jellyfin.mobile.nflix.data.Distributor, List<Item>>> = emptyList(),
    val badges: Map<String, HeroBadge> = emptyMap(),
    val genres: List<String> = emptyList(),
    val hasSagas: Boolean = false,
)

private const val HeroHeightDp = 500

/** Filters of the home header; [Books] leaves for the library of books. */
private enum class HomeFilter(val label: String, val section: VideoSection?) {
    All("Tout", null),
    Series("Séries", VideoSection.Series),
    Movies("Films", VideoSection.Movies),
    Anime("Animés", VideoSection.Anime),
    Books("Livres", null),
}

/** Rows of the home, split around the shortcuts, genres and platforms. */
internal data class HomeOrder<T>(val lead: List<T>, val recent: List<T>, val rest: List<T>)

/**
 * Reprendre, À suivre, Top 10 and new seasons first; recent films then recent series after the platforms;
 * every other row keeps its order after them.
 */
internal fun <T> homeOrder(rows: List<T>, key: (T) -> String, types: (T) -> String?): HomeOrder<T> {
    val leadKeys = listOf("resume", "nextup", "top", "seasons")
    val lead = leadKeys.mapNotNull { wanted -> rows.firstOrNull { key(it) == wanted } }
    val latest = rows.filter { key(it).startsWith("latest-") }
    val recent = latest.filter { types(it) == "Movie" } + latest.filter { types(it) == "Series" }
    val taken = (lead + recent).map(key).toSet()
    return HomeOrder(lead, recent, rows.filter { key(it) !in taken })
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen() {
    val deps = LocalDeps.current
    val navigator = LocalNavigator.current
    val reloader = rememberReloader()
    var refreshing by remember { mutableStateOf(false) }
    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()
    var filter by rememberSaveable { mutableStateOf(HomeFilter.All) }
    val expansion = rememberSectionExpansion()

    // Reload after long-press actions (removed from "Reprendre", list changes) without flashing skeletons.
    val appContext = LocalContext.current.applicationContext
    // Last home shown: the disk snapshot first, then each progressive stage of the fresh load.
    var lastHome by remember {
        androidx.compose.runtime.mutableStateOf(HomeCache.peek(runCatching { deps.api.userId }.getOrNull())?.toHomeData())
    }
    val data = rememberLoad(org.jellyfin.mobile.nflix.ui.ItemMenu.revision, reloader = reloader) { force ->
        loadHome(deps, appContext, force || org.jellyfin.mobile.nflix.ui.ItemMenu.revision > 0) { lastHome = it }
    }
    data.value?.let { lastHome = it }
    val home = lastHome
    val scrolled by remember { derivedStateOf { listState.firstVisibleItemIndex > 0 || listState.firstVisibleItemScrollOffset > 260 } }

    // Drop the spinner once the reload triggered by the swipe has really finished.
    LaunchedEffect(data) { if (data !is org.jellyfin.mobile.nflix.ui.Load.Loading) refreshing = false }
    BackHandler(enabled = filter != HomeFilter.All) { filter = HomeFilter.All }

    Box(Modifier.fillMaxSize().redGlow()) {
        Column(Modifier.fillMaxSize()) {
            HomeHeader(filter, scrolled) { picked ->
                if (picked == HomeFilter.Books) navigator.selectTab(Route.Books) else filter = picked
            }
            Box(Modifier.weight(1f).fillMaxWidth()) {
                val section = filter.section
                if (section != null) {
                    VideoSectionPane(section)
                } else {
                    PullToRefreshBox(
                        isRefreshing = refreshing,
                        onRefresh = {
                            refreshing = true
                            deps.jellyfin.invalidateAll()
                            reloader.reload()
                            scope.launch {
                                // Safety net: never leave the spinner up if the load hangs.
                                kotlinx.coroutines.delay(15_000)
                                refreshing = false
                            }
                        },
                        modifier = Modifier.fillMaxSize(),
                    ) {
                        HomeList(home, (data as? Load.Failed)?.message, listState, expansion)
                    }
                }
            }
        }
        // Festive layer over the billboard only; it fades away once the user scrolls into the rows.
        val particlesAlpha by animateFloatAsState(if (scrolled) 0.45f else 1f, tween(500), label = "seasonal-particles")
        org.jellyfin.mobile.nflix.ui.SeasonalParticles(Modifier.fillMaxSize().graphicsLayer { alpha = particlesAlpha })
    }
}

@Composable
private fun HomeList(home: HomeData?, error: String?, listState: LazyListState, expansion: SectionExpansion) {
    val deps = LocalDeps.current
    val navigator = LocalNavigator.current
    val userData by deps.jellyfin.userDataChanges.collectAsState()
    val order = remember(home?.rows) { homeOrder(home?.rows.orEmpty(), { it.key }, { it.types }) }

    LazyColumn(state = listState, contentPadding = PaddingValues(bottom = ContentBottomPadding), modifier = Modifier.fillMaxSize()) {
        item(key = "notices", contentType = "notices") { NoticeBanner() }
        item(key = "greeting", contentType = "greeting") { org.jellyfin.mobile.nflix.ui.SeasonalGreeting(visible = true) }
        if (home == null) {
            if (error == null) {
                item(key = "skeleton") { HomeSkeleton() }
            } else {
                item(key = "home-error") { EmptyState(Icons.Rounded.Info, "Accueil indisponible", error) }
            }
            return@LazyColumn
        }
        val stories = home.rows.firstOrNull { it.key == "fresh" }?.items.orEmpty().take(STORIES)
        if (stories.isNotEmpty()) item(key = "stories", contentType = "stories") { Stories(stories, home.badges) }
        if (home.hero.isNotEmpty()) item(key = "hero", contentType = "hero") { HomeBillboard(home.hero, home.badges) }
        order.lead.forEach { homeRow(it, userData, expansion, deps, navigator) }
        item(key = "shortcuts", contentType = "shortcuts") { Shortcuts(home.hasSagas) }
        genreTiles(home, expansion)
        item(key = "lucky", contentType = "lucky") { LuckyButton() }
        posterGridSection(
            "platforms", "Plateformes", home.distributors.map { it.first }, { it.id }, expansion, columns = 2,
        ) { distributor, _ -> PlatformTile(distributor) }
        order.recent.forEach { homeRow(it, userData, expansion, deps, navigator) }
        order.rest.forEach { homeRow(it, userData, expansion, deps, navigator) }
        cardListSection("horus-upcoming", "Prochainement au cinéma", home.upcoming, { "up-${it.id}" }, expansion, onOpenAll = { navigator.selectTab(Route.Horus) }) { media, _ ->
            UpcomingCard(media)
        }
        posterGridSection("horus-requests", "Vos demandes", home.requests, { "req-${it.id}" }, expansion, onOpenAll = { navigator.open(Route.HorusRequests) }) { request, _ ->
            RequestMiniCard(request)
        }
        posterGridSection("horus-trending", "Tendances à demander", home.trending, { "tr-${it.type.api}-${it.id}" }, expansion, onOpenAll = { navigator.selectTab(Route.Horus) }) { media, _ ->
            HorusCard(media, onClick = { navigator.open(Route.HorusDetail(media.type, media.id)) }, modifier = Modifier.fillMaxWidth(), width = Dp.Unspecified)
        }
    }
}

private fun LazyListScope.homeRow(row: HomeRow, userData: Map<String, UserData>, expansion: SectionExpansion, deps: AppDeps, navigator: Navigator) {
    val openAll = row.viewId?.let { id -> { navigator.open(Route.Browse(id, row.title, row.types)) } }
    fun merged(item: Item) = userData[item.id]?.let { item.copy(userData = it) } ?: item
    when (row.style) {
        RowStyle.Wide -> cardListSection(row.key, row.title, row.items, { it.id }, expansion, openAll) { base, _ ->
            val item = merged(base)
            val scope = rememberCoroutineScope()
            val caption = if (row.key == "resume") {
                listOfNotNull(item.episodeLabel, remainingLabel(item)).joinToString(" • ")
            } else {
                listOfNotNull(item.episodeLabel, item.name.takeIf { item.seriesName != null }).joinToString(" · ").ifBlank { remainingLabel(item) }
            }
            ArtworkCard(
                title = item.seriesName ?: item.name,
                imageUrl = deps.jellyfin.thumb(item, 720),
                onClick = { deps.play(scope, item, navigator = navigator) },
                caption = caption,
                progress = item.progress,
                origin = "${row.key}/${item.id}",
                onLongClick = { org.jellyfin.mobile.nflix.ui.ItemMenu.show(item) },
            )
        }
        RowStyle.Top10 -> cardListSection(row.key, row.title, row.items, { it.id }, expansion, openAll) { base, index ->
            val origin = "${row.key}/${base.id}"
            RankCard(
                index + 1, base.name, deps.jellyfin.thumb(base, 720), { navigator.open(Route.Item(base.id, origin)) },
                origin = origin, onLongClick = { org.jellyfin.mobile.nflix.ui.ItemMenu.show(base) },
            )
        }
        RowStyle.Square, RowStyle.Poster -> posterGridSection(row.key, row.title, row.items, { it.id }, expansion, openAll) { base, _ ->
            val item = merged(base)
            val origin = "${row.key}/${item.id}"
            val square = row.style == RowStyle.Square
            val season = item.type == "Season" && item.seriesName != null
            // A new season is shown under the name of its series.
            val shown = if (season) item.copy(name = item.seriesName.orEmpty()) else item
            PosterCard(
                shown,
                deps.jellyfin.primary(item, 360),
                origin,
                { navigator.open(if (square) Route.Album(item.id) else Route.Item(item.id, origin)) },
                modifier = Modifier.fillMaxWidth(),
                width = Dp.Unspecified,
                aspect = if (square) 1f else 2f / 3f,
                subtitle = when {
                    square -> item.albumArtist
                    season -> item.name
                    else -> posterSubtitle(item)
                },
                onLongClick = { org.jellyfin.mobile.nflix.ui.ItemMenu.show(item) },
            )
        }
    }
}

@Composable
private fun HomeSkeleton() {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Skeleton(Modifier.fillMaxWidth().height(HeroHeightDp.dp), RoundedCornerShape(0.dp))
        repeat(2) {
            Row(Modifier.fillMaxWidth().padding(horizontal = Ds.Gutter), horizontalArrangement = Arrangement.spacedBy(Ds.GridGap)) {
                repeat(3) { Skeleton(Modifier.weight(1f).aspectRatio(2f / 3f)) }
            }
        }
    }
}

private const val STORIES = 8

/** Newest titles as round "stories", four per line. */
@Composable
private fun Stories(items: List<Item>, badges: Map<String, HeroBadge>) {
    val deps = LocalDeps.current
    var opened by rememberSaveable { mutableStateOf<Int?>(null) }
    val scope = rememberCoroutineScope()
    opened?.let { StoryViewer(items, badges, it, scope) { opened = null } }
    Column(Modifier.fillMaxWidth().padding(horizontal = Ds.Gutter, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        items.chunked(4).forEach { line ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                line.forEach { item ->
                    Column(
                        Modifier.weight(1f).pressable({ opened = items.indexOf(item) }, { org.jellyfin.mobile.nflix.ui.ItemMenu.show(item) }),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Box(Modifier.size(66.dp).border(2.5.dp, Nflix.Red, CircleShape).padding(5.dp).clip(CircleShape)) {
                            NImage(deps.jellyfin.primary(item, 200), Modifier.fillMaxSize(), description = item.name)
                        }
                        Text(item.name, style = MaterialTheme.typography.labelSmall, maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center, modifier = Modifier.padding(top = 4.dp))
                    }
                }
                repeat(4 - line.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}

@Composable
private fun Shortcuts(hasSagas: Boolean) {
    val navigator = LocalNavigator.current
    val entries = buildList<Triple<String, ImageVector, () -> Unit>> {
        if (hasSagas) add(Triple("Sagas", Icons.Rounded.CollectionsBookmark) { navigator.open(Route.Browse("all", "Sagas", "BoxSet")) })
        add(Triple("Pour vous", Icons.Rounded.AutoAwesome) { navigator.open(Route.Library) })
        add(Triple("Calendrier", Icons.Rounded.CalendarMonth) { navigator.open(Route.Releases) })
        add(Triple("Demandes", Icons.Rounded.Inbox) { navigator.selectTab(Route.Horus) })
    }
    Row(Modifier.fillMaxWidth().padding(start = Ds.Gutter, end = Ds.Gutter, top = 18.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        entries.forEach { (label, icon, onClick) ->
            NflixCard(Modifier.weight(1f), onClick = onClick, padding = PaddingValues(vertical = 14.dp, horizontal = 4.dp)) {
                Icon(icon, null, tint = Nflix.Red, modifier = Modifier.align(Alignment.CenterHorizontally).size(22.dp))
                Spacer(Modifier.height(7.dp))
                Text(label, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold, maxLines = 1, modifier = Modifier.align(Alignment.CenterHorizontally))
            }
        }
    }
}

/** Genre tiles over the art of a title of that genre already on the page. */
private fun LazyListScope.genreTiles(home: HomeData, expansion: SectionExpansion) {
    val pool = (home.hero + home.rows.filter { it.style != RowStyle.Square }.flatMap { it.items }).filter { it.backdropTags.isNotEmpty() }
    val used = HashSet<String>()
    val tiles = home.genres.map { genre ->
        genre to pool.firstOrNull { it.id !in used && VideoCatalog.hasGenre(it, genre) }?.also { used += it.id }
    }
    posterGridSection("genres", "Tu as envie de quoi ?", tiles, { it.first }, expansion, columns = 2) { (genre, art), _ -> GenreTile(genre, art) }
}

@Composable
private fun GenreTile(genre: String, art: Item?) {
    val deps = LocalDeps.current
    val navigator = LocalNavigator.current
    Box(
        Modifier.fillMaxWidth().height(74.dp).pressable({ navigator.open(Route.Browse("all", genre, "Movie,Series", genre = genre)) })
            .clip(Ds.CardShape).background(Ds.Card),
    ) {
        if (art != null) NImage(deps.jellyfin.backdrop(art, 480), Modifier.fillMaxSize(), placeholderIcon = null)
        Box(Modifier.fillMaxSize().background(Brush.horizontalGradient(listOf(Nflix.RedDeep.copy(alpha = 0.95f), Nflix.RedDeep.copy(alpha = 0.2f)))))
        Text(genre, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Black, color = Color.White, maxLines = 2, modifier = Modifier.align(Alignment.BottomStart).padding(12.dp))
    }
}

/** Opens a random film or series of the library. */
@Composable
private fun LuckyButton() {
    val deps = LocalDeps.current
    val navigator = LocalNavigator.current
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    PillButton(
        "Surprends-moi",
        onClick = {
            busy = true
            scope.launch {
                val pick = runCatching { deps.jellyfin.items(includeTypes = "Movie,Series", sort = LibrarySort.Random, limit = 1, force = true).items.firstOrNull() }.getOrNull()
                busy = false
                if (pick != null) navigator.open(Route.Item(pick.id))
                else org.jellyfin.mobile.nflix.ui.Toasts.show("Aucun titre à proposer pour le moment.", org.jellyfin.mobile.nflix.ui.ToastKind.Warning)
            }
        },
        modifier = Modifier.fillMaxWidth().padding(start = Ds.Gutter, end = Ds.Gutter, top = 16.dp),
        icon = Icons.Rounded.Casino,
        enabled = !busy,
    )
}

@Composable
private fun PlatformTile(distributor: org.jellyfin.mobile.nflix.data.Distributor) {
    val navigator = LocalNavigator.current
    DistributorLogo(
        distributor,
        Modifier.fillMaxWidth().clip(Ds.CardShape).border(1.dp, Nflix.Outline, Ds.CardShape).pressable({ navigator.open(Route.Distributor(distributor.id)) }),
        height = 80.dp,
    )
}

private fun remainingLabel(item: Item): String? {
    val runtime = item.runtimeMinutes ?: return item.year?.toString()
    val left = (runtime * (1f - item.progress)).toInt()
    return if (item.progress > 0f && left > 0) "Reste ${formatRuntime(left)}" else item.year?.toString()
}

private fun posterSubtitle(item: Item): String? = listOfNotNull(
    when (item.type) {
        "Movie" -> "Film"
        "Series" -> "Série"
        "Episode" -> "Épisode"
        "Season" -> "Saison"
        "Book", "AudioBook" -> "Livre"
        "BoxSet" -> "Collection"
        else -> null
    },
    item.year?.toString(),
).joinToString(" · ").ifBlank { null }

private const val CORE_TIMEOUT_MS = 6_000L
private const val ROW_TIMEOUT_MS = 12_000L

/** Awaits at most [ms]; on timeout the request is cancelled so it never holds the home load open. */
private suspend fun <T> Deferred<T>.within(ms: Long): T? = withTimeoutOrNull(ms) { await() } ?: run { cancel(); null }

private fun CachedHome.toHomeData(): HomeData = HomeData(
    hero = hero,
    rows = rows.map { row ->
        HomeRow(row.key, row.title, row.items, runCatching { RowStyle.valueOf(row.style) }.getOrDefault(RowStyle.Poster), row.viewId, row.types)
    },
    requests = emptyList(),
    upcoming = emptyList(),
    trending = emptyList(),
    badges = badges,
    genres = genres,
    hasSagas = hasSagas,
)

private fun HomeData.toCache(userId: String): CachedHome = CachedHome(
    userId = userId,
    savedAt = System.currentTimeMillis(),
    hero = hero,
    badges = badges,
    genres = genres,
    hasSagas = hasSagas,
    rows = rows.map { CachedHomeRow(it.key, it.title, it.items, it.style.name, it.viewId, it.types) },
)

/**
 * Loads the home progressively: the disk snapshot first, then the core rows (resume, next up, newest, hero),
 * then everything else. A row that does not answer in time keeps its cached copy.
 */
private suspend fun loadHome(deps: AppDeps, context: Context, force: Boolean, emit: (HomeData) -> Unit): HomeData = coroutineScope {
    val started = System.currentTimeMillis()
    val jellyfin = deps.jellyfin
    val userId = runCatching { deps.api.userId }.getOrNull()
    val cached = HomeCache.read(context, userId)?.toHomeData()
    cached?.let(emit)
    val cachedRows = cached?.rows.orEmpty().associateBy { it.key }

    val views = async { runCatching { jellyfin.views(force) }.getOrDefault(emptyList()) }
    val resume = async { runCatching { jellyfin.resume(force = force) }.getOrDefault(emptyList()) }
    val nextUp = async { runCatching { jellyfin.nextUp(force = force) }.getOrDefault(emptyList()) }
    val hero = async { deps.plugins.billboard(force) }
    val sections = async { deps.plugins.homeSections() }
    val fresh = async { runCatching { jellyfin.items(includeTypes = "Movie,Series", sort = LibrarySort.Added, limit = 24, force = force).items }.getOrDefault(emptyList()) }
    val episodes = async { runCatching { jellyfin.items(includeTypes = "Episode", sort = LibrarySort.Added, limit = 20, force = force).items }.getOrDefault(emptyList()) }
    val topRated = async {
        runCatching {
            jellyfin.items(includeTypes = "Movie,Series", sort = LibrarySort.Rating, limit = 40, extra = mapOf("minCommunityRating" to 6.5), force = force).items
        }.getOrDefault(emptyList())
    }
    val newSeasons = async {
        runCatching { jellyfin.items(includeTypes = "Season", sort = LibrarySort.Added, limit = 24, force = force).items }.getOrDefault(emptyList())
    }
    val genres = async { VideoCatalog.sortGenres(jellyfin.genres(null, "Movie,Series")).take(6) }
    val sagas = async { runCatching { jellyfin.items(includeTypes = "BoxSet", limit = 1, force = force).items.isNotEmpty() }.getOrNull() }
    val favorites = async { runCatching { jellyfin.myList(limit = 30, force = force) }.getOrDefault(emptyList()) }
    val requests = async { runCatching { deps.horus.myRequests(force).take(15) }.getOrDefault(emptyList()) }
    val upcoming = async { runCatching { deps.horus.upcoming(HorusType.Movie).results.filter { it.backdrop != null }.take(15) }.getOrDefault(emptyList()) }
    val trending = async { runCatching { deps.horus.trendingAll().results.take(20) }.getOrDefault(emptyList()) }
    // Distributor rows configured by an administrator ("Netflix", "Disney+"…), only those with titles.
    val distributorRows = async {
        runCatching {
            deps.admin.distributors(force = force).filter { it.enabled }
                .map { d -> async { d to runCatching { deps.admin.titles(d, limit = 1, force = force).items }.getOrDefault(emptyList()) } }
                .map { it.await() }.filter { it.second.isNotEmpty() }
        }.getOrDefault(emptyList())
    }
    // Plugin sections and per-library "latest" rows load in parallel with everything else.
    val sectionRows = async {
        runCatching { sections.await() }.getOrDefault(emptyList()).map { section ->
            async {
                val items = runCatching { deps.plugins.homeSectionItems(section) }.getOrDefault(emptyList())
                HomeRow("section-${section.section}-${section.additionalData}", section.displayText, items)
            }
        }.map { it.await() }
    }
    val latestRows = async {
        views.await().filter { it.collectionType in setOf("movies", "tvshows", "music", "books", "boxsets") }.map { view ->
            async {
                val items = runCatching { jellyfin.latest(view.id, 20, force = force) }.getOrDefault(emptyList())
                HomeRow("latest-${view.id}", "Ajouts récents · ${view.name}", items, if (view.collectionType == "music") RowStyle.Square else RowStyle.Poster, viewId = view.id, types = typesFor(view.collectionType))
            }
        }.map { it.await() }
    }

    fun HomeRow.orCached(): HomeRow = if (items.isEmpty()) cachedRows[key] ?: this else this
    fun cachedRow(key: String, title: String, style: RowStyle = RowStyle.Poster, viewId: String? = null, types: String? = null) =
        // The cached row keeps its items but takes the current target (an older cache of « Ma liste »
        // pointed at the whole catalogue).
        cachedRows[key]?.copy(viewId = viewId, types = types) ?: HomeRow(key, title, emptyList(), style, viewId, types)

    // Stage 1: core rows, each bounded, so the top of the screen fills in fast.
    val resumeItems = resume.within(CORE_TIMEOUT_MS)
    val next = nextUp.within(CORE_TIMEOUT_MS)
    val freshItems = fresh.within(CORE_TIMEOUT_MS)
    val heroFetched = hero.within(CORE_TIMEOUT_MS)
    val coreRows = mutableListOf<HomeRow>()
    if (deps.plugins.moonfin.mergeContinueWatchingNextUp) {
        val merged = if (resumeItems == null && next == null) null else {
            val r = resumeItems.orEmpty()
            (r + next.orEmpty().filter { n -> r.none { it.seriesId != null && it.seriesId == n.seriesId } }).distinctBy { it.id }
        }
        coreRows += merged?.let { HomeRow("resume", "Reprendre la lecture", it, RowStyle.Wide) } ?: cachedRow("resume", "Reprendre la lecture", RowStyle.Wide)
    } else {
        coreRows += resumeItems?.let { HomeRow("resume", "Reprendre la lecture", it, RowStyle.Wide) } ?: cachedRow("resume", "Reprendre la lecture", RowStyle.Wide)
        coreRows += next?.let { HomeRow("nextup", "À suivre", it, RowStyle.Wide) } ?: cachedRow("nextup", "À suivre", RowStyle.Wide)
    }
    coreRows += freshItems?.let { HomeRow("fresh", "Nouveautés sur Nflix", it, viewId = "all", types = "Movie,Series") }
        ?: cachedRow("fresh", "Nouveautés sur Nflix", viewId = "all", types = "Movie,Series")
    // Billboard, else the last one seen, else the newest titles that have artwork.
    val billboard = heroFetched?.takeIf { it.items.isNotEmpty() }
        ?: cached?.takeIf { it.hero.isNotEmpty() }?.let { BillboardData(it.hero, it.badges) }
        ?: BillboardData(freshItems.orEmpty().filter { it.backdropTags.isNotEmpty() || it.parentBackdropTags.isNotEmpty() }.take(8))
    val heroItems = billboard.items
    heroItems.firstOrNull()?.let { first ->
        (jellyfin.backdrop(first, 1280) ?: jellyfin.primary(first, 900))?.let { url ->
            SingletonImageLoader.get(context).enqueue(ImageRequest.Builder(context).data(url).build())
        }
    }
    val coreKeys = coreRows.map { it.key }.toSet()
    // Rows not loaded yet keep their cached copy meanwhile.
    val pending = cached?.rows.orEmpty().filter { it.key !in coreKeys }
    emit(
        HomeData(
            heroItems,
            (coreRows + pending).filter { it.items.isNotEmpty() }.distinctBy { it.key },
            cached?.requests.orEmpty(), cached?.upcoming.orEmpty(), cached?.trending.orEmpty(), cached?.distributors.orEmpty(),
            billboard.badges,
            cached?.genres.orEmpty(), cached?.hasSagas == true,
        ),
    )
    Timber.i("Startup: home core rows in %d ms", System.currentTimeMillis() - started)

    // Stage 2: everything else; a row that times out keeps its cached copy.
    val rows = coreRows.toMutableList()
    rows += episodes.within(ROW_TIMEOUT_MS)?.let { HomeRow("episodes", "Nouveaux épisodes", it.distinctBy { e -> e.seriesId ?: e.id }, RowStyle.Wide) }
        ?: cachedRow("episodes", "Nouveaux épisodes", RowStyle.Wide)
    // Top 10: highest community rating among movies and series, unrated titles excluded.
    rows += topRated.within(ROW_TIMEOUT_MS)?.let { HomeRow("top", "Top 10 des mieux notés", it.filter { t -> (t.communityRating ?: 0.0) > 0 }.take(10), RowStyle.Top10) }
        ?: cachedRow("top", "Top 10 des mieux notés", RowStyle.Top10)
    rows += newSeasons.within(ROW_TIMEOUT_MS)?.let { HomeRow("seasons", "Nouvelles saisons", it.distinctBy { s -> s.seriesId ?: s.id }) }
        ?: cachedRow("seasons", "Nouvelles saisons")
    rows += favorites.within(ROW_TIMEOUT_MS)?.let { HomeRow("favorites", "Ma liste", it, viewId = MY_LIST, types = "Movie,Series") }
        ?: cachedRow("favorites", "Ma liste", viewId = MY_LIST, types = "Movie,Series")
    rows += sectionRows.within(ROW_TIMEOUT_MS)?.map { it.orCached() } ?: cached?.rows.orEmpty().filter { it.key.startsWith("section-") }
    rows += latestRows.within(ROW_TIMEOUT_MS)?.map { it.orCached() } ?: cached?.rows.orEmpty().filter { it.key.startsWith("latest-") }

    val result = HomeData(
        heroItems,
        rows.filter { it.items.isNotEmpty() }.distinctBy { it.key },
        requests.within(ROW_TIMEOUT_MS).orEmpty(),
        upcoming.within(ROW_TIMEOUT_MS).orEmpty(),
        trending.within(ROW_TIMEOUT_MS).orEmpty(),
        distributorRows.within(ROW_TIMEOUT_MS).orEmpty(),
        billboard.badges,
        genres.within(ROW_TIMEOUT_MS)?.takeIf { it.isNotEmpty() } ?: cached?.genres.orEmpty(),
        sagas.within(ROW_TIMEOUT_MS) ?: (cached?.hasSagas == true),
    )
    if (userId != null) HomeCache.write(context, result.toCache(userId))
    Timber.i("Startup: home complete in %d ms", System.currentTimeMillis() - started)
    result
}

@Composable
private fun HomeBillboard(items: List<Item>, badges: Map<String, HeroBadge>) {
    val deps = LocalDeps.current
    val navigator = LocalNavigator.current
    val scope = rememberCoroutineScope()
    val userData by deps.jellyfin.userDataChanges.collectAsState()
    val motion = rememberMotionAllowed()

    // The neighbour art is in cache before it fades in.
    val context = LocalContext.current.applicationContext
    LaunchedEffect(items) {
        items.take(3).forEach { item ->
            (deps.jellyfin.backdrop(item, 1280) ?: deps.jellyfin.primary(item, 900))?.let {
                SingletonImageLoader.get(context).enqueue(ImageRequest.Builder(context).data(it).build())
            }
        }
    }
    Billboard(
        count = items.size,
        onOpen = { index -> items.getOrNull(index)?.let { navigator.open(Route.Item(it.id, "hero/${it.id}")) } },
        height = HeroHeightDp.dp,
        art = { index ->
            val item = items.getOrNull(index) ?: return@Billboard
            NImage(
                deps.jellyfin.backdrop(item, 1280) ?: deps.jellyfin.primary(item, 900),
                Modifier.fillMaxSize(),
                placeholderIcon = null,
                description = item.name,
            )
        },
        // Themed corners (pumpkins, gifts, eggs…) under the billboard text and buttons.
        overArt = { org.jellyfin.mobile.nflix.ui.SeasonHeroCorners(Modifier.fillMaxSize(), active = motion) },
    ) { index ->
        val current = items.getOrNull(index) ?: return@Billboard
        val item = userData[current.id]?.let { current.copy(userData = it) } ?: current
        Column(Modifier.fillMaxWidth().padding(horizontal = Ds.Gutter).padding(bottom = 10.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            badges[item.id]?.let { BillboardBadge(it) }
            val logo = deps.jellyfin.logo(item)
            if (logo != null) {
                NImage(logo, Modifier.fillMaxWidth(0.72f).height(90.dp), contentScale = ContentScale.Fit, description = item.name, placeholderIcon = null, background = Color.Transparent)
            } else {
                Text(item.name, style = MaterialTheme.typography.displaySmall, fontWeight = FontWeight.Black, textAlign = TextAlign.Center, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
            Spacer(Modifier.height(8.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                item.communityRating?.takeIf { it > 0 }?.let {
                    Icon(Icons.Rounded.Star, null, tint = Color.White, modifier = Modifier.size(14.dp))
                    Spacer(Modifier.width(3.dp))
                    Text(String.format(org.jellyfin.mobile.nflix.i18n.I18n.locale, "%.1f", it), style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
                    Text("  •  ", style = MaterialTheme.typography.labelMedium, color = Nflix.Red)
                }
                Text(
                    listOfNotNull(item.genres.take(2).joinToString("  •  ").ifBlank { null }, item.year?.toString(), formatRuntime(item.runtimeMinutes))
                        .joinToString("  •  "),
                    style = MaterialTheme.typography.labelMedium, color = Nflix.Text.copy(alpha = 0.9f), maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
            }
            Spacer(Modifier.height(12.dp))
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                RoundIconButton(Icons.Rounded.Info, "Infos", { navigator.open(Route.Item(item.id, "hero/${item.id}")) }, size = 46.dp)
                val playLabel = if (item.progress > 0f) "Reprendre" else "Lecture"
                if (org.jellyfin.mobile.nflix.ui.NflixSeason.theme.isSeasonal && org.jellyfin.mobile.nflix.ui.NflixSeason.decorations) {
                    Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                        org.jellyfin.mobile.nflix.ui.SeasonPlayButton(playLabel, onClick = { deps.play(scope, item, navigator = navigator) })
                    }
                } else {
                    PillButton(playLabel, { deps.play(scope, item, navigator = navigator) }, Modifier.weight(1f), Icons.Rounded.PlayArrow, PillStyle.White)
                }
                val favorite = item.userData?.inMyList == true
                RoundIconButton(if (favorite) Icons.Rounded.Check else Icons.Rounded.Add, "Ma liste", { scope.launch { deps.jellyfin.setInMyList(item, !favorite) } }, size = 46.dp)
            }
            if (item.progress > 0f) {
                Spacer(Modifier.height(10.dp))
                Box(Modifier.width(140.dp).height(3.dp).clip(CircleShape).background(Color.White.copy(alpha = 0.25f))) {
                    Box(Modifier.fillMaxHeight().fillMaxWidth(item.progress).background(Nflix.Red))
                }
            }
        }
    }
}

/** A big premiere gets a loud red label, the others a quiet chip. */
@Composable
private fun BillboardBadge(badge: HeroBadge) {
    Text(
        badge.text.uppercase(org.jellyfin.mobile.nflix.i18n.I18n.locale),
        style = if (badge.big) MaterialTheme.typography.titleSmall else MaterialTheme.typography.labelSmall,
        fontWeight = FontWeight.Black,
        color = Color.White,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier.padding(bottom = 8.dp).clip(RoundedCornerShape(6.dp))
            .background(if (badge.big) Nflix.Red else Color.Black.copy(alpha = 0.6f))
            .padding(horizontal = if (badge.big) 14.dp else 8.dp, vertical = if (badge.big) 6.dp else 3.dp),
    )
}


private val releaseFormat = DateTimeFormatter.ofPattern("d MMMM", org.jellyfin.mobile.nflix.i18n.I18n.locale)

/** Upcoming theatrical release from Horus, shown as a trailer-like wide card. */
@Composable
private fun UpcomingCard(media: HorusMedia) {
    val navigator = LocalNavigator.current
    val release = media.date?.let { runCatching { LocalDate.parse(it) }.getOrNull() }
    ArtworkCard(
        title = media.title,
        imageUrl = media.backdrop,
        onClick = { navigator.open(Route.HorusDetail(media.type, media.id)) },
        caption = listOfNotNull(release?.let { "Sortie le ${releaseFormat.format(it)}" }, media.genres.take(2).joinToString(" · ").ifBlank { null }).joinToString(" · "),
        playable = false,
    ) {
        HorusStatusBadge(media.status, Modifier.align(Alignment.TopEnd).padding(8.dp))
    }
}

@Composable
private fun RequestMiniCard(request: HorusRequest) {
    val navigator = LocalNavigator.current
    val media = request.media
    Column(Modifier.fillMaxWidth().pressable({
        val jellyfinId = media.jellyfinId
        if (jellyfinId != null && media.status == HorusStatus.Available) navigator.open(Route.Item(jellyfinId))
        else navigator.open(Route.HorusRequests)
    })) {
        Box(Modifier.fillMaxWidth().aspectRatio(if (request.type == HorusType.Music) 1f else 2f / 3f).clip(RoundedCornerShape(8.dp)).border(1.dp, Nflix.Outline, RoundedCornerShape(8.dp))) {
            NImage(media.poster, Modifier.fillMaxSize(), description = media.title)
            HorusStatusBadge(media.status, Modifier.align(Alignment.TopStart).padding(6.dp))
            request.progress?.let { progress ->
                Box(Modifier.align(Alignment.BottomCenter).fillMaxWidth().background(Color.Black.copy(alpha = 0.7f)).padding(6.dp)) {
                    Column {
                        Text("${(progress * 100).toInt()} %", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold, color = Color.White)
                        Spacer(Modifier.height(3.dp))
                        Box(Modifier.fillMaxWidth().height(3.dp).clip(CircleShape).background(Color.White.copy(alpha = 0.2f))) {
                            Box(Modifier.fillMaxHeight().fillMaxWidth(progress).background(Nflix.Red))
                        }
                    }
                }
            }
        }
        Spacer(Modifier.height(6.dp))
        Text(media.title.ifBlank { request.type.label }, style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(
            if (request.downloading) "Téléchargement" else request.statusLabel,
            style = MaterialTheme.typography.bodySmall, color = if (request.downloading) Nflix.Info else Nflix.Muted, maxLines = 1,
        )
    }
}

/** Logo, cast, search and profile, then the filters on one line. */
@Composable
private fun HomeHeader(filter: HomeFilter, scrolled: Boolean, onFilter: (HomeFilter) -> Unit) {
    val deps = LocalDeps.current
    val navigator = LocalNavigator.current
    var castRemote by remember { mutableStateOf(false) }
    Box(Modifier.fillMaxWidth()) {
        // Themed sky (moon, stars, fireworks, corner decorations) behind the header; paused once scrolled away.
        val decorAlpha by animateFloatAsState(if (scrolled) 0f else 1f, tween(400), label = "header-decor")
        org.jellyfin.mobile.nflix.ui.SeasonHeader(Modifier.matchParentSize().graphicsLayer { this.alpha = decorAlpha }, active = !scrolled)
        Column(Modifier.statusBarsPadding().fillMaxWidth().padding(top = 6.dp, bottom = 8.dp)) {
            Row(
                Modifier.fillMaxWidth().padding(start = Ds.Gutter, end = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                org.jellyfin.mobile.nflix.ui.AnimatedNflixLogo(deps.plugins.serverLogoUrl, compact = scrolled)
                Spacer(Modifier.weight(1f))
                Box(Modifier.size(40.dp).clip(CircleShape).background(Color.White.copy(alpha = 0.14f)), contentAlignment = Alignment.Center) {
                    org.jellyfin.mobile.nflix.ui.CastButton(deps.cast, onOpenRemote = { castRemote = true })
                }
                RoundIconButton(Icons.Rounded.Search, "Rechercher", { navigator.open(Route.Search) })
                ProfileAvatarButton()
            }
            val theme = org.jellyfin.mobile.nflix.ui.NflixSeason.theme
            val glow = theme.isSeasonal && org.jellyfin.mobile.nflix.ui.NflixSeason.decorations
            FillChips(
                HomeFilter.entries, filter, { it.label }, onFilter,
                modifier = Modifier.padding(top = 6.dp),
                modifierOf = { if (glow && it == filter) Modifier.seasonChipGlow(theme) else Modifier },
            )
        }
    }
    if (castRemote) org.jellyfin.mobile.nflix.ui.CastRemoteSheet(deps.cast) { castRemote = false }
}

/** Authentik order: attributes.avatar (relayed by Mira), then initials. Never an empty circle. */
@Composable
internal fun Avatar() {
    val deps = LocalDeps.current
    val name = deps.session.miraName ?: deps.session.userName
    // The Mira Connect photo of the account from the Auth plugin (falls back on the session token's picture).
    org.jellyfin.mobile.nflix.ui.ProfilePicture(
        deps.session.userId,
        org.jellyfin.mobile.nflix.MiraProfile.safeAvatar(deps.session.miraAvatar),
        Modifier.size(34.dp).clip(CircleShape).background(Nflix.Red),
    ) {
        Text(org.jellyfin.mobile.nflix.MiraProfile.initials(name), style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold, color = Color.White)
    }
}

@Composable
internal fun ProfileAvatarButton() {
    val navigator = LocalNavigator.current
    Box {
        IconButton(onClick = { navigator.open(Route.Profile) }) { Avatar() }
        if (org.jellyfin.mobile.nflix.family.FamilyBadges.total > 0) {
            Box(Modifier.align(Alignment.TopEnd).padding(8.dp).size(9.dp).clip(CircleShape).background(Nflix.Red))
        }
    }
}

/** Latest Mira announcement (a pinned one first). */
@Composable
private fun NoticeBanner() {
    val deps = LocalDeps.current
    val navigator = LocalNavigator.current
    val notices by deps.plugins.notices.collectAsState()
    val dismissed by deps.plugins.dismissed.collectAsState()
    val visible = notices.filter { it.id !in dismissed }
    val notice = visible.firstOrNull { it.pinned } ?: visible.firstOrNull() ?: return
    val shape = RoundedCornerShape(14.dp)
    Row(
        Modifier.padding(horizontal = Ds.Gutter, vertical = 4.dp).fillMaxWidth().clip(shape)
            .background(Nflix.RedDeep.copy(alpha = 0.22f)).border(1.dp, Nflix.Red.copy(alpha = 0.35f), shape)
            .clickable { navigator.open(Route.Notices) }.heightIn(min = 52.dp).padding(start = 13.dp, end = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.Rounded.Campaign, null, tint = Nflix.Red, modifier = Modifier.size(20.dp))
        Column(Modifier.weight(1f).padding(horizontal = 11.dp, vertical = 7.dp)) {
            Text(notice.title, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text("Annonce Mira", style = MaterialTheme.typography.bodySmall, color = Ds.Secondary, maxLines = 1)
        }
        if (notice.dismissible) IconButton(onClick = { deps.plugins.dismiss(notice) }) { Icon(Icons.Rounded.Close, "Masquer", tint = Ds.Secondary) }
        else Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null, tint = Ds.Secondary, modifier = Modifier.padding(end = 8.dp))
    }
}

/** Glowing accent ring of the featured category chip in a seasonal theme. */
private fun Modifier.seasonChipGlow(theme: org.jellyfin.mobile.nflix.ui.NflixSeasonTheme): Modifier =
    seasonGlow(1f, CircleShape, theme.accent, breathing = true)
