package org.jellyfin.mobile.nflix.ui.screens

import org.jellyfin.mobile.nflix.i18n.tr
import android.widget.Toast
import org.jellyfin.mobile.nflix.ui.titleCount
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
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Album
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import org.jellyfin.mobile.nflix.data.Item
import org.jellyfin.mobile.nflix.data.LibraryFilter
import org.jellyfin.mobile.nflix.data.LibrarySort
import org.jellyfin.mobile.nflix.data.OnlineTrack
import org.jellyfin.mobile.nflix.i18n.Text
import org.jellyfin.mobile.nflix.ui.AppDeps
import org.jellyfin.mobile.nflix.ui.ContentBottomPadding
import org.jellyfin.mobile.nflix.ui.EmptyState
import org.jellyfin.mobile.nflix.ui.ItemMenu
import org.jellyfin.mobile.nflix.ui.Load
import org.jellyfin.mobile.nflix.ui.LocalDeps
import org.jellyfin.mobile.nflix.ui.LocalNavigator
import org.jellyfin.mobile.nflix.ui.NImage
import org.jellyfin.mobile.nflix.ui.Nflix
import org.jellyfin.mobile.nflix.ui.Route
import org.jellyfin.mobile.nflix.ui.Skeleton
import org.jellyfin.mobile.nflix.ui.SkeletonRow
import org.jellyfin.mobile.nflix.ui.design.Ds
import org.jellyfin.mobile.nflix.ui.design.FillChips
import org.jellyfin.mobile.nflix.ui.design.PageHeader
import org.jellyfin.mobile.nflix.ui.design.RoundIconButton
import org.jellyfin.mobile.nflix.ui.design.SectionExpansion
import org.jellyfin.mobile.nflix.ui.design.SectionTitle
import org.jellyfin.mobile.nflix.ui.design.posterGridSection
import org.jellyfin.mobile.nflix.ui.design.redGlow
import org.jellyfin.mobile.nflix.ui.design.rememberSectionExpansion
import org.jellyfin.mobile.nflix.ui.pressable
import org.jellyfin.mobile.nflix.ui.rememberLoad
import org.jellyfin.mobile.nflix.ui.value
import java.time.LocalTime

private enum class MusicTab(val label: String) { Home("Accueil"), ForYou("Pour toi"), Search("Recherche"), Library("Bibliothèque") }

private enum class LibraryTab(val label: String) { Playlists("Playlists"), Albums("Albums"), Artists("Artistes") }

private data class MusicHomeData(
    val playlists: List<Item>,
    val recentAlbums: List<Item>,
    val latest: List<Item>,
    val mixArtists: List<Item>,
    val artists: List<Item>,
    val discover: List<Item>,
    val genres: List<String>,
)

/** Last home shown per account and library: the page is there at once when it is opened again. */
private val homeCache = org.jellyfin.mobile.nflix.data.TimedCache<MusicHomeData>(30 * 60_000L, 4)

