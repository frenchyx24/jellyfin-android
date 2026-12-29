package org.jellyfin.mobile.nflix.ui.screens

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Album
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.jellyfin.mobile.nflix.data.Item
import org.jellyfin.mobile.nflix.data.OnlineSearch
import org.jellyfin.mobile.nflix.data.OnlineTrack
import org.jellyfin.mobile.nflix.i18n.Text
import org.jellyfin.mobile.nflix.ui.ContentBottomPadding
import org.jellyfin.mobile.nflix.ui.EmptyState
import org.jellyfin.mobile.nflix.ui.ItemMenu
import org.jellyfin.mobile.nflix.ui.LocalDeps
import org.jellyfin.mobile.nflix.ui.LocalNavigator
import org.jellyfin.mobile.nflix.ui.Nflix
import org.jellyfin.mobile.nflix.ui.Route
import org.jellyfin.mobile.nflix.ui.Skeleton
import org.jellyfin.mobile.nflix.ui.design.Ds
import org.jellyfin.mobile.nflix.ui.design.SectionTitle
import org.jellyfin.mobile.nflix.ui.design.posterGridSection
import org.jellyfin.mobile.nflix.ui.design.rememberSectionExpansion

private const val DEBOUNCE_MS = 250L

private data class LibraryHits(val query: String, val tracks: List<Item>, val albums: List<Item>, val artists: List<Item>)

