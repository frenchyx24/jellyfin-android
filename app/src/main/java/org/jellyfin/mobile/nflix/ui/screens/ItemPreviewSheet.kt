package org.jellyfin.mobile.nflix.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import org.jellyfin.mobile.nflix.data.DroppedSeries
import org.jellyfin.mobile.nflix.data.Item
import org.jellyfin.mobile.nflix.ui.LocalDeps
import org.jellyfin.mobile.nflix.ui.LocalNavigator
import org.jellyfin.mobile.nflix.ui.NImage
import org.jellyfin.mobile.nflix.ui.Nflix
import org.jellyfin.mobile.nflix.ui.Route
import org.jellyfin.mobile.nflix.ui.ItemMenu
import org.jellyfin.mobile.nflix.ui.ToastMessage
import org.jellyfin.mobile.nflix.ui.Toasts
import org.jellyfin.mobile.nflix.ui.ToastKind
import org.jellyfin.mobile.nflix.ui.formatRuntime

object ItemPreview {
    var target by mutableStateOf<Item?>(null)
        private set

    fun show(item: Item) {
        target = item
    }

    fun dismiss() {
        target = null
    }
}

@Composable
@OptIn(ExperimentalMaterial3Api::class)
fun ItemPreviewSheetHost() {
    val item = ItemPreview.target ?: return
    val deps = LocalDeps.current
    val navigator = LocalNavigator.current
    val scope = rememberCoroutineScope()
    val userData by deps.jellyfin.userDataChanges.collectAsState()
    val current = userData[item.id]?.let { item.copy(userData = it) } ?: item
    val favorite = current.userData?.favorite == true
    val played = current.userData?.played == true
    val dropped = DroppedSeries.version.let { DroppedSeries.isDropped(deps.session.userId, when (current.type) { "Series" -> current.id; "Episode" -> current.seriesId; else -> null }) }
    val seriesId = when (current.type) {
        "Series" -> current.id
        "Episode" -> current.seriesId
        else -> null
    }
    val backdrop = deps.jellyfin.backdrop(current, 960) ?: deps.jellyfin.primary(current, 640)

    ModalBottomSheet(
        onDismissRequest = ItemPreview::dismiss,
        containerColor = Nflix.SurfaceHigh,
        contentColor = Nflix.Text,
    ) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp).padding(bottom = 20.dp)) {
            NImage(
                backdrop,
                Modifier.fillMaxWidth().height(190.dp).clip(RoundedCornerShape(14.dp)),
                description = current.name,
            )
            Spacer(Modifier.height(14.dp))
            Text(current.name, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
            val facts = listOfNotNull(
                current.year?.toString(),
                current.communityRating?.let { "★ ${"%.1f".format(it)}" },
                current.runTimeTicks?.let { formatRuntime((it / 600_000_000L).toInt()) },
            ).joinToString(" · ")
            if (facts.isNotBlank()) Text(facts, style = MaterialTheme.typography.bodyMedium, color = Nflix.Muted, modifier = Modifier.padding(top = 4.dp))
            current.overview?.takeIf { it.isNotBlank() }?.let {
                Text(it, style = MaterialTheme.typography.bodyMedium, color = Nflix.Text, maxLines = 3, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 10.dp))
            }
            Spacer(Modifier.height(16.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    onClick = {
                        ItemPreview.dismiss()
                        deps.play(scope, current, navigator = navigator)
                    },
                    modifier = Modifier.weight(1f),
                ) {
                    Icon(Icons.Rounded.PlayArrow, null, modifier = Modifier.size(18.dp))
                    Text(if (current.progress > 0f) "Reprendre" else "Lecture", modifier = Modifier.padding(start = 4.dp))
                }
                OutlinedButton(
                    onClick = {
                        scope.launch { runCatching { deps.jellyfin.setFavorite(current, !favorite) } }
                    },
                    modifier = Modifier.weight(1f),
                ) {
                    Icon(Icons.Rounded.Favorite, null, modifier = Modifier.size(18.dp), tint = if (favorite) Nflix.Red else Nflix.Text)
                    Text("Ma liste", modifier = Modifier.padding(start = 4.dp))
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 8.dp)) {
                OutlinedButton(
                    onClick = { scope.launch { runCatching { deps.jellyfin.setPlayed(current, !played) } } },
                    modifier = Modifier.weight(1f),
                ) {
                    Icon(if (played) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility, null, modifier = Modifier.size(18.dp))
                    Text(if (played) "Marquer non vu" else "Marquer vu", modifier = Modifier.padding(start = 4.dp))
                }
                OutlinedButton(
                    onClick = {
                        ItemPreview.dismiss()
                        navigator.open(Route.Item(current.id, "preview/${current.id}"))
                    },
                    modifier = Modifier.weight(1f),
                ) {
                    Icon(Icons.Rounded.Check, null, modifier = Modifier.size(18.dp))
                    Text("Ouvrir la fiche", modifier = Modifier.padding(start = 4.dp))
                }
            }
            if (seriesId != null) {
                OutlinedButton(
                    onClick = {
                        if (dropped) DroppedSeries.restore(deps.session.userId, seriesId) else {
                            DroppedSeries.drop(deps.session.userId, seriesId)
                            Toasts.show(ToastMessage("Série abandonnée", ToastKind.Info, actionLabel = "Annuler", onAction = { DroppedSeries.restore(deps.session.userId, seriesId) }))
                        }
                        ItemPreview.dismiss()
                    },
                    modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                ) { Text(if (dropped) "Reprendre la série" else "Abandonner la série") }
            }
            OutlinedButton(
                onClick = { ItemPreview.dismiss(); ItemMenu.show(current) },
                modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
            ) { Text("Plus d'options") }
        }
    }
}
