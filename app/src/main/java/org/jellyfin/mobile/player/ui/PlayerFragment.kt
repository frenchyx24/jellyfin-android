package org.jellyfin.mobile.player.ui

import android.app.Activity
import android.app.PictureInPictureParams
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ActivityInfo
import android.content.res.Configuration
import android.graphics.Rect
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.LayoutInflater
import android.view.OrientationEventListener
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE
import android.widget.ImageButton
import androidx.annotation.RequiresApi
import androidx.appcompat.widget.Toolbar
import androidx.core.view.ViewCompat
import androidx.core.content.ContextCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.isVisible
import androidx.core.view.setPadding
import androidx.core.view.updatePadding
import androidx.fragment.app.Fragment
import androidx.fragment.app.viewModels
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.animation.core.animateFloat
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.unit.dp
import androidx.lifecycle.lifecycleScope
import androidx.media3.common.Player
import androidx.media3.ui.PlayerView
import coil3.ImageLoader
import coil3.request.ImageRequest
import coil3.request.allowHardware
import coil3.toBitmap
import io.github.peerless2012.ass.media.AssHandler
import io.github.peerless2012.ass.media.widget.AssSubtitleView
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import org.jellyfin.mobile.R
import org.jellyfin.mobile.app.AppPreferences
import org.jellyfin.mobile.databinding.ExoPlayerControlViewBinding
import org.jellyfin.mobile.databinding.FragmentPlayerBinding
import org.jellyfin.mobile.player.PlayerException
import org.jellyfin.mobile.player.SeriesCelebration
import org.jellyfin.mobile.player.PlayerViewModel
import org.jellyfin.mobile.player.interaction.PlayOptions
import org.jellyfin.mobile.player.interaction.PlayerWebPreferences
import org.jellyfin.mobile.player.ui.playermenuhelper.PlayerMenuHelper
import org.jellyfin.mobile.utils.AndroidVersion
import org.jellyfin.mobile.utils.BackPressInterceptor
import org.jellyfin.mobile.utils.Constants
import org.jellyfin.mobile.utils.Constants.DEFAULT_CONTROLS_TIMEOUT_MS
import org.jellyfin.mobile.utils.Constants.PIP_MAX_RATIONAL
import org.jellyfin.mobile.utils.Constants.PIP_MIN_RATIONAL
import org.jellyfin.mobile.utils.SmartOrientationListener
import org.jellyfin.mobile.utils.brightness
import org.jellyfin.mobile.utils.extensions.aspectRational
import org.jellyfin.mobile.utils.extensions.getParcelableCompat
import org.jellyfin.mobile.utils.extensions.isLandscape
import org.jellyfin.mobile.utils.extensions.keepScreenOn
import org.jellyfin.mobile.utils.toast
import org.jellyfin.sdk.api.client.ApiClient
import org.jellyfin.sdk.api.client.extensions.imageApi
import org.jellyfin.sdk.model.api.ImageType
import org.jellyfin.sdk.model.api.MediaSegmentDto
import org.jellyfin.sdk.model.api.MediaStream
import org.koin.android.ext.android.inject
import kotlin.math.max
import androidx.media3.ui.R as Media3R

@Suppress("TooManyFunctions")
class PlayerFragment : Fragment(), BackPressInterceptor {
    private val appPreferences: AppPreferences by inject()
    private val assHandler: AssHandler by inject()
    private val imageLoader: ImageLoader by inject()
    private val apiClient: ApiClient by inject()
    private val viewModel: PlayerViewModel by viewModels()
    private var _playerBinding: FragmentPlayerBinding? = null
    private val playerBinding: FragmentPlayerBinding get() = _playerBinding!!
    private val playerView: PlayerView get() = playerBinding.playerView
    private val playerOverlay: View get() = playerBinding.playerOverlay
    private val pauseScreen: View get() = playerBinding.pauseScreen
    private val loadingIndicator: View get() = playerBinding.loadingIndicator
    private var _playerControlsBinding: ExoPlayerControlViewBinding? = null
    private val playerControlsBinding: ExoPlayerControlViewBinding get() = _playerControlsBinding!!
    private val playerControlsView: View get() = playerControlsBinding.root
    private val toolbar: Toolbar get() = playerControlsBinding.toolbar
    private val fullscreenSwitcher: ImageButton get() = playerControlsBinding.fullscreenSwitcher
    private var playerMenus: PlayerMenus? = null
    private val nflixUi = NflixPlayerUiState()
    private val qualityOptionsProvider: org.jellyfin.mobile.player.qualityoptions.QualityOptionsProvider by inject()

