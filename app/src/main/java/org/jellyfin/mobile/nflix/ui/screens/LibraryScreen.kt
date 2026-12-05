package org.jellyfin.mobile.nflix.ui.screens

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
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridScope
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.Sort
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Casino
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.VideoLibrary
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.graphics.Color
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

private data class NamedAdvancedFilter(val name: String, val filter: AdvancedFilter)

private fun encodeSavedFilters(filters: List<NamedAdvancedFilter>): String = filters.joinToString("\n") {
    "${java.net.URLEncoder.encode(it.name, Charsets.UTF_8.name())}\t${it.filter.serialize()}"
}

private fun decodeSavedFilters(serialized: String): List<NamedAdvancedFilter> =
    serialized.lineSequence().mapNotNull { line ->
        val parts = line.split('\t', limit = 2)
        if (parts.size != 2) return@mapNotNull null
        runCatching {
            NamedAdvancedFilter(
                java.net.URLDecoder.decode(parts[0], Charsets.UTF_8.name()),
                AdvancedFilter.deserialize(parts[1]) ?: return@runCatching null,
            )
        }.getOrNull()
    }.toList()

@Composable
fun LibraryScreen() {
    VideoHomeScreen()
}

@Composable
fun BrowseScreen(route: Route.Browse) {
    val navigator = LocalNavigator.current
    Column(Modifier.fillMaxSize()) {
        Row(Modifier.statusBarsPadding().padding(start = 4.dp, end = 16.dp, top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = { navigator.back() }) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Retour") }
            Text(route.genre ?: route.title, style = MaterialTheme.typography.headlineSmall)
        }
        BrowseGrid(viewId = route.viewId.takeIf { it != "all" }, types = route.types, key = route.key, genre = route.genre, studioId = route.studioId)
    }
}

