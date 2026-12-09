package org.jellyfin.mobile.player

import android.annotation.SuppressLint
import android.app.Application
import android.media.AudioAttributes
import android.media.AudioManager
import android.media.session.MediaSession
import android.media.session.PlaybackState
import androidx.core.content.getSystemService
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.LiveData
import androidx.lifecycle.MutableLiveData
import androidx.lifecycle.ProcessLifecycleOwner
import androidx.lifecycle.viewModelScope
import androidx.media3.common.C
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.Clock
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.analytics.DefaultAnalyticsCollector
import androidx.media3.exoplayer.mediacodec.MediaCodecDecoderException
import androidx.media3.exoplayer.mediacodec.MediaCodecInfo
import androidx.media3.exoplayer.mediacodec.MediaCodecSelector
import androidx.media3.exoplayer.source.MediaSource
import androidx.media3.exoplayer.trackselection.DefaultTrackSelector
import androidx.media3.exoplayer.util.EventLogger
import io.github.peerless2012.ass.media.AssHandler
import io.github.peerless2012.ass.media.factory.AssRenderersFactory
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.withContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import org.jellyfin.mobile.BuildConfig
import org.jellyfin.mobile.R
import org.jellyfin.mobile.app.AppPreferences
import org.jellyfin.mobile.app.PLAYER_EVENT_CHANNEL
import org.jellyfin.mobile.player.interaction.PlayerEvent
import org.jellyfin.mobile.player.interaction.PlayerLifecycleObserver
import org.jellyfin.mobile.player.interaction.PlayerMediaSessionCallback
import org.jellyfin.mobile.player.interaction.PlayerNotificationHelper
import org.jellyfin.mobile.player.mediasegments.MediaSegmentAction
import org.jellyfin.mobile.player.mediasegments.MediaSegmentRepository
import org.jellyfin.mobile.player.queue.QueueManager
import org.jellyfin.mobile.player.source.JellyfinMediaSource
import org.jellyfin.mobile.player.source.RemoteJellyfinMediaSource
import org.jellyfin.mobile.nflix.data.JellyfinRepository
import org.jellyfin.mobile.nflix.family.KidProfileCache
import org.jellyfin.mobile.player.ui.DecoderType
import org.jellyfin.mobile.player.ui.DisplayPreferences
import org.jellyfin.mobile.player.ui.PlayState
import org.jellyfin.mobile.player.ui.playermenuhelper.PlayerMenuHelper
import org.jellyfin.mobile.utils.Constants
import org.jellyfin.mobile.utils.Constants.SUPPORTED_VIDEO_PLAYER_PLAYBACK_ACTIONS
import org.jellyfin.mobile.utils.applyDefaultAudioAttributes
import org.jellyfin.mobile.utils.applyDefaultLocalAudioAttributes
import org.jellyfin.mobile.utils.extensions.end
import org.jellyfin.mobile.utils.extensions.scaleInRange
import org.jellyfin.mobile.utils.extensions.start
import org.jellyfin.mobile.utils.extensions.width
import org.jellyfin.mobile.utils.getVolumeLevelPercent
import org.jellyfin.mobile.utils.getVolumeRange
import org.jellyfin.mobile.utils.logTracks
import org.jellyfin.mobile.utils.seekToOffset
import org.jellyfin.mobile.utils.setPlaybackState
import org.jellyfin.mobile.utils.toMediaMetadata
import org.jellyfin.sdk.api.client.ApiClient
import org.jellyfin.sdk.api.client.exception.ApiClientException
import org.jellyfin.sdk.api.client.extensions.displayPreferencesApi
import org.jellyfin.sdk.api.client.extensions.hlsSegmentApi
import org.jellyfin.sdk.api.client.extensions.playStateApi
import org.jellyfin.sdk.api.client.extensions.userApi
import org.jellyfin.sdk.api.operations.DisplayPreferencesApi
import org.jellyfin.sdk.api.operations.HlsSegmentApi
import org.jellyfin.sdk.api.operations.PlayStateApi
import org.jellyfin.sdk.api.operations.UserApi
import org.jellyfin.sdk.model.api.ChapterInfo
import org.jellyfin.sdk.model.api.MediaSegmentDto
import org.jellyfin.sdk.model.api.PlayMethod
import org.jellyfin.sdk.model.api.PlaybackOrder
import org.jellyfin.sdk.model.api.PlaybackProgressInfo
import org.jellyfin.sdk.model.api.PlaybackStartInfo
import org.jellyfin.sdk.model.api.PlaybackStopInfo
import org.jellyfin.sdk.model.api.RepeatMode
import org.jellyfin.sdk.model.extensions.inWholeTicks
import org.jellyfin.sdk.model.extensions.ticks
import org.koin.core.component.KoinComponent
import org.koin.core.component.get
import org.koin.core.component.inject
import org.koin.core.qualifier.named
import timber.log.Timber
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds

@Suppress("TooManyFunctions")
class PlayerViewModel(application: Application) : AndroidViewModel(application), KoinComponent, Player.Listener {
    private val apiClient: ApiClient = get()
    private val displayPreferencesApi: DisplayPreferencesApi = apiClient.displayPreferencesApi
    private val playStateApi: PlayStateApi = apiClient.playStateApi
    private val hlsSegmentApi: HlsSegmentApi = apiClient.hlsSegmentApi
    private val userApi: UserApi = apiClient.userApi

    private val appPreferences: AppPreferences by inject()
    private val jellyfinRepository: JellyfinRepository by inject()
    private val _seriesCelebration = MutableStateFlow<SeriesCelebration?>(null)
    val seriesCelebration: StateFlow<SeriesCelebration?> = _seriesCelebration
    private val lifecycleObserver = PlayerLifecycleObserver(this)
    private val audioManager: AudioManager by lazy { getApplication<Application>().getSystemService()!! }
    val notificationHelper: PlayerNotificationHelper by lazy { PlayerNotificationHelper(this) }

    // Media source handling
    private val trackSelector = DefaultTrackSelector(getApplication())
    val trackSelectionHelper = TrackSelectionHelper(this, trackSelector)
    val queueManager = QueueManager(this)
    val mediaSourceOrNull: JellyfinMediaSource?
        get() = queueManager.getCurrentMediaSourceOrNull()
    private val mediaSegmentRepository: MediaSegmentRepository by inject()

