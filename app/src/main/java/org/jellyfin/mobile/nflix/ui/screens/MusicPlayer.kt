package org.jellyfin.mobile.nflix.ui.screens

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.rounded.Album
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.Bedtime
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.Lyrics
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.RepeatOne
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.media3.common.Player
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.jellyfin.mobile.downloads.DownloadStatus
import org.jellyfin.mobile.nflix.data.OnlineTrack
import org.jellyfin.mobile.nflix.i18n.Text
import org.jellyfin.mobile.nflix.music.Track
import org.jellyfin.mobile.nflix.ui.CastButton
import org.jellyfin.mobile.nflix.ui.CastRemoteSheet
import org.jellyfin.mobile.nflix.ui.EmptyState
import org.jellyfin.mobile.nflix.ui.ItemMenu
import org.jellyfin.mobile.nflix.ui.LocalDeps
import org.jellyfin.mobile.nflix.ui.LocalNavigator
import org.jellyfin.mobile.nflix.ui.NImage
import org.jellyfin.mobile.nflix.ui.Nflix
import org.jellyfin.mobile.nflix.ui.design.Ds
import org.jellyfin.mobile.nflix.ui.formatTicks
import org.jellyfin.mobile.nflix.ui.rememberLoad
import org.jellyfin.mobile.nflix.ui.sharedPoster
import org.jellyfin.mobile.nflix.ui.value

