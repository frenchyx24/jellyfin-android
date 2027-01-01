package org.jellyfin.mobile.nflix.ui.screens

import org.jellyfin.mobile.nflix.ui.titleCount
import org.jellyfin.mobile.nflix.ui.design.PageHeader
import org.jellyfin.mobile.nflix.ui.design.RoundIconButton
import org.jellyfin.mobile.nflix.ui.design.redGlow
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.graphics.Color
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridScope
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.Sort
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Casino
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.VideoLibrary
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import org.jellyfin.mobile.nflix.i18n.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filter
import org.jellyfin.mobile.nflix.data.Item
import org.jellyfin.mobile.nflix.data.AdvancedFilter
import org.jellyfin.mobile.nflix.data.LibraryFilter
import org.jellyfin.mobile.nflix.data.LibrarySort
import org.jellyfin.mobile.nflix.ui.ContentBottomPadding
import org.jellyfin.mobile.nflix.ui.EmptyState
import org.jellyfin.mobile.nflix.ui.LocalDeps
import org.jellyfin.mobile.nflix.ui.LocalNavigator
import org.jellyfin.mobile.nflix.ui.Nflix
import org.jellyfin.mobile.nflix.ui.PosterCard
import org.jellyfin.mobile.nflix.ui.Route
import org.jellyfin.mobile.nflix.ui.Skeleton
import org.jellyfin.mobile.nflix.ui.rememberLoad
import org.jellyfin.mobile.nflix.ui.value

internal fun typesFor(collectionType: String?): String? = when (collectionType) {
    "movies" -> "Movie"
    "tvshows" -> "Series"
    "boxsets" -> "BoxSet"
    "playlists" -> "Playlist"
    "music" -> "MusicAlbum"
    "books" -> "Book,AudioBook"
    "musicvideos" -> "MusicVideo"
    "homevideos" -> "Video,Photo"
    else -> null
}

@Composable
fun LibraryScreen() {
    VideoHomeScreen()
}

/** Browse target of the « Ma liste » row: favorites + watchlist, not a library view. */
const val MY_LIST = "mylist"

@Composable
fun BrowseScreen(route: Route.Browse) {
    val navigator = LocalNavigator.current
    Column(Modifier.fillMaxSize().redGlow()) {
        PageHeader(route.genre?.takeUnless { '|' in it } ?: route.title, Modifier.statusBarsPadding(), onBack = { navigator.back() })
        if (route.viewId == MY_LIST) MyListGrid()
        else BrowseGrid(viewId = route.viewId.takeIf { it != "all" }, types = route.types, key = route.key, genre = route.genre, studioId = route.studioId)
    }
}

/** « Ma liste »: favorites + Jellyfin Enhanced watchlist (until 5.10.16 « Tout voir » showed the whole catalogue). */
@Composable
private fun MyListGrid() {
    val deps = LocalDeps.current
    val navigator = LocalNavigator.current
    val userData by deps.jellyfin.userDataChanges.collectAsState()
    var items by remember { mutableStateOf<List<Item>?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var attempt by remember { mutableIntStateOf(0) }
    LaunchedEffect(attempt) {
        error = null
        runCatching { deps.jellyfin.myList(limit = 300, force = true) }
            .onSuccess { items = it }
            .onFailure { if (items == null) error = org.jellyfin.mobile.nflix.data.UserMessages.of(it, "Impossible de charger Ma liste.") }
    }
    // A title removed from the list disappears at once.
    val shown = items?.filter { (userData[it.id] ?: it.userData)?.inMyList != false }
    when {
        error != null && shown == null -> Column(Modifier.fillMaxSize().padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
            Text(error ?: "", color = Nflix.Muted)
            Spacer(Modifier.height(12.dp))
            Button(onClick = { attempt++ }) { Text("Réessayer") }
        }
        shown == null -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator(color = Nflix.Red) }
        shown.isEmpty() -> EmptyState(Icons.Rounded.Add, "Votre liste est vide", "Ajoutez des films et des séries à Ma liste pour les retrouver ici.")
        else -> LazyVerticalGrid(
            columns = GridCells.Adaptive(108.dp),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = ContentBottomPadding),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
            modifier = Modifier.fillMaxSize(),
        ) {
            item(key = "count", span = { GridItemSpan(maxLineSpan) }) {
                Text(titleCount(shown.size), style = MaterialTheme.typography.labelMedium, color = Nflix.Muted)
            }
            items(shown, key = { it.id }, contentType = { "poster" }) { item ->
                val merged = userData[item.id]?.let { item.copy(userData = it) } ?: item
                val origin = "mylist/${item.id}"
                PosterCard(item = merged, imageUrl = deps.jellyfin.primary(merged, 300), origin = origin, onClick = { navigator.open(Route.Item(merged.id, origin)) })
            }
        }
    }
}

