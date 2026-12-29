package org.jellyfin.mobile.nflix.ui.screens

import org.jellyfin.mobile.nflix.ui.titleCount
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Bedtime
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import org.jellyfin.mobile.downloads.DownloadStatus
import org.jellyfin.mobile.nflix.data.Item
import org.jellyfin.mobile.nflix.i18n.Text
import org.jellyfin.mobile.nflix.ui.ItemMenu
import org.jellyfin.mobile.nflix.ui.LocalDeps
import org.jellyfin.mobile.nflix.ui.NImage
import org.jellyfin.mobile.nflix.ui.Nflix
import org.jellyfin.mobile.nflix.ui.design.Ds
import org.jellyfin.mobile.nflix.ui.pressable
import org.jellyfin.mobile.nflix.ui.rememberLoad
import org.jellyfin.mobile.nflix.ui.value

/** Id of the track in the player. Rows only recompose when the track changes, not on pause or buffering. */
@Composable
internal fun rememberPlayingId(): String? {
    val music = LocalDeps.current.music
    val flow = remember(music) { music.state.map { it.current?.id }.distinctUntilChanged() }
    return flow.collectAsState(music.state.value.current?.id).value
}

@Composable
internal fun rememberDownloadStates(): State<Map<String, DownloadStatus>> {
    val deps = LocalDeps.current
    val flow = remember(deps) { deps.downloadStates.distinctUntilChanged() }
    return flow.collectAsState(emptyMap())
}

/** "3 sur 12" style progress of a collection on this phone; null when nothing of it was asked for. */
internal fun downloadSummary(ids: List<String>, states: Map<String, DownloadStatus>): Pair<Int, Int>? {
    if (ids.isEmpty()) return null
    val keys = ids.map { it.replace("-", "") }.distinct()
    if (keys.none { it in states }) return null
    return keys.count { states[it] == DownloadStatus.DOWNLOADED } to keys.size
}

/** A library track of the player, for the heart. Null for online tracks and offline files. */
@Composable
internal fun rememberTrackItem(id: String?): Item? {
    val deps = LocalDeps.current
    val libraryId = id?.takeIf { !it.contains(':') && !it.contains('/') }
    return rememberLoad("track-item", libraryId, initial = libraryId?.let { deps.jellyfin.cachedItem(it) }) {
        libraryId?.let { deps.jellyfin.item(it) }
    }.value?.takeIf { it.id == libraryId }
}

@Composable
internal fun isFavorite(item: Item): Boolean {
    val deps = LocalDeps.current
    val userData by deps.jellyfin.userDataChanges.collectAsState()
    return (userData[item.id] ?: item.userData)?.favorite == true
}

