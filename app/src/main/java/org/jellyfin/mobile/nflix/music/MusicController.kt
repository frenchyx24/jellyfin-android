package org.jellyfin.mobile.nflix.music

import android.content.ComponentName
import android.content.Context
import android.net.Uri
import androidx.compose.runtime.Immutable
import androidx.core.content.ContextCompat
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.google.common.util.concurrent.ListenableFuture
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.jellyfin.mobile.app.StorageManager
import org.jellyfin.mobile.data.dao.DownloadDao
import org.jellyfin.mobile.data.entity.DownloadFiles
import org.jellyfin.mobile.downloads.DownloadFileType
import org.jellyfin.mobile.downloads.DownloadStatus
import org.jellyfin.mobile.nflix.data.Item
import org.jellyfin.mobile.nflix.data.JellyfinRepository

@Immutable
data class Track(
    val id: String,
    val title: String,
    val artist: String,
    val album: String?,
    val albumId: String?,
    val artwork: String?,
    val durationMs: Long,
)

@Immutable
data class MusicState(
    val current: Track? = null,
    val isPlaying: Boolean = false,
    val buffering: Boolean = false,
    val queue: List<Track> = emptyList(),
    val index: Int = 0,
    val shuffle: Boolean = false,
    val repeatMode: Int = Player.REPEAT_MODE_OFF,
)

@Immutable
data class SleepTimer(val endsAt: Long = 0L, val endOfTrack: Boolean = false)