    // ExoPlayer
    private val _player = MutableLiveData<Player?>()
    private val _playerState = MutableLiveData<Int>()
    private val _decoderType = MutableLiveData<DecoderType>()
    val player: LiveData<Player?> get() = _player
    val playerState: LiveData<Int> get() = _playerState
    val decoderType: LiveData<DecoderType> get() = _decoderType

    // Player Menus
    private var playerMenuHelper: PlayerMenuHelper? = null

    // Media Segments Ask to Skip
    private var askToSkipMediaSegments: List<MediaSegmentDto> = emptyList()

    private val _error = MutableLiveData<String>()
    val error: LiveData<String> = _error

    private val eventLogger = EventLogger()
    private var analyticsCollector = buildAnalyticsCollector()
    private val initialTracksSelected = AtomicBoolean(false)
    private var fallbackPreferExtensionRenderers = false
    private var playSpeed = 1f

    private var progressUpdateJob: Job? = null
    private var partySyncJob: Job? = null
    private var usageMs = 0L
    private var lastWatchingHeartbeatMs = 0L
    private var lastWatchingItemId: String? = null
    private val social by lazy { org.jellyfin.mobile.nflix.family.FamilySocialRepository(get<org.jellyfin.mobile.nflix.data.NflixApi>()) }
    private var chapterMarkingUpdateJob: Job? = null
    private var skipMediaSegmentUpdateJob: Job? = null
    private var fallbackRetryJob: Job? = null

    // Server failover: network errors are recovered silently (same media, same position) for 90 s
    private var networkRecoveryJob: Job? = null
    private var networkErrorSinceMs: Long? = null
    private var networkRecoveryCount = 0

    /**
     * Returns the current ExoPlayer instance or null
     */
    val playerOrNull: Player? get() = _player.value

    private val playerEventChannel: Channel<PlayerEvent> by inject(named(PLAYER_EVENT_CHANNEL))

    val mediaSession: MediaSession by lazy {
        MediaSession(
            getApplication<Application>().applicationContext,
            javaClass.simpleName.removePrefix(BuildConfig.APPLICATION_ID),
        ).apply {
            @Suppress("DEPRECATION")
            setFlags(MediaSession.FLAG_HANDLES_TRANSPORT_CONTROLS or MediaSession.FLAG_HANDLES_MEDIA_BUTTONS)
            setCallback(mediaSessionCallback)
            applyDefaultLocalAudioAttributes(AudioAttributes.CONTENT_TYPE_MOVIE)
        }
    }
    private val mediaSessionCallback = PlayerMediaSessionCallback(this)

    private var displayPreferences = DisplayPreferences()
    private var autoPlayNextEpisodeEnabled: Boolean = false

    // Nflix 5.7: playback memory — "Êtes-vous toujours là ?", per-series tracks, exact resume.
    private val continueWatching = org.jellyfin.mobile.nflix.playback.PlaybackMemory.ContinueWatching()
    val askContinueWatching = kotlinx.coroutines.flow.MutableStateFlow(false)
    private val trackStore = org.jellyfin.mobile.nflix.playback.PlaybackPrefs.trackStore
    private val resumeStore = org.jellyfin.mobile.nflix.playback.PlaybackPrefs.resumeStore
    private var lastResumeSaveMs = 0L

    fun confirmContinueWatching() {
        continueWatching.confirm()
        askContinueWatching.value = false
        viewModelScope.launch {
            if (!queueManager.hasNext()) {
                releasePlayer()
            } else if (checkNextPlaybackAllowed()) {
                if (queueManager.next()) playerOrNull?.playWhenReady = true else releasePlayer()
            }
        }
    }

    fun stopContinueWatching() {
        continueWatching.stop()
        askContinueWatching.value = false
        releasePlayer()
    }

    /** Remember the chosen tracks (as languages) for the series of the current item. */
    fun rememberCurrentTracks(audioLanguage: String?, subtitleLanguage: String?) {
        val seriesId = (mediaSourceOrNull as? RemoteJellyfinMediaSource)?.item?.seriesId?.toString() ?: return
        if (audioLanguage == null && subtitleLanguage == null) return
        val previous = trackStore.get(seriesId) ?: org.jellyfin.mobile.nflix.playback.PlaybackMemory.TrackChoice(null, null)
        trackStore.put(seriesId, org.jellyfin.mobile.nflix.playback.PlaybackMemory.TrackChoice(audioLanguage ?: previous.audioLanguage, subtitleLanguage ?: previous.subtitleLanguage))
    }

    /** Apply the remembered tracks of this series as language preferences when they exist. */
    fun applyRememberedTracks() {
        val seriesId = (mediaSourceOrNull as? RemoteJellyfinMediaSource)?.item?.seriesId?.toString() ?: return
        val choice = trackStore.get(seriesId) ?: return
        val player = playerOrNull ?: return
        var builder = player.trackSelectionParameters.buildUpon()
        if (choice.audioLanguage != null) builder = builder.setPreferredAudioLanguage(choice.audioLanguage)
        if (choice.subtitleLanguage != null) builder = builder.setPreferredTextLanguage(choice.subtitleLanguage)
        player.trackSelectionParameters = builder.build()
    }

    private fun saveResumePosition() {
        val source = mediaSourceOrNull as? RemoteJellyfinMediaSource ?: return
        val player = playerOrNull ?: return
        val now = System.currentTimeMillis()
        if (now - lastResumeSaveMs < 5_000) return
        lastResumeSaveMs = now
        val pos = player.currentPosition
        if (pos > 5_000) resumeStore.put(source.itemId.toString(), pos)
    }