/** Square (or round) tile of a three column grid. */
@Composable
internal fun SquareTile(
    title: String,
    subtitle: String?,
    imageUrl: String?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    round: Boolean = false,
    placeholder: ImageVector = Icons.Rounded.MusicNote,
    onLongClick: (() -> Unit)? = null,
    overlay: @Composable androidx.compose.foundation.layout.BoxScope.() -> Unit = {},
) {
    Column(modifier.fillMaxWidth().pressable(onClick, onLongClick), horizontalAlignment = if (round) Alignment.CenterHorizontally else Alignment.Start) {
        Box(Modifier.fillMaxWidth().aspectRatio(1f).clip(if (round) CircleShape else RoundedCornerShape(12.dp))) {
            NImage(imageUrl, Modifier.fillMaxSize(), description = title, placeholderIcon = placeholder)
            overlay()
        }
        Text(title, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = if (round) TextAlign.Center else TextAlign.Start, modifier = Modifier.padding(top = 6.dp))
        if (!subtitle.isNullOrBlank()) Text(subtitle, style = MaterialTheme.typography.labelSmall, color = Ds.Secondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** Row of a library list: square art, title, subtitle. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun LibraryRow(
    title: String,
    subtitle: String?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    imageUrl: String? = null,
    icon: ImageVector = Icons.AutoMirrored.Rounded.QueueMusic,
    iconBackground: Color? = null,
    onLongClick: (() -> Unit)? = null,
    trailing: @Composable () -> Unit = {},
) {
    Row(
        modifier.fillMaxWidth().combinedClickable(onClick = onClick, onLongClick = onLongClick).padding(horizontal = Ds.Gutter, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val shape = RoundedCornerShape(8.dp)
        if (iconBackground != null) {
            Box(Modifier.size(52.dp).clip(shape).background(iconBackground), contentAlignment = Alignment.Center) { Icon(icon, null, tint = Color.White) }
        } else {
            NImage(imageUrl, Modifier.size(52.dp).clip(shape), placeholderIcon = icon)
        }
        Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
            Text(title, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (!subtitle.isNullOrBlank()) Text(subtitle, style = MaterialTheme.typography.bodySmall, color = Ds.Secondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        trailing()
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun MusicSheet(onDismiss: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    val sheet = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheet, containerColor = Nflix.SurfaceHigh, contentColor = Nflix.Text) {
        Column(Modifier.navigationBarsPadding().padding(bottom = 12.dp), content = content)
    }
}

@Composable
internal fun SheetRow(icon: ImageVector, label: String, selected: Boolean = false, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 20.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Icon(icon, null, tint = if (selected) Nflix.Red else Nflix.Text, modifier = Modifier.size(22.dp))
        Text(label, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
        if (selected) Icon(Icons.Rounded.Check, null, tint = Nflix.Red)
    }
}

@Composable
private fun SheetTitle(title: String) =
    Text(title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Black, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp))

/** Sleep timer of the music player. */
@Composable
internal fun SleepTimerSheet(onDismiss: () -> Unit) {
    val deps = LocalDeps.current
    val timer by deps.music.sleep.collectAsState()
    var now by remember { mutableStateOf(System.currentTimeMillis()) }
    LaunchedEffect(timer) {
        while (true) {
            now = System.currentTimeMillis()
            delay(1_000)
        }
    }
    MusicSheet(onDismiss) {
        SheetTitle("Minuteur de veille")
        timer?.takeIf { !it.endOfTrack }?.let {
            val left = ((it.endsAt - now).coerceAtLeast(0) + 59_999) / 60_000
            Text("Arrêt dans $left min", style = MaterialTheme.typography.bodyMedium, color = Ds.Secondary, modifier = Modifier.padding(horizontal = 20.dp))
        }
        listOf(15, 30, 45, 60).forEach { minutes ->
            SheetRow(Icons.Rounded.Bedtime, "$minutes minutes") { deps.music.sleepIn(minutes); onDismiss() }
        }
        SheetRow(Icons.Rounded.MusicNote, "Fin du morceau", selected = timer?.endOfTrack == true) { deps.music.sleepAtEndOfTrack(); onDismiss() }
        if (timer != null) SheetRow(Icons.Rounded.Check, "Désactiver le minuteur") { deps.music.sleepIn(0); onDismiss() }
    }
}

/** Choice of an existing or new playlist, when the titles are not known yet (online track). */
@Composable
internal fun PlaylistChooser(title: String, onDismiss: () -> Unit, onChosen: (id: String, name: String) -> Unit) {
    val deps = LocalDeps.current
    val playlists = rememberLoad("audio-playlists", ItemMenu.revision) { deps.jellyfin.audioPlaylists(it) }.value
    MusicSheet(onDismiss) {
        SheetTitle(title)
        LazyColumn(Modifier.heightIn(max = 420.dp)) {
            items(playlists.orEmpty(), key = { it.id }) { playlist ->
                LibraryRow(playlist.name, playlist.childCount?.let { titleCount(it) }, { onChosen(playlist.id, playlist.name) }, imageUrl = deps.jellyfin.primary(playlist, 120))
            }
        }
        if (playlists?.isEmpty() == true) {
            Text("Créez d'abord une playlist dans la bibliothèque.", color = Ds.Secondary, modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp))
        }
    }
}

/** "Ajouter des titres": search the library and add to the open playlist, one tap per title. */
@Composable
internal fun AddTracksSheet(playlistId: String, playlistName: String, already: Set<String>, onDismiss: () -> Unit) {
    val deps = LocalDeps.current
    val scope = rememberCoroutineScope()
    var query by remember { mutableStateOf("") }
    var results by remember { mutableStateOf<List<Item>>(emptyList()) }
    val added = remember { mutableStateListOf<String>() }
    LaunchedEffect(query) {
        if (query.isNotBlank()) delay(250)
        results = runCatching {
            deps.jellyfin.items(includeTypes = "Audio", searchTerm = query.trim().ifBlank { null }, limit = 40).items
        }.getOrDefault(results)
    }
    MusicSheet({ if (added.isNotEmpty()) ItemMenu.changed("Ajouté à « $playlistName »"); onDismiss() }) {
        SheetTitle("Ajouter des titres")
        OutlinedTextField(
            value = query, onValueChange = { query = it }, singleLine = true,
            placeholder = { Text("Titre, artiste, album") },
            leadingIcon = { Icon(Icons.Rounded.Search, null) },
            colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = Nflix.Red),
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp),
        )
        LazyColumn(Modifier.heightIn(max = 460.dp)) {
            items(results.distinctBy { it.id }, key = { it.id }) { track ->
                val inList = track.id in already || track.id in added
                fun add() {
                    if (inList) return
                    added += track.id
                    scope.launch {
                        runCatching { deps.jellyfin.addToPlaylist(playlistId, listOf(track.id)) }
                            .onFailure { added -= track.id; ItemMenu.message = "Ajout refusé par le serveur." }
                    }
                }
                LibraryRow(
                    track.name, track.artistItems.joinToString { it.name }.ifBlank { track.albumArtist }, ::add,
                    imageUrl = deps.jellyfin.primary(track, 120), icon = Icons.Rounded.MusicNote,
                ) {
                    Icon(if (inList) Icons.Rounded.Check else Icons.Rounded.Add, if (inList) "Déjà dans la playlist" else "Ajouter", tint = if (inList) Nflix.Red else Nflix.Text)
                }
            }
        }
    }
}