@Composable
fun ScreenTitle(title: String, trailing: @Composable () -> Unit = {}) {
    val navigator = LocalNavigator.current
    Row(Modifier.statusBarsPadding().fillMaxWidth().padding(start = 20.dp, end = 8.dp, top = 10.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(title, style = MaterialTheme.typography.headlineMedium, modifier = Modifier.weight(1f))
        trailing()
        IconButton(onClick = { navigator.open(Route.Search) }) { Icon(Icons.Rounded.Search, "Rechercher") }
    }
}

@Composable
fun NChip(label: String, selected: Boolean, icon: androidx.compose.ui.graphics.vector.ImageVector? = null, onClick: () -> Unit) {
    FilterChip(
        selected = selected,
        onClick = onClick,
        label = { Text(label) },
        shape = RoundedCornerShape(8.dp),
        modifier = Modifier.heightIn(min = 48.dp),
        leadingIcon = if (selected) { { Icon(Icons.Rounded.Check, null, Modifier.size(16.dp)) } } else icon?.let { { Icon(it, null, Modifier.size(16.dp)) } },
        colors = FilterChipDefaults.filterChipColors(
            selectedContainerColor = Nflix.Red.copy(alpha = 0.2f),
            selectedLabelColor = Nflix.Text,
            selectedLeadingIconColor = Nflix.Red,
            containerColor = Nflix.SurfaceHigh,
            labelColor = Nflix.Muted,
        ),
        border = null,
    )
}

/**
 * Paged poster grid with sort, filter and genre controls.
 * [header] lets callers add content above the grid (e.g. the books "continue reading" row).
 */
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
    val context = LocalContext.current
    val userId = deps.session.userId
    var sort by rememberSaveable(key) { mutableStateOf(LibrarySort.Added) }
    var filter by rememberSaveable(key) { mutableStateOf(initialFilter) }
    var selectedGenre by rememberSaveable(key) { mutableStateOf(genre) }
    var sortMenu by remember { mutableStateOf(false) }
    var decade by rememberSaveable(key) { mutableStateOf<Int?>(null) }
    var minRating by rememberSaveable(key) { mutableStateOf<Int?>(null) }
    var year by rememberSaveable(key) { mutableStateOf<Int?>(null) }
    var minRuntime by rememberSaveable(key) { mutableStateOf<Int?>(null) }
    var maxRuntime by rememberSaveable(key) { mutableStateOf<Int?>(null) }
    var unplayed by rememberSaveable(key) { mutableStateOf(false) }
    var filterMenu by remember { mutableStateOf(false) }
    val advanced = remember(decade, minRating, studioId, selectedGenre, year, minRuntime, maxRuntime, unplayed) {
        AdvancedFilter(decade, minRating, studioId, selectedGenre, year, minRuntime, maxRuntime, unplayed)
    }
    val savedPrefs = remember(userId, key, viewId, types) {
        context.getSharedPreferences("nflix_saved_filters_${userId.orEmpty().replace("-", "").lowercase()}_${viewId ?: key}_${types.orEmpty()}", 0)
    }
    var savedFilters by remember(userId, key, viewId, types) { mutableStateOf(decodeSavedFilters(savedPrefs.getString("filters", "").orEmpty())) }
    var filterName by remember { mutableStateOf("") }
    var nameDialog by remember { mutableStateOf(false) }
    var editingSaved by remember { mutableStateOf<NamedAdvancedFilter?>(null) }
    val haptic = LocalHapticFeedback.current
    fun storeSaved(next: List<NamedAdvancedFilter>) {
        savedFilters = next
        savedPrefs.edit().putString("filters", encodeSavedFilters(next)).apply()
    }
    fun applySaved(saved: AdvancedFilter) {
        decade = saved.decade
        minRating = saved.minRating
        selectedGenre = saved.genre
        year = saved.year
        minRuntime = saved.minRuntimeMinutes
        maxRuntime = saved.maxRuntimeMinutes
        unplayed = saved.unplayed
    }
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
    val countLabel by remember { derivedStateOf { if (total > 0) "$total titres" else "" } }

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
                if (video && savedFilters.isNotEmpty()) {
                    Text("Filtres enregistrés", style = MaterialTheme.typography.labelMedium, color = Nflix.Muted)
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp), contentPadding = PaddingValues(vertical = 4.dp)) {
                        items(savedFilters, key = { "saved-${it.name}" }) { saved ->
                            Text(
                                saved.name,
                                style = MaterialTheme.typography.labelLarge,
                                color = Nflix.Text,
                                modifier = Modifier.clip(CircleShape)
                                    .background(Nflix.SurfaceHigh)
                                    .combinedClickable(
                                        onClick = { applySaved(saved.filter) },
                                        onLongClick = {
                                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                            filterName = saved.name
                                            editingSaved = saved
                                        },
                                    )
                                    .padding(horizontal = 14.dp, vertical = 10.dp),
                            )
                        }
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(countLabel, style = MaterialTheme.typography.labelMedium, color = Nflix.Muted, modifier = Modifier.weight(1f))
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
                                    DropdownMenuItem(
                                        text = { Text("Effacer les filtres") },
                                        onClick = {
                                            decade = null
                                            minRating = null
                                            selectedGenre = null
                                            year = null
                                            minRuntime = null
                                            maxRuntime = null
                                            unplayed = false
                                            filterMenu = false
                                        },
                                    )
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
                if (advanced.active) {
                    TextButton(onClick = { filterName = ""; nameDialog = true }) {
                        Text("Enregistrer ce filtre")
                    }
                }
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp), contentPadding = PaddingValues(vertical = 4.dp)) {
                    items(LibraryFilter.entries, key = { "f-${it.name}" }) { option -> NChip(option.label, option == filter) { filter = option } }
                    items(genres.distinct(), key = { "g-$it" }) { name -> NChip(name, name == selectedGenre) { selectedGenre = if (selectedGenre == name) null else name } }
                }
                val activeFilters = buildList {
                    selectedGenre?.let { add("Genre · $it" to { selectedGenre = null }) }
                    year?.let { add("Année · $it" to { year = null }) }
                    decade?.let { add(AdvancedFilter.decadeLabel(it) to { decade = null }) }
                    minRating?.let { add(AdvancedFilter.ratingLabel(it) to { minRating = null }) }
                    if (minRuntime != null || maxRuntime != null) {
                        add("Durée · ${minRuntime ?: 0}–${maxRuntime ?: "∞"} min" to { minRuntime = null; maxRuntime = null })
                    }
                    if (unplayed) add("Non vus" to { unplayed = false })
                }
                if (activeFilters.isNotEmpty()) {
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp), contentPadding = PaddingValues(vertical = 4.dp)) {
                        items(activeFilters, key = { it.first }) { (label, clear) -> NChip(label, true) { clear() } }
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
    if (nameDialog) {
        AlertDialog(
            onDismissRequest = { nameDialog = false },
            title = { Text("Enregistrer ce filtre") },
            text = {
                OutlinedTextField(
                    value = filterName,
                    onValueChange = { filterName = it },
                    label = { Text("Nom du filtre") },
                    singleLine = true,
                )
            },
            confirmButton = {
                TextButton(
                    enabled = filterName.isNotBlank(),
                    onClick = {
                        val name = filterName.trim()
                        storeSaved(savedFilters.filterNot { it.name.equals(name, true) } + NamedAdvancedFilter(name, advanced))
                        nameDialog = false
                    },
                ) { Text("Enregistrer") }
            },
            dismissButton = { TextButton(onClick = { nameDialog = false }) { Text("Annuler") } },
        )
    }
    editingSaved?.let { saved ->
        AlertDialog(
            onDismissRequest = { editingSaved = null },
            title = { Text("Modifier « ${saved.name} »") },
            text = {
                OutlinedTextField(
                    value = filterName,
                    onValueChange = { filterName = it },
                    label = { Text("Nom du filtre") },
                    singleLine = true,
                )
            },
            confirmButton = {
                TextButton(
                    enabled = filterName.isNotBlank(),
                    onClick = {
                        val name = filterName.trim()
                        storeSaved(savedFilters.filterNot { it.name == saved.name || it.name.equals(name, true) } + saved.copy(name = name))
                        editingSaved = null
                    },
                ) { Text("Renommer") }
            },
            dismissButton = {
                Row {
                    TextButton(onClick = {
                        storeSaved(savedFilters.filterNot { it.name == saved.name })
                        editingSaved = null
                    }) { Text("Supprimer") }
                    TextButton(onClick = { editingSaved = null }) { Text("Annuler") }
                }
            },
        )
    }
}

private const val PAGE = 60