    override fun onInterceptBackPressed(): Boolean {
        if (!::playerLockScreenHelper.isInitialized || !playerLockScreenHelper.isLocked()) return false
        requireContext().toast("Appuyez longuement sur le cadenas pour déverrouiller")
        return true
    }
    private var pauseArtworkJob: Job? = null
    private var faceDownSince = 0L
    private var sensorManager: SensorManager? = null
    private var faceDownSensor: Sensor? = null
    private var audioNoisyReceiverRegistered = false
    private var listenerPlayer: Player? = null
    private val audioNoisyReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            if (intent.action == android.media.AudioManager.ACTION_AUDIO_BECOMING_NOISY) {
                viewModel.playerOrNull?.takeIf { it.isPlaying }?.pause()
            }
        }
    }
    private val faceDownListener = object : SensorEventListener {
        override fun onSensorChanged(event: SensorEvent) {
            if (viewModel.playerOrNull?.isPlaying != true || !org.jellyfin.mobile.nflix.playback.PlaybackPrefs.pauseFaceDown) {
                faceDownSince = 0L
                return
            }
            if (org.jellyfin.mobile.nflix.playback.PlaybackLogic.isFaceDown(event.values[0], event.values[1], event.values[2])) {
                val now = android.os.SystemClock.elapsedRealtime()
                if (faceDownSince == 0L) faceDownSince = now
                if (now - faceDownSince >= 1_000L) {
                    viewModel.playerOrNull?.pause()
                    faceDownSince = 0L
                }
            } else {
                faceDownSince = 0L
            }
        }

        override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
    }

    private lateinit var playerFullscreenHelper: PlayerFullscreenHelper
    lateinit var playerLockScreenHelper: PlayerLockScreenHelper
    lateinit var playerGestureHelper: PlayerGestureHelper

    private val currentVideoStream: MediaStream?
        get() = viewModel.mediaSourceOrNull?.selectedVideoStream

    /**
     * Listener that watches the current device orientation.
     * It makes sure that the orientation sensor can still be used (if enabled)
     * after toggling the orientation through the fullscreen button.
     *
     * If the requestedOrientation was reset directly after setting it in the fullscreenSwitcher click handler,
     * the orientation would get reverted before the user had any chance to rotate the device to the desired position.
     */
    private val orientationListener: OrientationEventListener by lazy { SmartOrientationListener(requireActivity()) }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val window = requireActivity().window
        playerFullscreenHelper = PlayerFullscreenHelper(window)

        // Observe ViewModel
        viewModel.player.observe(this) { player ->
            listenerPlayer?.removeListener(pauseStateListener)
            playerView.player = player
            if (player is org.jellyfin.mobile.player.vlc.VlcPlayer) attachVlcLayout(player)
            player?.addListener(pauseStateListener)
            listenerPlayer = player
            updateAudioNoisyReceiver()
            updatePauseScreen()
            // Automatically close fragment, unless we're in PiP mode
            if (player == null && !(AndroidVersion.isAtLeastN && requireActivity().isInPictureInPictureMode)) {
                parentFragmentManager.popBackStack()
            }
        }
        viewModel.playerState.observe(this) { playerState ->
            val isPlaying = viewModel.playerOrNull?.isPlaying == true
            requireActivity().window.keepScreenOn = isPlaying
            loadingIndicator.isVisible = playerState == Player.STATE_BUFFERING
            nflixUi.buffering = playerState == Player.STATE_BUFFERING
            updatePauseScreen()
        }
        viewModel.decoderType.observe(this) { type ->
            nflixUi.decoder = type
            playerMenus?.updatedSelectedDecoder(type)
        }
        viewModel.error.observe(this) { message ->
            val safeMessage = message.ifEmpty { requireContext().getString(R.string.player_error_unspecific_exception) }
            requireContext().toast(safeMessage)
        }
        viewModel.queueManager.currentMediaSource.observe(this) { mediaSource ->
            if (mediaSource.selectedVideoStream?.isLandscape == false) {
                // For portrait videos, immediately enable fullscreen
                playerFullscreenHelper.enableFullscreen()
            } else if (appPreferences.exoPlayerStartLandscapeVideoInLandscape) {
                // Auto-switch to landscape for landscape videos if enabled
                requireActivity().requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
            }

            // Update title and player menus
            toolbar.title = mediaSource.getName(requireContext())
            bindPauseArtwork(mediaSource)
            bindPauseMetadata(mediaSource)
            playerMenus?.onQueueItemChanged(mediaSource, viewModel.queueManager.hasNext())
            nflixUi.source = mediaSource
            nflixUi.audioDelayMs = org.jellyfin.mobile.nflix.playback.PlaybackPrefs.audioDelay(mediaSource.itemId.toString())
            nflixUi.subtitleDelayMs = org.jellyfin.mobile.nflix.playback.PlaybackPrefs.subtitleDelay(mediaSource.itemId.toString())
            applySyncDelays()
            nflixUi.hasNext = viewModel.queueManager.hasNext()
            if (mediaSource != null) viewModel.applyRememberedTracks()
            nflixUi.revision++
        }

        // Handle fragment arguments, extract playback options and start playback
        lifecycleScope.launch {
            val context = requireContext()
            val playOptions = requireArguments().getParcelableCompat<PlayOptions>(Constants.EXTRA_MEDIA_PLAY_OPTIONS)
            val preferences = requireArguments().getParcelableCompat<PlayerWebPreferences>(Constants.EXTRA_WEB_PREFERENCES)
            if (playOptions == null) {
                context.toast(R.string.player_error_invalid_play_options)
                return@launch
            }
            when (viewModel.queueManager.initializePlaybackQueue(playOptions, preferences)) {
                is PlayerException.InvalidPlayOptions -> context.toast(R.string.player_error_invalid_play_options)
                is PlayerException.NetworkFailure -> context.toast(R.string.player_error_network_failure)
                is PlayerException.UnsupportedContent -> context.toast(R.string.player_error_unsupported_content)
                null -> Unit // success
            }
        }
    }

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        _playerBinding = FragmentPlayerBinding.inflate(layoutInflater)
        _playerControlsBinding = ExoPlayerControlViewBinding.bind(playerBinding.root.findViewById(R.id.player_controls))
        return playerBinding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        // Insets handling
        ViewCompat.setOnApplyWindowInsetsListener(playerBinding.root) { _, insets ->
            playerFullscreenHelper.onWindowInsetsChanged(insets)

            val systemInsets = when {
                AndroidVersion.isAtLeastR -> insets.getInsetsIgnoringVisibility(WindowInsetsCompat.Type.systemBars())
                else -> insets.getInsets(WindowInsetsCompat.Type.systemBars())
            }
            if (playerFullscreenHelper.isFullscreen) {
                playerView.setPadding(0)
                playerControlsView.updatePadding(
                    left = max(insets.displayCutout?.safeInsetLeft ?: 0, systemInsets.left),
                    top = max(insets.displayCutout?.safeInsetTop ?: 0, systemInsets.top),
                    right = max(insets.displayCutout?.safeInsetRight ?: 0, systemInsets.right),
                    bottom = max(insets.displayCutout?.safeInsetBottom ?: 0, systemInsets.bottom),
                )
            } else {
                playerView.updatePadding(
                    left = systemInsets.left,
                    top = systemInsets.top,
                    right = systemInsets.right,
                    bottom = systemInsets.bottom,
                )
                playerControlsView.setPadding(0) // Padding is handled by PlayerView
            }
            playerOverlay.updatePadding(
                left = systemInsets.left,
                top = systemInsets.top,
                right = systemInsets.right,
                bottom = systemInsets.bottom,
            )

            // Update fullscreen switcher icon
            val fullscreenDrawable = when {
                playerFullscreenHelper.isFullscreen -> R.drawable.ic_fullscreen_exit_white_32dp
                else -> R.drawable.ic_fullscreen_enter_white_32dp
            }
            fullscreenSwitcher.setImageResource(fullscreenDrawable)

            insets
        }

        // Handle toolbar back button
        toolbar.setNavigationOnClickListener { parentFragmentManager.popBackStack() }

        // Create playback menus
        playerMenus = PlayerMenus(this, playerBinding, playerControlsBinding)

        // Set controller timeout
        suppressControllerAutoHide(false)

        // Disable controller animations
        playerView.setControllerAnimationEnabled(false)

        if (appPreferences.exoPlayerDirectPlayAss) {
            playerView.subtitleView?.apply {
                addView(AssSubtitleView(this.context, assHandler))
            }
        }

        playerLockScreenHelper = PlayerLockScreenHelper(this, playerBinding, orientationListener)
        playerGestureHelper = PlayerGestureHelper(this, playerBinding, playerLockScreenHelper)

        // Handle fullscreen switcher
        fullscreenSwitcher.setOnClickListener {
            toggleFullscreen()
        }
        playerBinding.pauseResumeButton.setOnClickListener {
            viewModel.playerOrNull?.play()
        }

        setupNflixInterface()
    }

    private fun setupNflixInterface() {
        playerView.setControllerVisibilityListener(
            PlayerView.ControllerVisibilityListener { visibility -> nflixUi.controlsVisible = visibility == View.VISIBLE },
        )
        val thumbnails = TrickplayThumbnails(requireContext(), apiClient, imageLoader)
        playerBinding.nflixPlayerUi.apply {
            setViewCompositionStrategy(androidx.compose.ui.platform.ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
            setContent {
                NflixPlayerUi(nflixUi, nflixActions, thumbnails, playerLockScreenHelper.isLocked())
                val ask by viewModel.askContinueWatching.collectAsState()
                val celebration by viewModel.seriesCelebration.collectAsState()
                if (ask) {
                    androidx.compose.material3.AlertDialog(
                        onDismissRequest = { viewModel.stopContinueWatching() },
                        title = { androidx.compose.material3.Text("Êtes-vous toujours là ?") },
                        text = { androidx.compose.material3.Text("3 épisodes se sont enchaînés tout seuls. La lecture reprend au prochain épisode, ou s'arrête ici.") },
                        confirmButton = { androidx.compose.material3.TextButton(onClick = { viewModel.confirmContinueWatching() }) { androidx.compose.material3.Text("Continuer") } },
                        dismissButton = { androidx.compose.material3.TextButton(onClick = { viewModel.stopContinueWatching() }) { androidx.compose.material3.Text("Arrêter") } },
                    )
                }
                celebration?.let { summary ->
                    SeriesFinishedScreen(
                        summary = summary,
                        onShare = { shareSeries(summary) },
                        onClose = { viewModel.closeSeriesCelebration() },
                    )
                }
            }
        }
    }

    private val nflixActions = object : NflixPlayerActions {
        override fun player(): Player? = viewModel.playerOrNull
        override fun back() { parentFragmentManager.popBackStack() }
        override fun keepAlive() { if (playerView.useController) playerView.showController() }
        override fun holdControls(hold: Boolean) {
            suppressControllerAutoHide(hold)
            if (!hold) keepAlive()
        }
        override fun showControls() { if (playerView.useController) playerView.showController() }
        override fun rewind() = onRewind()
        override fun forward() = onFastForward()
        override fun seekTo(positionMs: Long) { viewModel.playerOrNull?.seekTo(positionMs) }
        override fun next() = onSkipToNext()
        override fun previous() = onSkipToPrevious()
        override fun lock() {
            playerView.hideController()
            playerLockScreenHelper.lockScreen()
        }
        override fun rotate() = toggleFullscreen()
        override fun pip() = onUserLeaveHint()
        override fun setResizeMode(mode: Int) {
            playerView.resizeMode = mode
            nflixUi.resizeMode = mode
        }
        override fun selectAudio(index: Int) {
            onAudioTrackSelected(index) { nflixUi.revision++; viewModel.rememberCurrentTracks(viewModel.mediaSourceOrNull?.selectedAudioStream?.language, null) }
        }
        override fun selectSubtitle(index: Int) {
            onSubtitleSelected(index) { nflixUi.revision++; viewModel.rememberCurrentTracks(null, viewModel.mediaSourceOrNull?.selectedSubtitleStream?.language) }
        }
        override fun setSpeed(speed: Float) {
            if (onSpeedSelected(speed)) nflixUi.speed = speed
        }
        override fun setBitrate(bitrate: Int?) {
            onBitrateChanged(bitrate) { nflixUi.revision++ }
        }
        override fun setDecoder(type: DecoderType) = onDecoderSelected(type)
        override fun setPauseFaceDown(enabled: Boolean) {
            org.jellyfin.mobile.nflix.playback.PlaybackPrefs.pauseFaceDown = enabled
            nflixUi.pauseFaceDown = enabled
            updateFaceDownSensor()
        }
        override fun supportsVlcDelay(): Boolean = viewModel.playerOrNull is org.jellyfin.mobile.player.vlc.VlcPlayer
        override fun setAudioDelay(delayMs: Int) {
            nflixUi.audioDelayMs = org.jellyfin.mobile.nflix.playback.PlaybackLogic.clampDelay(delayMs)
            viewModel.mediaSourceOrNull?.let { org.jellyfin.mobile.nflix.playback.PlaybackPrefs.setAudioDelay(it.itemId.toString(), nflixUi.audioDelayMs) }
            applySyncDelays()
        }
        override fun setSubtitleDelay(delayMs: Int) {
            nflixUi.subtitleDelayMs = org.jellyfin.mobile.nflix.playback.PlaybackLogic.clampDelay(delayMs)
            viewModel.mediaSourceOrNull?.let { org.jellyfin.mobile.nflix.playback.PlaybackPrefs.setSubtitleDelay(it.itemId.toString(), nflixUi.subtitleDelayMs) }
            applySyncDelays()
        }
        override fun chapterImageUrl(source: org.jellyfin.mobile.player.source.JellyfinMediaSource, index: Int): String? {
            val chapter = source.item?.chapters?.getOrNull(index) ?: return null
            val tag = chapter.imageTag ?: return null
            return apiClient.imageApi.getItemImageUrl(
                itemId = source.itemId,
                imageType = ImageType.CHAPTER,
                imageIndex = index,
                tag = tag,
                maxWidth = 480,
            )
        }
        override fun toggleEngine() {
            org.jellyfin.mobile.nflix.playback.PlaybackPrefs.vlcEngine = !org.jellyfin.mobile.nflix.playback.PlaybackPrefs.vlcEngine
            requireContext().toast("Lecteur modifié pour la prochaine lecture.")
        }
        override fun qualityOptions(): List<org.jellyfin.mobile.player.qualityoptions.QualityOption> {
            val video = viewModel.mediaSourceOrNull?.selectedVideoStream
            val width = video?.width ?: return emptyList()
            val height = video.height ?: return emptyList()
            return qualityOptionsProvider.getApplicableQualityOptions(width, height)
        }
        override fun imageUrl(source: org.jellyfin.mobile.player.source.JellyfinMediaSource, kind: ArtKind): String? {
            val item = source.item ?: return null
            return when (kind) {
                ArtKind.Poster -> {
                    val seriesId = item.seriesId
                    val seriesTag = item.seriesPrimaryImageTag
                    if (seriesId != null && seriesTag != null) {
                        apiClient.imageApi.getItemImageUrl(itemId = seriesId, imageType = ImageType.PRIMARY, tag = seriesTag, maxHeight = 900)
                    } else {
                        item.imageTags?.get(ImageType.PRIMARY)?.let { apiClient.imageApi.getItemImageUrl(itemId = source.itemId, imageType = ImageType.PRIMARY, tag = it, maxHeight = 900) }
                    }
                }
                ArtKind.Logo -> when {
                    item.imageTags?.get(ImageType.LOGO) != null ->
                        apiClient.imageApi.getItemImageUrl(itemId = source.itemId, imageType = ImageType.LOGO, tag = item.imageTags?.get(ImageType.LOGO), maxWidth = 800)
                    item.parentLogoItemId != null && item.parentLogoImageTag != null ->
                        apiClient.imageApi.getItemImageUrl(itemId = item.parentLogoItemId!!, imageType = ImageType.LOGO, tag = item.parentLogoImageTag, maxWidth = 800)
                    else -> null
                }
                ArtKind.Backdrop -> item.backdropImageTags?.firstOrNull()?.let {
                    apiClient.imageApi.getItemImageUrl(itemId = source.itemId, imageType = ImageType.BACKDROP, tag = it, maxWidth = 1920)
                }
            }
        }
        override fun reactParty(emoji: String) = viewModel.reactToParty(emoji)
    }

    private fun applySyncDelays() {
        val vlc = viewModel.playerOrNull as? org.jellyfin.mobile.player.vlc.VlcPlayer ?: return
        vlc.setAudioDelayMs(nflixUi.audioDelayMs)
        vlc.setSubtitleDelayMs(nflixUi.subtitleDelayMs)
    }

    private val pauseStateListener = object : Player.Listener {
        override fun onIsPlayingChanged(isPlaying: Boolean) {
            if (isPlaying) applySyncDelays()
            updateAudioNoisyReceiver()
            updatePauseScreen()
            updateFaceDownSensor()
        }
        override fun onPlaybackStateChanged(playbackState: Int) {
            if (playbackState == Player.STATE_READY) applySyncDelays()
            updateAudioNoisyReceiver()
            updatePauseScreen()
            updateFaceDownSensor()
        }
    }

    private fun updateAudioNoisyReceiver() {
        val player = viewModel.playerOrNull
        val shouldRegister = player is org.jellyfin.mobile.player.vlc.VlcPlayer &&
            player.playbackState != Player.STATE_IDLE && player.playbackState != Player.STATE_ENDED
        if (shouldRegister && !audioNoisyReceiverRegistered && isAdded) {
            ContextCompat.registerReceiver(
                requireContext(),
                audioNoisyReceiver,
                IntentFilter(android.media.AudioManager.ACTION_AUDIO_BECOMING_NOISY),
                ContextCompat.RECEIVER_NOT_EXPORTED,
            )
            audioNoisyReceiverRegistered = true
        } else if (!shouldRegister && audioNoisyReceiverRegistered) {
            runCatching { requireContext().unregisterReceiver(audioNoisyReceiver) }
            audioNoisyReceiverRegistered = false
        }
    }

    private fun updatePauseScreen() {
        if (_playerBinding == null) return
        val player = viewModel.playerOrNull
        // The Compose interface draws the pause screen now.
        pauseScreen.isVisible = false
        if (pauseScreen.isVisible) {
            val position = android.text.format.DateUtils.formatElapsedTime((player?.currentPosition ?: 0L).coerceAtLeast(0L) / 1_000L)
            val item = viewModel.mediaSourceOrNull?.item
            val metadata = listOfNotNull(item?.productionYear?.toString(), item?.officialRating).joinToString(" · ")
            playerBinding.pauseSubtitle.text = listOf(metadata.takeIf { it.isNotBlank() }, "Reprise à $position")
                .filterNotNull()
                .joinToString("  ·  ")
        }
    }

    private fun bindPauseMetadata(mediaSource: org.jellyfin.mobile.player.source.JellyfinMediaSource) {
        playerBinding.pauseTitle.text = mediaSource.getName(requireContext())
        val item = mediaSource.item
        playerBinding.pauseSubtitle.text = listOfNotNull(item?.productionYear?.toString(), item?.officialRating)
            .joinToString("  ·  ")
    }

    private fun bindPauseArtwork(mediaSource: org.jellyfin.mobile.player.source.JellyfinMediaSource) {
        pauseArtworkJob?.cancel()
        playerBinding.pauseArtwork.setImageDrawable(null)
        val tag = mediaSource.item?.imageTags?.get(ImageType.PRIMARY) ?: return
        val height = resources.getDimensionPixelSize(R.dimen.media_notification_height)
        val imageUrl = apiClient.imageApi.getItemImageUrl(
            itemId = mediaSource.itemId,
            imageType = ImageType.PRIMARY,
            fillHeight = height,
            tag = tag,
        )
        pauseArtworkJob = viewLifecycleOwner.lifecycleScope.launch {
            val bitmap = imageLoader.execute(
                ImageRequest.Builder(requireContext()).data(imageUrl).allowHardware(false).build(),
            ).image?.toBitmap()
            if (isAdded && _playerBinding != null && viewModel.mediaSourceOrNull?.itemId == mediaSource.itemId) {
                playerBinding.pauseArtwork.setImageBitmap(bitmap)
            }
        }
    }

    override fun onStart() {
        super.onStart()
        orientationListener.enable()
        updateAudioNoisyReceiver()
    }

    override fun onResume() {
        super.onResume()
        sensorManager = requireContext().getSystemService(Context.SENSOR_SERVICE) as SensorManager
        faceDownSensor = sensorManager?.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
        updateFaceDownSensor()

        // When returning from another app, fullscreen mode for landscape orientation has to be set again
        if (isLandscape()) {
            playerFullscreenHelper.enableFullscreen()
        }

        // If playback ended during picture in picture we'll return to the main app when PiP is closed
        if (viewModel.playerOrNull == null) {
            parentFragmentManager.popBackStack()
        }
    }

    private fun updateFaceDownSensor() {
        sensorManager?.unregisterListener(faceDownListener)
        faceDownSince = 0L
        if (lifecycle.currentState.isAtLeast(androidx.lifecycle.Lifecycle.State.RESUMED) &&
            org.jellyfin.mobile.nflix.playback.PlaybackPrefs.pauseFaceDown &&
            viewModel.playerOrNull?.isPlaying == true
        ) {
            faceDownSensor?.let { sensorManager?.registerListener(faceDownListener, it, SensorManager.SENSOR_DELAY_NORMAL) }
        }
    }

    override fun onPause() {
        sensorManager?.unregisterListener(faceDownListener)
        faceDownSince = 0L
        super.onPause()
    }

    /**
     * Handle current orientation and update fullscreen state and switcher icon
     */
    private fun updateFullscreenState(configuration: Configuration) {
        // Do not handle any orientation changes while being in Picture-in-Picture mode
        if (AndroidVersion.isAtLeastN && activity?.isInPictureInPictureMode == true) {
            return
        }

        when {
            isLandscape(configuration) -> {
                // Landscape orientation is always fullscreen
                playerFullscreenHelper.enableFullscreen()
            }
            currentVideoStream?.isLandscape != false -> {
                // Disable fullscreen for landscape video in portrait orientation
                playerFullscreenHelper.disableFullscreen()
            }
        }
    }

    /**
     * Toggle fullscreen.
     *
     * If playing a portrait video, this just hides the status and navigation bars.
     * For landscape videos, additionally the screen gets rotated.
     */
    internal fun toggleFullscreen() {
        val videoTrack = currentVideoStream
        if (videoTrack == null || videoTrack.isLandscape) {
            val current = resources.configuration.orientation
            requireActivity().requestedOrientation = when (current) {
                Configuration.ORIENTATION_PORTRAIT -> ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
                else -> ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
            }
            // No need to call playerFullscreenHelper in this case,
            // since the configuration change triggers updateFullscreenState,
            // which does it for us.
        } else {
            playerFullscreenHelper.toggleFullscreen()
        }
    }

    /**
     * If true, the player controls will show indefinitely
     */
    fun suppressControllerAutoHide(suppress: Boolean) {
        playerView.controllerShowTimeoutMs = if (suppress) -1 else DEFAULT_CONTROLS_TIMEOUT_MS
    }

    fun isLandscape(configuration: Configuration = resources.configuration) =
        configuration.orientation == Configuration.ORIENTATION_LANDSCAPE

    fun onRewind() = viewModel.rewind()

    fun onFastForward() = viewModel.fastForward()

    fun onSeekByOffset(offsetMs: Long) = viewModel.seekByOffset(offsetMs)

    fun onPreviousChapter() = viewModel.previousChapter()

    fun onNextChapter() = viewModel.nextChapter()

    /**
     * @param callback called if track selection was successful and UI needs to be updated
     */
    fun onAudioTrackSelected(index: Int, callback: TrackSelectionCallback): Job = lifecycleScope.launch {
        if (viewModel.trackSelectionHelper.selectAudioTrack(index)) {
            callback.onTrackSelected(true)
        }
    }

    /**
     * @param callback called if track selection was successful and UI needs to be updated
     */
    fun onSubtitleSelected(index: Int, callback: TrackSelectionCallback): Job = lifecycleScope.launch {
        if (viewModel.trackSelectionHelper.selectSubtitleTrack(index)) {
            callback.onTrackSelected(true)
        }
    }

    /**
     * Toggle subtitles, selecting the first by [MediaStream.index] if there are multiple.
     *
     * @return true if subtitles are enabled now, false if not
     */
    fun toggleSubtitles(callback: TrackSelectionCallback) = lifecycleScope.launch {
        callback.onTrackSelected(viewModel.trackSelectionHelper.toggleSubtitles())
    }

    fun onBitrateChanged(bitrate: Int?, callback: TrackSelectionCallback) = lifecycleScope.launch {
        callback.onTrackSelected(viewModel.changeBitrate(bitrate))
    }

    /**
     * @return true if the playback speed was changed
     */
    fun onSpeedSelected(speed: Float): Boolean {
        return viewModel.setPlaybackSpeed(speed)
    }

    fun onPressSpeedUp(isPressing: Boolean): Boolean {
        return viewModel.setPressSpeedUp(isPressing, Constants.HOLD_SPEEDUP_MULTIPLIER)
    }

    fun onDecoderSelected(type: DecoderType) {
        viewModel.updateDecoderType(type)
    }

    fun onSkipToPrevious() {
        viewModel.skipToPrevious()
    }

    fun onSkipToNext() {
        viewModel.skipToNext()
    }

    fun onSkipMediaSegment(mediaSegmentDto: MediaSegmentDto?) {
        viewModel.skipMediaSegment(mediaSegmentDto)
    }

    fun onNextEpisode() {
        viewModel.playNextEpisode()
    }

    fun onPopupDismissed() {
        if (!AndroidVersion.isAtLeastR) {
            updateFullscreenState(resources.configuration)
        }
    }

    fun onUserLeaveHint() {
        if (AndroidVersion.isAtLeastN && viewModel.playerOrNull != null) {
            requireActivity().enterPictureInPicture()
        }
    }

    @Suppress("NestedBlockDepth")
    @RequiresApi(Build.VERSION_CODES.N)
    private fun Activity.enterPictureInPicture() {
        if (AndroidVersion.isAtLeastO) {
            val params = PictureInPictureParams.Builder().apply {
                val aspectRational = currentVideoStream?.aspectRational?.let { aspectRational ->
                    when {
                        aspectRational < PIP_MIN_RATIONAL -> PIP_MIN_RATIONAL
                        aspectRational > PIP_MAX_RATIONAL -> PIP_MAX_RATIONAL
                        else -> aspectRational
                    }
                }
                setAspectRatio(aspectRational)
                val contentFrame: View = playerView.findViewById(Media3R.id.exo_content_frame)
                val contentRect = with(contentFrame) {
                    val (x, y) = intArrayOf(0, 0).also(::getLocationInWindow)
                    Rect(x, y, x + width, y + height)
                }
                setSourceRectHint(contentRect)
            }.build()
            enterPictureInPictureMode(params)
        } else {
            @Suppress("DEPRECATION")
            enterPictureInPictureMode()
        }
    }

    override fun onPictureInPictureModeChanged(isInPictureInPictureMode: Boolean) {
        playerView.useController = !isInPictureInPictureMode && !playerLockScreenHelper.isLocked()
        _playerBinding?.nflixPlayerUi?.isVisible = !isInPictureInPictureMode
        if (isInPictureInPictureMode) {
            playerMenus?.dismissPlaybackInfo()
            playerLockScreenHelper.hideUnlockButton()
        }
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        Handler(Looper.getMainLooper()).post {
            if (!isAdded) return@post

            updateFullscreenState(newConfig)
            playerGestureHelper.handleConfiguration(newConfig)
        }
    }

    override fun onStop() {
        super.onStop()
        orientationListener.disable()
    }

    override fun onDestroyView() {
        pauseArtworkJob?.cancel()
        super.onDestroyView()
        // Detach player from PlayerView
        playerView.player = null

        // Set binding references to null
        _playerBinding = null
        _playerControlsBinding = null
        playerMenus = null
    }

    override fun onDestroy() {
        if (audioNoisyReceiverRegistered) {
            runCatching { requireContext().unregisterReceiver(audioNoisyReceiver) }
            audioNoisyReceiverRegistered = false
        }
        listenerPlayer?.removeListener(pauseStateListener)
        super.onDestroy()
        with(requireActivity()) {
            // Reset screen orientation
            requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
            playerFullscreenHelper.disableFullscreen()
            // Reset screen brightness
            window.brightness = BRIGHTNESS_OVERRIDE_NONE
        }
    }

    fun setPlayerMenuHelper(menuHelper: PlayerMenuHelper) {
        viewModel.setPlayerMenuHelper(menuHelper)
    }

    /**
     * libVLC draws into its own layout (video + subtitles surfaces) placed in PlayerView's content
     * frame; PlayerView's own surface and black shutter are hidden so they cannot cover it.
     */
    private fun attachVlcLayout(player: org.jellyfin.mobile.player.vlc.VlcPlayer) {
        playerView.setShutterBackgroundColor(android.graphics.Color.TRANSPARENT)
        playerView.videoSurfaceView?.visibility = android.view.View.GONE
        val frame = playerView.findViewById<android.view.ViewGroup>(androidx.media3.ui.R.id.exo_content_frame) ?: return
        val existing = (0 until frame.childCount).map { frame.getChildAt(it) }
            .filterIsInstance<org.videolan.libvlc.util.VLCVideoLayout>().firstOrNull()
        val layout = existing ?: org.videolan.libvlc.util.VLCVideoLayout(requireContext()).also {
            frame.addView(it, 0, android.view.ViewGroup.LayoutParams(android.view.ViewGroup.LayoutParams.MATCH_PARENT, android.view.ViewGroup.LayoutParams.MATCH_PARENT))
        }
        player.attachLayout(layout)
    }

    /** One tap shows the controls when hidden, hides them when shown. */
    fun toggleControlsFromTap() {
        if (!playerView.useController) return
        if (nflixUi.controlsVisible) {
            playerView.hideController()
            nflixUi.controlsVisible = false
        } else {
            playerView.showController()
            nflixUi.controlsVisible = true
        }
    }

    private fun shareSeries(summary: SeriesCelebration) {
        val dates = if (summary.firstDate != null && summary.lastDate != null) {
            "\nPremière → dernière : ${summary.firstDate} → ${summary.lastDate}"
        } else ""
        val episodeLabel = if (summary.episodesWatched == 1) "1 épisode vu" else "${summary.episodesWatched} épisodes vus"
        val text = "Série terminée : ${summary.seriesTitle}\n$episodeLabel · %.1f h regardées%s"
            .format(summary.hoursWatched, dates)
        startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_TEXT, text)
        }, "Partager"))
    }
}