@Composable
fun ScreenTitle(title: String, trailing: @Composable () -> Unit = {}) {
    val navigator = LocalNavigator.current
    PageHeader(title, Modifier.statusBarsPadding()) {
        trailing()
        RoundIconButton(Icons.Rounded.Search, "Rechercher", { navigator.open(Route.Search) })
    }
}

@Composable
fun NChip(label: String, selected: Boolean, icon: androidx.compose.ui.graphics.vector.ImageVector? = null, onClick: () -> Unit) {
    FilterChip(
        selected = selected,
        onClick = onClick,
        label = { Text(label, fontWeight = FontWeight.Bold) },
        shape = CircleShape,
        modifier = Modifier.heightIn(min = 40.dp),
        leadingIcon = icon?.let { { Icon(it, null, Modifier.size(16.dp)) } },
        colors = FilterChipDefaults.filterChipColors(
            selectedContainerColor = Color.White,
            selectedLabelColor = Color.Black,
            selectedLeadingIconColor = Color.Black,
            containerColor = Color.White.copy(alpha = 0.13f),
            labelColor = Color.White,
            iconColor = Color.White,
        ),
        border = null,
    )
}

/**
 * Paged poster grid with sort, filter and genre controls.
 * [header] lets callers add content above the grid (e.g. the books "continue reading" row).
 */
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
fun BrowseGrid(
    viewId: String?,
    types: String?,
    key: String,
    genre: String? = null,
    initialFilter: LibraryFilter = LibraryFilter.All,
    square: Boolean = false,
    header: (LazyGridScope.() -> Unit)? = null,
    onItemClick: ((Item, String) -> Unit)? = null,
    personId: String? = null,
    studioId: String? = null,
) {
    val deps = LocalDeps.current
    val navigator = LocalNavigator.current
    var sort by rememberSaveable(key) { mutableStateOf(LibrarySort.Added) }
    var filter by rememberSaveable(key) { mutableStateOf(initialFilter) }
    var selectedGenre by rememberSaveable(key) { mutableStateOf(genre) }
    var sortMenu by remember { mutableStateOf(false) }
    var decade by rememberSaveable(key) { mutableStateOf<Int?>(null) }
    var minRating by rememberSaveable(key) { mutableStateOf<Int?>(null) }
    var filterMenu by remember { mutableStateOf(false) }
    var genreMenu by remember { mutableStateOf(false) }
    val advanced = remember(decade, minRating, studioId) { AdvancedFilter(decade, minRating, studioId) }
    val video = !square && types?.contains("Music") != true && types != "Playlist"
    val items = remember(key, sort, filter, selectedGenre, advanced) { mutableStateListOf<Item>() }
    var total by remember(key, sort, filter, selectedGenre, advanced) { mutableIntStateOf(-1) }
    var loading by remember(key, sort, filter, selectedGenre, advanced) { mutableStateOf(false) }
    var loadError by remember(key, sort, filter, selectedGenre, advanced) { mutableStateOf<String?>(null) }
    var requestVersion by remember(key, sort, filter, selectedGenre, advanced) { mutableLongStateOf(0L) }
    val genres = rememberLoad("genres", viewId) { deps.jellyfin.genres(viewId) }.value.orEmpty()
    val grid = rememberLazyGridState()
    val scope = rememberCoroutineScope()
    val userData by deps.jellyfin.userDataChanges.collectAsState()

    suspend fun loadMore() {
        if (loading || (total >= 0 && items.size >= total)) return
        loading = true
        loadError = null
        val request = ++requestVersion
        val start = items.size
        try {
            val page = deps.jellyfin.items(parentId = viewId, includeTypes = types, sort = sort, filter = filter, start = start, limit = PAGE, genre = selectedGenre, personId = personId, extra = advanced.query())
            if (request == requestVersion) {
                total = page.total
                val existing = items.asSequence().map { it.id }.toHashSet()
                val additions = page.items.filter { existing.add(it.id) }
                items.addAll(additions)
                if (additions.isEmpty() && items.size < total) loadError = "Le serveur n'a renvoyé aucun nouveau titre. Réessayez."
            }
        } catch (error: Exception) {
            if (request == requestVersion) loadError = error.message ?: "Impossible de charger les titres. Réessayez."
        } finally {
            if (request == requestVersion) loading = false
        }
    }

    LaunchedEffect(key, sort, filter, selectedGenre, advanced) {
        items.clear()
        total = -1
        loadError = null
        loading = false
        requestVersion++
        loadMore()
    }
    LaunchedEffect(grid, key, sort, filter, selectedGenre, advanced, items.size, total, loadError, loading) {
        snapshotFlow { grid.layoutInfo.visibleItemsInfo.lastOrNull()?.index }
            .distinctUntilChanged()
            .filter { it != null }
            .collect { index ->
                val last = index ?: return@collect
                val contentCount = items.size + if (total < 0) 12 else 1 + if (loadError != null) 1 else 0
                if (last >= contentCount - 18) loadMore()
            }
    }
    val countLabel by remember { derivedStateOf { if (total > 0) titleCount(total) else "" } }

    LazyVerticalGrid(
        state = grid,
        columns = GridCells.Adaptive(if (square) 140.dp else 108.dp),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = ContentBottomPadding),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
        modifier = Modifier.fillMaxSize(),
    ) {
        header?.invoke(this)
        item(key = "controls", span = { GridItemSpan(maxLineSpan) }) {
            Column {
                // Count on its own line: beside the chips it was squeezed to one letter per line.
                @OptIn(ExperimentalLayoutApi::class)
                FlowRow(horizontalArrangement = Arrangement.End, itemVerticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                    Text(countLabel, style = MaterialTheme.typography.labelMedium, color = Nflix.Muted, modifier = Modifier.fillMaxWidth())
                    if (video) {
                        NChip("Surprends-moi", false, Icons.Rounded.Casino) {
                            scope.launch {
                                val pick = runCatching {
                                    deps.jellyfin.items(parentId = viewId, includeTypes = types, sort = LibrarySort.Random, filter = LibraryFilter.Unplayed, limit = 1, genre = selectedGenre, personId = personId, extra = advanced.query(), force = true).items.firstOrNull()
                                }.getOrNull()
                                if (pick != null) navigator.open(Route.Item(pick.id, "surprise-$key"))
                                else org.jellyfin.mobile.nflix.ui.Toasts.show("Aucun titre non vu avec ces filtres.", org.jellyfin.mobile.nflix.ui.ToastKind.Warning)
                            }
                        }
                        Spacer(Modifier.width(8.dp))
                        Box {
                            NChip(if (advanced.active) "Filtres · ${advanced.count}" else "Filtres", advanced.active, Icons.Rounded.Tune) { filterMenu = true }
                            DropdownMenu(expanded = filterMenu, onDismissRequest = { filterMenu = false }) {
                                Text("Décennie", style = MaterialTheme.typography.labelMedium, color = Nflix.Muted, modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp))
                                AdvancedFilter.DECADES.forEach { d ->
                                    DropdownMenuItem(
                                        text = { Text(AdvancedFilter.decadeLabel(d)) },
                                        leadingIcon = { if (d == decade) Icon(Icons.Rounded.Check, null, tint = Nflix.Red) },
                                        onClick = { decade = if (decade == d) null else d },
                                    )
                                }
                                HorizontalDivider()
                                Text("Note minimale", style = MaterialTheme.typography.labelMedium, color = Nflix.Muted, modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp))
                                AdvancedFilter.RATINGS.forEach { r ->
                                    DropdownMenuItem(
                                        text = { Text(AdvancedFilter.ratingLabel(r)) },
                                        leadingIcon = { if (r == minRating) Icon(Icons.Rounded.Check, null, tint = Nflix.Red) },
                                        onClick = { minRating = if (minRating == r) null else r },
                                    )
                                }
                                if (advanced.active) {
                                    HorizontalDivider()
                                    DropdownMenuItem(text = { Text("Effacer les filtres") }, onClick = { decade = null; minRating = null; filterMenu = false })
                                }
                            }
                        }
                        Spacer(Modifier.width(8.dp))
                    }
                    Box {
                        NChip(sort.label, false, Icons.AutoMirrored.Rounded.Sort) { sortMenu = true }
                        DropdownMenu(expanded = sortMenu, onDismissRequest = { sortMenu = false }) {
                            LibrarySort.entries.forEach { option ->
                                DropdownMenuItem(
                                    text = { Text(option.label) },
                                    leadingIcon = { if (option == sort) Icon(Icons.Rounded.Check, null, tint = Nflix.Red) },
                                    onClick = { sort = option; sortMenu = false },
                                )
                            }
                        }
                    }
                }
                FlowRow(Modifier.fillMaxWidth().padding(vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    LibraryFilter.entries.forEach { option -> NChip(option.label, option == filter) { filter = option } }
                    if (genres.isNotEmpty()) Box {
                        NChip(selectedGenre?.substringBefore('|') ?: "Genre", selectedGenre != null) { genreMenu = true }
                        DropdownMenu(expanded = genreMenu, onDismissRequest = { genreMenu = false }) {
                            genres.distinct().forEach { name ->
                                DropdownMenuItem(
                                    text = { Text(name) },
                                    leadingIcon = { if (name == selectedGenre) Icon(Icons.Rounded.Check, null, tint = Nflix.Red) },
                                    onClick = { selectedGenre = if (selectedGenre == name) null else name; genreMenu = false },
                                )
                            }
                        }
                    }
                }
            }
        }
        items(items, key = { it.id }, contentType = { "poster" }) { item ->
            val origin = "grid-$key/${item.id}"
            val merged = userData[item.id]?.let { item.copy(userData = it) } ?: item
            PosterCard(
                showQualityBadges = true,
                item = merged,
                imageUrl = deps.jellyfin.primary(merged, 300),
                origin = origin,
                onClick = {
                    if (onItemClick != null) onItemClick(merged, origin)
                    else navigator.open(
                        when (merged.type) {
                            "MusicAlbum" -> Route.Album(merged.id)
                            "Playlist" -> Route.Playlist(merged.id)
                            else -> Route.Item(merged.id, origin)
                        },
                    )
                },
                width = androidx.compose.ui.unit.Dp.Unspecified,
                aspect = if (square || merged.type == "MusicAlbum") 1f else 2f / 3f,
                modifier = Modifier.fillMaxWidth(),
            )
        }
        if (total < 0 && loading) {
            items(12, key = { "sk-$it" }) { Skeleton(Modifier.fillMaxWidth().aspectRatio(if (square) 1f else 2f / 3f)) }
        } else if (total == 0 && loadError == null) {
            item(key = "empty", span = { GridItemSpan(maxLineSpan) }) { EmptyState(Icons.Rounded.VideoLibrary, "Rien ici pour le moment", "Changez les filtres ou revenez plus tard.") }
        }
        if (loadError != null) {
            item(key = "load-error", span = { GridItemSpan(maxLineSpan) }) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    EmptyState(Icons.Rounded.VideoLibrary, "Chargement interrompu", loadError)
                    NChip("Réessayer", false) { scope.launch { loadMore() } }
                }
            }
        }
        item(key = "end", span = { GridItemSpan(maxLineSpan) }) { Spacer(Modifier.width(1.dp)) }
    }
}

private const val PAGE = 60
