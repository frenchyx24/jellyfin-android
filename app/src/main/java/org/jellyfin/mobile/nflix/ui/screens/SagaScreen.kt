package org.jellyfin.mobile.nflix.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.RadioButtonUnchecked
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import org.jellyfin.mobile.nflix.data.Item
import org.jellyfin.mobile.nflix.ui.ContentBottomPadding
import org.jellyfin.mobile.nflix.ui.LocalDeps
import org.jellyfin.mobile.nflix.ui.LocalNavigator
import org.jellyfin.mobile.nflix.ui.Load
import org.jellyfin.mobile.nflix.ui.NImage
import org.jellyfin.mobile.nflix.ui.Nflix
import org.jellyfin.mobile.nflix.ui.Route
import org.jellyfin.mobile.nflix.ui.SeasonLoading
import org.jellyfin.mobile.nflix.ui.rememberReloader
import org.jellyfin.mobile.nflix.ui.rememberLoad
import org.jellyfin.mobile.nflix.ui.value

@Composable
fun SagaScreen(collectionId: String) {
    val deps = LocalDeps.current
    val navigator = LocalNavigator.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val reloader = rememberReloader()
    val collectionLoad = rememberLoad("movie-saga", collectionId, reloader = reloader) { deps.jellyfin.item(collectionId) }
    val moviesLoad = rememberLoad("movie-saga-children", collectionId, reloader = reloader) {
        deps.jellyfin.children(collectionId, null, "Movie")
    }
    val collection = collectionLoad.value
    val orderedMovies = moviesLoad.value.orEmpty()
    val userData by deps.jellyfin.userDataChanges.collectAsState()
    val movies = orderedMovies.map { movie -> userData[movie.id]?.let { movie.copy(userData = it) } ?: movie }
    val preferences = remember(context) { context.getSharedPreferences("nflix_saga_order", 0) }
    var releaseOrder by remember(collectionId) {
        mutableStateOf(preferences.getBoolean(collectionId, false))
    }
    val shownMovies = remember(movies, releaseOrder) { sagaOrder(movies, releaseOrder) }
    val next = shownMovies.firstOrNull { it.userData?.played != true }
    val watched = sagaProgress(movies)

    Box(Modifier.fillMaxSize().background(Nflix.Night)) {
        LazyColumn(contentPadding = PaddingValues(bottom = ContentBottomPadding)) {
            item(key = "saga-header") {
                Box(Modifier.fillMaxWidth().height(270.dp)) {
                    NImage(deps.jellyfin.backdrop(collection ?: Item(collectionId)), Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                    Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color.Transparent, Nflix.Night))))
                    Column(
                        Modifier.align(Alignment.BottomStart).fillMaxWidth().statusBarsPadding().padding(horizontal = 20.dp, vertical = 18.dp),
                    ) {
                        Text("SAGA", style = MaterialTheme.typography.labelLarge, color = Nflix.Red, fontWeight = FontWeight.Bold)
                        Text(collection?.name.orEmpty(), style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Black)
                        collection?.overview?.takeIf { it.isNotBlank() }?.let {
                            Text(it, style = MaterialTheme.typography.bodyMedium, color = Nflix.Muted, maxLines = 4, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
            }
            item(key = "saga-controls") {
                Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 12.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        TextButton(onClick = {
                            releaseOrder = false
                            preferences.edit().putBoolean(collectionId, false).apply()
                        }) { Text("Ordre de la saga", color = if (!releaseOrder) Nflix.Red else Nflix.Muted) }
                        TextButton(onClick = {
                            releaseOrder = true
                            preferences.edit().putBoolean(collectionId, true).apply()
                        }) { Text("Ordre de sortie", color = if (releaseOrder) Nflix.Red else Nflix.Muted) }
                    }
                    when {
                        collectionLoad is Load.Loading || moviesLoad is Load.Loading -> SeasonLoading()
                        collectionLoad is Load.Failed || moviesLoad is Load.Failed -> Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("Saga indisponible · Réessayer", color = Nflix.Muted, modifier = Modifier.weight(1f))
                            TextButton(onClick = { reloader.reload() }) { Text("Réessayer") }
                        }
                        else -> Text("$watched / ${movies.size} films vus", style = MaterialTheme.typography.bodyMedium, color = Nflix.Muted)
                    }
                    androidx.compose.material3.LinearProgressIndicator(
                        progress = { if (movies.isEmpty()) 0f else watched.toFloat() / movies.size },
                        modifier = Modifier.fillMaxWidth().padding(top = 6.dp),
                        color = Nflix.Red,
                        trackColor = Nflix.Outline,
                    )
                    Spacer(Modifier.height(10.dp))
                    Button(
                        onClick = { next?.let { deps.play(scope, it, navigator = navigator) } },
                        enabled = next != null,
                        colors = ButtonDefaults.buttonColors(containerColor = Color.White, contentColor = Color.Black),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Icon(Icons.Rounded.PlayArrow, null)
                        Spacer(Modifier.width(6.dp))
                        Text("Reprendre la saga", fontWeight = FontWeight.Bold)
                    }
                }
            }
            items(shownMovies, key = { it.id }) { movie ->
                val played = movie.userData?.played == true
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 5.dp).clip(RoundedCornerShape(12.dp))
                        .background(Nflix.Surface).clickable { navigator.open(Route.Item(movie.id)) }.padding(9.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    NImage(deps.jellyfin.primary(movie, 240), Modifier.width(72.dp).aspectRatio(2f / 3f).clip(RoundedCornerShape(7.dp)))
                    Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                        Text(movie.name, style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        Text(movie.year?.toString() ?: movie.premiereDate?.take(4).orEmpty(), style = MaterialTheme.typography.bodySmall, color = Nflix.Muted)
                    }
                    Icon(
                        if (played) Icons.Rounded.CheckCircle else Icons.Rounded.RadioButtonUnchecked,
                        if (played) "Vu" else "Non vu",
                        tint = if (played) Nflix.Red else Nflix.Muted,
                        modifier = Modifier.size(22.dp),
                    )
                }
            }
        }
        BackButton()
    }
}

internal fun sagaOrder(movies: List<Item>, releaseOrder: Boolean): List<Item> =
    if (releaseOrder) movies.sortedWith(compareBy<Item>({ it.premiereDate.orEmpty().ifBlank { it.year?.toString().orEmpty() } }, { it.name }))
    else movies

internal fun sagaProgress(movies: List<Item>): Int = movies.count { it.userData?.played == true }
