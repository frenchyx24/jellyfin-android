package org.jellyfin.mobile.nflix.ui.screens

import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.lazy.grid.items as gridItems
import androidx.compose.material3.CircularProgressIndicator
import org.jellyfin.mobile.nflix.ui.design.ResumeCard
import org.jellyfin.mobile.nflix.ui.design.posterRowSection
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import org.jellyfin.mobile.nflix.i18n.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.text.style.TextAlign
import org.jellyfin.mobile.nflix.ui.design.Billboard
import org.jellyfin.mobile.nflix.ui.design.Ds
import org.jellyfin.mobile.nflix.ui.design.FillChips
import org.jellyfin.mobile.nflix.ui.design.PageHeader
import org.jellyfin.mobile.nflix.ui.design.PillButton
import org.jellyfin.mobile.nflix.ui.design.PillStyle
import org.jellyfin.mobile.nflix.ui.design.RoundIconButton
import org.jellyfin.mobile.nflix.ui.design.redGlow
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.withLock
import org.jellyfin.mobile.nflix.data.Item
import org.jellyfin.mobile.nflix.data.LibrarySort
import org.jellyfin.mobile.nflix.data.VideoCatalog
import org.jellyfin.mobile.nflix.ui.AppDeps
import org.jellyfin.mobile.nflix.ui.ContentBottomPadding
import org.jellyfin.mobile.nflix.ui.EmptyState
import org.jellyfin.mobile.nflix.ui.Load
import org.jellyfin.mobile.nflix.ui.LocalDeps
import org.jellyfin.mobile.nflix.ui.LocalNavigator
import org.jellyfin.mobile.nflix.ui.NImage
import org.jellyfin.mobile.nflix.ui.Nflix
import org.jellyfin.mobile.nflix.ui.PosterCard
import org.jellyfin.mobile.nflix.ui.Route
import org.jellyfin.mobile.nflix.ui.Skeleton
import org.jellyfin.mobile.nflix.ui.SkeletonRow
import org.jellyfin.mobile.nflix.ui.appear
import org.jellyfin.mobile.nflix.ui.rememberLoad
import org.jellyfin.mobile.nflix.ui.value

internal enum class VideoSection(val title: String) { ForYou("Pour vous"), Movies("Films"), Series("Séries"), Anime("Animés") }

private enum class GenreSort(val label: String, val sort: LibrarySort) { Recent("Récents", LibrarySort.Added), Rating("Mieux notés", LibrarySort.Rating), Name("A–Z", LibrarySort.Name) }

private enum class ShelfStyle { Poster, Wide }

private data class Shelf(val key: String, val title: String, val items: List<Item>, val style: ShelfStyle = ShelfStyle.Poster, val seeAll: Route? = null)

private data class SectionData(val hero: List<Item>, val shelves: List<Shelf>, val genres: List<String>)

/** Libraries and the anime catalogue, shared by every section. */
private class VideoContext(val movieView: Item?, val seriesView: Item?, val animeView: Item?, val anime: List<Item>) {
    val animeIds: Set<String> = anime.mapTo(HashSet()) { it.id }
    fun isAnime(item: Item) = item.id in animeIds || item.seriesId in animeIds || VideoCatalog.isAnime(item)
}

private object VideoCache {
    private const val TTL = 2 * 60_000L
    @Volatile private var context: Pair<Long, VideoContext>? = null
    private val sections = java.util.concurrent.ConcurrentHashMap<VideoSection, Pair<Long, SectionData>>()