    init {
        ProcessLifecycleOwner.get().lifecycle.addObserver(lifecycleObserver)

        // Load display preferences
        viewModelScope.launch {
            var customPrefs: Map<String, String?>? = null
            try {
                val displayPreferencesDto = withContext(Dispatchers.IO) {
                    displayPreferencesApi.getDisplayPreferences(
                        displayPreferencesId = Constants.DISPLAY_PREFERENCES_ID_USER_SETTINGS,
                        client = Constants.DISPLAY_PREFERENCES_CLIENT_EMBY,
                    ).content
                }

                customPrefs = displayPreferencesDto.customPrefs
            } catch (e: ApiClientException) {
                Timber.e(e, "Failed to load display preferences from API")
            }

            displayPreferences = DisplayPreferences(
                skipBackLength = customPrefs?.get(Constants.DISPLAY_PREFERENCES_SKIP_BACK_LENGTH)?.toLongOrNull()
                    ?: Constants.DEFAULT_SEEK_TIME_MS,
                skipForwardLength = customPrefs?.get(Constants.DISPLAY_PREFERENCES_SKIP_FORWARD_LENGTH)?.toLongOrNull()
                    ?: Constants.DEFAULT_SEEK_TIME_MS,
            )
        }

        viewModelScope.launch {
            try {
                val userConfig = withContext(Dispatchers.IO) {
                    userApi.getCurrentUser().content.configuration
                }
                autoPlayNextEpisodeEnabled = userConfig?.enableNextEpisodeAutoPlay ?: false
            } catch (e: ApiClientException) {
                Timber.e(e, "Failed to load auto play preference")
            }
        }

        // Subscribe to player events from webapp
        viewModelScope.launch {
            for (event in playerEventChannel) {
                when (event) {
                    PlayerEvent.Pause -> mediaSessionCallback.onPause()
                    PlayerEvent.Resume -> mediaSessionCallback.onPlay()
                    PlayerEvent.Stop, PlayerEvent.Destroy -> mediaSessionCallback.onStop()
                    is PlayerEvent.Seek -> playerOrNull?.seekTo(event.duration.inWholeMilliseconds)
                    is PlayerEvent.SetVolume -> {
                        setVolume(event.volume)
                        playerOrNull?.reportPlaybackState()
                    }
                }
            }
        }
    }

    private fun buildAnalyticsCollector() = DefaultAnalyticsCollector(Clock.DEFAULT).apply {
        addListener(eventLogger)
    }

    /**
     * Setup a new [ExoPlayer] for video playback, register callbacks and set attributes
     */
    fun setupPlayer() {
        if (org.jellyfin.mobile.nflix.playback.PlaybackPrefs.vlcEngine) {
            _player.value = org.jellyfin.mobile.player.vlc.VlcPlayer(getApplication()).apply {
                addListener(this@PlayerViewModel)
            }
            return
        }
        @Suppress("MagicNumber")
        val loadControl = when (appPreferences.exoPlayerNetworkBuffer) {
            Constants.NETWORK_BUFFER_LARGE -> DefaultLoadControl.Builder()
                .setBufferDurationsMs(50_000, 120_000, 2_500, 5_000)
                .build()
            Constants.NETWORK_BUFFER_EXTRA_LARGE -> DefaultLoadControl.Builder()
                .setBufferDurationsMs(80_000, 240_000, 5_000, 10_000)
                .build()
            // Nflix default: deeper buffer for smooth 4K/HDR, still starts fast.
            else -> DefaultLoadControl.Builder()
                .setBufferDurationsMs(30_000, 90_000, 1_200, 2_500)
                .setPrioritizeTimeOverSizeThresholds(true)
                .build()
        }
        val appPreferences: AppPreferences = get()
        val renderersFactory = DefaultRenderersFactory(getApplication()).apply {
            setEnableDecoderFallback(true) // Fallback only works if initialization fails, not decoding at playback time
            val rendererMode = when {
                fallbackPreferExtensionRenderers -> DefaultRenderersFactory.EXTENSION_RENDERER_MODE_PREFER
                else -> DefaultRenderersFactory.EXTENSION_RENDERER_MODE_ON
            }
            setExtensionRendererMode(rendererMode)
            setMediaCodecSelector { mimeType, requiresSecureDecoder, requiresTunnelingDecoder ->
                val decoderInfoList = MediaCodecSelector.DEFAULT.getDecoderInfos(
                    mimeType,
                    requiresSecureDecoder,
                    requiresTunnelingDecoder,
                )
                // Allow decoder selection only for video track
                if (!MimeTypes.isVideo(mimeType)) {
                    return@setMediaCodecSelector decoderInfoList
                }
                val filteredDecoderList = when (decoderType.value) {
                    DecoderType.HARDWARE -> decoderInfoList.filter(MediaCodecInfo::hardwareAccelerated)
                    DecoderType.SOFTWARE -> decoderInfoList.filterNot(MediaCodecInfo::hardwareAccelerated)
                    else -> decoderInfoList
                }
                // Update the decoderType based on the first decoder selected
                filteredDecoderList.firstOrNull()?.let { decoder ->
                    val decoderType = when {
                        decoder.hardwareAccelerated -> DecoderType.HARDWARE
                        else -> DecoderType.SOFTWARE
                    }
                    _decoderType.postValue(decoderType)
                }

                filteredDecoderList
            }
        }.let { if (appPreferences.exoPlayerDirectPlayAss) AssRenderersFactory(get(), it) else it }
        _player.value = ExoPlayer.Builder(getApplication(), renderersFactory, get()).apply {
            setUsePlatformDiagnostics(false)
            setTrackSelector(trackSelector)
            setAnalyticsCollector(analyticsCollector)
            setLoadControl(loadControl)
            setWakeMode(C.WAKE_MODE_NETWORK)
            setHandleAudioBecomingNoisy(true)
        }.build().apply {
            addListener(this@PlayerViewModel)
            addListener(object : Player.Listener {
                // Dialogue boost: louder speech on quiet mixes (LoudnessEnhancer on the player session).
                override fun onAudioSessionIdChanged(audioSessionId: Int) = applyDialogueBoost(audioSessionId)
            })
            applyDefaultAudioAttributes(C.AUDIO_CONTENT_TYPE_MOVIE)
            if (appPreferences.exoPlayerDirectPlayAss) get<AssHandler>().init(this)
        }
    }

    private var loudness: android.media.audiofx.LoudnessEnhancer? = null

    fun applyDialogueBoost(sessionId: Int = (playerOrNull as? ExoPlayer)?.audioSessionId ?: 0) {
        runCatching { loudness?.release() }
        loudness = null
        if (sessionId == 0 || !org.jellyfin.mobile.nflix.playback.PlaybackPrefs.dialogueBoost) return
        loudness = runCatching {
            android.media.audiofx.LoudnessEnhancer(sessionId).apply { setTargetGain(org.jellyfin.mobile.nflix.playback.PlaybackPrefs.DIALOGUE_GAIN_MB); enabled = true }
        }.onFailure { Timber.w(it, "Dialogue boost unavailable") }.getOrNull()
    }

