package org.jellyfin.mobile.nflix.ui.screens

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.view.TextureView
import android.widget.FrameLayout
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.graphics.scale
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.ProcessLifecycleOwner
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.VideoSize
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.AspectRatioFrameLayout
import com.airbnb.lottie.compose.LottieAnimation
import com.airbnb.lottie.compose.LottieCompositionSpec
import com.airbnb.lottie.compose.LottieConstants
import com.airbnb.lottie.compose.animateLottieCompositionAsState
import com.airbnb.lottie.compose.rememberLottieComposition
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.jellyfin.mobile.nflix.data.Distributor
import org.jellyfin.mobile.nflix.data.PlatformClipStore
import org.jellyfin.mobile.nflix.data.PlatformStill
import org.jellyfin.mobile.nflix.ui.LocalDeps
import org.jellyfin.mobile.nflix.ui.Skeleton
import org.jellyfin.mobile.nflix.ui.rememberAmbientMotionAllowed
import timber.log.Timber
import java.io.File

/** A platform clip on disk and its still; either is null when it could not be obtained. */
private class PlatformMedia(val clip: File?, val still: ImageBitmap?)

private object PlatformClips {
    /** Stills already decoded, so a tile composed again shows its picture at once. */
    val memory = android.util.LruCache<String, PlatformMedia>(32)
    private val extraction = Mutex()
    @Volatile private var store: PlatformClipStore? = null

    private fun store(context: Context): PlatformClipStore = store ?: synchronized(this) {
        store ?: run {
            // Streaming cache of 5.10.25 and older.
            File(context.cacheDir, "logo-clips").deleteRecursively()
            PlatformClipStore(File(context.cacheDir, "platform-clips")).also { store = it }
        }
    }

    fun key(distributor: Distributor) = "${distributor.id}-${distributor.logoVersion}"

    suspend fun load(context: Context, distributor: Distributor, fetch: suspend () -> ByteArray): PlatformMedia = withContext(Dispatchers.IO) {
        try {
            val store = store(context)
            val clip = store.clip(distributor.id, distributor.logoVersion, fetch)
            val file = store.still(distributor.id, distributor.logoVersion)
            val still = extraction.withLock {
                BitmapFactory.decodeFile(file.path) ?: extract(clip, distributor.name)?.also { save(it, file) }
            }
            PlatformMedia(clip, still?.asImageBitmap()).also { if (still != null) memory.put(key(distributor), it) }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Timber.w(e, "Platform clip unavailable")
            PlatformMedia(null, null)
        }
    }

    private fun extract(clip: File, name: String): Bitmap? {
        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(clip.path)
            val duration = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
            PlatformStill.pick(
                PlatformStill.positions(name),
                frame = { retriever.getFrameAtTime((duration * it * 1000).toLong(), MediaMetadataRetriever.OPTION_CLOSEST) },
                litShare = { frame ->
                    val small = frame.scale(SAMPLE, SAMPLE)
                    val pixels = IntArray(SAMPLE * SAMPLE)
                    small.copy(Bitmap.Config.ARGB_8888, false).getPixels(pixels, 0, SAMPLE, 0, 0, SAMPLE, SAMPLE)
                    PlatformStill.litShare(pixels)
                },
            )?.let(::shrink)
        } catch (e: RuntimeException) {
            Timber.w(e, "No still for platform clip")
            null
        } finally {
            retriever.release()
        }
    }

    private fun shrink(frame: Bitmap): Bitmap =
        if (frame.width <= STILL_WIDTH) frame else frame.scale(STILL_WIDTH, frame.height * STILL_WIDTH / frame.width)

    private fun save(still: Bitmap, file: File) {
        val partial = File("${file.path}.part")
        partial.outputStream().use { still.compress(Bitmap.CompressFormat.JPEG, 90, it) }
        partial.renameTo(file)
    }

    private const val SAMPLE = 64
    private const val STILL_WIDTH = 640
}

/**
 * Video platform tile: a still taken from the clip, with the clip playing muted and looping over it
 * while the tile is on screen. The still stays alone when animations are off or a decoder fails.
 */