    suspend fun context(deps: AppDeps, force: Boolean): VideoContext {
        context?.takeIf { !force && System.currentTimeMillis() - it.first < TTL }?.let { return it.second }
        val repo = deps.jellyfin
        val views = repo.views(force)
        val animeView = views.firstOrNull { it.collectionType in setOf("tvshows", "movies", "mixed", null) && VideoCatalog.isAnimeLibrary(it) }
        val movieView = views.firstOrNull { it.collectionType == "movies" && it.id != animeView?.id }
        val seriesView = views.firstOrNull { it.collectionType == "tvshows" && it.id != animeView?.id }
        // "Anime" and "Animation" titles of every library, then only Japanese animation…
        val recognised = runCatching {
            repo.items(includeTypes = "Movie,Series", sort = LibrarySort.Added, genre = "Anime|Animé|Animation", limit = 500, force = force).items.filter(VideoCatalog::isAnime)
        }.getOrDefault(emptyList())
        // …plus everything in the anime library, tagged or not.
        val library = animeView?.let { view ->
            runCatching { repo.items(parentId = view.id, includeTypes = "Movie,Series", sort = LibrarySort.Added, limit = 400, force = force).items }.getOrDefault(emptyList())
        }.orEmpty()
        val anime = (recognised + library).distinctBy { it.id }
        return VideoContext(movieView, seriesView, animeView, anime).also { context = System.currentTimeMillis() to it }
    }

    fun cached(section: VideoSection): SectionData? = sections[section]?.second

    private val locks = java.util.concurrent.ConcurrentHashMap<VideoSection, kotlinx.coroutines.sync.Mutex>()

    /** One load per section at a time: the genre selector and the page share the same request. */
    suspend fun section(deps: AppDeps, section: VideoSection, force: Boolean): SectionData {
        sections[section]?.takeIf { !force && System.currentTimeMillis() - it.first < TTL }?.let { return it.second }
        val lock = locks.getOrPut(section) { kotlinx.coroutines.sync.Mutex() }
        return lock.withLock {
            sections[section]?.takeIf { !force && System.currentTimeMillis() - it.first < TTL }?.second
                ?: loadSection(deps, context(deps, force), section, force).also { sections[section] = System.currentTimeMillis() to it }
        }
    }
}

private fun heroOf(vararg lists: List<Item>): List<Item> =
    lists.flatMap { it.take(4) }.distinctBy { it.id }.filter { it.backdropTags.isNotEmpty() || it.parentBackdropTags.isNotEmpty() }.take(6)