    /**
     * Release the current ExoPlayer and stop/release the current MediaSession
     */
    private fun releasePlayer() {
        partySyncJob?.cancel()
        org.jellyfin.mobile.nflix.family.PartySession.clear()
        runCatching { loudness?.release() }
        loudness = null
        notificationHelper.dismissNotification()
        mediaSession.isActive = false
        mediaSession.release()
        playerOrNull?.run {
            removeListener(this@PlayerViewModel)
            release()
        }
        _player.value = null
    }

    fun load(jellyfinMediaSource: JellyfinMediaSource, exoMediaSource: MediaSource, playWhenReady: Boolean) {
        val player = playerOrNull ?: return

        if (player is ExoPlayer) {
            player.setMediaSource(exoMediaSource)
        } else {
            // libVLC: plain URL (+ token, VLC cannot send the auth header) and external subtitles.
            val base = apiClient.baseUrl
            val token = apiClient.accessToken
            val source = exoMediaSource.mediaItem
            val uri = source.localConfiguration?.uri
            val item = source.buildUpon()
                .apply { if (uri != null) setUri(org.jellyfin.mobile.player.vlc.VlcPlayer.withToken(uri, base, token)) }
                .setSubtitleConfigurations(
                    source.localConfiguration?.subtitleConfigurations.orEmpty().map { c ->
                        c.buildUpon().setUri(org.jellyfin.mobile.player.vlc.VlcPlayer.withToken(c.uri, base, token)).build()
                    },
                )
                .build()
            player.setMediaItem(item)
        }
        player.prepare()

        initialTracksSelected.set(false)

        val startTime = jellyfinMediaSource.startTime
        if (startTime > Duration.ZERO) player.seekTo(startTime.inWholeMilliseconds)
        else run {
            // Nflix 5.7: exact resume after a crash or a call — the server position is zero but
            // the locally saved one is not.
            val local = resumeStore.get(jellyfinMediaSource.itemId.toString())
            if (local != null && local > 5_000) player.seekTo(local)
        }

        applyMediaSegments(jellyfinMediaSource)

        player.playWhenReady = playWhenReady

        mediaSession.setMetadata(jellyfinMediaSource.toMediaMetadata())

        if (jellyfinMediaSource is RemoteJellyfinMediaSource) {
            viewModelScope.launch {
                player.reportPlaybackStart(jellyfinMediaSource)
            }
        }
    }

    private fun startProgressUpdates() {
        if (mediaSourceOrNull != null && mediaSourceOrNull !is RemoteJellyfinMediaSource) return
        progressUpdateJob = viewModelScope.launch {
            while (true) {
                delay(Constants.PLAYER_TIME_UPDATE_RATE)
                playerOrNull?.reportPlaybackState()
                if (playerOrNull?.isPlaying == true) accountUsage(Constants.PLAYER_TIME_UPDATE_RATE)
            }
        }
        startPartySync()
    }

    /** Family usage: whole minutes go to the server (daily limit, weekly report). */
    private fun accountUsage(ms: Long) {
        usageMs += ms
        val chunks = org.jellyfin.mobile.nflix.family.UsageMeter.chunks(usageMs)
        if (chunks.isEmpty()) return
        usageMs -= chunks.sum() * 60_000L
        viewModelScope.launch(Dispatchers.IO) { chunks.forEach { social.reportUsage(it) } }
    }

    /** Watch party: the host pushes its position every 3 s, followers seek when drift exceeds 2 s. */
    private fun startPartySync() {
        partySyncJob?.cancel()
        val partyId = org.jellyfin.mobile.nflix.family.PartySession.partyId ?: return
        partySyncJob = viewModelScope.launch {
            val currentId = (mediaSourceOrNull as? RemoteJellyfinMediaSource)?.itemId?.toString()
            var party: org.jellyfin.mobile.nflix.family.PartyInfo? = null
            while (party == null) {
                repeat(3) { attempt ->
                    if (party != null) return@repeat
                    try {
                        party = withContext(Dispatchers.IO) { social.party(partyId) }
                    } catch (e: org.jellyfin.mobile.nflix.family.FamilyException) {
                        if (e.code == 404) {
                            org.jellyfin.mobile.nflix.family.PartySession.clear()
                            return@launch
                        }
                        Timber.w(e, "Party sync fetch failed")
                    } catch (e: Exception) {
                        Timber.w(e, "Party sync fetch failed")
                    }
                    if (party == null && attempt < 2) delay(2_000)
                }
                if (party == null) delay(2_000)
            }
            if (!party!!.itemId.filterNot { it == '-' }.equals(currentId?.filterNot { it == '-' }, ignoreCase = true)) {
                org.jellyfin.mobile.nflix.family.PartySession.clear()
                return@launch
            }
            while (true) {
                val player = playerOrNull
                val playingId = (mediaSourceOrNull as? RemoteJellyfinMediaSource)?.itemId?.toString()
                if (!party.itemId.filterNot { it == '-' }.equals(playingId?.filterNot { it == '-' }, ignoreCase = true)) {
                    org.jellyfin.mobile.nflix.family.PartySession.clear()
                    return@launch
                }
                if (player != null) {
                    runCatching {
                        val party = withContext(Dispatchers.IO) { social.party(partyId) }
                        val host = org.jellyfin.mobile.nflix.family.PartySync.isHost(party, org.jellyfin.mobile.nflix.family.PartySession.myUserId)
                        val latest = if (host) {
                            withContext(Dispatchers.IO) { social.pushState(partyId, player.currentPosition * 10_000, !player.isPlaying) }
                        } else {
                            org.jellyfin.mobile.nflix.family.PartySync.seekTarget(player.currentPosition, party)?.let { player.seekTo(it) }
                            if (party.paused == player.isPlaying) player.playWhenReady = !party.paused
                            party
                        }
                        org.jellyfin.mobile.nflix.family.PartySession.last.value = latest
                    }.onFailure { Timber.w(it, "Party sync failed") }
                }
                delay(3_000)
            }
        }
    }

    fun reactToParty(emoji: String) {
        val partyId = org.jellyfin.mobile.nflix.family.PartySession.partyId ?: return
        viewModelScope.launch {
            runCatching { withContext(Dispatchers.IO) { social.reactParty(partyId, emoji) } }
                .onSuccess { org.jellyfin.mobile.nflix.family.PartySession.last.value = it }
                .onFailure { Timber.w(it, "Party reaction failed") }
        }
    }

