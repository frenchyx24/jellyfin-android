package org.jellyfin.mobile.nflix.music

import android.app.PendingIntent
import android.content.Intent
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.jellyfin.mobile.MainActivity
import org.jellyfin.mobile.nflix.data.NflixApi
import org.koin.core.component.KoinComponent
import org.koin.core.component.inject
import timber.log.Timber

/**
 * Background music playback (lock screen, notification, Bluetooth, Android Auto controls) with
 * playback reporting to Jellyfin so progress, "recently played" and plugins stay in sync.
 */
class NflixMusicService : MediaSessionService(), KoinComponent {
    private val api: NflixApi by inject()
    private var session: MediaSession? = null
    private lateinit var player: ExoPlayer
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var progressJob: Job? = null
    private var reportedItem: String? = null

    override fun onCreate() {
        super.onCreate()
        player = ExoPlayer.Builder(this)
            .setMediaSourceFactory(org.jellyfin.mobile.player.FailoverLoadErrorPolicy.mediaSourceFactory(this))
            .setAudioAttributes(AudioAttributes.Builder().setContentType(C.AUDIO_CONTENT_TYPE_MUSIC).setUsage(C.USAGE_MEDIA).build(), true)
            .setHandleAudioBecomingNoisy(true)
            .setWakeMode(C.WAKE_MODE_NETWORK)
            // Start as soon as a little audio is there (audio is small); keep the usual read-ahead.
            .setLoadControl(
                DefaultLoadControl.Builder().setBufferDurationsMs(50_000, 50_000, START_BUFFER_MS, REBUFFER_MS).build(),
            )
            .build()
        org.jellyfin.mobile.nflix.playback.PlaybackPrefs.ensure(this)
        player.addListener(warmer)
        player.addListener(reporter)
        player.addListener(failoverRecovery)
        val activity = PendingIntent.getActivity(
            this, 0,
            Intent(this, MainActivity::class.java).putExtra(EXTRA_OPEN_PLAYER, true).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        session = MediaSession.Builder(this, player).setId(SESSION_ID).setSessionActivity(activity).build()
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? = session

    override fun onTaskRemoved(rootIntent: Intent?) {
        if (!player.playWhenReady || player.mediaItemCount == 0) {
            stopSelf()
        }
    }

    override fun onDestroy() {
        reportStop()
        scope.cancel()
        session?.release()
        session = null
        player.release()
        super.onDestroy()
    }

    // Server failover: network errors re-prepare the same track at the same position for 90 s
    private var networkErrorSinceMs: Long? = null
    private val failoverRecovery = object : Player.Listener {
        override fun onPlaybackStateChanged(playbackState: Int) {
            if (playbackState == Player.STATE_READY) networkErrorSinceMs = null
        }

        override fun onPlayerError(error: androidx.media3.common.PlaybackException) {
            if (!org.jellyfin.mobile.player.FailoverLoadErrorPolicy.isNetworkPlaybackError(error)) return
            val now = android.os.SystemClock.elapsedRealtime()
            val since = networkErrorSinceMs ?: now.also { networkErrorSinceMs = it }
            if (now - since >= org.jellyfin.mobile.player.FailoverLoadErrorPolicy.SILENT_RECOVERY_WINDOW_MS) return
            scope.launch {
                delay(3_000L)
                player.seekTo(player.currentPosition.coerceAtLeast(0))
                player.prepare()
            }
        }
    }

    private val reporter = object : Player.Listener {
        override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
            reportStop()
            if (mediaItem?.mediaMetadata?.extras?.getBoolean(EXTRA_OFFLINE_LOCAL) != true) {
                mediaItem?.mediaId?.let { reportStart(it) }
            }
        }

        override fun onIsPlayingChanged(isPlaying: Boolean) {
            if (reportedItem == null && player.currentMediaItem?.mediaMetadata?.extras?.getBoolean(EXTRA_OFFLINE_LOCAL) != true) {
                player.currentMediaItem?.mediaId?.let { reportStart(it) }
            } else reportProgress()
        }
    }

    private var warmJob: Job? = null
    private val warmed = HashMap<String, Long>()
    private val warmer = object : Player.Listener {
        override fun onEvents(player: Player, events: Player.Events) {
            if (events.containsAny(
                    Player.EVENT_MEDIA_ITEM_TRANSITION, Player.EVENT_TIMELINE_CHANGED, Player.EVENT_IS_PLAYING_CHANGED,
                    Player.EVENT_SHUFFLE_MODE_ENABLED_CHANGED, Player.EVENT_REPEAT_MODE_CHANGED,
                )
            ) {
                warmNext()
            }
        }
    }

    /** Prepares the next online track of the queue; nothing is added to the server library. */
    private fun warmNext() {
        warmJob?.cancel()
        if (!player.isPlaying) return
        val next = player.nextMediaItemIndex
        if (next == C.INDEX_UNSET || next >= player.mediaItemCount) return
        val url = player.getMediaItemAt(next).localConfiguration?.uri?.toString() ?: return
        warmJob = scope.launch {
            // Skipping quickly through a queue must not ask the server for every track passed.
            delay(WARM_DELAY_MS)
            val now = android.os.SystemClock.elapsedRealtime()
            val dataSaver = org.jellyfin.mobile.nflix.playback.PlaybackPrefs.dataSaver
            if (!StreamWarmup.shouldWarm(url, warmed[url], now, dataSaver)) return@launch
            warmed[url] = now
            val ok = withContext(Dispatchers.IO) { runCatching { StreamWarmup.warm(url) }.getOrDefault(false) }
            if (!ok) warmed.remove(url)
        }
    }

    private fun ticks() = player.currentPosition.coerceAtLeast(0) * 10_000

    private fun report(path: String, itemId: String, positionTicks: Long, paused: Boolean) {
        scope.launch {
            runCatching {
                api.send("POST", path, body = buildJsonObject {
                    put("ItemId", itemId)
                    put("PositionTicks", positionTicks)
                    put("IsPaused", paused)
                    put("CanSeek", true)
                    put("PlayMethod", "DirectStream")
                })
            }.onFailure { Timber.d(it, "Music report %s failed", path) }
        }
    }

    private fun reportStart(itemId: String) {
        // Online tracks ("yt:", "dz:") are not Jellyfin items: nothing to report.
        if (itemId.contains(':')) { progressJob?.cancel(); reportedItem = null; return }
        reportedItem = itemId
        report("Sessions/Playing", itemId, ticks(), !player.isPlaying)
        progressJob?.cancel()
        progressJob = scope.launch {
            while (isActive) {
                delay(PROGRESS_INTERVAL)
                reportProgress()
            }
        }
    }

    private fun reportProgress() {
        val item = reportedItem ?: return
        report("Sessions/Playing/Progress", item, ticks(), !player.isPlaying)
    }

    private fun reportStop() {
        val item = reportedItem ?: return
        progressJob?.cancel()
        report("Sessions/Playing/Stopped", item, ticks(), true)
        reportedItem = null
    }

    companion object {
        const val SESSION_ID = "nflix-music"
        const val EXTRA_OPEN_PLAYER = "fr.miracloud.nflix.extra.OPEN_PLAYER"
        const val EXTRA_OFFLINE_LOCAL = "fr.miracloud.nflix.extra.OFFLINE_LOCAL"
        private const val PROGRESS_INTERVAL = 10_000L
        private const val WARM_DELAY_MS = 2_000L
        private const val START_BUFFER_MS = 700
        private const val REBUFFER_MS = 1_500
    }
}