private suspend fun loadSection(deps: AppDeps, ctx: VideoContext, section: VideoSection, force: Boolean): SectionData = coroutineScope {
    val repo = deps.jellyfin
    val resume = async { runCatching { repo.resume("Video", 30, force) }.getOrDefault(emptyList()) }
    val nextUp = async { runCatching { repo.nextUp(30, force) }.getOrDefault(emptyList()) }
    when (section) {
        VideoSection.Movies, VideoSection.Series -> {
            val movies = section == VideoSection.Movies
            val type = if (movies) "Movie" else "Series"
            val parent = if (movies) ctx.movieView?.id else ctx.seriesView?.id
            val fresh = async { repo.items(parentId = parent, includeTypes = type, sort = LibrarySort.Added, limit = 48, force = force).items.filterNot(ctx::isAnime).take(24) }
            val top = async {
                repo.items(parentId = parent, includeTypes = type, sort = LibrarySort.Rating, limit = 48, extra = mapOf("minCommunityRating" to 7), force = force).items.filterNot(ctx::isAnime).take(24)
            }
            val genres = mergedGenres(VideoCatalog.sortGenres(repo.genres(parent, type))).map { it.second }
            val genreShelves = genres.take(6).map { genre ->
                async {
                    val items = runCatching { repo.items(parentId = parent, includeTypes = type, sort = LibrarySort.Random, genre = genre, limit = 36, force = force).items }.getOrDefault(emptyList())
                    Shelf("genre-$genre", genreLabel(genre), items.filterNot(ctx::isAnime).take(20))
                }
            }
            val freshItems = fresh.await()
            val topItems = top.await()
            val resumeItems = resume.await().filter { (if (movies) it.type == "Movie" else it.type == "Episode") && !ctx.isAnime(it) }
            val shelves = buildList {
                add(Shelf("resume", "Reprendre", resumeItems, ShelfStyle.Wide))
                if (!movies) add(Shelf("next", "À suivre", nextUp.await().filterNot(ctx::isAnime), ShelfStyle.Wide))
                add(Shelf("fresh", if (movies) "Nouveaux films" else "Nouvelles séries", freshItems, seeAll = parent?.let { Route.Browse(it, if (movies) "Films" else "Séries", type) }))
                add(Shelf("top", if (movies) "Les mieux notés" else "Séries incontournables", topItems))
                addAll(genreShelves.awaitAll())
            }
            SectionData(heroOf(freshItems, topItems), shelves, genres)
        }
        VideoSection.Anime -> {
            val pool = ctx.anime
            val frequency = pool.flatMap { it.genres }.filterNot { VideoCatalog.isAnimeLabel(it) || VideoCatalog.isAnimation(it) }
                .groupingBy(VideoCatalog::normalize).eachCount()
            val genres = VideoCatalog.sortGenres(pool.flatMap { it.genres }.filterNot(VideoCatalog::isAnimation))
                .sortedByDescending { frequency[VideoCatalog.normalize(it)] ?: 0 }
                .let { sorted -> mergedGenres(sorted).map { it.second } }
            val top = pool.sortedByDescending { it.communityRating ?: 0.0 }.take(24)
            val shelves = buildList {
                add(Shelf("resume", "Reprendre", resume.await().filter(ctx::isAnime), ShelfStyle.Wide))
                add(Shelf("next", "Épisodes suivants", nextUp.await().filter(ctx::isAnime), ShelfStyle.Wide))
                add(Shelf("fresh", "Nouveaux animés", pool.take(24), seeAll = ctx.animeView?.let { Route.Browse(it.id, it.name, "Movie,Series") }))
                add(Shelf("series", "Séries animées", pool.filter { it.type == "Series" }.take(24)))
                add(Shelf("movies", "Films d’animation japonais", pool.filter { it.type == "Movie" }.take(24)))
                add(Shelf("top", "Les mieux notés", top))
                genres.take(6).forEach { genre -> add(Shelf("genre-$genre", genreLabel(genre), pool.filter { VideoCatalog.hasGenre(it, genre) }.shuffled().take(20))) }
            }
            SectionData(heroOf(pool, top), shelves, genres)
        }
        VideoSection.ForYou -> {
            val movies = async { repo.items(parentId = ctx.movieView?.id, includeTypes = "Movie", sort = LibrarySort.Added, limit = 36, force = force).items.filterNot(ctx::isAnime).take(20) }
            val series = async { repo.items(parentId = ctx.seriesView?.id, includeTypes = "Series", sort = LibrarySort.Added, limit = 36, force = force).items.filterNot(ctx::isAnime).take(20) }
            val top = async {
                repo.items(includeTypes = "Movie,Series", sort = LibrarySort.Rating, limit = 40, extra = mapOf("minCommunityRating" to 7.5), force = force).items.filterNot(ctx::isAnime).take(20)
            }
            val resumeItems = resume.await()
            val shelves = listOf(
                Shelf("resume", "Reprendre", resumeItems, ShelfStyle.Wide),
                Shelf("next", "À suivre", nextUp.await(), ShelfStyle.Wide),
                Shelf("movies", "Films récents", movies.await(), seeAll = ctx.movieView?.let { Route.Browse(it.id, "Films", "Movie") }),
                Shelf("series", "Séries récentes", series.await(), seeAll = ctx.seriesView?.let { Route.Browse(it.id, "Séries", "Series") }),
                Shelf("anime", "Animés", ctx.anime.take(20)),
                Shelf("top", "Les incontournables", top.await()),
            )
            SectionData(heroOf(movies.await(), series.await(), ctx.anime), shelves, emptyList())
        }
    }
}