private suspend fun loadMusicHome(deps: AppDeps, viewId: String, playlistsId: String?, force: Boolean): MusicHomeData = coroutineScope {
    val jellyfin = deps.jellyfin
    val recentTracks = async {
        runCatching { jellyfin.items(parentId = viewId, includeTypes = "Audio", sort = LibrarySort.Played, limit = 60, extra = mapOf("isPlayed" to true), force = force).items }.getOrDefault(emptyList())
    }
    val latest = async { runCatching { jellyfin.latest(viewId, 20, force = force) }.getOrDefault(emptyList()) }
    val playlists = async {
        runCatching { if (playlistsId == null) emptyList() else jellyfin.items(parentId = playlistsId, includeTypes = "Playlist", limit = 12, force = force).items }.getOrDefault(emptyList())
    }
    val artists = async { runCatching { jellyfin.artists(viewId, 0, 40).items }.getOrDefault(emptyList()) }
    val discover = async { runCatching { jellyfin.items(parentId = viewId, includeTypes = "MusicAlbum", sort = LibrarySort.Random, limit = 18, force = force).items }.getOrDefault(emptyList()) }
    val genres = async { runCatching { jellyfin.genres(viewId) }.getOrDefault(emptyList()) }

    val tracks = recentTracks.await()
    // Albums heard recently, in listening order.
    val albumIds = tracks.mapNotNull { it.albumId }.distinct().take(16)
    val recentAlbums = if (albumIds.isEmpty()) emptyList() else runCatching {
        jellyfin.items(ids = albumIds, limit = albumIds.size, extra = mapOf("sortBy" to null), force = force).items.sortedBy { albumIds.indexOf(it.id) }
    }.getOrDefault(emptyList())
    val allArtists = artists.await()
    // Mix seeds: the artists the user actually listens to, else the library's artists.
    val heardArtistIds = tracks.flatMap { t -> t.albumArtists.map { it.id } + t.artistItems.map { it.id } }.distinct()
    val heardArtists = heardArtistIds.mapNotNull { id -> allArtists.firstOrNull { it.id == id } }
    MusicHomeData(
        playlists = playlists.await(),
        recentAlbums = recentAlbums,
        latest = latest.await(),
        mixArtists = (heardArtists + allArtists).distinctBy { it.id }.take(6),
        artists = (heardArtists + allArtists).distinctBy { it.id }.take(20),
        discover = discover.await(),
        genres = genres.await().take(12),
    )
}

@Composable
fun MusicScreen() {
    val deps = LocalDeps.current
    val viewsLoad = rememberLoad("views") { deps.jellyfin.views(it) }
    val views = viewsLoad.value.orEmpty()
    val music = views.firstOrNull { it.collectionType == "music" }
    val playlists = views.firstOrNull { it.collectionType == "playlists" }
    var tab by rememberSaveable { mutableStateOf(MusicTab.Home) }
    Column(Modifier.fillMaxSize().redGlow(260.dp)) {
        PageHeader(if (tab == MusicTab.Home) greeting(deps) else tab.label, Modifier.statusBarsPadding()) {
            ProfileAvatarButton()
            RoundIconButton(Icons.Rounded.Search, "Rechercher de la musique", { tab = MusicTab.Search })
            RoundIconButton(Icons.Rounded.Add, "Nouvelle playlist", { ItemMenu.newPlaylist() })
        }
        FillChips(MusicTab.entries, tab, { it.label }, { tab = it })
        Box(Modifier.weight(1f).padding(top = 6.dp)) {
            when {
                viewsLoad is Load.Failed -> EmptyState(Icons.Rounded.MusicNote, "Musique indisponible", viewsLoad.message)
                music == null && views.isNotEmpty() -> EmptyState(Icons.Rounded.MusicNote, "Pas de bibliothèque musicale", null)
                music == null -> Box(Modifier.fillMaxSize())
                tab == MusicTab.Home -> MusicHome(music.id, playlists?.id) { tab = MusicTab.Library }
                tab == MusicTab.ForYou -> OnlineForYouScreen()
                tab == MusicTab.Search -> MusicSearch(music.id)
                else -> MusicLibrary(music.id, playlists?.id)
            }
        }
    }
}

private fun greeting(deps: AppDeps): String {
    val hello = when (LocalTime.now().hour) {
        in 5..17 -> "Bonjour"
        else -> "Bonsoir"
    }
    val name = (deps.session.miraName ?: deps.session.userName)?.trim()?.substringBefore(' ')?.takeIf { it.isNotBlank() }
    return if (name != null) "$hello, $name" else hello
}

private fun openCollection(navigator: org.jellyfin.mobile.nflix.ui.Navigator, item: Item) =
    navigator.open(if (item.type == "Playlist") Route.Playlist(item.id) else Route.Album(item.id))