/** UI side of the music player: a MediaController bound to [NflixMusicService]. */
class MusicController(
    private val context: Context,
    private val repository: JellyfinRepository,
    private val downloadDao: DownloadDao,
    private val storageManager: StorageManager,
) {
    private var future: ListenableFuture<MediaController>? = null
    private var controller: MediaController? = null
    private val pending = mutableListOf<(MediaController) -> Unit>()

    private val _state = MutableStateFlow(MusicState())
    val state: StateFlow<MusicState> = _state.asStateFlow()
    private val offlineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private fun withController(action: (MediaController) -> Unit) {
        controller?.let { return action(it) }
        pending += action
        if (future != null) return
        val token = SessionToken(context, ComponentName(context, NflixMusicService::class.java))
        val built = MediaController.Builder(context, token).buildAsync()
        future = built
        built.addListener({
            val ready = runCatching { built.get() }.getOrNull() ?: run { future = null; return@addListener }
            controller = ready
            ready.addListener(listener)
            publish()
            pending.toList().forEach { it(ready) }
            pending.clear()
        }, ContextCompat.getMainExecutor(context))
    }

    /** Reconnects to a session that survived the activity (music keeps playing in background). */
    fun connect() = withController { publish() }

    private val listener = object : Player.Listener {
        override fun onEvents(player: Player, events: Player.Events) = publish()

        override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
            val ended = reason == Player.MEDIA_ITEM_TRANSITION_REASON_AUTO || reason == Player.MEDIA_ITEM_TRANSITION_REASON_REPEAT
            if (ended && _sleep.value?.endOfTrack == true) {
                _sleep.value = null
                controller?.pause()
            }
        }

        override fun onPlaybackStateChanged(playbackState: Int) {
            if (playbackState == Player.STATE_ENDED && _sleep.value?.endOfTrack == true) _sleep.value = null
        }
    }

    private val mainScope by lazy { CoroutineScope(SupervisorJob() + Dispatchers.Main) }
    private var sleepJob: kotlinx.coroutines.Job? = null
    private val _sleep = MutableStateFlow<SleepTimer?>(null)

    /** Sleep timer of the music player, null when off. */
    val sleep: StateFlow<SleepTimer?> = _sleep.asStateFlow()

    /** Pauses after [minutes]; 0 or less cancels. */
    fun sleepIn(minutes: Int) {
        sleepJob?.cancel()
        if (minutes <= 0) {
            _sleep.value = null
            return
        }
        val delayMs = minutes * 60_000L
        _sleep.value = SleepTimer(endsAt = System.currentTimeMillis() + delayMs)
        sleepJob = mainScope.launch {
            kotlinx.coroutines.delay(delayMs)
            _sleep.value = null
            controller?.pause()
        }
    }

    fun sleepAtEndOfTrack() {
        sleepJob?.cancel()
        _sleep.value = SleepTimer(endOfTrack = true)
    }

    private fun MediaItem.toTrack(): Track = Track(
        id = mediaId,
        title = mediaMetadata.title?.toString().orEmpty(),
        artist = mediaMetadata.artist?.toString().orEmpty(),
        album = mediaMetadata.albumTitle?.toString(),
        albumId = mediaMetadata.extras?.getString(EXTRA_ALBUM_ID),
        artwork = mediaMetadata.artworkUri?.toString(),
        durationMs = mediaMetadata.durationMs ?: 0,
    )

    private fun publish() {
        val player = controller ?: return
        val queue = (0 until player.mediaItemCount).map { player.getMediaItemAt(it).toTrack() }
        _state.value = MusicState(
            current = player.currentMediaItem?.toTrack()?.let { track ->
                if (track.durationMs <= 0 && player.duration > 0) track.copy(durationMs = player.duration) else track
            },
            isPlaying = player.isPlaying,
            buffering = player.playbackState == Player.STATE_BUFFERING,
            queue = queue,
            index = player.currentMediaItemIndex,
            shuffle = player.shuffleModeEnabled,
            repeatMode = player.repeatMode,
        )
    }

    fun position(): Long = controller?.currentPosition ?: 0L

    fun duration(): Long = controller?.duration?.takeIf { it > 0 } ?: (_state.value.current?.durationMs ?: 0L)

    private fun Item.toMediaItem(localUri: Uri? = null, localArtwork: Uri? = null): MediaItem {
        val metadata = MediaMetadata.Builder()
            .setTitle(name)
            .setArtist(artistItems.joinToString { it.name }.ifBlank { albumArtist ?: "" })
            .setAlbumTitle(album)
            .setArtworkUri(localArtwork ?: repository.primary(this, 600)?.let(Uri::parse))
            .setDurationMs(runTimeTicks?.div(10_000))
            .setExtras(android.os.Bundle().apply { putString(EXTRA_ALBUM_ID, albumId) })
            .setIsPlayable(true)
            .build()
        return MediaItem.Builder().setMediaId(id).setUri(localUri ?: Uri.parse(repository.audioStreamUrl(id))).setMediaMetadata(metadata).build()
    }

    fun play(items: List<Item>, startIndex: Int = 0, shuffle: Boolean = false, startPositionMs: Long = 0L) {
        val tracks = items.filter { it.type == "Audio" || it.type == "AudioBook" }
        if (tracks.isEmpty()) return
        offlineScope.launch {
            val mediaItems = tracks.map { item ->
                val local = runCatching {
                    val id = java.util.UUID.fromString(item.id)
                    val download = downloadDao.getDownloadByItemId(id) ?: return@runCatching null
                    if (download.status != DownloadStatus.DOWNLOADED) return@runCatching null
                    val files = downloadDao.getFiles(download.id)
                    if (!storageManager.verify(DownloadFiles(download, files))) return@runCatching null
                    val audio = files.firstOrNull { it.type == DownloadFileType.ITEM }?.uri ?: return@runCatching null
                    val artwork = files.firstOrNull { it.type == DownloadFileType.IMAGE_PRIMARY }?.uri
                    audio to artwork
                }.getOrNull()
                item.toMediaItem(local?.first, local?.second)
            }
            withContext(Dispatchers.Main) {
                withController { player ->
                    player.shuffleModeEnabled = shuffle
                    player.setMediaItems(
                        mediaItems,
                        if (shuffle) (tracks.indices).random() else startIndex.coerceIn(0, tracks.lastIndex),
                        if (shuffle) 0L else startPositionMs.coerceAtLeast(0L),
                    )
                    player.prepare()
                    player.play()
                }
            }
        }
    }

    private fun onlineItem(track: org.jellyfin.mobile.nflix.data.OnlineTrack, streamUrl: (String) -> String): MediaItem {
        val metadata = MediaMetadata.Builder()
            .setTitle(track.title.ifBlank { "Musique en ligne" })
            .setArtist(track.artist)
            .setAlbumTitle(track.album.takeIf { it.isNotBlank() })
            .setArtworkUri(track.cover.takeIf { it.isNotBlank() }?.let(Uri::parse))
            .apply { if (track.duration > 0) setDurationMs(track.duration.toLong() * 1000L) }
            .setIsPlayable(true)
            .build()
        val local = track.itemId
        return MediaItem.Builder()
            .setMediaId(local ?: "dz:" + track.id)
            .setUri(Uri.parse(if (local != null) repository.audioStreamUrl(local) else streamUrl(track.id)))
            .setMediaMetadata(metadata)
            .build()
    }

    /**
     * Plays online catalogue tracks; a track already in the library plays from Jellyfin, the
     * others through the server audio proxy. Album covers come with the catalogue.
     */
    fun playOnline(tracks: List<org.jellyfin.mobile.nflix.data.OnlineTrack>, startIndex: Int = 0, streamUrl: (String) -> String) {
        if (tracks.isEmpty()) return
        val items = tracks.map { onlineItem(it, streamUrl) }
        withController { player ->
            player.setMediaItems(items, startIndex.coerceIn(0, items.lastIndex), 0L)
            player.prepare()
            player.play()
        }
    }

    fun enqueueOnline(tracks: List<org.jellyfin.mobile.nflix.data.OnlineTrack>, next: Boolean, streamUrl: (String) -> String) =
        append(tracks.map { onlineItem(it, streamUrl) }, next)

    private fun append(mediaItems: List<MediaItem>, next: Boolean) = withController { player ->
        if (mediaItems.isEmpty()) return@withController
        if (player.mediaItemCount == 0) {
            player.setMediaItems(mediaItems)
            player.prepare()
            player.play()
        } else if (next) {
            player.addMediaItems(player.currentMediaItemIndex + 1, mediaItems)
        } else {
            player.addMediaItems(mediaItems)
        }
    }

    fun playYt(tracks: List<org.jellyfin.mobile.nflix.data.YtTrack>, startIndex: Int = 0) {
        if (tracks.isEmpty()) return
        val items = tracks.map { track ->
            val metadata = MediaMetadata.Builder()
                .setTitle(track.title.ifBlank { "Musique en ligne" })
                .setArtist(track.artist)
                .setArtworkUri(track.thumbnail.takeIf { it.isNotBlank() }?.let(Uri::parse))
                // Unknown length (search results carry no duration): leave it unset, 0 would show a dead progress bar.
                .apply { if (track.duration > 0) setDurationMs(track.duration.toLong() * 1000L) }
                .setIsPlayable(true)
                .build()
            MediaItem.Builder()
                .setMediaId("yt:" + track.videoId)
                .setUri(Uri.parse(repository.ytStreamUrl(track.videoId)))
                .setMediaMetadata(metadata)
                .build()
        }
        withController { player ->
            player.setMediaItems(items, startIndex.coerceIn(0, items.lastIndex), 0L)
            player.prepare()
            player.play()
        }
    }

    fun playLocal(uri: Uri, title: String) = withController { player ->
        val mediaItem = MediaItem.Builder()
            .setMediaId(uri.toString())
            .setUri(uri)
            .setMediaMetadata(
                MediaMetadata.Builder().setTitle(title).setIsPlayable(true)
                    .setExtras(android.os.Bundle().apply { putBoolean(NflixMusicService.EXTRA_OFFLINE_LOCAL, true) })
                    .build(),
            )
            .build()
        player.setMediaItem(mediaItem)
        player.prepare()
        player.play()
    }

    fun enqueue(items: List<Item>, next: Boolean = false) = append(items.filter { it.type == "Audio" }.map { it.toMediaItem() }, next)

    fun moveInQueue(from: Int, to: Int) = withController { player ->
        if (from in 0 until player.mediaItemCount && to in 0 until player.mediaItemCount) player.moveMediaItem(from, to)
    }

    fun removeFromQueue(index: Int) = withController { player ->
        if (index in 0 until player.mediaItemCount) player.removeMediaItem(index)
    }

    fun pause() = withController { it.pause() }

    fun toggle() = withController { if (it.isPlaying) it.pause() else it.play() }
    fun next() = withController { it.seekToNext() }
    fun previous() = withController { it.seekToPrevious() }
    fun seekTo(ms: Long) = withController { it.seekTo(ms) }
    fun skipTo(index: Int) = withController { it.seekTo(index, 0) }
    fun toggleShuffle() = withController { it.shuffleModeEnabled = !it.shuffleModeEnabled }
    fun cycleRepeat() = withController {
        it.repeatMode = when (it.repeatMode) {
            Player.REPEAT_MODE_OFF -> Player.REPEAT_MODE_ALL
            Player.REPEAT_MODE_ALL -> Player.REPEAT_MODE_ONE
            else -> Player.REPEAT_MODE_OFF
        }
    }
    fun stop() = withController {
        sleepIn(0)
        it.stop()
        it.clearMediaItems()
    }

    private companion object {
        const val EXTRA_ALBUM_ID = "albumId"
    }
}