private suspend fun loadGenre(deps: AppDeps, section: VideoSection, genre: String, sort: GenreSort): List<Item> {
    val ctx = VideoCache.context(deps, false)
    if (section == VideoSection.Anime) {
        val items = ctx.anime.filter { VideoCatalog.hasGenre(it, genre) }
        return when (sort) {
            GenreSort.Recent -> items
            GenreSort.Rating -> items.sortedByDescending { it.communityRating ?: 0.0 }
            GenreSort.Name -> items.sortedBy { VideoCatalog.normalize(it.name) }
        }
    }
    val movies = section == VideoSection.Movies
    return deps.jellyfin.items(
        parentId = if (movies) ctx.movieView?.id else ctx.seriesView?.id,
        includeTypes = if (movies) "Movie" else "Series",
        sort = sort.sort,
        genre = genre,
        limit = 240,
    ).items.filterNot(ctx::isAnime)
}

@Composable
fun VideoHomeScreen() {
    val navigator = LocalNavigator.current
    var section by rememberSaveable { mutableStateOf(VideoSection.ForYou) }
    Column(Modifier.fillMaxSize().redGlow().statusBarsPadding()) {
        PageHeader("Vidéos") {
            RoundIconButton(Icons.Rounded.Search, "Rechercher", { navigator.open(Route.Search) })
            ProfileAvatarButton()
        }
        FillChips(VideoSection.entries, section, { it.title }, { section = it }, Modifier.padding(bottom = 6.dp))
        VideoSectionPane(section)
    }
}

/** One video section (billboard, shelves, genre selector), under the header of the caller. */
@Composable
internal fun VideoSectionPane(section: VideoSection) {
    val deps = LocalDeps.current
    var genre by rememberSaveable(section) { mutableStateOf<String?>(null) }
    var wholeLibrary by rememberSaveable(section) { mutableStateOf(false) }
    var genreSheet by remember { mutableStateOf(false) }
    // Genres of the visible section, for the selector (cached, so switching back is instant).
    val genres = rememberLoad("video-genres", section, initial = VideoCache.cached(section)?.genres) { force -> VideoCache.section(deps, section, force).genres }.value.orEmpty()

    if (genreSheet) GenreSheet(section, genres, genre, onPick = { genre = it; genreSheet = false }, onDismiss = { genreSheet = false })

    Column(Modifier.fillMaxSize()) {
        if (section != VideoSection.ForYou) {
            FillChips(
                options = listOf(false, true),
                selected = wholeLibrary,
                label = { if (it) "Toute la bibliothèque" else "À la une" },
                onSelect = { wholeLibrary = it },
                modifier = Modifier.padding(bottom = 6.dp),
                perRow = 2,
            )
        }
        if (section != VideoSection.ForYou && wholeLibrary) {
            WholeLibrary(section)
            return@Column
        }
        if (section != VideoSection.ForYou) GenreSelector(genres, genre, onOpen = { genreSheet = true }, onPick = { genre = if (genre == it) null else it })
        AnimatedContent(
            targetState = section to genre,
            transitionSpec = { fadeIn(tween(260, delayMillis = 40)) togetherWith fadeOut(tween(180)) },
            label = "video-page",
            modifier = Modifier.fillMaxSize(),
        ) { (current, currentGenre) ->
            if (currentGenre == null) SectionPage(current) else GenrePage(current, currentGenre) { genre = null }
        }
    }
}

/** Every title of the section, latest additions first; BrowseGrid brings the sort and filters. */
@Composable
private fun WholeLibrary(section: VideoSection) {
    val deps = LocalDeps.current
    val navigator = LocalNavigator.current
    val ctx = rememberLoad("video-context", section) { force -> VideoCache.context(deps, force) }.value
    if (ctx == null) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator(color = Nflix.Red) }
        return
    }
    val (view, types) = when (section) {
        VideoSection.Movies -> ctx.movieView to "Movie"
        VideoSection.Series -> ctx.seriesView to "Series"
        else -> ctx.animeView to "Movie,Series"
    }
    if (section != VideoSection.Anime || view != null) {
        BrowseGrid(viewId = view?.id, types = types, key = "whole-${section.name}")
        return
    }
    // No anime library on the server: the titles recognised as anime, already newest first.
    LazyVerticalGrid(
        columns = GridCells.Adaptive(108.dp),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = ContentBottomPadding),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
        modifier = Modifier.fillMaxSize(),
    ) {
        gridItems(ctx.anime, key = { it.id }) { item ->
            val origin = "whole-anime/${item.id}"
            PosterCard(item = item, imageUrl = deps.jellyfin.primary(item, 300), origin = origin, onClick = { navigator.open(Route.Item(item.id, origin)) })
        }
    }
}