@Composable
private fun MusicHome(viewId: String, playlistsId: String?, onLibrary: () -> Unit) {
    val deps = LocalDeps.current
    val navigator = LocalNavigator.current
    val scope = rememberCoroutineScope()
    val context = androidx.compose.ui.platform.LocalContext.current
    val cacheKey = "${deps.api.userId}/$viewId"
    val load = rememberLoad("music-home", viewId, ItemMenu.revision, initial = homeCache.get(cacheKey)) { force ->
        loadMusicHome(deps, viewId, playlistsId, force).also { homeCache.put(cacheKey, it) }
    }
    val data = load.value
    // Online suggestions never block the library part.
    val online = rememberLoad("music-online-feed", initial = deps.online.cachedFeed()) { force ->
        runCatching { deps.online.feed(refresh = force) }.getOrDefault(emptyList())
    }.value.orEmpty()
    val expansion = rememberSectionExpansion()
    var menu by remember { mutableStateOf<OnlineTrack?>(null) }
    TrackFeedStates(online)
    fun pick(vararg keys: String) = online.filter { it.key in keys }
    Box(Modifier.fillMaxSize()) {
        LazyColumn(contentPadding = PaddingValues(bottom = ContentBottomPadding)) {
            when {
                data == null && load is Load.Failed -> item(key = "error") { EmptyState(Icons.Rounded.MusicNote, "Musique indisponible", load.message) }
                data == null -> {
                    item(key = "sk-quick") { Skeleton(Modifier.padding(16.dp).fillMaxWidth().height(180.dp)) }
                    items(3, key = { "sk$it" }) { SkeletonRow(3, 110.dp, 1f) }
                }
                else -> {
                    item(key = "quick") {
                        val quick = (data.playlists.take(2) + data.recentAlbums.take(4)).distinctBy { it.id }.take(4)
                        val tiles = listOf<@Composable (Modifier) -> Unit>(
                            { QuickTile("Titres likés", null, Icons.Rounded.Favorite, Nflix.Red, { navigator.open(Route.LikedSongs) }, it) },
                            { QuickTile("Téléchargés", null, Icons.Rounded.Download, Color(0xFF26262B), { deps.openDownloads() }, it) },
                        ) + quick.map { item ->
                            @Composable { modifier: Modifier ->
                                QuickTile(
                                    item.name, deps.jellyfin.primary(item, 160), if (item.type == "Playlist") Icons.AutoMirrored.Rounded.QueueMusic else Icons.Rounded.Album,
                                    null, { openCollection(navigator, item) }, modifier, onLongClick = { ItemMenu.show(item) },
                                )
                            }
                        }
                        Column(Modifier.padding(horizontal = Ds.Gutter, vertical = 6.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            tiles.chunked(2).forEach { row ->
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    row.forEach { it(Modifier.weight(1f)) }
                                    if (row.size == 1) Spacer(Modifier.weight(1f))
                                }
                            }
                        }
                    }
                    item(key = "shuffle") {
                        Row(
                            Modifier.padding(horizontal = Ds.Gutter, vertical = 8.dp).fillMaxWidth().clip(Ds.CardShape).background(Ds.redBrush)
                                .pressable({
                                    scope.launch {
                                        runCatching { deps.music.play(deps.jellyfin.items(parentId = viewId, includeTypes = "Audio", sort = LibrarySort.Random, limit = 100, force = true).items) }
                                            .onFailure { ItemMenu.message = "Lecture impossible" }
                                    }
                                }).padding(14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(Icons.Rounded.Shuffle, null, tint = Color.White)
                            Spacer(Modifier.width(12.dp))
                            Column(Modifier.weight(1f)) {
                                Text("Lecture aléatoire", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, color = Color.White)
                                Text("100 titres pris au hasard dans votre bibliothèque", style = MaterialTheme.typography.bodySmall, color = Color.White.copy(alpha = 0.8f))
                            }
                            Icon(Icons.Rounded.PlayArrow, null, tint = Color.White)
                        }
                    }
                    posterGridSection("mixes", "Conçu pour toi", data.mixArtists, { it.id }, expansion, visible = 3) { artist, index ->
                        SquareTile("Mix ${index + 1}", "${artist.name} et plus", deps.jellyfin.primary(artist, 300), {
                            scope.launch {
                                val tracks = runCatching { deps.jellyfin.instantMix(artist.id) }.getOrDefault(emptyList())
                                if (tracks.isNotEmpty()) deps.music.play(tracks)
                                else Toast.makeText(context, tr("Aucun titre dans ce mix pour le moment."), Toast.LENGTH_SHORT).show()
                            }
                        }, placeholder = Icons.Rounded.Person) { PlayBadge() }
                    }
                    onlineFeedSections(pick("for-you", "mixes"), deps, "home", expansion) { menu = it }
                    albumSection("recent", "Écoutés récemment", data.recentAlbums, expansion, deps, navigator)
                    albumSection("latest", "Nouveautés sur le serveur", data.latest, expansion, deps, navigator) {
                        navigator.open(Route.Browse(viewId, "Albums", "MusicAlbum"))
                    }
                    albumSection("playlists", "Vos playlists", data.playlists, expansion, deps, navigator, onLibrary)
                    onlineFeedSections(pick("releases"), deps, "home", expansion) { menu = it }
                    posterGridSection("artists", "Vos artistes", data.artists, { it.id }, expansion, visible = 3) { artist, _ ->
                        SquareTile(artist.name, null, deps.jellyfin.primary(artist, 300), { navigator.open(Route.Artist(artist.id)) }, round = true, placeholder = Icons.Rounded.Person, onLongClick = { ItemMenu.show(artist) })
                    }
                    if (data.genres.isNotEmpty()) item(key = "genres") { GenreGrid("Parcourir par genre", data.genres, viewId) }
                    albumSection("discover", "À découvrir", data.discover, expansion, deps, navigator)
                    onlineFeedSections(pick("similar", "trends"), deps, "home", expansion) { menu = it }
                }
            }
        }
        OnlineTrackMenu(menu) { menu = null }
    }
}

private fun androidx.compose.foundation.lazy.LazyListScope.albumSection(
    key: String,
    title: String,
    albums: List<Item>,
    expansion: SectionExpansion,
    deps: AppDeps,
    navigator: org.jellyfin.mobile.nflix.ui.Navigator,
    onOpenAll: (() -> Unit)? = null,
) {
    posterGridSection(key, title, albums, { it.id }, expansion, onOpenAll = onOpenAll) { album, _ ->
        SquareTile(
            album.name, listOfNotNull(album.albumArtist, album.year?.toString()).joinToString(" · "), deps.jellyfin.primary(album, 300),
            { openCollection(navigator, album) }, placeholder = Icons.Rounded.Album, onLongClick = { ItemMenu.show(album) },
        )
    }
}

@Composable
internal fun androidx.compose.foundation.layout.BoxScope.PlayBadge() {
    Box(
        Modifier.align(Alignment.BottomEnd).padding(6.dp).size(32.dp).clip(CircleShape).background(Ds.redBrush),
        contentAlignment = Alignment.Center,
    ) { Icon(Icons.Rounded.PlayArrow, "Lancer le mix", tint = Color.White, modifier = Modifier.size(20.dp)) }
}

/** Compact tile of the quick-access grid. */
@Composable
private fun QuickTile(
    title: String,
    image: String?,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    iconBackground: Color?,
    onClick: () -> Unit,
    modifier: Modifier,
    onLongClick: (() -> Unit)? = null,
) {
    Row(
        modifier.height(56.dp).clip(RoundedCornerShape(10.dp)).background(Ds.Card).pressable(onClick, onLongClick),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (iconBackground != null) {
            Box(Modifier.size(56.dp).background(iconBackground), contentAlignment = Alignment.Center) { Icon(icon, null, tint = Color.White) }
        } else {
            NImage(image, Modifier.size(56.dp), placeholderIcon = icon)
        }
        Text(title, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f).padding(horizontal = 10.dp))
    }
}

