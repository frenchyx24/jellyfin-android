package org.jellyfin.mobile.player.vlc

import android.content.Context
import android.graphics.PixelFormat
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.view.Surface
import android.view.SurfaceView
import android.view.TextureView
import android.view.View
import android.view.ViewGroup
import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.common.SimpleBasePlayer
import androidx.media3.common.TrackGroup
import androidx.media3.common.TrackSelectionParameters
import androidx.media3.common.Tracks
import androidx.media3.common.VideoSize
import androidx.media3.common.util.UnstableApi
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import org.videolan.libvlc.LibVLC
import org.videolan.libvlc.Media
import org.videolan.libvlc.MediaPlayer
import org.videolan.libvlc.interfaces.IMedia
import org.videolan.libvlc.interfaces.IVLCVout
import timber.log.Timber

/**
 * Media3 [Player] backed by libVLC, so the existing player UI (PlayerView, controls, MediaSession,
 * progress reports) keeps working unchanged while VLC decodes almost every container and codec.
 *
 * One media item at a time (the app's queue manager drives next/previous itself). Subtitles are
 * rendered by VLC on a transparent overlay surface placed above the video surface.
 */
@UnstableApi
class VlcPlayer(context: Context) : SimpleBasePlayer(Looper.getMainLooper()), IVLCVout.OnNewVideoLayoutListener {
    private val app = context.applicationContext
    private val main = Handler(Looper.getMainLooper())

    private val libVlc = LibVLC(
        app,
        arrayListOf(
            "--audio-time-stretch",
            "--http-reconnect",
            "--network-caching=1000",
            "--file-caching=1000",
            "--subsdec-encoding=UTF-8",
            "--freetype-rel-fontsize=16",
            "--no-stats",
        ),
    )
    private val mp = MediaPlayer(libVlc)

    /** Serial: libVLC stop/release can block for seconds, never on the main thread (ANR). */
    private val vlcThread = java.util.concurrent.Executors.newSingleThreadExecutor { Thread(it, "vlc-stop") }
    private var released = false
    private var sourceDescriptor: android.os.ParcelFileDescriptor? = null

    /** Paused by a short interruption: resume when it ends. */
    private var resumeAfterInterruption = false

    private val hooks: VlcSystemHooks = VlcSystemHooks(app, object : VlcSystemHooks.Listener {
        override fun pauseRequested() {
            resumeAfterInterruption = false
            applyPlayWhenReady(false)
            hooks.pause()
        }

        override fun interrupted(active: Boolean) {
            if (active) {
                if (!playWhenReadyValue) return
                resumeAfterInterruption = true
                applyPlayWhenReady(false)
            } else if (resumeAfterInterruption) {
                resumeAfterInterruption = false
                applyPlayWhenReady(true)
            }
        }

        override fun duck(active: Boolean) {
            if (!released) mp.volume = (volumeValue * if (active) DUCK_PERCENT else 100).toInt()
        }
    })

    /** A media that never starts must end in an error (retry, then other engine), not a spinner. */
    private val startTimeout = Runnable {
        if (playbackStateValue == Player.STATE_BUFFERING && !released) {
            Timber.w("libVLC did not start in time")
            fail("La vidéo ne démarre pas")
        }
    }

    private var item: MediaItem? = null
    private var playWhenReadyValue = false
    private var playbackStateValue = Player.STATE_IDLE
    private var error: PlaybackException? = null
    private var durationMs = C.TIME_UNSET
    private var lastPositionMs = 0L
    private var pendingSeekMs: Long? = null
    private var seekable = true
    private var prepared = false
    private var speed = 1f
    private var volumeValue = 1f
    private var videoSize = VideoSize.UNKNOWN
    private var tracks = Tracks.EMPTY
    private var trackParams = TrackSelectionParameters.DEFAULT
    private var generation = 0L
    /** Reported once per media so PlayerView hides its black shutter. */
    private var firstFrameToReport = false
    private var firstFrameDone = false

    /** External subtitle ids (from MediaItem.SubtitleConfiguration) already handed to VLC, and their VLC spu id. */
    private val externalSpu = LinkedHashMap<String, Int?>()
    private var pendingExternalId: String? = null
    private var knownSpuIds = emptySet<Int>()