    private fun stopProgressUpdates() {
        progressUpdateJob?.cancel()
    }

    private fun startChapterMarkingUpdates() {
        chapterMarkingUpdateJob = viewModelScope.launch {
            while (true) {
                delay(Constants.CHAPTER_MARKING_UPDATE_DELAY)
                playerOrNull?.setWatchedChapterMarkings()
            }
        }
    }

    private fun stopChapterMarkingUpdates() {
        chapterMarkingUpdateJob?.cancel()
    }

    private fun startSkipMediaSegmentUpdates() {
        skipMediaSegmentUpdateJob = viewModelScope.launch {
            while (true) {
                delay(Constants.SKIP_MEDIA_SEGMENT_UPDATE_DELAY)
                playerOrNull?.updateSkipMediaSegmentButton()
            }
        }
    }

    private fun stopSkipMediaSegmentUpdates() {
        skipMediaSegmentUpdateJob?.cancel()
    }

    /**
     * Updates the decoder of the [Player]. This will destroy the current player and
     * recreate the player with the selected decoder type
     */
    fun updateDecoderType(type: DecoderType) {
        _decoderType.postValue(type)
        analyticsCollector.release()
        val playedTime = (playerOrNull?.currentPosition ?: 0L).milliseconds
        // Stop and release the player without ending playback
        playerOrNull?.run {
            removeListener(this@PlayerViewModel)
            release()
        }
        analyticsCollector = buildAnalyticsCollector()
        setupPlayer()
        queueManager.getCurrentMediaSourceOrNull()?.startTime = playedTime
        queueManager.tryRestartPlayback()
    }

    private suspend fun Player.reportPlaybackStart(mediaSource: RemoteJellyfinMediaSource) {
        try {
            val isPaused = !isPlaying
            withContext(Dispatchers.IO) {
                playStateApi.reportPlaybackStart(
                    PlaybackStartInfo(
                        itemId = mediaSource.itemId,
                        playMethod = mediaSource.playMethod,
                        playSessionId = mediaSource.playSessionId,
                        liveStreamId = mediaSource.liveStreamId,
                        audioStreamIndex = mediaSource.selectedAudioStream?.index,
                        subtitleStreamIndex = mediaSource.selectedSubtitleStream?.index,
                        isPaused = isPaused,
                        isMuted = false,
                        canSeek = true,
                        positionTicks = mediaSource.startTime.inWholeTicks,
                        volumeLevel = audioManager.getVolumeLevelPercent(),
                        repeatMode = RepeatMode.REPEAT_NONE,
                        playbackOrder = PlaybackOrder.DEFAULT,
                    ),
                )
            }
        } catch (e: ApiClientException) {
            Timber.e(e, "Failed to report playback start")
        }
    }

    private fun Player.setWatchedChapterMarkings() {
        val playbackPosition = currentPosition.milliseconds
        val chapters = mediaSourceOrNull?.item?.chapters ?: return
        val startPositions = chapters.map { c -> c.startPositionTicks.ticks }
        val chapterMarkings = playerMenuHelper?.chapterMarkings?.markings ?: emptyList()

        startPositions.zip(chapterMarkings).forEach { (pos, marking) ->
            val color = if (playbackPosition >= pos) R.color.jellyfin_accent else R.color.playback_timebar_unplayed
            marking.setColor(color)
        }
    }

    private fun Player.updateSkipMediaSegmentButton() {
        val mediaSegments = askToSkipMediaSegments
        if (mediaSegments.isEmpty()) return

        val playbackPosition = currentPosition.milliseconds
        val currentMediaSegment = mediaSegments.find { seg -> playbackPosition in seg.start..seg.end }
        if (currentMediaSegment != null) {
            playerMenuHelper?.skipMediaSegmentButton?.showSkipSegmentButton(currentMediaSegment, queueManager.hasNext())
        } else {
            playerMenuHelper?.skipMediaSegmentButton?.hideSkipSegmentButton()
        }
    }

    private suspend fun Player.reportPlaybackState() {
        val mediaSource = mediaSourceOrNull as? RemoteJellyfinMediaSource ?: return
        reportWatchingHeartbeat(mediaSource, isPlaying)
        saveResumePosition()
        val playbackPosition = currentPosition.milliseconds
        if (playbackState != Player.STATE_ENDED) {
            val stream = AudioManager.STREAM_MUSIC
            val volumeRange = audioManager.getVolumeRange(stream)
            val currentVolume = audioManager.getStreamVolume(stream)
            val isPaused = !isPlaying
            try {
                withContext(Dispatchers.IO) {
                    playStateApi.reportPlaybackProgress(
                        PlaybackProgressInfo(
                            itemId = mediaSource.itemId,
                            playMethod = mediaSource.playMethod,
                            playSessionId = mediaSource.playSessionId,
                            liveStreamId = mediaSource.liveStreamId,
                            audioStreamIndex = mediaSource.selectedAudioStream?.index,
                            subtitleStreamIndex = mediaSource.selectedSubtitleStream?.index,
                            isPaused = isPaused,
                            isMuted = false,
                            canSeek = true,
                            positionTicks = playbackPosition.inWholeTicks,
                            volumeLevel = (currentVolume - volumeRange.first) * Constants.PERCENT_MAX / volumeRange.width,
                            repeatMode = RepeatMode.REPEAT_NONE,
                            playbackOrder = PlaybackOrder.DEFAULT,
                        ),
                    )
                }
            } catch (e: ApiClientException) {
                Timber.e(e, "Failed to report playback progress")
            }
        }
    }

    private suspend fun reportWatchingHeartbeat(source: RemoteJellyfinMediaSource, playing: Boolean) {
        if (!org.jellyfin.mobile.nflix.family.WatchingShareState.enabled || !playing) return
        val item = source.item ?: return
        val type = when (item.type?.name) {
            "EPISODE" -> "Episode"
            "MOVIE" -> "Movie"
            "VIDEO" -> "Video"
            "TRAILER" -> "Trailer"
            else -> return
        }
        val now = android.os.SystemClock.elapsedRealtime()
        if (item.id.toString() == lastWatchingItemId && now - lastWatchingHeartbeatMs < 60_000L) return
        lastWatchingItemId = item.id.toString()
        lastWatchingHeartbeatMs = now
        runCatching {
            withContext(Dispatchers.IO) {
                social.postWatching(
                    source.itemId.toString().replace("-", ""),
                    item.name.orEmpty(),
                    item.seriesName,
                    type,
                )
            }
        }.onFailure { Timber.w(it, "Failed to update watching status") }
    }