@Composable
private fun GenreGrid(title: String, genres: List<String>, viewId: String) {
    val navigator = LocalNavigator.current
    Column {
        SectionTitle(title)
        Column(Modifier.padding(horizontal = Ds.Gutter), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            genres.chunked(2).forEachIndexed { rowIndex, row ->
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    row.forEachIndexed { i, genre ->
                        // Two reds in a checker pattern.
                        val dark = (rowIndex + i) % 2 == 1
                        Box(
                            Modifier.weight(1f).height(88.dp).clip(Ds.CardShape)
                                .background(Brush.linearGradient(if (dark) listOf(Color(0xFF8F050D), Color(0xFF3A0206)) else listOf(Nflix.Red, Color(0xFF8F050D))))
                                .pressable({ navigator.open(Route.Browse(viewId, genre, "MusicAlbum", genre)) }),
                        ) {
                            Text(genre, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Black, color = Color.White, modifier = Modifier.padding(12.dp), maxLines = 2, overflow = TextOverflow.Ellipsis)
                            Icon(Icons.Rounded.MusicNote, null, tint = Color.White.copy(alpha = 0.25f), modifier = Modifier.align(Alignment.BottomEnd).offset(x = 10.dp, y = 8.dp).size(60.dp).rotate(25f))
                        }
                    }
                    if (row.size == 1) Spacer(Modifier.weight(1f))
                }
            }
        }
    }
}