    private var videoView: View? = null
    /** VLC's own video layout (surface + subtitles), used instead of PlayerView's surface. */
    private var layout: org.videolan.libvlc.util.VLCVideoLayout? = null
    private var subtitlesView: SurfaceView? = null
    private val layoutListener = View.OnLayoutChangeListener { v, l, t, r, b, _, _, _, _ ->
        if (r - l > 0 && b - t > 0) mp.vlcVout.setWindowSize(r - l, b - t)
        subtitlesView?.layoutParams?.let { p ->
            if (p.width != v.width || p.height != v.height) {
                p.width = v.width
                p.height = v.height
                subtitlesView?.layoutParams = p
            }
        }
    }

    init {
        mp.setEventListener { event -> if (Looper.myLooper() == Looper.getMainLooper()) onVlcEvent(event) else main.post { onVlcEvent(event) } }
    }

    // ------------------------------------------------------------------ state

    override fun getState(): State {
        val commands = Player.Commands.Builder().addAll(
            COMMAND_PLAY_PAUSE, COMMAND_PREPARE, COMMAND_STOP, COMMAND_RELEASE,
            COMMAND_SEEK_IN_CURRENT_MEDIA_ITEM, COMMAND_SEEK_TO_DEFAULT_POSITION, COMMAND_SEEK_BACK, COMMAND_SEEK_FORWARD,
            COMMAND_SET_SPEED_AND_PITCH, COMMAND_GET_CURRENT_MEDIA_ITEM, COMMAND_GET_TIMELINE, COMMAND_GET_METADATA,
            COMMAND_SET_MEDIA_ITEM, COMMAND_CHANGE_MEDIA_ITEMS, COMMAND_GET_TRACKS, COMMAND_SET_TRACK_SELECTION_PARAMETERS,
            COMMAND_SET_VIDEO_SURFACE, COMMAND_GET_VOLUME, COMMAND_SET_VOLUME, COMMAND_GET_AUDIO_ATTRIBUTES,
        ).build()
        val builder = State.Builder()
            .setAvailableCommands(commands)
            .setPlayWhenReady(playWhenReadyValue, PLAY_WHEN_READY_CHANGE_REASON_USER_REQUEST)
            .setPlaybackParameters(PlaybackParameters(speed))
            .setVideoSize(videoSize)
            .setVolume(volumeValue)
            .setTrackSelectionParameters(trackParams)
            .setSeekBackIncrementMs(SEEK_STEP_MS)
            .setSeekForwardIncrementMs(SEEK_STEP_MS)
            .setIsLoading(false)
            .setPlayerError(error)
            .setNewlyRenderedFirstFrame(firstFrameToReport)
        val current = item
        if (current == null) {
            builder.setPlaybackState(if (playbackStateValue == Player.STATE_ENDED) Player.STATE_ENDED else Player.STATE_IDLE)
        } else {
            builder.setPlaylist(
                listOf(
                    MediaItemData.Builder(generation)
                        .setMediaItem(current)
                        .setDurationUs(if (durationMs > 0) durationMs * 1000 else C.TIME_UNSET)
                        .setIsSeekable(seekable)
                        .setTracks(tracks)
                        .build(),
                ),
            )
            builder.setCurrentMediaItemIndex(0)
            builder.setPlaybackState(playbackStateValue)
            builder.setContentPositionMs { currentPositionMs() }
            builder.setContentBufferedPositionMs { currentPositionMs() }
        }
        firstFrameToReport = false
        return builder.build()
    }

    private fun currentPositionMs(): Long {
        pendingSeekMs?.let { return it }
        if (prepared) {
            val t = mp.time
            if (t >= 0) lastPositionMs = t
        }
        return lastPositionMs
    }

    // ------------------------------------------------------------------ commands

    override fun handleSetMediaItems(mediaItems: MutableList<MediaItem>, startIndex: Int, startPositionMs: Long): ListenableFuture<*> {
        stopInternal()
        item = mediaItems.getOrNull(if (startIndex == C.INDEX_UNSET) 0 else startIndex) ?: mediaItems.firstOrNull()
        generation++
        lastPositionMs = if (startPositionMs == C.TIME_UNSET) 0 else startPositionMs
        pendingSeekMs = if (startPositionMs != C.TIME_UNSET && startPositionMs > 0) startPositionMs else null
        playbackStateValue = Player.STATE_IDLE
        error = null
        return Futures.immediateVoidFuture()
    }

