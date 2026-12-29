package org.jellyfin.mobile.nflix.ui.screens

import androidx.compose.foundation.lazy.items
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.automirrored.rounded.PlaylistAdd
import androidx.compose.foundation.layout.RowScope
import org.jellyfin.mobile.downloads.DownloadStatus
import org.jellyfin.mobile.nflix.ui.design.redGlow
import org.jellyfin.mobile.nflix.ui.design.FillChips
import org.jellyfin.mobile.nflix.ui.design.Ds
import org.jellyfin.mobile.nflix.data.LibrarySort
import org.jellyfin.mobile.nflix.data.LibraryFilter
import androidx.compose.foundation.background
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Album
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import org.jellyfin.mobile.nflix.i18n.Text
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.jellyfin.mobile.nflix.data.Item
import org.jellyfin.mobile.nflix.ui.ContentBottomPadding
import org.jellyfin.mobile.nflix.ui.EmptyState
import org.jellyfin.mobile.nflix.ui.LocalDeps
import org.jellyfin.mobile.nflix.ui.LocalNavigator
import org.jellyfin.mobile.nflix.ui.NImage
import org.jellyfin.mobile.nflix.ui.Nflix
import org.jellyfin.mobile.nflix.ui.PosterCard
import org.jellyfin.mobile.nflix.ui.Route
import org.jellyfin.mobile.nflix.ui.Skeleton
import org.jellyfin.mobile.nflix.ui.appear
import org.jellyfin.mobile.nflix.ui.formatTicks
import org.jellyfin.mobile.nflix.ui.pressable
import org.jellyfin.mobile.nflix.ui.rememberLoad
import org.jellyfin.mobile.nflix.ui.sharedPoster
import org.jellyfin.mobile.nflix.ui.value

/** One artist of the grid once duplicates are folded: the item to open and the name to show. */
@androidx.compose.runtime.Immutable
private data class ArtistTile(val item: Item, val name: String, val image: String?)

private enum class ArtistSort(val label: String) { Name("A-Z"), NameDesc("Z-A"), Added("Ajoutés récemment"), Played("Les plus écoutés") }