/** Music search: the library and the online catalogue, each shown as soon as it answers. */
@Composable
internal fun MusicSearch(viewId: String) {
    val deps = LocalDeps.current
    val navigator = LocalNavigator.current
    val focus = LocalFocusManager.current
    var query by rememberSaveable { mutableStateOf("") }
    var library by remember { mutableStateOf<LibraryHits?>(null) }
    var online by remember { mutableStateOf<Pair<String, OnlineSearch>?>(null) }
    var onlineFailed by remember { mutableStateOf(false) }
    var menu by remember { mutableStateOf<OnlineTrack?>(null) }
    val expansion = rememberSectionExpansion()
    val wanted = query.trim()

    LaunchedEffect(wanted, ItemMenu.revision) {
        onlineFailed = false
        if (wanted.length < 2) {
            library = null
            online = null
            return@LaunchedEffect
        }
        val cached = deps.online.cachedSearch(wanted)
        if (cached != null) online = wanted to cached
        delay(DEBOUNCE_MS)
        coroutineScope {
            launch {
                library = runCatching {
                    coroutineScope {
                        val tracks = async { deps.jellyfin.items(parentId = viewId, includeTypes = "Audio", searchTerm = wanted, limit = 20).items }
                        val albums = async { deps.jellyfin.items(parentId = viewId, includeTypes = "MusicAlbum", searchTerm = wanted, limit = 12).items }
                        val artists = async { deps.jellyfin.items(includeTypes = "MusicArtist", searchTerm = wanted, limit = 6).items }
                        LibraryHits(wanted, tracks.await(), albums.await(), artists.await())
                    }
                }.getOrNull() ?: LibraryHits(wanted, emptyList(), emptyList(), emptyList())
            }
            launch {
                runCatching { deps.online.search(wanted) }
                    .onSuccess { result ->
                        online = wanted to result
                        OnlineLibrary.seed(result.tracks)
                        launch { OnlineLibrary.refresh(deps, result.tracks.map { it.id }) }
                    }
                    .onFailure { if (it !is kotlinx.coroutines.CancellationException) onlineFailed = true }
            }
        }
    }

    Box(Modifier.fillMaxSize()) {
        LazyColumn(contentPadding = PaddingValues(bottom = ContentBottomPadding)) {
            item(key = "field") {
                OutlinedTextField(
                    value = query, onValueChange = { query = it.take(200) }, singleLine = true,
                    placeholder = { Text("Titre, artiste, album") },
                    leadingIcon = { Icon(Icons.Rounded.Search, null) },
                    trailingIcon = { if (query.isNotEmpty()) IconButton(onClick = { query = "" }) { Icon(Icons.Rounded.Close, "Effacer") } },
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(onSearch = { focus.clearFocus() }),
                    shape = Ds.CardShape,
                    colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = Nflix.Red, unfocusedBorderColor = Ds.Divider, focusedContainerColor = Ds.Card, unfocusedContainerColor = Ds.Card),
                    modifier = Modifier.fillMaxWidth().padding(horizontal = Ds.Gutter, vertical = 6.dp),
                )
            }
            if (wanted.length < 2) {
                item(key = "genres") { MusicGenres(viewId) }
                return@LazyColumn
            }
            val hits = library
            if (hits != null && (hits.tracks.isNotEmpty() || hits.albums.isNotEmpty() || hits.artists.isNotEmpty())) {
                item(key = "lib-title") { SectionTitle("Sur ton serveur") }
                itemsIndexed(hits.tracks.distinctBy { it.id }, key = { _, t -> "t-${t.id}" }) { index, track ->
                    TrackRow(track, index + 1, showArt = true) { focus.clearFocus(); deps.music.play(hits.tracks.distinctBy { it.id }, index) }
                }
                posterGridSection("search-albums", "Albums", hits.albums, { it.id }, expansion, visible = 3) { album, _ ->
                    SquareTile(album.name, album.albumArtist, deps.jellyfin.primary(album, 300), { navigator.open(Route.Album(album.id)) }, placeholder = Icons.Rounded.Album, onLongClick = { ItemMenu.show(album) })
                }
                posterGridSection("search-artists", "Artistes", hits.artists, { it.id }, expansion, visible = 3) { artist, _ ->
                    SquareTile(artist.name, null, deps.jellyfin.primary(artist, 300), { navigator.open(Route.Artist(artist.id)) }, round = true, placeholder = Icons.Rounded.Person, onLongClick = { ItemMenu.show(artist) })
                }
            }
            val result = online
            when {
                result != null -> {
                    val tracks = result.second.tracks.distinctBy { it.id }
                    if (tracks.isNotEmpty()) {
                        item(key = "online-title") { SectionTitle("En ligne") }
                        items(tracks, key = { "o-${it.id}" }) { track ->
                            OnlineTrackRow(track, null, showCover = true, serverPill = true, onClick = {
                                focus.clearFocus()
                                deps.playOnline(tracks.withLibrary(), tracks.indexOf(track))
                            }, onLongClick = { menu = track })
                        }
                    }
                    posterGridSection("search-online-albums", "Albums en ligne", result.second.albums, { it.id }, expansion, visible = 3) { album, _ ->
                        OnlineAlbumCard(album, width = androidx.compose.ui.unit.Dp.Unspecified)
                    }
                    posterGridSection("search-online-artists", "Artistes en ligne", result.second.artists, { it.id }, expansion, visible = 3) { artist, _ ->
                        SquareTile(artist.name, null, artist.picture.ifBlank { null }, { navigator.open(Route.OnlineArtist(artist.id, artist.name)) }, round = true, placeholder = Icons.Rounded.Person)
                    }
                    if (hits?.query == wanted && result.first == wanted && tracks.isEmpty() && hits.tracks.isEmpty() && hits.albums.isEmpty() && hits.artists.isEmpty() &&
                        result.second.albums.isEmpty() && result.second.artists.isEmpty()
                    ) {
                        item(key = "none") { EmptyState(Icons.Rounded.MusicNote, "Aucun résultat", "Essayez un autre titre ou artiste.") }
                    }
                }
                onlineFailed -> item(key = "failed") { EmptyState(Icons.Rounded.MusicNote, "Recherche en ligne indisponible", "Le catalogue en ligne ne répond pas.") }
                else -> items(4, key = { "sk$it" }) { Skeleton(Modifier.padding(horizontal = 16.dp, vertical = 6.dp).fillMaxWidth().height(52.dp)) }
            }
        }
        OnlineTrackMenu(menu) { menu = null }
    }
}
