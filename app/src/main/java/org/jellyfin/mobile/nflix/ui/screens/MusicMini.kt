package org.jellyfin.mobile.nflix.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.jellyfin.mobile.nflix.i18n.Text
import org.jellyfin.mobile.nflix.ui.ItemMenu
import org.jellyfin.mobile.nflix.ui.LocalDeps
import org.jellyfin.mobile.nflix.ui.NImage
import org.jellyfin.mobile.nflix.ui.Nflix
import org.jellyfin.mobile.nflix.ui.design.Ds
import org.jellyfin.mobile.nflix.ui.pressable
import org.jellyfin.mobile.nflix.ui.sharedPoster

/** Bar above the bottom bar: tap opens the player, swipe changes track, long press the menu. */
@Composable
internal fun MiniPlayer(onOpen: () -> Unit) {
    val deps = LocalDeps.current
    val state by deps.music.state.collectAsState()
    val track = state.current ?: return
    val progress = remember { mutableFloatStateOf(0f) }
    LaunchedEffect(track.id, state.isPlaying) {
        while (true) {
            val duration = deps.music.duration()
            progress.floatValue = if (duration > 0) (deps.music.position().toFloat() / duration).coerceIn(0f, 1f) else 0f
            delay(500)
        }
    }
    val scope = rememberCoroutineScope()
    val item = rememberTrackItem(track.id)
    Surface(
        color = Ds.Card,
        shape = RoundedCornerShape(18.dp),
        shadowElevation = 10.dp,
        modifier = Modifier.padding(horizontal = 14.dp).fillMaxWidth()
            .pointerInput(Unit) {
                var drag = 0f
                detectHorizontalDragGestures(
                    onDragStart = { drag = 0f },
                    onDragEnd = { if (drag < -80f) deps.music.next() else if (drag > 80f) deps.music.previous() },
                ) { _, amount -> drag += amount }
            }
            .pressable(onOpen, { ItemMenu.showPlayer() }),
    ) {
        Column {
            Row(Modifier.padding(start = 8.dp, top = 8.dp, bottom = 8.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                NImage(track.artwork, Modifier.size(44.dp).clip(RoundedCornerShape(10.dp)).sharedPoster("now-playing-art"))
                Column(Modifier.weight(1f).padding(horizontal = 10.dp)) {
                    Text(track.title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(track.artist, style = MaterialTheme.typography.bodySmall, color = Ds.Secondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                if (item != null) {
                    val favorite = isFavorite(item)
                    IconButton(onClick = { scope.launch { runCatching { deps.jellyfin.setFavorite(item, !favorite) } } }, modifier = Modifier.size(40.dp)) {
                        Icon(if (favorite) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder, "Favori", tint = if (favorite) Nflix.Red else Color.White)
                    }
                }
                IconButton(onClick = { deps.music.toggle() }, modifier = Modifier.size(40.dp)) {
                    if (state.buffering) CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp, color = Nflix.Red)
                    else Icon(if (state.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, if (state.isPlaying) "Pause" else "Lecture", tint = Color.White)
                }
                IconButton(onClick = { deps.music.next() }, modifier = Modifier.size(40.dp)) { Icon(Icons.Rounded.SkipNext, "Suivant", tint = Color.White) }
            }
            // Progress is read while drawing only: no recomposition while the track advances.
            Box(
                Modifier.fillMaxWidth().height(3.dp).background(Color.White.copy(alpha = 0.08f))
                    .drawBehind { drawRect(Nflix.Red, size = Size(size.width * progress.floatValue, size.height)) },
            )
        }
    }
}