/** Full screen player with synced lyrics (LrcLib plugin through the Jellyfin lyrics API) and queue. */
@Composable
fun NowPlayingScreen() {
    val deps = LocalDeps.current
    val navigator = LocalNavigator.current
    val scope = rememberCoroutineScope()
    val state by deps.music.state.collectAsState()
    val track = state.current
    var panel by rememberSaveable { mutableIntStateOf(0) } // 0 artwork, 1 lyrics, 2 queue
    var sleepSheet by remember { mutableStateOf(false) }
    var onlineMenu by remember { mutableStateOf<OnlineTrack?>(null) }
    var castRemote by remember { mutableStateOf(false) }
    if (track == null) {
        LaunchedEffect(Unit) { navigator.back() }
        return
    }
    val item = rememberTrackItem(track.id)
    // Only catalogue tracks (numeric ids) can be asked for on the server.
    val online = remember(track) {
        track.id.removePrefix("dz:").takeIf { track.id.startsWith("dz:") && it.all(Char::isDigit) }
            ?.let { OnlineTrack(id = it, title = track.title, artist = track.artist, album = track.album.orEmpty(), cover = track.artwork.orEmpty()) }
    }
    LaunchedEffect(online?.id) { online?.let { OnlineLibrary.refresh(deps, listOf(it.id)) } }
    val context = LocalContext.current
    val visualPrefs = remember { context.getSharedPreferences("nflix_player", android.content.Context.MODE_PRIVATE) }
    var vinyl by remember { mutableStateOf(visualPrefs.getBoolean("vinyl", true)) }
    val sleep by deps.music.sleep.collectAsState()
    val downloads by rememberDownloadStates()

    Box(Modifier.fillMaxSize().background(Nflix.Night)) {
        AmbientBackground(track.artwork, state.isPlaying)
        Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().padding(horizontal = 20.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = { navigator.back() }) { Icon(Icons.Rounded.ExpandMore, "Réduire", modifier = Modifier.size(30.dp)) }
                Text(track.album ?: "Lecture en cours", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold, color = Ds.Secondary, modifier = Modifier.weight(1f), textAlign = TextAlign.Center, maxLines = 1, overflow = TextOverflow.Ellipsis)
                IconButton(onClick = {
                    when {
                        online != null -> onlineMenu = online
                        else -> ItemMenu.showPlayer()
                    }
                }) { Icon(Icons.Rounded.MoreVert, "Plus d'options") }
            }
            Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                AnimatedContent(panel, transitionSpec = { fadeIn(tween(200)) togetherWith fadeOut(tween(120)) }, label = "np-panel") { p ->
                    when (p) {
                        1 -> LyricsPanel(track) { deps.music.seekTo(it) }
                        2 -> QueuePanel()
                        else -> Box(
                            Modifier.fillMaxSize().pointerInput(Unit) {
                                var drag = 0f
                                detectHorizontalDragGestures(
                                    onDragStart = { drag = 0f },
                                    onDragEnd = { if (drag < -100f) deps.music.next() else if (drag > 100f) deps.music.previous() },
                                ) { _, amount -> drag += amount }
                            },
                            contentAlignment = Alignment.Center,
                        ) {
                            AnimatedContent(track.id, transitionSpec = { fadeIn(tween(250)) togetherWith fadeOut(tween(180)) }, label = "np-art") { _ ->
                                AnimatedArtwork(track.artwork, state.isPlaying, vinyl, Modifier.sharedPoster("now-playing-art"))
                            }
                        }
                    }
                }
            }
            Spacer(Modifier.height(14.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(track.title, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Black, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.basicMarquee())
                    Text(track.artist, style = MaterialTheme.typography.bodyLarge, color = Ds.Secondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                if (item != null) {
                    val favorite = isFavorite(item)
                    IconButton(onClick = { scope.launch { runCatching { deps.jellyfin.setFavorite(item, !favorite) } } }) {
                        Icon(if (favorite) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder, "Favori", tint = if (favorite) Nflix.Red else Color.White, modifier = Modifier.size(28.dp))
                    }
                } else if (online != null) {
                    OnlineAddButton(online)
                }
            }
            Spacer(Modifier.height(6.dp))
            SeekRow(track.id, state.isPlaying)
            Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                BouncyIconButton(Icons.Rounded.Shuffle, "Aléatoire", { deps.music.toggleShuffle() }, tint = if (state.shuffle) Nflix.Red else Nflix.Text, spinOnChange = state.shuffle)
                BouncyIconButton(Icons.Rounded.SkipPrevious, "Précédent", { deps.music.previous() }, size = 56.dp, iconSize = 36.dp, nudge = -18f)
                Box(contentAlignment = Alignment.Center) {
                    AnimatedPlayButton(state.isPlaying) { deps.music.toggle() }
                    if (state.buffering) CircularProgressIndicator(Modifier.size(80.dp), strokeWidth = 2.dp, color = Color.White)
                }
                BouncyIconButton(Icons.Rounded.SkipNext, "Suivant", { deps.music.next() }, size = 56.dp, iconSize = 36.dp, nudge = 18f)
                BouncyIconButton(
                    if (state.repeatMode == Player.REPEAT_MODE_ONE) Icons.Rounded.RepeatOne else Icons.Rounded.Repeat, "Répéter", { deps.music.cycleRepeat() },
                    tint = if (state.repeatMode != Player.REPEAT_MODE_OFF) Nflix.Red else Nflix.Text, spinOnChange = state.repeatMode,
                )
            }
            Row(Modifier.fillMaxWidth().padding(bottom = 10.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                val small = Modifier.size(42.dp)
                if (item != null) {
                    CastButton(deps.cast, onOpenRemote = { castRemote = true })
                    val status = downloads[item.id.replace("-", "")]
                    IconButton(onClick = { scope.launch { runCatching { deps.downloadComplete(item) } } }, modifier = small, enabled = status != DownloadStatus.DOWNLOADED) {
                        Icon(
                            if (status == DownloadStatus.DOWNLOADED) Icons.Rounded.CheckCircle else Icons.Rounded.Download,
                            if (status == DownloadStatus.DOWNLOADED) "Disponible hors connexion" else "Télécharger",
                            tint = if (status != null) Nflix.Red else Ds.Secondary,
                        )
                    }
                }
                IconButton(onClick = { sleepSheet = true }, modifier = small) { Icon(Icons.Rounded.Bedtime, "Minuteur de veille", tint = if (sleep != null) Nflix.Red else Ds.Secondary) }
                IconButton(onClick = { vinyl = !vinyl; visualPrefs.edit().putBoolean("vinyl", vinyl).apply(); panel = 0 }, modifier = small) {
                    Icon(if (vinyl) Icons.Rounded.Album else Icons.Rounded.Image, if (vinyl) "Afficher la pochette" else "Afficher le vinyle", tint = if (panel == 0) Nflix.Red else Ds.Secondary)
                }
                IconButton(onClick = { panel = if (panel == 1) 0 else 1 }, modifier = small) { Icon(Icons.Rounded.Lyrics, "Paroles", tint = if (panel == 1) Nflix.Red else Ds.Secondary) }
                IconButton(onClick = { panel = if (panel == 2) 0 else 2 }, modifier = small) { Icon(Icons.AutoMirrored.Rounded.QueueMusic, "File d'attente", tint = if (panel == 2) Nflix.Red else Ds.Secondary) }
                IconButton(onClick = { deps.music.stop() }, modifier = small) { Icon(Icons.Rounded.Stop, "Arrêter la musique", tint = Ds.Secondary) }
            }
        }
        if (sleepSheet) SleepTimerSheet { sleepSheet = false }
        OnlineTrackMenu(onlineMenu) { onlineMenu = null }
        if (castRemote) CastRemoteSheet(deps.cast) { castRemote = false }
    }

    // A screen was chosen: hand the library part of the queue to it and pause the phone.
    val castStatus by deps.cast.active.collectAsState()
    val connected = castStatus != null
    var handedOff by rememberSaveable { mutableStateOf(deps.cast.connected) }
    LaunchedEffect(connected) {
        if (!connected) {
            handedOff = false
            return@LaunchedEffect
        }
        if (handedOff) return@LaunchedEffect
        handedOff = true
        val ids = state.queue.drop(state.index).map { it.id }.filter { !it.contains(':') && !it.contains('/') }.take(50)
        if (ids.isEmpty() || ids.first() != track.id) return@LaunchedEffect
        val items = ids.mapNotNull { runCatching { deps.jellyfin.item(it) }.getOrNull() }
        if (items.isNotEmpty() && runCatching { deps.cast.play(items, deps.music.position() * 10_000) }.getOrDefault(false)) deps.music.pause()
    }
}

