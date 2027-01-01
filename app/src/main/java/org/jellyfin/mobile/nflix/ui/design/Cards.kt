package org.jellyfin.mobile.nflix.ui.design

import kotlinx.coroutines.delay
import androidx.compose.ui.unit.em
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.outlined.Info
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.border
import android.provider.Settings
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.Crossfade
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import org.jellyfin.mobile.nflix.i18n.Text
import org.jellyfin.mobile.nflix.playback.PlaybackPrefs
import org.jellyfin.mobile.nflix.ui.NImage
import org.jellyfin.mobile.nflix.ui.Nflix
import org.jellyfin.mobile.nflix.ui.pressable
import org.jellyfin.mobile.nflix.ui.rememberLifecycleStarted
import org.jellyfin.mobile.nflix.ui.sharedPoster

/** Full-width 16:9 card (resume, episodes, upcoming): play disc, progress and caption over the art, title under. */
@Composable
fun ArtworkCard(
    title: String,
    imageUrl: String?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    caption: String? = null,
    progress: Float = 0f,
    origin: String? = null,
    playable: Boolean = true,
    onLongClick: (() -> Unit)? = null,
    overlay: @Composable BoxScope.() -> Unit = {},
) {
    Column(modifier.fillMaxWidth().pressable(onClick, onLongClick)) {
        Box(Modifier.fillMaxWidth().aspectRatio(16f / 9f).clip(Ds.CardShape)) {
            NImage(imageUrl, Modifier.fillMaxSize().sharedPoster(origin), description = title)
            Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0.55f to Color.Transparent, 1f to Color.Black.copy(alpha = 0.8f))))
            overlay()
            Row(Modifier.align(Alignment.BottomStart).fillMaxWidth().padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
                if (playable) {
                    Box(Modifier.size(38.dp).clip(CircleShape).background(Color.White.copy(alpha = 0.26f)), contentAlignment = Alignment.Center) {
                        Icon(Icons.Rounded.PlayArrow, "Lecture", tint = Color.White)
                    }
                    Spacer(Modifier.width(10.dp))
                }
                Column(Modifier.weight(1f)) {
                    if (progress > 0f) {
                        Box(Modifier.fillMaxWidth().height(4.dp).clip(CircleShape).background(Color.White.copy(alpha = 0.3f))) {
                            Box(Modifier.fillMaxHeight().fillMaxWidth(progress.coerceIn(0f, 1f)).background(Nflix.Red))
                        }
                        Spacer(Modifier.height(4.dp))
                    }
                    if (!caption.isNullOrBlank()) Text(caption, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold, color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
        Text(title, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 7.dp))
    }
}

/** Netflix-like Top 10 cell: a big outlined rank number, the poster overlapping it. */
@Composable
fun RankCard(rank: Int, title: String, imageUrl: String?, onClick: () -> Unit, modifier: Modifier = Modifier, origin: String? = null, onLongClick: (() -> Unit)? = null) {
    val poster = posterWidth()
    val height = poster * 1.5f
    val size = with(LocalDensity.current) { (height * 0.86f).toSp() }
    val stroke = with(LocalDensity.current) { 3.dp.toPx() }
    Column(modifier.fillMaxWidth().pressable(onClick, onLongClick)) {
    Box(Modifier.fillMaxWidth().height(height)) {
        val style = TextStyle(
            fontSize = size, fontWeight = FontWeight.Black, letterSpacing = (-0.08f).em, lineHeight = size,
            platformStyle = PlatformTextStyle(includeFontPadding = false),
            lineHeightStyle = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.Both),
        )
        val number = Modifier.align(Alignment.BottomStart).offset(y = height * 0.07f)
        BasicText(rank.toString(), number, style = style.copy(color = Color.Black), softWrap = false)
        BasicText(rank.toString(), number, style = style.copy(color = Color(0xFF8A8A8A), drawStyle = Stroke(stroke, join = StrokeJoin.Round)), softWrap = false)
        Box(Modifier.align(Alignment.CenterEnd).width(poster).fillMaxHeight().clip(Ds.PosterShape)) {
            NImage(imageUrl, Modifier.fillMaxSize().sharedPoster(origin), description = title)
        }
    }
    Text(
        title, style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis,
        modifier = Modifier.align(Alignment.End).width(poster).padding(top = 10.dp),
    )
    }
}

/** Width of a Top 10 cell: the poster plus the room of its number. */
@Composable
fun rankCellWidth(): Dp = posterWidth() * 1.5f