    override fun handlePrepare(): ListenableFuture<*> {
        if (item == null) return Futures.immediateVoidFuture()
        error = null
        playbackStateValue = Player.STATE_BUFFERING
        val token = generation
        // The app seeks right after prepare() (resume position): open on the next loop so that seek
        // becomes VLC's start time instead of a second network seek after starting at 0.
        // Through the VLC thread first: a pending stop of the previous media must finish.
        vlcThread.execute { main.post { if (token == generation && !prepared && !released) openMedia() } }
        main.removeCallbacks(startTimeout)
        main.postDelayed(startTimeout, START_TIMEOUT_MS)
        return Futures.immediateVoidFuture()
    }

    private fun openMedia() {
        val current = item ?: return
        val media = buildMedia(current) ?: run {
            error = PlaybackException("Média illisible", null, PlaybackException.ERROR_CODE_IO_UNSPECIFIED)
            playbackStateValue = Player.STATE_IDLE
            invalidateState()
            return
        }
        mp.media = media
        media.release()
        prepared = true
        playbackStateValue = Player.STATE_BUFFERING
        // VLC only opens a media when playing: start it, and pause again on the first frame if needed.
        if (playWhenReadyValue) hooks.start()
        mp.play()
        invalidateState()
    }

    override fun handleSetPlayWhenReady(playWhenReady: Boolean): ListenableFuture<*> {
        resumeAfterInterruption = false
        setVlcPlaying(playWhenReady)
        return Futures.immediateVoidFuture()
    }

    private fun setVlcPlaying(playWhenReady: Boolean) {
        playWhenReadyValue = playWhenReady
        if (playWhenReady) hooks.start() else hooks.pause()
        if (prepared) {
            if (playWhenReady) {
                if (playbackStateValue == Player.STATE_ENDED) mp.time = 0
                mp.play()
            } else {
                mp.pause()
            }
        }
    }

    /** A pause or resume decided by the system, not by a Player call. */
    private fun applyPlayWhenReady(playWhenReady: Boolean) {
        if (released || playWhenReadyValue == playWhenReady) return
        setVlcPlaying(playWhenReady)
        invalidateState()
    }

    override fun handleSeek(mediaItemIndex: Int, positionMs: Long, seekCommand: Int): ListenableFuture<*> {
        val target = if (positionMs == C.TIME_UNSET) 0 else positionMs.coerceAtLeast(0)
        lastPositionMs = target
        if (prepared && (mp.length > 0 || mp.isPlaying)) {
            mp.setTime(target, true)
            pendingSeekMs = null
            if (playbackStateValue == Player.STATE_ENDED) playbackStateValue = Player.STATE_BUFFERING
        } else {
            pendingSeekMs = target
        }
        return Futures.immediateVoidFuture()
    }

    override fun handleStop(): ListenableFuture<*> {
        stopInternal()
        playbackStateValue = Player.STATE_IDLE
        return Futures.immediateVoidFuture()
    }

    override fun handleRelease(): ListenableFuture<*> {
        released = true
        main.removeCallbacksAndMessages(null)
        runCatching { mp.setEventListener(null) }
        detachVideo()
        stopInternal()
        vlcThread.execute {
            runCatching { mp.release() }
            runCatching { libVlc.release() }
        }
        vlcThread.shutdown()
        return Futures.immediateVoidFuture()
    }

    override fun handleSetPlaybackParameters(playbackParameters: PlaybackParameters): ListenableFuture<*> {
        speed = playbackParameters.speed
        mp.rate = speed
        return Futures.immediateVoidFuture()
    }

    override fun handleSetVolume(volume: Float, volumeOperationType: Int): ListenableFuture<*> {
        volumeValue = volume.coerceIn(0f, 1f)
        mp.volume = (volumeValue * 100).toInt()
        return Futures.immediateVoidFuture()
    }