/** Position and seek bar, apart so that the clock only recomposes this row. */
@Composable
private fun SeekRow(trackId: String, playing: Boolean) {
    val deps = LocalDeps.current
    var position by remember { mutableLongStateOf(0L) }
    var duration by remember { mutableLongStateOf(0L) }
    LaunchedEffect(trackId) {
        while (true) {
            position = deps.music.position()
            duration = deps.music.duration()
            delay(250)
        }
    }
    val fraction = if (duration > 0) position.toFloat() / duration else 0f
    AnimatedSeekBar(fraction, playing, onSeek = { f -> position = (f * duration).toLong(); deps.music.seekTo((f * duration).toLong()) })
    Row {
        Text(formatTicks(position * 10_000), style = MaterialTheme.typography.labelSmall, color = Ds.Secondary)
        Spacer(Modifier.weight(1f))
        Text(formatTicks(duration * 10_000), style = MaterialTheme.typography.labelSmall, color = Ds.Secondary)
    }
}

/** Library lyrics first (file or Jellyfin provider), then the server lookup by artist + title. */
@Composable
private fun LyricsPanel(track: Track, onSeek: (Long) -> Unit) {
    val deps = LocalDeps.current
    val lyrics = rememberLoad("lyrics", track.id) {
        val local = if (!track.id.contains(':')) deps.jellyfin.lyrics(track.id) else null
        if (local != null && local.lines.isNotEmpty()) local
        else runCatching {
            val found = deps.online.lyrics(track.artist, track.title, track.album, ((if (track.durationMs > 0) track.durationMs else deps.music.duration()) / 1000).toInt())
            org.jellyfin.mobile.nflix.data.Lyrics(found.lines.map { org.jellyfin.mobile.nflix.data.LyricLine(it.text, if (found.synced && it.startMs >= 0) it.startMs * 10_000 else null) })
        }.getOrNull() ?: local ?: org.jellyfin.mobile.nflix.data.Lyrics()
    }.value
    if (lyrics == null) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            CircularProgressIndicator(color = Nflix.Red, strokeWidth = 2.dp, modifier = Modifier.size(28.dp))
        }
        return
    }
    val lines = lyrics.lines
    if (lines.isEmpty()) {
        EmptyState(Icons.Rounded.Lyrics, "Pas de paroles", "Aucune parole n'est disponible pour ce titre.")
        return
    }
    var position by remember { mutableLongStateOf(deps.music.position()) }
    LaunchedEffect(track.id) {
        while (true) {
            position = deps.music.position()
            delay(250)
        }
    }
    val synced = lines.any { it.start != null }
    val current by remember(lines) {
        androidx.compose.runtime.derivedStateOf { if (synced) lines.indexOfLast { (it.start ?: Long.MAX_VALUE) <= position * 10_000 } else -1 }
    }
    val list = rememberLazyListState()
    // Keep the current line in the upper third, like a karaoke screen.
    LaunchedEffect(current) { if (current >= 0) list.animateScrollToItem((current - 2).coerceAtLeast(0)) }
    LazyColumn(state = list, modifier = Modifier.fillMaxSize(), contentPadding = PaddingValues(vertical = 40.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        itemsIndexed(lines, key = { index, _ -> index }) { index, line ->
            val active = index == current
            val alpha by animateFloatAsState(if (!synced || active) 1f else if (index < current) 0.35f else 0.55f, tween(300), label = "lyric")
            val scale by animateFloatAsState(if (active) 1.04f else 1f, spring(dampingRatio = 0.7f), label = "lyric-scale")
            val start = line.start
            Text(
                line.text.ifBlank { "♪" },
                fontSize = 24.sp, lineHeight = 31.sp, fontWeight = FontWeight.Bold,
                color = Color.White.copy(alpha = alpha),
                modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp))
                    .then(if (start != null) Modifier.clickable { onSeek(start / 10_000) } else Modifier)
                    .graphicsLayer { scaleX = scale; scaleY = scale; transformOrigin = androidx.compose.ui.graphics.TransformOrigin(0f, 0.5f) },
            )
        }
    }
}