/** "Reprendre" cell: poster with play disc and red progress, then info and menu underneath. */
@Composable
fun ResumeCard(
    title: String,
    imageUrl: String?,
    progress: Float,
    onClick: () -> Unit,
    onInfo: () -> Unit,
    onMenu: () -> Unit,
    modifier: Modifier = Modifier,
    caption: String? = null,
    origin: String? = null,
) {
    Column(modifier.fillMaxWidth().clip(Ds.PosterShape).background(Color(0xFF1A1A1A))) {
        Box(Modifier.fillMaxWidth().aspectRatio(2f / 3f).pressable(onClick, onMenu)) {
            NImage(imageUrl, Modifier.fillMaxSize().sharedPoster(origin), description = title)
            Box(
                Modifier.align(Alignment.Center).size(42.dp).clip(CircleShape).background(Color.Black.copy(alpha = 0.55f)).border(1.5.dp, Color.White, CircleShape),
                contentAlignment = Alignment.Center,
            ) { Icon(Icons.Rounded.PlayArrow, "Lecture", tint = Color.White) }
            if (!caption.isNullOrBlank()) {
                Text(
                    caption, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold, color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 6.dp).background(Color.Black.copy(alpha = 0.7f)).padding(horizontal = 5.dp, vertical = 1.dp),
                )
            }
            if (progress > 0f) {
                Box(Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(3.dp).background(Color.White.copy(alpha = 0.35f))) {
                    Box(Modifier.fillMaxHeight().fillMaxWidth(progress.coerceIn(0f, 1f)).background(Nflix.Red))
                }
            }
        }
        Text(
            title, style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis,
            modifier = Modifier.fillMaxWidth().padding(start = 8.dp, end = 8.dp, top = 6.dp),
        )
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Box(Modifier.size(36.dp).clickable(onClick = onInfo), contentAlignment = Alignment.Center) {
                Icon(Icons.Outlined.Info, "Infos", tint = Color(0xFFB9B9BE), modifier = Modifier.size(20.dp))
            }
            Box(Modifier.size(36.dp).clickable(onClick = onMenu), contentAlignment = Alignment.Center) {
                Icon(Icons.Rounded.MoreVert, "Plus d’options", tint = Color(0xFFB9B9BE), modifier = Modifier.size(20.dp))
            }
        }
    }
}

/** False when the user turned system animations off ("remove animations"). */
@Composable
fun rememberMotionAllowed(): Boolean {
    val context = LocalContext.current
    return remember(context) { Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) > 0f }
}

/** Next slide of an endless billboard; [step] is +1 or -1. */
fun wrapIndex(index: Int, step: Int, count: Int): Int = if (count <= 0) 0 else Math.floorMod(index + step, count)

private const val SLIDE_MS = 8_000

/**
 * Edge-to-edge billboard: one slide at a time, cross-fade, horizontal swipe, black fade at top and bottom.
 * Auto-advance stops with reduced motion, data saver, a finger down, off screen or in background.
 * [art] draws the picture of a slide, [content] its texts and buttons over the bottom shade.
 */
@Composable
fun Billboard(
    count: Int,
    onOpen: (Int) -> Unit,
    modifier: Modifier = Modifier,
    height: Dp = 500.dp,
    art: @Composable (index: Int) -> Unit,
    overArt: @Composable BoxScope.() -> Unit = {},
    content: @Composable (index: Int) -> Unit,
) {
    if (count <= 0) return
    var stored by rememberSaveable { mutableIntStateOf(0) }
    val index = stored.coerceIn(0, count - 1)
    var dragging by remember { mutableStateOf(false) }
    var onScreen by remember { mutableStateOf(false) }
    val motion = rememberMotionAllowed()
    val started = rememberLifecycleStarted()
    val auto = count > 1 && motion && started && onScreen && !dragging && !PlaybackPrefs.dataSaver
    val current by rememberUpdatedState(index)
    val size by rememberUpdatedState(count)

    LaunchedEffect(index, auto) {
        if (!auto) return@LaunchedEffect
        delay(SLIDE_MS.toLong())
        stored = wrapIndex(index, 1, count)
    }

        Box(
            modifier.fillMaxWidth().height(height)
                .onGloballyPositioned { onScreen = it.boundsInWindow().height > it.size.height * 0.4f }
                .pointerInput(Unit) {
                    var total = 0f
                    detectHorizontalDragGestures(
                        onDragStart = { total = 0f; dragging = true },
                        onDragEnd = {
                            dragging = false
                            if (kotlin.math.abs(total) > 48.dp.toPx()) stored = wrapIndex(current, if (total < 0) 1 else -1, size)
                        },
                        onDragCancel = { dragging = false },
                    ) { change, amount -> change.consume(); total += amount }
                }
                .clickable { onOpen(current) },
        ) {
            Crossfade(index, animationSpec = tween(if (motion) 700 else 0), label = "billboard-art") { art(it) }
            Box(
                Modifier.align(Alignment.TopCenter).fillMaxWidth().fillMaxHeight(0.24f)
                    .background(Brush.verticalGradient(0f to Color.Black.copy(alpha = 0.85f), 0.55f to Color.Black.copy(alpha = 0.45f), 1f to Color.Transparent)),
            )
            Box(
                Modifier.align(Alignment.BottomCenter).fillMaxWidth().fillMaxHeight(0.62f)
                    .background(Brush.verticalGradient(0f to Color.Transparent, 0.45f to Nflix.Night.copy(alpha = 0.6f), 0.75f to Nflix.Night.copy(alpha = 0.9f), 1f to Nflix.Night)),
            )
            overArt()
            Box(Modifier.align(Alignment.BottomCenter).fillMaxWidth()) {
                // Bottom aligned, so a taller and a shorter slide cross without jumping.
                val fade = if (motion) 450 else 0
                AnimatedContent(
                    index,
                    transitionSpec = { (fadeIn(tween(fade)) togetherWith fadeOut(tween(fade / 2))).using(SizeTransform(clip = false)) },
                    contentAlignment = Alignment.BottomCenter,
                    label = "billboard-text",
                ) { content(it) }
            }
        }
}