private const val ALL_GENRES = ""

/** The mini selector: a "Genres" chip for the full list plus the most common genres one tap away. */
@Composable
private fun GenreSelector(genres: List<String>, selected: String?, onOpen: () -> Unit, onPick: (String) -> Unit) {
    val quick = genres.take(7)
    val match = quick.firstOrNull { VideoCatalog.normalize(it) == selected?.let(VideoCatalog::normalize) }
    // One scrolling line: wrapped chips pushed the billboard half off the screen.
    Row(
        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        NChip(if (selected != null && match == null) genreLabel(selected) else "Genres…", selected != null && match == null) { onOpen() }
        quick.forEach { genre -> NChip(genreLabel(genre), genre == match) { onPick(genre) } }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun GenreSheet(section: VideoSection, genres: List<String>, selected: String?, onPick: (String?) -> Unit, onDismiss: () -> Unit) {
    val sheet = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheet, containerColor = Nflix.SurfaceHigh) {
        Column(Modifier.fillMaxWidth().navigationBarsPadding().padding(start = 20.dp, end = 20.dp, bottom = 24.dp)) {
            Text("Genres · ${section.title}", style = MaterialTheme.typography.headlineSmall)
            Spacer(Modifier.height(14.dp))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                GenreChip("Tous", selected == null, 0) { onPick(null) }
                genres.forEachIndexed { index, genre -> GenreChip(genreLabel(genre), VideoCatalog.normalize(genre) == selected?.let(VideoCatalog::normalize), index + 1) { onPick(genre) } }
            }
            if (genres.isEmpty()) Text("Aucun genre dans cette section.", color = Nflix.Muted, modifier = Modifier.padding(top = 8.dp))
        }
    }
}

@Composable
private fun GenreChip(label: String, selected: Boolean, index: Int, onClick: () -> Unit) {
    Text(
        label,
        style = MaterialTheme.typography.labelLarge,
        color = if (selected) Color.White else Nflix.Text,
        modifier = Modifier.appear((index * 18).coerceAtMost(360)).clip(RoundedCornerShape(12.dp)).background(if (selected) Nflix.Red else Nflix.Surface)
            .clickable(onClick = onClick).padding(horizontal = 14.dp, vertical = 10.dp),
    )
}