@Composable
internal fun PlatformVideo(distributor: Distributor, modifier: Modifier = Modifier) {
    val context = LocalContext.current.applicationContext
    val deps = LocalDeps.current
    val key = PlatformClips.key(distributor)
    val media by produceState(PlatformClips.memory.get(key), key) {
        value = value ?: PlatformClips.load(context, distributor) { deps.admin.logoClip(distributor) }
    }
    var onScreen by remember { mutableStateOf(false) }
    var failed by remember(key) { mutableStateOf(false) }
    val motion = rememberAmbientMotionAllowed()
    Box(
        modifier
            .onGloballyPositioned { val bounds = it.boundsInWindow(); onScreen = bounds.width > 0f && bounds.height > 0f }
            .semantics { contentDescription = distributor.name },
        contentAlignment = Alignment.Center,
    ) {
        val loaded = media
        val still = loaded?.still
        val clip = loaded?.clip
        when {
            loaded == null -> Skeleton(Modifier.fillMaxSize())
            still != null -> Image(still, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
            // Neither a still nor anything to play: a film icon says "video" better than a bare name.
            clip == null || failed || !motion -> Icon(
                Icons.Rounded.Movie, null, tint = if (distributor.lightPlate) Color(0xFF111111) else Color.White,
            )
        }
        if (clip != null && onScreen && motion && !failed) {
            // A row being flung past starts no player.
            val settled by produceState(false) {
                delay(CLIP_START_DELAY_MS)
                value = true
            }
            if (settled) key(clip.path) { LoopingVideo(clip, Modifier.fillMaxSize()) { failed = true } }
        }
    }
}

private const val CLIP_START_DELAY_MS = 600L

/**
 * Muted, looping clip. The player exists only while composed, and gives its decoder back while
 * the screen or the app is in the background.
 */
@androidx.annotation.OptIn(UnstableApi::class)
@Composable
private fun LoopingVideo(clip: File, modifier: Modifier, onError: () -> Unit) {
    val context = LocalContext.current
    @Suppress("DEPRECATION")
    val screen = androidx.compose.ui.platform.LocalLifecycleOwner.current.lifecycle
    val failure by rememberUpdatedState(onError)
    val player = remember {
        ExoPlayer.Builder(context, DefaultRenderersFactory(context).setEnableDecoderFallback(true))
            .build().apply {
                volume = 0f
                repeatMode = Player.REPEAT_MODE_ALL
                trackSelectionParameters = trackSelectionParameters.buildUpon().setTrackTypeDisabled(C.TRACK_TYPE_AUDIO, true).build()
                setMediaItem(MediaItem.fromUri(Uri.fromFile(clip)))
                addListener(object : Player.Listener {
                    override fun onPlayerError(error: PlaybackException) {
                        Timber.w(error, "Platform clip not playable")
                        failure()
                    }
                })
            }
    }
    // Driven by lifecycle events, not recomposition: Compose stops recomposing a stopped window.
    DisposableEffect(player, screen) {
        val process = ProcessLifecycleOwner.get().lifecycle
        fun update() {
            if (process.currentState.isAtLeast(Lifecycle.State.STARTED) && screen.currentState.isAtLeast(Lifecycle.State.STARTED)) {
                player.prepare()
                player.play()
            } else {
                player.stop()
            }
        }
        val observer = LifecycleEventObserver { _, _ -> update() }
        process.addObserver(observer)
        screen.addObserver(observer)
        update()
        onDispose {
            process.removeObserver(observer)
            screen.removeObserver(observer)
        }
    }
    DisposableEffect(player) { onDispose { player.release() } }
    AndroidView(
        modifier = modifier,
        factory = { ctx ->
            AspectRatioFrameLayout(ctx).apply {
                resizeMode = AspectRatioFrameLayout.RESIZE_MODE_ZOOM
                // Not opaque: the still shows through until the first frame.
                val texture = TextureView(ctx).apply { isOpaque = false }
                addView(texture, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))
                player.setVideoTextureView(texture)
                player.addListener(object : Player.Listener {
                    override fun onVideoSizeChanged(videoSize: VideoSize) {
                        if (videoSize.width > 0 && videoSize.height > 0) setAspectRatio(videoSize.width * videoSize.pixelWidthHeightRatio / videoSize.height)
                    }
                })
            }
        },
    )
}

/** Lottie (JSON) animation used as a distributor logo; still when system animations are off. */
@Composable
internal fun LottieLogo(url: String, modifier: Modifier = Modifier) {
    val motion = rememberAmbientMotionAllowed()
    val composition by rememberLottieComposition(LottieCompositionSpec.Url(url))
    val progress by animateLottieCompositionAsState(composition, iterations = LottieConstants.IterateForever, isPlaying = motion)
    LottieAnimation(composition, { progress }, modifier, contentScale = ContentScale.Fit)
}
