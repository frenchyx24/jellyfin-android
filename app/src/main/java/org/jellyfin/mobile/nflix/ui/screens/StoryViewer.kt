package org.jellyfin.mobile.nflix.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlinx.coroutines.CoroutineScope
import org.jellyfin.mobile.nflix.data.HeroBadge
import org.jellyfin.mobile.nflix.data.Item
import org.jellyfin.mobile.nflix.i18n.Text
import org.jellyfin.mobile.nflix.ui.LocalDeps
import org.jellyfin.mobile.nflix.ui.LocalNavigator
import org.jellyfin.mobile.nflix.ui.NImage
import org.jellyfin.mobile.nflix.ui.Nflix
import org.jellyfin.mobile.nflix.ui.Route
import org.jellyfin.mobile.nflix.ui.design.Ds
import org.jellyfin.mobile.nflix.ui.design.PillButton
import org.jellyfin.mobile.nflix.ui.design.PillStyle
import org.jellyfin.mobile.nflix.ui.design.RoundIconButton
import org.jellyfin.mobile.nflix.ui.design.rememberMotionAllowed

private const val STORY_MS = 6_000f

/** Story reached from [index] after [step]; null when the viewer closes (past the last one). */
internal fun storyStep(index: Int, step: Int, count: Int): Int? =
    (index + step).coerceAtLeast(0).takeIf { it < count }

/** Full screen viewer of the new releases: tap left or right, auto advance unless motion is reduced. */
@Composable
internal fun StoryViewer(
    items: List<Item>,
    badges: Map<String, HeroBadge>,
    start: Int,
    // Caller's scope: « Regarder » closes the viewer first, which would cancel a scope owned here.
    playScope: CoroutineScope,
    onClose: () -> Unit,
) {
    Dialog(onDismissRequest = onClose, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        val deps = LocalDeps.current
        val navigator = LocalNavigator.current
        val motion = rememberMotionAllowed()
        var index by remember { mutableStateOf(start) }
        var held by remember { mutableStateOf(false) }
        var progress by remember { mutableFloatStateOf(0f) }
        val item = items.getOrNull(index) ?: return@Dialog
        var overview by remember(item.id) { mutableStateOf(item.overview) }
        LaunchedEffect(item.id) {
            if (overview.isNullOrBlank()) overview = runCatching { deps.jellyfin.item(item.id).overview }.getOrNull()
        }

        fun go(step: Int) {
            val next = storyStep(index, step, items.size)
            progress = 0f
            if (next == null) onClose() else index = next
        }

        LaunchedEffect(index, held, motion) {
            if (!motion || held) return@LaunchedEffect
            var last = withFrameMillis { it }
            while (progress < 1f) {
                val now = withFrameMillis { it }
                progress += (now - last) / STORY_MS
                last = now
            }
            go(1)
        }

        Box(
            Modifier.fillMaxSize().background(Color.Black)
                .pointerInput(items.size) {
                    detectTapGestures(
                        onPress = {
                            held = true
                            tryAwaitRelease()
                            held = false
                        },
                        onLongPress = {},
                        onTap = { go(if (it.x < size.width / 3f) -1 else 1) },
                    )
                }
                .semantics {
                    customActions = listOf(
                        CustomAccessibilityAction("Précédent") { go(-1); true },
                        CustomAccessibilityAction("Suivant") { go(1); true },
                    )
                },
        ) {
            NImage(deps.jellyfin.primary(item, 900) ?: deps.jellyfin.backdrop(item, 1280), Modifier.fillMaxSize(), description = item.name)
            Box(
                Modifier.fillMaxSize().background(
                    Brush.verticalGradient(0f to Color.Black.copy(alpha = 0.55f), 0.2f to Color.Transparent, 0.5f to Color.Transparent, 1f to Color.Black),
                ),
            )
            Column(Modifier.align(Alignment.TopCenter).statusBarsPadding().padding(horizontal = 12.dp, vertical = 8.dp)) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    repeat(items.size) { bar ->
                        Box(
                            Modifier.weight(1f).height(3.dp).clip(CircleShape).background(Color.White.copy(alpha = 0.3f)).drawBehind {
                                // Read in the draw phase: the timer never recomposes the page.
                                val filled = when {
                                    bar < index -> 1f
                                    bar > index -> 0f
                                    motion -> progress.coerceIn(0f, 1f)
                                    else -> 1f
                                }
                                drawRect(Color.White, size = Size(size.width * filled, size.height))
                            },
                        )
                    }
                }
                Row(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.End) {
                    RoundIconButton(Icons.Rounded.Close, "Fermer", onClose)
                }
            }
            Column(Modifier.align(Alignment.BottomStart).navigationBarsPadding().padding(Ds.Gutter).padding(bottom = 8.dp)) {
                Text(
                    badges[item.id]?.text ?: "Nouveauté", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Black, color = Color.White,
                    modifier = Modifier.clip(CircleShape).background(Nflix.Red).padding(horizontal = 10.dp, vertical = 4.dp),
                )
                Spacer(Modifier.height(10.dp))
                Text(item.name, style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Black, color = Color.White, maxLines = 2, overflow = TextOverflow.Ellipsis)
                overview?.takeIf { it.isNotBlank() }?.let {
                    Text(it, style = MaterialTheme.typography.bodyMedium, color = Color.White.copy(alpha = 0.85f), maxLines = 3, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 6.dp))
                }
                Spacer(Modifier.height(14.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    PillButton("Regarder", { onClose(); deps.play(playScope, item, navigator = navigator) }, Modifier.weight(1f), Icons.Rounded.PlayArrow, PillStyle.White)
                    PillButton("Plus d'infos", { onClose(); navigator.open(Route.Item(item.id)) }, Modifier.weight(1f), Icons.Rounded.Info, PillStyle.Tonal)
                }
            }
        }
    }
}