@Composable
internal fun ArtistsGrid(viewId: String) {
    val deps = LocalDeps.current
    val navigator = LocalNavigator.current
    var sort by rememberSaveable { mutableStateOf(ArtistSort.Name) }
    val artists = rememberLoad("artists", viewId, sort) {
        when (sort) {
            ArtistSort.Added -> deps.jellyfin.artists(viewId, 0, 500, sortBy = "DateCreated,SortName", descending = true).items
            ArtistSort.Played -> deps.jellyfin.artists(viewId, 0, 500, sortBy = "PlayCount,SortName", descending = true).items
            else -> deps.jellyfin.artists(viewId, 0, 500).items
        }
    }.value
    // Same artist under several spellings or credits ("Daft Punk, Pharrell Williams") shows once.
    val tiles = remember(artists, sort) {
        artists?.let { list ->
            val groups = org.jellyfin.mobile.nflix.data.ArtistNames.group(list.distinctBy { it.id }, { it.name }) { deps.jellyfin.primary(it, 300) != null }
            val mapped = groups.map { (name, members) ->
                val best = members.first()
                ArtistTile(best, name, members.firstNotNullOfOrNull { deps.jellyfin.primary(it, 300) })
            }
            when (sort) {
                ArtistSort.Name -> mapped.sortedBy { org.jellyfin.mobile.nflix.data.ArtistNames.key(it.name) }
                ArtistSort.NameDesc -> mapped.sortedByDescending { org.jellyfin.mobile.nflix.data.ArtistNames.key(it.name) }
                else -> mapped
            }
        }
    }
    // Real pictures for artists the library has none for.
    val missing = remember(tiles) { tiles.orEmpty().filter { it.image == null }.map { it.name } }
    val pictures = rememberLoad("artist-pictures", missing) {
        if (missing.isEmpty()) emptyMap() else runCatching { deps.online.pictures(missing) }.getOrDefault(emptyMap())
    }.value.orEmpty()
    val similar = rememberLoad("music-online-feed") { force -> runCatching { deps.online.feed(refresh = force) }.getOrDefault(emptyList()) }
        .value.orEmpty().firstOrNull { it.key == "similar" }
    LazyVerticalGrid(
        columns = GridCells.Adaptive(104.dp),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = ContentBottomPadding),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        item(key = "sort", span = { GridItemSpan(maxLineSpan) }) {
            FillChips(ArtistSort.entries, sort, { it.label }, { sort = it }, perRow = 2)
        }
        val list = tiles
        if (list == null) items(12, key = { "sk$it" }) { Skeleton(Modifier.fillMaxWidth().aspectRatio(1f), RoundedCornerShape(100.dp)) }
        else items(list, key = { it.item.id }) { tile ->
            Column(Modifier.pressable({ navigator.open(Route.Artist(tile.item.id)) }, { org.jellyfin.mobile.nflix.ui.ItemMenu.show(tile.item) }), horizontalAlignment = Alignment.CenterHorizontally) {
                NImage(tile.image ?: pictures[tile.name], Modifier.fillMaxWidth().aspectRatio(1f).clip(CircleShape).sharedPoster("artist/${tile.item.id}"), description = tile.name, placeholderIcon = Icons.Rounded.Person)
                Spacer(Modifier.height(6.dp))
                Text(tile.name, style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center)
            }
        }
        if (similar != null && similar.artists.isNotEmpty()) {
            item(key = "online-title", span = { GridItemSpan(maxLineSpan) }) {
                Column {
                    Spacer(Modifier.height(8.dp))
                    Text("À découvrir", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Black)
                    Text(similar.title, style = MaterialTheme.typography.bodySmall, color = Nflix.Muted)
                }
            }
            items(similar.artists, key = { "online-${it.id}" }) { OnlineArtistBubble(it, 96.dp) }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun TrackRow(track: Item, number: Int, showArt: Boolean = false, playlistId: String? = null, onClick: () -> Unit) {
    val deps = LocalDeps.current
    val scope = rememberCoroutineScope()
    val userData by deps.jellyfin.userDataChanges.collectAsState()
    val favorite = (userData[track.id] ?: track.userData)?.favorite == true
    val playing = rememberPlayingId() == track.id
    val downloads by rememberDownloadStates()
    val download = downloads[track.id.replace("-", "")]
    Row(
        Modifier.fillMaxWidth()
            .combinedClickable(onClick = onClick, onLongClick = { org.jellyfin.mobile.nflix.ui.ItemMenu.show(track, playlistId) })
            .padding(start = 16.dp, end = 6.dp, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (showArt) {
            NImage(deps.jellyfin.primary(track, 120), Modifier.size(50.dp).clip(RoundedCornerShape(8.dp)), placeholderIcon = Icons.Rounded.MusicNote)
        } else {
            Box(Modifier.width(30.dp), contentAlignment = Alignment.Center) {
                if (playing) Icon(Icons.Rounded.GraphicEq, null, tint = Nflix.Red, modifier = Modifier.size(18.dp))
                else Text(number.toString(), style = MaterialTheme.typography.labelMedium, color = Ds.Secondary)
            }
        }
        Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
            Text(track.name, style = MaterialTheme.typography.titleSmall, color = if (playing) Nflix.Red else Nflix.Text, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (download != null) {
                    Icon(
                        Icons.Rounded.Download, if (download == DownloadStatus.DOWNLOADED) "Disponible hors connexion" else "Téléchargement en cours",
                        tint = if (download == DownloadStatus.DOWNLOADED) Nflix.Red else Ds.Secondary, modifier = Modifier.padding(end = 4.dp).size(13.dp),
                    )
                }
                Text(
                    listOfNotNull(track.artistItems.joinToString { it.name }.ifBlank { track.albumArtist }, track.runTimeTicks?.let { formatTicks(it) }).joinToString(" · "),
                    style = MaterialTheme.typography.bodySmall, color = Ds.Secondary, maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
            }
        }
        IconButton(onClick = { scope.launch { runCatching { deps.jellyfin.setFavorite(track, !favorite) } } }, modifier = Modifier.size(40.dp)) {
            Icon(if (favorite) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder, "Favori", tint = if (favorite) Nflix.Red else Ds.Secondary, modifier = Modifier.size(20.dp))
        }
        IconButton(onClick = { org.jellyfin.mobile.nflix.ui.ItemMenu.show(track, playlistId) }, modifier = Modifier.size(40.dp)) {
            Icon(Icons.Rounded.MoreVert, "Plus d'options", tint = Ds.Secondary, modifier = Modifier.size(20.dp))
        }
    }
}

/** Header of a playlist, album or artist: artwork, title, then the actions with shuffle and play. */
@Composable
internal fun CollectionHeader(
    title: String,
    subtitle: String?,
    image: String?,
    origin: String,
    round: Boolean = false,
    kind: String? = null,
    onMore: (() -> Unit)? = null,
    onPlay: () -> Unit,
    onShuffle: () -> Unit,
    art: (@Composable (Modifier) -> Unit)? = null,
    actions: @Composable RowScope.() -> Unit = {},
    extra: @Composable () -> Unit = {},
) {
    Column(Modifier.fillMaxWidth().redGlow(420.dp).statusBarsPadding().padding(top = 56.dp)) {
        val artModifier = Modifier.align(Alignment.CenterHorizontally).size(210.dp).clip(if (round) CircleShape else Ds.CardShape).sharedPoster(origin)
        if (art != null) art(artModifier) else NImage(image, artModifier, placeholderIcon = if (round) Icons.Rounded.Person else Icons.Rounded.Album)
        Column(Modifier.padding(start = 16.dp, end = 16.dp, top = 16.dp)) {
            Text(title, style = MaterialTheme.typography.headlineMedium.copy(letterSpacing = (-1).sp), fontWeight = FontWeight.Black, maxLines = 2, overflow = TextOverflow.Ellipsis)
            kind?.let { Text(it, style = MaterialTheme.typography.labelMedium, color = Nflix.Red, fontWeight = FontWeight.Bold) }
            subtitle?.takeIf { it.isNotBlank() }?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = Ds.Secondary) }
            extra()
        }
        Row(Modifier.fillMaxWidth().padding(start = 6.dp, end = 16.dp, top = 6.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            actions()
            if (onMore != null) IconButton(onClick = onMore, modifier = Modifier.size(44.dp)) { Icon(Icons.Rounded.MoreVert, "Plus d'options", tint = Ds.Secondary) }
            Spacer(Modifier.weight(1f))
            IconButton(onClick = onShuffle, modifier = Modifier.size(48.dp)) { Icon(Icons.Rounded.Shuffle, "Lecture aléatoire", Modifier.size(26.dp), tint = Nflix.Text) }
            Spacer(Modifier.width(6.dp))
            Box(Modifier.size(56.dp).clip(CircleShape).background(Ds.redBrush).pressable(onPlay), contentAlignment = Alignment.Center) {
                Icon(Icons.Rounded.PlayArrow, "Lecture", Modifier.size(34.dp), tint = Color.White)
            }
        }
    }
}

@Composable
internal fun HeaderAction(icon: ImageVector, description: String, active: Boolean = false, onClick: () -> Unit) {
    IconButton(onClick = onClick, modifier = Modifier.size(44.dp)) { Icon(icon, description, tint = if (active) Nflix.Red else Ds.Secondary) }
}

/** Downloads every library track of a collection; turns into a check once they are all on the phone. */
@Composable
internal fun DownloadAllAction(ids: List<String>) {
    val deps = LocalDeps.current
    val downloads by rememberDownloadStates()
    val summary = downloadSummary(ids, downloads)
    val complete = summary != null && summary.first == summary.second
    HeaderAction(
        if (complete) Icons.Rounded.CheckCircle else Icons.Rounded.Download,
        if (complete) "Disponible hors connexion" else "Tout télécharger", active = summary != null,
    ) {
        when {
            ids.isEmpty() -> Unit
            complete -> deps.openDownloads()
            else -> {
                deps.downloadItems(ids.filter { downloads[it.replace("-", "")] != DownloadStatus.DOWNLOADED })
                org.jellyfin.mobile.nflix.ui.ItemMenu.message = "Téléchargement lancé"
            }
        }
    }
}

@Composable
internal fun DownloadProgressLine(ids: List<String>) {
    val downloads by rememberDownloadStates()
    val (done, total) = downloadSummary(ids, downloads) ?: return
    Column(Modifier.padding(horizontal = 16.dp, vertical = 4.dp)) {
        Text(
            if (done == total) "Disponible hors connexion" else "Téléchargement : $done sur $total",
            style = MaterialTheme.typography.labelSmall, color = Ds.Secondary,
        )
        if (done < total) {
            androidx.compose.material3.LinearProgressIndicator(
                progress = { done.toFloat() / total }, color = Nflix.Red, trackColor = Ds.Divider,
                modifier = Modifier.fillMaxWidth().padding(top = 4.dp).height(3.dp),
            )
        }
    }
}

private fun shareCollection(context: android.content.Context, item: Item) {
    val intent = android.content.Intent(android.content.Intent.ACTION_SEND).apply {
        type = "text/plain"
        putExtra(android.content.Intent.EXTRA_TEXT, org.jellyfin.mobile.nflix.ShareLink.forItem(item.id, item.name))
    }
    runCatching { context.startActivity(android.content.Intent.createChooser(intent, "Partager « ${item.name} »")) }
}

@Composable
fun AlbumScreen(id: String) {
    val deps = LocalDeps.current
    val scope = rememberCoroutineScope()
    val context = androidx.compose.ui.platform.LocalContext.current
    val navigator = LocalNavigator.current
    val album = rememberLoad("album", id, initial = deps.jellyfin.cachedItem(id)) { deps.jellyfin.item(id, it) }.value
    val tracks = rememberLoad("tracks", id) { deps.jellyfin.albumTracks(id) }.value
    Box(Modifier.fillMaxSize()) {
        LazyColumn(contentPadding = PaddingValues(bottom = ContentBottomPadding)) {
            item(key = "header") {
                CollectionHeader(
                    title = album?.name ?: "",
                    subtitle = listOfNotNull(album?.albumArtist, album?.year?.toString(), tracks?.let { "${it.size} titres" }).joinToString(" · "),
                    image = album?.let { deps.jellyfin.primary(it, 600) },
                    origin = "grid-albums/$id",
                    kind = "Album",
                    onMore = album?.let { a -> { org.jellyfin.mobile.nflix.ui.ItemMenu.show(a) } },
                    onPlay = { tracks?.let { deps.music.play(it) } },
                    onShuffle = { tracks?.let { deps.music.play(it, shuffle = true) } },
                    actions = {
                        DownloadAllAction(tracks.orEmpty().map { it.id })
                        album?.let { a ->
                            val favorite = isFavorite(a)
                            HeaderAction(if (favorite) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder, "Favori", favorite) { scope.launch { runCatching { deps.jellyfin.setFavorite(a, !favorite) } } }
                        }
                        HeaderAction(Icons.AutoMirrored.Rounded.PlaylistAdd, "Ajouter à une playlist") { org.jellyfin.mobile.nflix.ui.ItemMenu.addToPlaylist(tracks.orEmpty()) }
                        album?.let { a -> HeaderAction(Icons.Rounded.Share, "Partager") { shareCollection(context, a) } }
                    },
                    extra = {
                        album?.albumArtists?.firstOrNull()?.let { artist ->
                            Text("Voir l'artiste", color = Nflix.Red, style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(top = 6.dp).clip(RoundedCornerShape(6.dp)).clickable { navigator.open(Route.Artist(artist.id)) }.padding(vertical = 4.dp))
                        }
                        album?.let { a ->
                            Text("Signaler un problème", color = Nflix.Muted, style = MaterialTheme.typography.labelMedium, modifier = Modifier.padding(top = 6.dp).clickable { org.jellyfin.mobile.nflix.ui.ItemMenu.report(a) })
                        }
                    },
                )
            }
            item(key = "download-line") { DownloadProgressLine(tracks.orEmpty().map { it.id }) }
            if (tracks == null) item { Skeleton(Modifier.padding(20.dp).fillMaxWidth().height(200.dp)) }
            else itemsIndexed(tracks, key = { _, t -> t.id }) { index, track ->
                Box(Modifier.appear(index.coerceAtMost(8) * 25)) { TrackRow(track, track.indexNumber ?: (index + 1)) { deps.music.play(tracks, index) } }
            }
        }
        BackButton()
    }
}

@Composable
fun ArtistScreen(id: String) {
    val deps = LocalDeps.current
    val navigator = LocalNavigator.current
    val artist = rememberLoad("artist", id, initial = deps.jellyfin.cachedItem(id)) { deps.jellyfin.item(id, it) }.value
    val albums = rememberLoad("artist-albums", id) { deps.jellyfin.artistAlbums(id) }.value.orEmpty()
    val top = rememberLoad("artist-top", id) { deps.jellyfin.artistTopTracks(id) }.value.orEmpty()
    val scope = rememberCoroutineScope()
    val ownImage = artist?.let { deps.jellyfin.primary(it, 600) }
    val onlinePicture = rememberLoad("artist-picture", artist?.name, ownImage == null) {
        val name = artist?.name
        if (name == null || ownImage != null) null else runCatching { deps.online.pictures(listOf(name))[name] }.getOrNull()
    }.value
    Box(Modifier.fillMaxSize()) {
        LazyVerticalGrid(
            columns = GridCells.Fixed(3),
            contentPadding = PaddingValues(bottom = ContentBottomPadding),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            item(span = { GridItemSpan(maxLineSpan) }, key = "header") {
                CollectionHeader(
                    title = artist?.name ?: "", subtitle = "${albums.size} albums",
                    image = ownImage ?: onlinePicture, origin = "artist/$id", round = true, kind = "Artiste",
                    onMore = artist?.let { a -> { org.jellyfin.mobile.nflix.ui.ItemMenu.show(a) } },
                    onPlay = { if (top.isNotEmpty()) deps.music.play(top) else artist?.let { a -> deps.play(scope, a) } },
                    onShuffle = { artist?.let { a -> deps.play(scope, a) } },
                )
            }
            if (top.isNotEmpty()) {
                item(span = { GridItemSpan(maxLineSpan) }, key = "top-title") { org.jellyfin.mobile.nflix.ui.SectionHeader("Titres populaires") }
                top.distinctBy { it.id }.forEachIndexed { index, track ->
                    item(span = { GridItemSpan(maxLineSpan) }, key = "top-${track.id}") { TrackRow(track, index + 1, showArt = true) { deps.music.play(top, index) } }
                }
            }
            artist?.name?.let { name ->
                item(span = { GridItemSpan(maxLineSpan) }, key = "cross-links") { CrossLinks(name, showArtist = false, showPerson = true) }
            }
            artist?.overview?.takeIf { it.isNotBlank() }?.let { bio ->
                item(span = { GridItemSpan(maxLineSpan) }, key = "bio") {
                    var expanded by remember { mutableStateOf(false) }
                    Column(Modifier.padding(horizontal = 20.dp, vertical = 8.dp).clip(RoundedCornerShape(10.dp)).background(Nflix.SurfaceHigh).clickable { expanded = !expanded }.padding(14.dp)) {
                        Text("À propos", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                        Spacer(Modifier.height(6.dp))
                        Text(bio, style = MaterialTheme.typography.bodyMedium, color = Nflix.Text.copy(alpha = 0.8f), maxLines = if (expanded) Int.MAX_VALUE else 4, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
            if (albums.isNotEmpty()) {
                item(span = { GridItemSpan(maxLineSpan) }, key = "albums-title") { org.jellyfin.mobile.nflix.ui.SectionHeader("Sur Nflix") }
            }
            items(albums.distinctBy { it.id }, key = { it.id }) { album ->
                Box(Modifier.padding(horizontal = 5.dp)) {
                    PosterCard(album, deps.jellyfin.primary(album, 300), "artist-$id/${album.id}", { navigator.open(Route.Album(album.id)) },
                        width = androidx.compose.ui.unit.Dp.Unspecified, aspect = 1f, modifier = Modifier.fillMaxWidth())
                }
            }
            artist?.name?.let { name ->
                item(span = { GridItemSpan(maxLineSpan) }, key = "online-section") {
                    val localTitles = rememberLoad("artist-all-titles", id) {
                        deps.jellyfin.items(includeTypes = "Audio", limit = 1000, extra = mapOf("artistIds" to id)).items
                            .map { org.jellyfin.mobile.nflix.data.VideoCatalog.normalize(it.name) }.toSet()
                    }.value
                    if (localTitles != null) OnlineArtistSection(name, localTitles)
                }
            }
        }
        BackButton()
    }
}

@Composable
fun PlaylistScreen(id: String) {
    val deps = LocalDeps.current
    val scope = rememberCoroutineScope()
    val context = androidx.compose.ui.platform.LocalContext.current
    var adding by remember { mutableStateOf(false) }
    val playlist = rememberLoad("playlist", id, initial = deps.jellyfin.cachedItem(id)) { deps.jellyfin.item(id, it) }.value
    var pendingRevision by remember { mutableStateOf(0) }
    val pending = rememberLoad("playlist-pending", id, org.jellyfin.mobile.nflix.ui.ItemMenu.revision, pendingRevision) { runCatching { deps.sync.pending(id) }.getOrDefault(emptyList()) }.value.orEmpty()
    // Reload the library part only when a pending track has moved into it.
    val items = rememberLoad("playlist-items", id, org.jellyfin.mobile.nflix.ui.ItemMenu.revision, pending.size) { deps.jellyfin.playlistItems(id) }.value
    // Pending tracks move into the playlist once the server has them: re-check now and then.
    LaunchedEffect(id, pending.isNotEmpty()) {
        while (pending.isNotEmpty()) { kotlinx.coroutines.delay(if (pending.any { it.progress in 0..99 }) 8_000 else 30_000); pendingRevision++ }
    }
    Box(Modifier.fillMaxSize()) {
        LazyColumn(contentPadding = PaddingValues(bottom = ContentBottomPadding)) {
            item(key = "header") {
                CollectionHeader(
                    title = playlist?.name ?: "", subtitle = items?.let { "${it.size + pending.size} éléments" },
                    image = playlist?.let { deps.jellyfin.primary(it, 600) }, origin = "grid-playlists/$id", kind = "Playlist",
                    onMore = playlist?.let { p -> { org.jellyfin.mobile.nflix.ui.ItemMenu.show(p) } },
                    onPlay = { playlist?.let { deps.play(scope, it) } },
                    onShuffle = { items?.let { list -> if (list.any { it.type == "Audio" }) deps.music.play(list, shuffle = true) else playlist?.let { deps.play(scope, it) } } },
                    actions = {
                        DownloadAllAction(items.orEmpty().map { it.id })
                        HeaderAction(Icons.Rounded.Add, "Ajouter des titres") { adding = true }
                        playlist?.let { p -> HeaderAction(Icons.Rounded.Share, "Partager") { shareCollection(context, p) } }
                    },
                )
            }
            item(key = "download-line") { DownloadProgressLine(items.orEmpty().map { it.id }) }
            if (items != null && items.isEmpty() && pending.isEmpty()) item(key = "empty") {
                EmptyState(Icons.Rounded.MusicNote, "Playlist vide", "Touchez + pour ajouter des titres.")
            }
            if (items == null) item(key = "loading") { Skeleton(Modifier.padding(16.dp).fillMaxWidth().height(200.dp)) }
            items?.let { list ->
                itemsIndexed(list, key = { i, t -> "$i-${t.id}" }) { index, entry ->
                    if (entry.type == "Audio") TrackRow(entry, index + 1, showArt = true, playlistId = id) { deps.music.play(list, index) }
                    else TrackRow(entry, index + 1, showArt = true, playlistId = id) { deps.play(scope, entry) }
                }
            }
            if (pending.isNotEmpty()) {
                item(key = "pending-title") {
                    Column(Modifier.padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 4.dp)) {
                        Text("En ligne", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = Nflix.Text)
                        Text("Lus en streaming, ajoutés automatiquement au serveur dès qu'ils sont disponibles", style = MaterialTheme.typography.labelSmall, color = Nflix.Muted)
                    }
                }
                itemsIndexed(pending, key = { _, t -> "p-${t.id}" }) { index, track ->
                    OnlineTrackRow(
                        track.toOnline(), null, showCover = true,
                        onClick = {
                            val playable = pending.filter { it.videoId.isNotBlank() }
                            val start = playable.indexOfFirst { it.id == track.id }
                            if (start >= 0) deps.music.playOnline(playable.map { it.toOnline() }, start) { deps.sync.pendingStreamUrl(it) }
                            else org.jellyfin.mobile.nflix.ui.ItemMenu.message = "Titre indisponible en ligne"
                        },
                        onLongClick = {
                            scope.launch {
                                val ok = runCatching { deps.sync.removePending(id, track.id) }.isSuccess
                                org.jellyfin.mobile.nflix.ui.ItemMenu.message = if (ok) "« ${track.title} » retiré de la playlist" else "Suppression impossible"
                                pendingRevision++
                            }
                        },
                        status = track.status.ifBlank { "En préparation" },
                        progress = track.progress,
                    )
                }
            }
        }
        BackButton()
        if (adding) AddTracksSheet(id, playlist?.name.orEmpty(), items.orEmpty().map { it.id }.toSet()) { adding = false }
    }
}

@Composable
fun LikedSongsScreen() {
    val deps = LocalDeps.current
    val views = rememberLoad("views") { deps.jellyfin.views(it) }.value.orEmpty()
    val music = views.firstOrNull { it.collectionType == "music" }
    val userData by deps.jellyfin.userDataChanges.collectAsState()
    val loaded = rememberLoad("liked-songs", music?.id) {
        if (music == null) emptyList() else deps.jellyfin.items(parentId = music.id, includeTypes = "Audio", filter = LibraryFilter.Favorites, sort = LibrarySort.Added, limit = 500, force = it).items
    }.value
    // An unliked title leaves the list at once.
    val tracks = remember(loaded, userData) { loaded?.filter { (userData[it.id] ?: it.userData)?.favorite != false } }
    Box(Modifier.fillMaxSize()) {
        LazyColumn(contentPadding = PaddingValues(bottom = ContentBottomPadding)) {
            item(key = "header") {
                CollectionHeader(
                    title = "Titres likés", subtitle = "${tracks?.size ?: 0} titres", image = null, origin = "liked", kind = "Playlist",
                    onPlay = { tracks?.takeIf { it.isNotEmpty() }?.let { deps.music.play(it) } },
                    onShuffle = { tracks?.takeIf { it.isNotEmpty() }?.let { deps.music.play(it, shuffle = true) } },
                    art = { modifier -> Box(modifier.background(Ds.redBrush), contentAlignment = Alignment.Center) { Icon(Icons.Rounded.Favorite, null, tint = Color.White, modifier = Modifier.size(80.dp)) } },
                    actions = { DownloadAllAction(tracks.orEmpty().map { it.id }) },
                )
            }
            item(key = "download-line") { DownloadProgressLine(tracks.orEmpty().map { it.id }) }
            when {
                tracks == null -> items(6, key = { "sk$it" }) { Skeleton(Modifier.padding(horizontal = 16.dp, vertical = 6.dp).fillMaxWidth().height(52.dp)) }
                tracks.isEmpty() -> item(key = "empty") { EmptyState(Icons.Rounded.Favorite, "Aucun titre liké", "Touchez le cœur d'un titre pour le retrouver ici.") }
                else -> itemsIndexed(tracks, key = { _, t -> t.id }) { index, track -> TrackRow(track, index + 1, showArt = true) { deps.music.play(tracks, index) } }
            }
        }
        BackButton()
    }
}