/** Genre tiles of the empty search page. */
@Composable
internal fun MusicGenres(viewId: String) {
    val deps = LocalDeps.current
    val genres = rememberLoad("music-genres", viewId) { deps.jellyfin.genres(viewId) }.value.orEmpty().take(20)
    if (genres.isNotEmpty()) GenreGrid("Parcourir", genres, viewId)
}

@Composable
private fun MusicLibrary(viewId: String, playlistsId: String?) {
    var tab by rememberSaveable { mutableStateOf(LibraryTab.Playlists) }
    Column(Modifier.fillMaxSize()) {
        FillChips(LibraryTab.entries, tab, { it.label }, { tab = it })
        Box(Modifier.weight(1f)) {
            when (tab) {
                LibraryTab.Playlists -> PlaylistLibrary(playlistsId)
                LibraryTab.Albums -> BrowseGrid(viewId = viewId, types = "MusicAlbum", key = "albums-$viewId", square = true)
                LibraryTab.Artists -> ArtistsGrid(viewId)
            }
        }
    }
}

@Composable
private fun PlaylistLibrary(playlistsId: String?) {
    val deps = LocalDeps.current
    val navigator = LocalNavigator.current
    val playlists = rememberLoad("library-playlists", playlistsId, ItemMenu.revision) { force ->
        if (playlistsId == null) emptyList() else deps.jellyfin.items(parentId = playlistsId, includeTypes = "Playlist", limit = 500, sort = LibrarySort.Added, force = force || ItemMenu.revision > 0).items
    }
    val list = playlists.value
    LazyColumn(contentPadding = PaddingValues(top = 6.dp, bottom = ContentBottomPadding)) {
        item(key = "new") { LibraryRow("Créer une playlist", null, { ItemMenu.newPlaylist() }, icon = Icons.Rounded.Add, iconBackground = Color(0xFF26262B)) }
        item(key = "liked") { LibraryRow("Titres likés", "Playlist", { navigator.open(Route.LikedSongs) }, icon = Icons.Rounded.Favorite, iconBackground = Nflix.Red) }
        item(key = "downloads") { LibraryRow("Téléchargés", "Hors connexion", { deps.openDownloads() }, icon = Icons.Rounded.Download, iconBackground = Color(0xFF26262B)) }
        item(key = "sync") { LibraryRow("Importer une playlist", "Comptes synchronisés et liens de partage", { navigator.open(Route.SyncAccounts) }, icon = Icons.Rounded.Sync, iconBackground = Color(0xFF26262B)) }
        when {
            list == null && playlists is Load.Failed -> item(key = "error") { EmptyState(Icons.Rounded.MusicNote, "Playlists indisponibles", playlists.message) }
            list == null -> items(5, key = { "sk$it" }) { Skeleton(Modifier.padding(horizontal = 16.dp, vertical = 7.dp).fillMaxWidth().height(52.dp)) }
            else -> itemsIndexed(list, key = { _, it -> it.id }) { _, playlist ->
                LibraryRow(
                    playlist.name, playlist.childCount?.let { "Playlist · ${titleCount(it)}" } ?: "Playlist", { navigator.open(Route.Playlist(playlist.id)) },
                    imageUrl = deps.jellyfin.primary(playlist, 160), onLongClick = { ItemMenu.show(playlist) },
                ) {
                    IconButton(onClick = { ItemMenu.show(playlist) }) { Icon(Icons.Rounded.MoreVert, "Plus d'options", tint = Ds.Secondary) }
                }
            }
        }
    }
}