    override fun handleSetTrackSelectionParameters(trackSelectionParameters: TrackSelectionParameters): ListenableFuture<*> {
        trackParams = trackSelectionParameters
        if (C.TRACK_TYPE_TEXT in trackSelectionParameters.disabledTrackTypes) {
            disableSubtitles()
        }
        for ((group, override) in trackSelectionParameters.overrides) {
            val format = group.getFormat(override.trackIndices.firstOrNull() ?: 0)
            val id = format.id ?: continue
            when {
                id.startsWith(AUDIO_PREFIX) -> id.removePrefix(AUDIO_PREFIX).toIntOrNull()?.let { mp.setAudioTrack(it) }
                id.startsWith(SPU_PREFIX) -> id.removePrefix(SPU_PREFIX).toIntOrNull()?.let { mp.setSpuTrack(it) }
            }
        }
        refreshTracks()
        return Futures.immediateVoidFuture()
    }

    /** Renders into VLC's own layout; PlayerView's surface is then ignored. */
    fun attachLayout(target: org.videolan.libvlc.util.VLCVideoLayout) {
        if (layout === target) return
        detachVideo()
        layout = target
        mp.attachViews(target, null, true, false)
        mp.videoScale = MediaPlayer.ScaleType.SURFACE_BEST_FIT
    }

    override fun handleSetVideoOutput(videoOutput: Any): ListenableFuture<*> {
        if (layout != null) return Futures.immediateVoidFuture()
        detachVideo()
        val vout = mp.vlcVout
        when (videoOutput) {
            is SurfaceView -> {
                vout.setVideoView(videoOutput)
                addSubtitlesOverlay(videoOutput)?.let { vout.setSubtitlesView(it) }
                videoView = videoOutput
            }
            is TextureView -> {
                vout.setVideoView(videoOutput)
                videoView = videoOutput
            }
            is Surface -> vout.setVideoSurface(videoOutput, null)
            else -> return Futures.immediateVoidFuture()
        }
        vout.attachViews(this)
        mp.aspectRatio = null
        mp.scale = 0f
        videoView?.let { v ->
            v.addOnLayoutChangeListener(layoutListener)
            if (v.width > 0 && v.height > 0) vout.setWindowSize(v.width, v.height)
        }
        return Futures.immediateVoidFuture()
    }

    override fun handleClearVideoOutput(videoOutput: Any?): ListenableFuture<*> {
        if (layout != null) return Futures.immediateVoidFuture()
        detachVideo()
        return Futures.immediateVoidFuture()
    }

    // ------------------------------------------------------------------ tracks (used by TrackSelectionHelper)

    /** Selects the n-th embedded audio track (0-based, in container order). */
    fun selectAudioOrdinal(ordinal: Int): Boolean {
        val ids = mp.audioTracks.orEmpty().map { it.id }.filter { it >= 0 }
        val id = ids.getOrNull(ordinal) ?: return false
        return mp.setAudioTrack(id).also { refreshTracks() }
    }

    /** Selects the n-th embedded subtitle track (0-based, external ones excluded). */
    fun selectSubtitleOrdinal(ordinal: Int): Boolean {
        val externalIds = externalSpu.values.filterNotNull().toSet()
        val ids = mp.spuTracks.orEmpty().map { it.id }.filter { it >= 0 && it !in externalIds }
        val id = ids.getOrNull(ordinal) ?: return false
        return mp.setSpuTrack(id).also { refreshTracks() }
    }

    /** Selects an external subtitle of the current media item, loading it into VLC the first time. */
    fun selectExternalSubtitle(configurationId: String): Boolean {
        externalSpu[configurationId]?.let { return mp.setSpuTrack(it).also { refreshTracks() } }
        val config = item?.localConfiguration?.subtitleConfigurations?.firstOrNull { it.id == configurationId } ?: return false
        knownSpuIds = mp.spuTracks.orEmpty().map { it.id }.toSet()
        pendingExternalId = configurationId
        externalSpu[configurationId] = null
        return mp.addSlave(IMedia.Slave.Type.Subtitle, config.uri, true)
    }

    fun disableSubtitles(): Boolean = mp.setSpuTrack(-1).also { refreshTracks() }

