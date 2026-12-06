package org.jellyfin.mobile.nflix.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.IosShare
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import org.jellyfin.mobile.nflix.data.Item
import org.jellyfin.mobile.nflix.data.UserData
import org.jellyfin.mobile.nflix.ui.ContentBottomPadding
import org.jellyfin.mobile.nflix.ui.LocalDeps
import org.jellyfin.mobile.nflix.ui.LocalNavigator
import org.jellyfin.mobile.nflix.ui.NImage
import org.jellyfin.mobile.nflix.ui.Nflix
import org.jellyfin.mobile.nflix.ui.Route
import org.jellyfin.mobile.nflix.ui.formatRuntime

@Composable
fun HistoryScreen() {
    val deps = LocalDeps.current
    val navigator = LocalNavigator.current
    val scope = rememberCoroutineScope()
    val snackbar = remember { SnackbarHostState() }
    val changes by deps.jellyfin.userDataChanges.collectAsState()
    var entries by remember { mutableStateOf<List<Item>>(emptyList()) }
    var total by remember { mutableStateOf(0) }
    var error by remember { mutableStateOf<String?>(null) }
    var loading by remember { mutableStateOf(true) }
    var loadingMore by remember { mutableStateOf(false) }
    var reload by remember { mutableStateOf(0) }
    var selected by remember { mutableStateOf<Item?>(null) }
    var removeSelected by remember { mutableStateOf<Item?>(null) }

    androidx.compose.runtime.LaunchedEffect(reload) {
        loading = true
        error = null
        runCatching { deps.jellyfin.history(start = 0, force = true) }
            .onSuccess { page -> entries = page.items; total = page.total }
            .onFailure { error = it.message ?: "Historique indisponible" }
        loading = false
    }

    fun snapshot(item: Item): UserData = changes[item.id] ?: item.userData ?: UserData()
    fun resumeTicks(data: UserData, item: Item): Long = when {
        data.positionTicks > 0L -> data.positionTicks
        data.playedPercentage != null && item.runTimeTicks != null ->
            (item.runTimeTicks * data.playedPercentage.coerceIn(0.0, 100.0) / 100.0).toLong()
        else -> 0L
    }
    fun restore(item: Item, previous: UserData) {
        scope.launch {
            deps.jellyfin.setPlayed(item, previous.played)
            if (!previous.played) deps.jellyfin.setPlaybackPosition(item, resumeTicks(previous, item))
            reload++
        }
    }

    Box(Modifier.fillMaxSize().background(Nflix.Night)) {
        Column(Modifier.fillMaxSize()) {
            Row(
                Modifier.fillMaxWidth().padding(start = 8.dp, end = 16.dp, top = 44.dp, bottom = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = { navigator.back() }) {
                    Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Retour")
                }
                Icon(Icons.Rounded.History, null, tint = Nflix.Red, modifier = Modifier.size(24.dp))
                Text("Historique", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f).padding(start = 10.dp))
                val exportContext = androidx.compose.ui.platform.LocalContext.current
                val exportScope = rememberCoroutineScope()
                var exporting by remember { mutableStateOf(false) }
                IconButton(
                    onClick = {
                        exporting = true
                        exportScope.launch {
                            val result = runCatching { org.jellyfin.mobile.nflix.data.LetterboxdExport.share(exportContext, deps.jellyfin) }
                            exporting = false
                            result.onSuccess { n -> if (n == 0) org.jellyfin.mobile.nflix.ui.Toasts.show("Aucun film vu à exporter.") }
                                .onFailure { org.jellyfin.mobile.nflix.ui.Toasts.show("Export impossible. Réessayez.", org.jellyfin.mobile.nflix.ui.ToastKind.Warning) }
                        }
                    },
                    enabled = !exporting,
                ) {
                    Icon(Icons.Rounded.IosShare, contentDescription = "Exporter mes films pour Letterboxd", tint = Nflix.Text)
                }
                IconButton(onClick = { reload++ }, enabled = !loading) {
                    Icon(Icons.Rounded.Refresh, contentDescription = "Actualiser", tint = Nflix.Text)
                }
            }
            when {
                loading -> Box(Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(color = Nflix.Red)
                }
                error != null -> Column(Modifier.fillMaxWidth().weight(1f).padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                    Text(error.orEmpty(), color = Nflix.Muted)
                    TextButton(onClick = { reload++ }) { Text("Réessayer") }
                }
                entries.isEmpty() -> Box(Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) {
                    Text("Aucune lecture récente", color = Nflix.Muted)
                }
                else -> LazyColumn(
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = ContentBottomPadding),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.weight(1f),
                ) {
                    items(entries, key = { it.id }) { item ->
                        val display = changes[item.id]?.let { item.copy(userData = it) } ?: item
                        HistoryRow(
                            item = display,
                            image = deps.jellyfin.primary(display, 240),
                            onOpen = { navigator.open(Route.Item(item.id)) },
                            onRemove = { removeSelected = item },
                            onCorrect = { selected = item },
                        )
                    }
                    if (entries.size < total) {
                        item(key = "more") {
                            TextButton(
                                onClick = {
                                    if (!loadingMore) scope.launch {
                                        loadingMore = true
                                        runCatching { deps.jellyfin.history(start = entries.size) }
                                            .onSuccess { page -> entries = (entries + page.items).distinctBy { it.id }; total = page.total }
                                            .onFailure { error = it.message ?: "Chargement impossible" }
                                        loadingMore = false
                                    }
                                },
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                if (loadingMore) CircularProgressIndicator(Modifier.size(18.dp), color = Nflix.Red)
                                else Text("Charger la suite")
                            }
                        }
                    }
                }
            }
        }
        SnackbarHost(snackbar, Modifier.align(Alignment.BottomCenter).padding(bottom = 20.dp))
    }

    selected?.let { item ->
        val previous = snapshot(item)
        AlertDialog(
            onDismissRequest = { selected = null },
            title = { Text("Corriger la progression") },
            text = { Text(item.name) },
            confirmButton = {
                Column(horizontalAlignment = Alignment.End) {
                    TextButton(onClick = {
                        selected = null
                        scope.launch {
                            deps.jellyfin.setPlayed(item, true)
                            val result = snackbar.showSnackbar("Marqué comme vu", "Annuler")
                            if (result == SnackbarResult.ActionPerformed) restore(item, previous)
                            reload++
                        }
                    }) { Text("Marquer vu") }
                    TextButton(onClick = {
                        selected = null
                        scope.launch {
                            deps.jellyfin.setPlayed(item, false)
                            deps.jellyfin.setPlaybackPosition(item, 0)
                            val result = snackbar.showSnackbar("Progression remise au début", "Annuler")
                            if (result == SnackbarResult.ActionPerformed) restore(item, previous)
                            reload++
                        }
                    }) { Text("Remettre au début") }
                    listOf(25, 50, 75).forEach { percent ->
                        TextButton(onClick = {
                            selected = null
                            scope.launch {
                                val ticks = ((item.runTimeTicks ?: 0L) * percent / 100L)
                                deps.jellyfin.setPlayed(item, false)
                                deps.jellyfin.setPlaybackPosition(item, ticks)
                                val result = snackbar.showSnackbar("Progression réglée à $percent %", "Annuler")
                                if (result == SnackbarResult.ActionPerformed) restore(item, previous)
                                reload++
                            }
                        }) { Text("Choisir $percent %") }
                    }
                }
            },
            dismissButton = { TextButton(onClick = { selected = null }) { Text("Fermer") } },
        )
    }
    removeSelected?.let { item ->
        AlertDialog(
            onDismissRequest = { removeSelected = null },
            title = { Text("Retirer de l’historique ?") },
            text = { Text("Cette action efface le nombre de lectures et la date de dernière lecture. Annuler restaure la progression au mieux.") },
            confirmButton = {
                TextButton(onClick = {
                    removeSelected = null
                    val previous = snapshot(item)
                    scope.launch {
                        deps.jellyfin.setPlayed(item, false)
                        deps.jellyfin.setPlaybackPosition(item, 0)
                        entries = entries.filterNot { it.id == item.id }
                        val result = snackbar.showSnackbar("Retiré de l’historique", "Annuler")
                        if (result == SnackbarResult.ActionPerformed) restore(item, previous)
                    }
                }) { Text("Retirer") }
            },
            dismissButton = { TextButton(onClick = { removeSelected = null }) { Text("Annuler") } },
        )
    }
}

@Composable
private fun HistoryRow(item: Item, image: String?, onOpen: () -> Unit, onRemove: () -> Unit, onCorrect: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(Nflix.Surface).clickable(onClick = onOpen).padding(10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        NImage(image, Modifier.width(112.dp).height(72.dp).clip(RoundedCornerShape(8.dp)), contentScale = ContentScale.Crop)
        Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
            Text(item.name, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(listOfNotNull(item.seriesName, formatRuntime(item.runtimeMinutes)).joinToString(" · "), style = MaterialTheme.typography.bodySmall, color = Nflix.Muted)
            Row {
                TextButton(onClick = onRemove) { Text("Retirer", color = Nflix.Muted) }
                Spacer(Modifier.width(2.dp))
                TextButton(onClick = onCorrect) { Text("Corriger") }
            }
        }
    }
}