@Composable
private fun SectionPage(section: VideoSection) {
    val deps = LocalDeps.current
    val navigator = LocalNavigator.current
    val userData by deps.jellyfin.userDataChanges.collectAsState()
    val load = rememberLoad("video-section", section, initial = VideoCache.cached(section)) { force -> VideoCache.section(deps, section, force) }
    val data = load.value
    when {
        load is Load.Failed && data == null -> EmptyState(Icons.Rounded.Info, "Vidéothèque indisponible", load.message)
        data == null -> Column {
            Skeleton(Modifier.fillMaxWidth().height(420.dp), RoundedCornerShape(0.dp))
            SkeletonRow(3, 108.dp, 2f / 3f)
        }
        data.hero.isEmpty() && data.shelves.all { it.items.isEmpty() } -> EmptyState(
            Icons.Rounded.Info,
            if (section == VideoSection.Anime) "Aucun animé trouvé" else "Rien à afficher",
            if (section == VideoSection.Anime) "Ajoutez le genre « Anime » ou une bibliothèque « Animés » sur le serveur." else "Ajoutez des contenus à votre bibliothèque.",
        )
        else -> LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = ContentBottomPadding)) {
            if (data.hero.isNotEmpty()) item(key = "hero") { SectionBillboard(data.hero, section) }
            data.shelves.forEach { shelf ->
                val openAll = shelf.seeAll?.let { route -> { navigator.open(route) } }
                fun merged(base: Item) = userData[base.id]?.let { base.copy(userData = it) } ?: base
                when (shelf.style) {
                    ShelfStyle.Wide -> posterRowSection(shelf.key, shelf.title, shelf.items, { it.id }, openAll) { base, _ ->
                        val item = merged(base)
                        val scope = rememberCoroutineScope()
                        val origin = "video-${shelf.key}-${item.id}"
                        ResumeCard(
                            title = item.seriesName ?: item.name,
                            imageUrl = deps.jellyfin.poster(item),
                            progress = item.progress,
                            onClick = { deps.play(scope, item, navigator = navigator) },
                            onInfo = { navigator.open(Route.Item(item.id, origin)) },
                            onMenu = { org.jellyfin.mobile.nflix.ui.ItemMenu.show(item) },
                            caption = item.episodeLabel,
                            origin = origin,
                        )
                    }
                    ShelfStyle.Poster -> posterRowSection(shelf.key, shelf.title, shelf.items, { it.id }, openAll) { base, _ ->
                        val item = merged(base)
                        val origin = "video-${shelf.key}-${item.id}"
                        PosterCard(
                            item = item,
                            imageUrl = deps.jellyfin.primary(item, 360),
                            origin = origin,
                            onClick = { navigator.open(Route.Item(item.id, origin)) },
                            modifier = Modifier.fillMaxWidth(),
                            width = Dp.Unspecified,
                            subtitle = null,
                            showTitle = false,
                            typeLabel = when {
                                section == VideoSection.ForYou && shelf.key == "anime" -> null
                                section != VideoSection.Anime && VideoCatalog.isAnime(item) -> "ANIMÉ"
                                section == VideoSection.Anime || section == VideoSection.ForYou -> if (item.type == "Series") "SÉRIE" else null
                                else -> null
                            },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun GenrePage(section: VideoSection, genre: String, onClear: () -> Unit) {
    val deps = LocalDeps.current
    val navigator = LocalNavigator.current
    var sort by rememberSaveable(section, genre) { mutableStateOf(GenreSort.Recent) }
    val load = rememberLoad("video-genre", section, genre, sort) { loadGenre(deps, section, genre, sort) }
    var shown by remember(section, genre) { mutableStateOf<List<Item>?>(null) }
    load.value?.let { shown = it }
    val items = shown
    LazyVerticalGrid(
        columns = GridCells.Fixed(3),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = ContentBottomPadding),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        item(span = { GridItemSpan(maxLineSpan) }, key = "genre-header") {
            Column(Modifier.padding(top = 6.dp, bottom = 4.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(section.title.uppercase(), style = MaterialTheme.typography.labelMedium, color = Nflix.Red, fontWeight = FontWeight.Black)
                        Text(genreLabel(genre), style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Black)
                        Text(items?.let { "${it.size} titre${if (it.size > 1) "s" else ""}" } ?: "Chargement…", style = MaterialTheme.typography.bodySmall, color = Nflix.Muted)
                    }
                    IconButton(onClick = onClear, modifier = Modifier.clip(CircleShape).background(Nflix.SurfaceHigh)) { Icon(Icons.Rounded.Close, "Retirer le genre") }
                }
                Row(Modifier.padding(top = 10.dp).clip(RoundedCornerShape(10.dp)).background(Nflix.Surface).padding(3.dp)) {
                    GenreSort.entries.forEach { option ->
                        val chosen = option == sort
                        val background by animateColorAsState(if (chosen) Nflix.SurfaceHigh else Color.Transparent, tween(200), label = "sort-bg")
                        Text(
                            option.label,
                            style = MaterialTheme.typography.labelMedium,
                            color = if (chosen) Nflix.Text else Nflix.Muted,
                            modifier = Modifier.clip(RoundedCornerShape(8.dp)).background(background).clickable { sort = option }.padding(horizontal = 12.dp, vertical = 7.dp),
                        )
                    }
                }
            }
        }
        when {
            items == null && load is Load.Failed -> item(span = { GridItemSpan(maxLineSpan) }) { EmptyState(Icons.Rounded.Info, "Chargement impossible", load.message) }
            items == null -> items(9, key = { "sk-$it" }) { Skeleton(Modifier.fillMaxWidth().height(160.dp)) }
            items.isEmpty() -> item(span = { GridItemSpan(maxLineSpan) }) { EmptyState(Icons.Rounded.Info, "Aucun titre", "Rien en ${genreLabel(genre)} dans ${section.title.lowercase()}.") }
            else -> items(items, key = { it.id }) { item ->
                val origin = "genre-${item.id}"
                PosterCard(
                    item, deps.jellyfin.primary(item, 300), origin, { navigator.open(Route.Item(item.id, origin)) },
                    modifier = Modifier.animateItem().fillMaxWidth().appear(),
                    width = Dp.Unspecified,
                    typeLabel = if (item.type == "Series" && section == VideoSection.Anime) "SÉRIE" else null,
                )
            }
        }
    }
}

/** Billboard of a video section, with the title logo when the server has one. */
@Composable
private fun SectionBillboard(items: List<Item>, section: VideoSection) {
    val deps = LocalDeps.current
    val navigator = LocalNavigator.current
    val scope = rememberCoroutineScope()
    fun open(item: Item) = navigator.open(Route.Item(item.id, "video-hero-${item.id}"))
    Billboard(
        count = items.size,
        onOpen = { index -> items.getOrNull(index)?.let(::open) },
        height = 430.dp,
        art = { index ->
            val item = items.getOrNull(index) ?: return@Billboard
            NImage(deps.jellyfin.backdrop(item, 1280), Modifier.fillMaxSize(), description = item.name)
        },
        overArt = { org.jellyfin.mobile.nflix.ui.SeasonalParticles(Modifier.fillMaxSize(), intensity = 0.45f) },
    ) { index ->
        val item = items.getOrNull(index) ?: return@Billboard
        Column(Modifier.fillMaxWidth().padding(horizontal = Ds.Gutter).padding(bottom = 10.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                when {
                    section == VideoSection.Anime || VideoCatalog.isAnime(item) -> "ANIMÉ"
                    item.type == "Series" -> "SÉRIE"
                    else -> "FILM"
                },
                style = MaterialTheme.typography.labelMedium, color = Nflix.Red, fontWeight = FontWeight.Black,
            )
            val logo = deps.jellyfin.logo(item, 600)
            if (logo != null) {
                NImage(logo, Modifier.height(78.dp).fillMaxWidth(0.72f), contentScale = ContentScale.Fit, description = item.name, placeholderIcon = null, background = Color.Transparent)
            } else {
                Text(item.name, style = MaterialTheme.typography.headlineLarge, fontWeight = FontWeight.Black, textAlign = TextAlign.Center, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
            Text(
                listOfNotNull(item.year?.toString(), item.genres.take(2).joinToString(" · ").ifBlank { null }, item.officialRating).joinToString("  ·  "),
                style = MaterialTheme.typography.bodyMedium, color = Color.White.copy(alpha = 0.82f), maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                RoundIconButton(Icons.Rounded.Info, "Infos", { open(item) }, size = 46.dp)
                PillButton(
                    if (item.progress > 0f) "Reprendre" else "Lecture",
                    { deps.play(scope, item, navigator = navigator) },
                    Modifier.weight(1f), Icons.Rounded.PlayArrow, PillStyle.White,
                )
            }
        }
    }
}