    // ------------------------------------------------------------------ VLC events

    private fun onVlcEvent(event: MediaPlayer.Event) {
        when (event.type) {
            MediaPlayer.Event.Opening -> setState(Player.STATE_BUFFERING)
            MediaPlayer.Event.Buffering -> {
                // VLC reports small buffering blips during normal playback: only a real stall counts.
                if (event.buffering >= 100f) setState(Player.STATE_READY)
            }
            MediaPlayer.Event.Playing -> {
                pendingSeekMs?.let { mp.setTime(it, true) }
                pendingSeekMs = null
                if (!playWhenReadyValue) mp.pause()
                setState(Player.STATE_READY)
                refreshTracks()
                // Audio-only media never opens a video output: still lift the shutter.
                if (mp.videoTracksCount == 0) reportFirstFrame()
            }
            MediaPlayer.Event.Paused -> setState(Player.STATE_READY)
            MediaPlayer.Event.Vout -> if (event.voutCount > 0) reportFirstFrame()
            MediaPlayer.Event.TimeChanged -> {
                lastPositionMs = event.timeChanged
                if (playbackStateValue == Player.STATE_BUFFERING) setState(Player.STATE_READY)
            }
            MediaPlayer.Event.LengthChanged -> {
                durationMs = event.lengthChanged.takeIf { it > 0 } ?: C.TIME_UNSET
                invalidateState()
            }
            MediaPlayer.Event.SeekableChanged -> {
                seekable = event.seekable
                invalidateState()
            }
            MediaPlayer.Event.EndReached -> {
                lastPositionMs = if (durationMs > 0) durationMs else lastPositionMs
                prepared = false
                setState(Player.STATE_ENDED)
            }
            MediaPlayer.Event.EncounteredError -> {
                Timber.w("libVLC playback error")
                fail("Erreur de lecture (VLC)")
            }
            MediaPlayer.Event.ESAdded, MediaPlayer.Event.ESDeleted, MediaPlayer.Event.ESSelected -> {
                if (event.type == MediaPlayer.Event.ESAdded) bindPendingExternal()
                refreshTracks()
            }
        }
    }

    private fun fail(message: String) {
        main.removeCallbacks(startTimeout)
        hooks.stop()
        prepared = false
        error = PlaybackException(message, null, PlaybackException.ERROR_CODE_DECODING_FAILED)
        setState(Player.STATE_IDLE)
    }

    private fun bindPendingExternal() {
        val pending = pendingExternalId ?: return
        val added = mp.spuTracks.orEmpty().map { it.id }.firstOrNull { it >= 0 && it !in knownSpuIds } ?: return
        externalSpu[pending] = added
        pendingExternalId = null
    }

    override fun onNewVideoLayout(vlcVout: IVLCVout, width: Int, height: Int, visibleWidth: Int, visibleHeight: Int, sarNum: Int, sarDen: Int) {
        if (visibleWidth <= 0 || visibleHeight <= 0) return
        val ratio = if (sarNum > 0 && sarDen > 0) sarNum.toFloat() / sarDen else 1f
        videoSize = VideoSize(visibleWidth, visibleHeight, ratio)
        invalidateState()
    }

    private fun reportFirstFrame() {
        if (firstFrameDone) return
        firstFrameDone = true
        firstFrameToReport = true
        invalidateState()
    }

    private fun setState(state: Int) {
        if (playbackStateValue == state && state != Player.STATE_IDLE) return
        playbackStateValue = state
        if (state == Player.STATE_READY || state == Player.STATE_ENDED) main.removeCallbacks(startTimeout)
        if (state == Player.STATE_ENDED) hooks.stop()
        invalidateState()
    }