    private fun reportPlaybackStop() {
        if (org.jellyfin.mobile.nflix.family.WatchingShareState.enabled) {
            CoroutineScope(Dispatchers.IO).launch { runCatching { social.stopWatching() } }
        }
        CoroutineScope(Dispatchers.Main).launch { reportPlaybackStopNow() }
    }

    private suspend fun reportPlaybackStopNow() {
        val mediaSource = mediaSourceOrNull as? RemoteJellyfinMediaSource ?: return
        val player = playerOrNull ?: return
        val hasFinished = player.playbackState == Player.STATE_ENDED
        val lastPositionTicks = when {
            hasFinished -> mediaSource.runTime.inWholeTicks
            else -> player.currentPosition.milliseconds.inWholeTicks
        }

        try {
            // Report stopped playback
            // Idempotent: retried during a server failover (3 tries over ~60 s) so the resume
            // position is never lost.
            withContext(Dispatchers.IO) {
                var attempt = 0
                while (true) {
                    try {
                        playStateApi.reportPlaybackStopped(
                            PlaybackStopInfo(
                                itemId = mediaSource.itemId,
                                positionTicks = lastPositionTicks,
                                playSessionId = mediaSource.playSessionId,
                                liveStreamId = mediaSource.liveStreamId,
                                failed = false,
                            ),
                        )
                        break
                    } catch (e: ApiClientException) {
                        if (++attempt >= 3) throw e
                        kotlinx.coroutines.delay(if (attempt == 1) 20_000L else 40_000L)
                    }
                }
            }

            // Mark video as watched if playback finished
            if (hasFinished) {
                withContext(Dispatchers.IO) {
                    playStateApi.markPlayedItem(itemId = mediaSource.itemId)
                }
            }

            // Stop active encoding if transcoding
            stopTranscoding(mediaSource)
        } catch (e: ApiClientException) {
            Timber.e(e, "Failed to report playback stop")
        }
    }

    suspend fun stopTranscoding(mediaSource: RemoteJellyfinMediaSource) {
        if (mediaSource.playMethod == PlayMethod.TRANSCODE) {
            withContext(Dispatchers.IO) {
                hlsSegmentApi.stopEncodingProcess(
                    deviceId = apiClient.deviceInfo.id,
                    playSessionId = mediaSource.playSessionId,
                )
            }
        }
    }

    private fun applyMediaSegments(jellyfinMediaSource: JellyfinMediaSource) {
        askToSkipMediaSegments = emptyList()

        viewModelScope.launch {
            if (jellyfinMediaSource.item != null) {
                val mediaSegments = mediaSegmentRepository.getSegmentsForItem(jellyfinMediaSource.item)
                val newAskToSkipMediaSegments = mutableListOf<MediaSegmentDto>()

                for (mediaSegment in mediaSegments) {
                    val action = mediaSegmentRepository.getMediaSegmentAction(mediaSegment)

                    when (action) {
                        MediaSegmentAction.SKIP -> addSkipAction(mediaSegment)
                        MediaSegmentAction.ASK_TO_SKIP -> newAskToSkipMediaSegments.add(mediaSegment)
                        MediaSegmentAction.NOTHING -> Unit
                    }
                }

                askToSkipMediaSegments = newAskToSkipMediaSegments
            }
        }
    }

    private fun addSkipAction(mediaSegment: MediaSegmentDto) {
        val current = playerOrNull ?: return
        if (current !is ExoPlayer) {
            // libVLC has no player messages: watch the position while this player is in use.
            val start = mediaSegment.start.inWholeMilliseconds
            val end = mediaSegment.end.inWholeMilliseconds
            viewModelScope.launch(Dispatchers.Main) {
                while (playerOrNull === current) {
                    val position = current.currentPosition
                    if (current.isPlaying && position >= start && position < end - SKIP_MARGIN_MS) current.seekTo(end)
                    delay(SKIP_POLL_MS)
                }
            }
            return
        }
        val player: ExoPlayer = current

        player
            .createMessage { _, _ ->
                viewModelScope.launch(Dispatchers.Main) {
                    player.seekTo(mediaSegment.end.inWholeMilliseconds)
                }
            }
            // Segments at position 0 will never be hit by ExoPlayer so we need to add a minimum value
            .setPosition(mediaSegment.start.inWholeMilliseconds.coerceAtLeast(1))
            .setDeleteAfterDelivery(false)
            .send()
    }

    // Player controls
    fun play() {
        playerOrNull?.play()
    }

    fun pause() {
        playerOrNull?.pause()
    }

    fun rewind() {
        playerOrNull?.seekToOffset(displayPreferences.skipBackLength.unaryMinus())
    }

    fun fastForward() {
        playerOrNull?.seekToOffset(displayPreferences.skipForwardLength)
    }

    fun seekByOffset(offsetMs: Long) {
        playerOrNull?.seekToOffset(offsetMs)
    }

    private fun getCurrentChapterStartPosition(chapters: List<ChapterInfo>, playbackPosition: Duration): Duration? {
        val startPositions = chapters.map { c -> c.startPositionTicks.ticks }
        return startPositions.findLast { pos -> playbackPosition >= pos }
    }

    private fun getNextChapterStartPosition(chapters: List<ChapterInfo>, playbackPosition: Duration): Duration? {
        val startPositions = chapters.map { c -> c.startPositionTicks.ticks }
        val currentChapterIdx = startPositions.indexOfLast { pos -> playbackPosition >= pos }
        if (currentChapterIdx == -1) return null
        val nextChapterIndex = currentChapterIdx + 1
        return startPositions.getOrElse(nextChapterIndex) { _ -> Duration.INFINITE }
    }