@Composable
private fun QueuePanel() {
    val deps = LocalDeps.current
    val state by deps.music.state.collectAsState()
    val list = rememberLazyListState(initialFirstVisibleItemIndex = state.index.coerceAtLeast(0))
    LazyColumn(state = list, modifier = Modifier.fillMaxSize()) {
        itemsIndexed(state.queue, key = { i, t -> "$i-${t.id}" }) { index, track ->
            val playing = index == state.index
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(if (playing) Color.White.copy(alpha = 0.08f) else Color.Transparent)
                    .clickable { deps.music.skipTo(index) }.padding(start = 8.dp, top = 6.dp, bottom = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                NImage(track.artwork, Modifier.size(44.dp).clip(RoundedCornerShape(8.dp)), placeholderIcon = Icons.Rounded.MusicNote)
                Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                    Text(track.title, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis, color = if (playing) Nflix.Red else Nflix.Text)
                    Text(track.artist, style = MaterialTheme.typography.bodySmall, color = Ds.Secondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                if (playing) {
                    Icon(Icons.Rounded.GraphicEq, null, tint = Nflix.Red, modifier = Modifier.padding(end = 12.dp))
                } else {
                    IconButton(onClick = { deps.music.moveInQueue(index, index - 1) }, enabled = index > 0, modifier = Modifier.size(38.dp)) {
                        Icon(Icons.Rounded.ArrowUpward, "Monter", tint = Ds.Secondary, modifier = Modifier.size(18.dp))
                    }
                    IconButton(onClick = { deps.music.removeFromQueue(index) }, modifier = Modifier.size(38.dp)) {
                        Icon(Icons.Rounded.Close, "Retirer de la file d'attente", tint = Ds.Secondary, modifier = Modifier.size(18.dp))
                    }
                }
            }
        }
    }
}