    private fun refreshTracks() {
        val groups = ArrayList<Tracks.Group>()
        val audioSelected = mp.audioTrack
        mp.audioTracks.orEmpty().filter { it.id >= 0 }.forEach { t ->
            val format = Format.Builder().setId("$AUDIO_PREFIX${t.id}").setLabel(t.name).setSampleMimeType(MimeTypes.AUDIO_UNKNOWN).build()
            groups += Tracks.Group(TrackGroup(format), false, intArrayOf(C.FORMAT_HANDLED), booleanArrayOf(t.id == audioSelected))
        }
        val spuSelected = mp.spuTrack
        mp.spuTracks.orEmpty().filter { it.id >= 0 }.forEach { t ->
            val external = externalSpu.entries.firstOrNull { it.value == t.id }?.key
            val format = Format.Builder()
                .setId(external?.let { "$SPU_PREFIX${t.id}:$it" } ?: "$SPU_PREFIX${t.id}")
                .setLabel(t.name)
                .setSampleMimeType(MimeTypes.TEXT_UNKNOWN)
                .build()
            groups += Tracks.Group(TrackGroup(format), false, intArrayOf(C.FORMAT_HANDLED), booleanArrayOf(t.id == spuSelected))
        }
        tracks = Tracks(groups)
        invalidateState()
    }

    // ------------------------------------------------------------------ helpers

    private fun buildMedia(item: MediaItem): Media? {
        val uri = item.localConfiguration?.uri ?: return null
        val media = runCatching {
            if (uri.scheme == "content") {
                val pfd = app.contentResolver.openFileDescriptor(uri, "r") ?: return null
                sourceDescriptor = pfd
                Media(libVlc, pfd.fileDescriptor)
            } else {
                Media(libVlc, uri)
            }
        }.onFailure { Timber.w(it, "libVLC media") }.getOrNull() ?: return null
        media.setHWDecoderEnabled(true, false)
        media.addOption(":http-user-agent=Nflix Android (VLC)")
        media.addOption(":input-fast-seek")
        pendingSeekMs?.takeIf { it > 0 }?.let {
            media.addOption(":start-time=${it / 1000.0}")
            lastPositionMs = it
        }
        pendingSeekMs = null
        externalSpu.clear()
        pendingExternalId = null
        return media
    }

    private fun stopInternal() {
        main.removeCallbacks(startTimeout)
        hooks.stop()
        val stop = prepared || mp.hasMedia()
        prepared = false
        val descriptor = sourceDescriptor
        sourceDescriptor = null
        if (stop || descriptor != null) {
            vlcThread.execute {
                if (stop) runCatching { mp.stop() }
                runCatching { descriptor?.close() }
            }
        }
        durationMs = C.TIME_UNSET
        tracks = Tracks.EMPTY
        videoSize = VideoSize.UNKNOWN
        externalSpu.clear()
        pendingExternalId = null
        firstFrameDone = false
        firstFrameToReport = false
    }

    private fun addSubtitlesOverlay(video: SurfaceView): SurfaceView? {
        val parent = video.parent as? ViewGroup ?: return null
        val overlay = SurfaceView(video.context).apply {
            setZOrderMediaOverlay(true)
            holder.setFormat(PixelFormat.TRANSLUCENT)
            layoutParams = ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
        }
        parent.addView(overlay, parent.indexOfChild(video) + 1)
        subtitlesView = overlay
        return overlay
    }

    private fun detachVideo() {
        if (layout != null) {
            runCatching { mp.detachViews() }
            layout = null
            return
        }
        val vout = mp.vlcVout
        if (vout.areViewsAttached()) runCatching { vout.detachViews() }
        videoView?.removeOnLayoutChangeListener(layoutListener)
        videoView = null
        subtitlesView?.let { (it.parent as? ViewGroup)?.removeView(it) }
        subtitlesView = null
    }

    companion object {
        private const val SEEK_STEP_MS = 10_000L
        private const val START_TIMEOUT_MS = 45_000L
        private const val DUCK_PERCENT = 30
        private const val AUDIO_PREFIX = "vlc-a:"
        private const val SPU_PREFIX = "vlc-s:"

        /** Adds the Jellyfin token to a server URL: VLC cannot send the Authorization header. */
        fun withToken(uri: Uri, serverBase: String?, token: String?): Uri {
            if (token.isNullOrBlank() || serverBase.isNullOrBlank()) return uri
            if (!uri.toString().startsWith(serverBase.trimEnd('/'))) return uri
            if (uri.getQueryParameter("ApiKey") != null || uri.getQueryParameter("api_key") != null) return uri
            return uri.buildUpon().appendQueryParameter("ApiKey", token).build()
        }
    }
}