    fun previousChapter() {
        val chapters = mediaSourceOrNull?.item?.chapters ?: return
        val currentPosition = playerOrNull?.currentPosition?.milliseconds ?: return

        // Update the playback position to be slightly in the past, to check if we should go back to the beginning of the current
        // chapter or the previous one, if not enough time has elapsed since the start of the current chapter
        val skipToPreviousDuration = Constants.MAX_SKIP_TO_PREV_CHAPTER_MS.milliseconds
        val playbackPosition = currentPosition - skipToPreviousDuration
        // If we'd end up with a negative position then we need to play the previous item
        if (playbackPosition < Duration.ZERO) {
            skipToPrevious()
        } else {
            val seekToPosition = getCurrentChapterStartPosition(chapters, playbackPosition) ?: return
            playerOrNull?.seekTo(seekToPosition.inWholeMilliseconds)
        }
    }

    fun nextChapter() {
        val chapters = mediaSourceOrNull?.item?.chapters ?: return
        val currentPosition = playerOrNull?.currentPosition?.milliseconds ?: return
        val playbackPosition = getNextChapterStartPosition(chapters, currentPosition) ?: return

        if (playbackPosition == Duration.INFINITE) {
            skipToNext()
        } else {
            playerOrNull?.seekTo(playbackPosition.inWholeMilliseconds)
        }
    }

    fun skipToPrevious() {
        val player = playerOrNull ?: return
        when {
            // Skip to previous element
            player.currentPosition <= Constants.MAX_SKIP_TO_PREV_MS -> viewModelScope.launch {
                pause()
                if (!queueManager.previous()) {
                    // Skip to previous failed, go to start of video anyway
                    playerOrNull?.seekTo(0)
                    play()
                }
            }
            // Rewind to start of track if not at the start already
            else -> player.seekTo(0)
        }
    }

    fun skipToNext() {
        viewModelScope.launch {
            if (checkNextPlaybackAllowed()) queueManager.next()
        }
    }

    /** Marks the current episode as played, then plays the next one in the queue. */
    fun playNextEpisode() {
        val mediaSource = mediaSourceOrNull as? RemoteJellyfinMediaSource ?: return
        viewModelScope.launch {
            withContext(Dispatchers.IO) {
                runCatching { playStateApi.markPlayedItem(itemId = mediaSource.itemId) }
                    .onFailure { Timber.w(it, "Unable to mark the episode as played") }
            }
            playerMenuHelper?.skipMediaSegmentButton?.hideSkipSegmentButton()
            if (checkNextPlaybackAllowed()) queueManager.next()
        }
    }

    private suspend fun checkNextPlaybackAllowed(): Boolean {
        if (!queueManager.hasNext()) return false
        val context = getApplication<Application>().applicationContext
        val api = get<org.jellyfin.mobile.nflix.data.NflixApi>()
        val userId = api.userId
        if (org.jellyfin.mobile.nflix.family.KidProfileCache.status(context, userId) != true) return true
        val verdict = withTimeoutOrNull(4_000L) {
            runCatching {
                val nextId = nextQueueItemId() ?: error("Next queue item unavailable")
                val next = jellyfinRepository.item(nextId)
                social.checkPlayback(next.id, next.officialRating, 0, next.seriesId, kid = true)
            }.getOrElse {
                if (it is CancellationException) throw it
                null
            }
        }
        if (verdict?.allowed != true) {
            playerOrNull?.playWhenReady = false
            _error.postValue(verdict?.reason ?: "Connexion nécessaire pour vérifier ce titre.")
            return false
        }
        return true
    }

    private fun nextQueueItemId(): String? = runCatching {
        val manager = queueManager
        val queueField = manager.javaClass.getDeclaredField("currentQueue").apply { isAccessible = true }
        val indexField = manager.javaClass.getDeclaredField("currentQueueIndex").apply { isAccessible = true }
        val queue = queueField.get(manager) as? List<*> ?: return null
        val nextIndex = (indexField.get(manager) as? Int ?: return null) + 1
        queue.getOrNull(nextIndex)?.toString()
    }.getOrNull()

    fun closeSeriesCelebration() {
        _seriesCelebration.value = null
        releasePlayer()
    }

    private suspend fun seriesCelebrationAtEnd(player: Player): SeriesCelebration? {
        val source = mediaSourceOrNull as? RemoteJellyfinMediaSource ?: return null
        if (source.item?.type?.name != "EPISODE" || queueManager.hasNext()) return null
        val duration = player.duration
        if (duration <= 0L) return null
        val fraction = player.currentPosition.toDouble() / duration.toDouble()
        return withTimeoutOrNull(4_000L) {
            withContext(Dispatchers.IO) {
                val current = try {
                    jellyfinRepository.item(source.itemId.toString())
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    return@withContext null
                }
                val seriesId = current.seriesId ?: return@withContext null
                val episodes = try {
                    jellyfinRepository.episodes(seriesId)
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    emptyList()
                }
                if (!isLastEpisodeOfSeries(current, episodes, fraction)) return@withContext null
                buildSeriesCelebration(current, episodes)
            }
        }
    }

    fun skipMediaSegment(mediaSegmentDto: MediaSegmentDto?) {
        val player = playerOrNull ?: return
        val mediaSegment = mediaSegmentDto ?: return
        player.seekTo(mediaSegment.end.inWholeMilliseconds + 1)
    }

    fun getStateAndPause(): PlayState? {
        val player = playerOrNull ?: return null

        val playWhenReady = player.playWhenReady
        player.pause()
        val position = player.contentPosition.milliseconds

        return PlayState(playWhenReady, position)
    }

    fun logTracks() {
        playerOrNull?.logTracks(analyticsCollector)
    }

    suspend fun changeBitrate(bitrate: Int?): Boolean {
        return queueManager.changeBitrate(bitrate)
    }

    /**
     * Set the playback speed to [speed]
     *
     * @return true if the speed was changed
     */
    fun setPlaybackSpeed(speed: Float): Boolean {
        val player = playerOrNull ?: return false

        val parameters = player.playbackParameters
        if (parameters.speed != speed) {
            player.playbackParameters = parameters.withSpeed(speed)
            return true
        }
        return false
    }

    fun setPressSpeedUp(isPressing: Boolean, speed: Float): Boolean {
        if (!isPressing) {
            return setPlaybackSpeed(playSpeed)
        }
        val player = playerOrNull ?: return false
        val parameters = player.playbackParameters
        playSpeed = parameters.speed
        return setPlaybackSpeed(speed)
    }

    fun stop() {
        pause()
        reportPlaybackStop()
        releasePlayer()
    }