@androidx.compose.runtime.Composable
private fun SeriesFinishedScreen(summary: SeriesCelebration, onShare: () -> Unit, onClose: () -> Unit) {
    val transition = androidx.compose.animation.core.rememberInfiniteTransition(label = "series-confetti")
    val phase by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = androidx.compose.animation.core.infiniteRepeatable(
            animation = androidx.compose.animation.core.tween(2400, easing = androidx.compose.animation.core.LinearEasing),
        ),
        label = "confetti-phase",
    )
    androidx.compose.ui.window.Dialog(
        onDismissRequest = onClose,
        properties = androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false),
    ) {
        androidx.compose.foundation.layout.Box(
            androidx.compose.ui.Modifier.fillMaxSize().background(androidx.compose.ui.graphics.Color(0xFF09090D)),
            contentAlignment = androidx.compose.ui.Alignment.Center,
        ) {
            androidx.compose.foundation.Canvas(androidx.compose.ui.Modifier.fillMaxSize()) {
                val colors = listOf(
                    androidx.compose.ui.graphics.Color(0xFFE50914),
                    androidx.compose.ui.graphics.Color(0xFFFFC857),
                    androidx.compose.ui.graphics.Color(0xFF55D6BE),
                    androidx.compose.ui.graphics.Color(0xFF7AA2FF),
                    androidx.compose.ui.graphics.Color.White,
                )
                repeat(54) { index ->
                    val x = ((index * 47) % 101) / 100f * size.width
                    val baseY = ((index * 29) % 100) / 100f
                    val y = ((baseY + phase * (0.55f + index % 4 * 0.1f)) % 1f) * size.height
                    drawCircle(colors[index % colors.size], radius = 3f + index % 4, center = androidx.compose.ui.geometry.Offset(x, y))
                }
            }
            androidx.compose.material3.Surface(
                modifier = androidx.compose.ui.Modifier.fillMaxWidth(0.88f),
                shape = androidx.compose.foundation.shape.RoundedCornerShape(28.dp),
                color = androidx.compose.ui.graphics.Color(0xFF19191F),
            ) {
                androidx.compose.foundation.layout.Column(
                    modifier = androidx.compose.ui.Modifier.padding(horizontal = 24.dp, vertical = 32.dp),
                    horizontalAlignment = androidx.compose.ui.Alignment.CenterHorizontally,
                    verticalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(14.dp),
                ) {
                    androidx.compose.material3.Text("🎉", style = androidx.compose.material3.MaterialTheme.typography.displaySmall)
                    androidx.compose.material3.Text(
                        "Série terminée !",
                        style = androidx.compose.material3.MaterialTheme.typography.headlineMedium,
                        fontWeight = androidx.compose.ui.text.font.FontWeight.Black,
                        color = androidx.compose.ui.graphics.Color.White,
                    )
                    androidx.compose.material3.Text(
                        summary.seriesTitle,
                        style = androidx.compose.material3.MaterialTheme.typography.titleLarge,
                        color = androidx.compose.ui.graphics.Color(0xFFE50914),
                        textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                    )
                    androidx.compose.material3.Text(
                        "${if (summary.episodesWatched == 1) "1 épisode vu" else "${summary.episodesWatched} épisodes vus"} · %.1f heures regardées".format(summary.hoursWatched),
                        style = androidx.compose.material3.MaterialTheme.typography.bodyLarge,
                        color = androidx.compose.ui.graphics.Color.White,
                        textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                    )
                    if (summary.firstDate != null && summary.lastDate != null) {
                        androidx.compose.material3.Text(
                            "${summary.firstDate} → ${summary.lastDate}",
                            style = androidx.compose.material3.MaterialTheme.typography.bodyMedium,
                            color = androidx.compose.ui.graphics.Color.LightGray,
                        )
                    }
                    androidx.compose.foundation.layout.Row(horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(12.dp)) {
                        androidx.compose.material3.OutlinedButton(onClick = onShare) { androidx.compose.material3.Text("Partager") }
                        androidx.compose.material3.Button(onClick = onClose) { androidx.compose.material3.Text("Fermer") }
                    }
                }
            }
        }
    }
}