    private fun setVolume(percent: Int) {
        if (audioManager.isVolumeFixed) return
        val stream = AudioManager.STREAM_MUSIC
        val volumeRange = audioManager.getVolumeRange(stream)
        val scaled = volumeRange.scaleInRange(percent)
        audioManager.setStreamVolume(stream, scaled, 0)
    }

    @Deprecated("Deprecated in Java")
    @SuppressLint("SwitchIntDef")
    override fun onPlayerStateChanged(playWhenReady: Boolean, playbackState: Int) {
        val player = playerOrNull ?: return

        // Notify fragment of current state
        _playerState.value = playbackState

        // Initialise various components
        if (playbackState == Player.STATE_READY) {
            networkErrorSinceMs = null
            networkRecoveryCount = 0
            if (!initialTracksSelected.getAndSet(true)) {
                trackSelectionHelper.selectInitialTracks()
            }
            mediaSession.isActive = true
            notificationHelper.postNotification()
        }

        // Setup or stop regular progress updates
        if (playbackState == Player.STATE_READY && playWhenReady) {
            startProgressUpdates()
            if (!playerMenuHelper?.chapterMarkings?.markings.isNullOrEmpty()) {
                startChapterMarkingUpdates()
            }
            if (askToSkipMediaSegments.isNotEmpty()) {
                startSkipMediaSegmentUpdates()
            }
        } else {
            stopProgressUpdates()
            stopChapterMarkingUpdates()
            stopSkipMediaSegmentUpdates()
        }

        // Update media session
        var playbackActions = SUPPORTED_VIDEO_PLAYER_PLAYBACK_ACTIONS
        if (queueManager.hasPrevious()) {
            playbackActions = playbackActions or PlaybackState.ACTION_SKIP_TO_PREVIOUS
        }
        if (queueManager.hasNext()) {
            playbackActions = playbackActions or PlaybackState.ACTION_SKIP_TO_NEXT
        }
        mediaSession.setPlaybackState(player, playbackActions)

        // Force update playback state and position
        viewModelScope.launch {
            when (playbackState) {
                Player.STATE_READY, Player.STATE_BUFFERING -> {
                    player.reportPlaybackState()
                }
                Player.STATE_ENDED -> {
                    val celebration = seriesCelebrationAtEnd(player)
                    // Bounded: a slow server must not hold the next episode back.
                    kotlinx.coroutines.withTimeoutOrNull(5_000) { runCatching { reportPlaybackStopNow() } }
                    if (org.jellyfin.mobile.nflix.family.WatchingShareState.enabled) {
                        launch(Dispatchers.IO) { runCatching { social.stopWatching() } }
                    }
                    (mediaSourceOrNull as? RemoteJellyfinMediaSource)?.let { resumeStore.clear(it.itemId.toString()) }
                    celebration?.let {
                        _seriesCelebration.value = it
                        return@launch
                    }
                    // Nflix: an episode always chains into the next one, even when the server
                    // preference is off; the player only closes when the queue is exhausted.
                    val shouldAdvance = autoPlayNextEpisodeEnabled || queueManager.hasNext()
                    continueWatching.enabled = org.jellyfin.mobile.nflix.playback.PlaybackPrefs.alwaysAsk
                    if (shouldAdvance && queueManager.hasNext() && continueWatching.advance()) {
                        // "Êtes-vous toujours là ?" after 3 chained episodes: pause and ask.
                        playerOrNull?.playWhenReady = false
                        askContinueWatching.value = true
                    } else if (shouldAdvance && queueManager.hasNext()) {
                        if (checkNextPlaybackAllowed()) queueManager.next()
                    } else {
                        releasePlayer()
                    }
                }
            }
        }
    }

    override fun onPositionDiscontinuity(oldPosition: Player.PositionInfo, newPosition: Player.PositionInfo, reason: Int) {
        super.onPositionDiscontinuity(oldPosition, newPosition, reason)
        playerOrNull?.setWatchedChapterMarkings()
        playerOrNull?.updateSkipMediaSegmentButton()
    }

    override fun onPlayerError(error: PlaybackException) {
        if (error.cause is MediaCodecDecoderException && !fallbackPreferExtensionRenderers) {
            Timber.e(error.cause, "Decoder failed, attempting to restart playback with decoder extensions preferred")
            playerOrNull?.run {
                removeListener(this@PlayerViewModel)
                release()
            }
            fallbackPreferExtensionRenderers = true
            setupPlayer()
            queueManager.tryRestartPlayback()
        } else if (FailoverLoadErrorPolicy.isNetworkPlaybackError(error) && recoverSilently()) {
            Timber.w(error, "Network playback error, re-preparing at the same position (server failover?)")
        } else {
            Timber.w(error, "Playback error, attempting fallback")
            val startPosition = (playerOrNull?.currentPosition ?: 0L).milliseconds
            fallbackRetryJob?.cancel()
            fallbackRetryJob = viewModelScope.launch {
                val retried = queueManager.restartPlaybackWithFallback(startPosition)
                if (!retried) {
                    _error.postValue(error.localizedMessage.orEmpty())
                }
            }
        }
    }

    /** Re-prepares the same media at the same position; false once the 90 s window is over. */
    private fun recoverSilently(): Boolean {
        val now = android.os.SystemClock.elapsedRealtime()
        val since = networkErrorSinceMs ?: now.also { networkErrorSinceMs = it }
        if (now - since >= FailoverLoadErrorPolicy.SILENT_RECOVERY_WINDOW_MS) return false
        networkRecoveryCount++
        networkRecoveryJob?.cancel()
        networkRecoveryJob = viewModelScope.launch {
            kotlinx.coroutines.delay(if (networkRecoveryCount == 1) 2_000L else 4_000L)
            val player = playerOrNull as? androidx.media3.exoplayer.ExoPlayer ?: return@launch
            player.seekTo(player.currentPosition.coerceAtLeast(0))
            player.prepare()
        }
        return true
    }

    fun cancelFallbackRetry() {
        fallbackRetryJob?.cancel()
        fallbackRetryJob = null
    }

    override fun onCleared() {
        reportPlaybackStop()
        ProcessLifecycleOwner.get().lifecycle.removeObserver(lifecycleObserver)
        releasePlayer()
    }

    fun setPlayerMenuHelper(menuHelper: PlayerMenuHelper) {
        playerMenuHelper = menuHelper
    }
    private companion object {
        const val SKIP_POLL_MS = 400L
        const val SKIP_MARGIN_MS = 800L
    }
}
