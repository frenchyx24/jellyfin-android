package org.jellyfin.mobile.nflix.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import org.jellyfin.mobile.nflix.data.Item
import org.jellyfin.mobile.nflix.data.LibrarySort
import org.jellyfin.mobile.nflix.family.FamilyBadges
import org.jellyfin.mobile.nflix.family.KidRequest
import org.jellyfin.mobile.nflix.family.KidsContent
import org.jellyfin.mobile.nflix.ui.ContentBottomPadding
import org.jellyfin.mobile.nflix.ui.EmptyState
import org.jellyfin.mobile.nflix.ui.LocalDeps
import org.jellyfin.mobile.nflix.ui.LocalNavigator
import org.jellyfin.mobile.nflix.ui.Nflix
import org.jellyfin.mobile.nflix.ui.PosterCard
import org.jellyfin.mobile.nflix.ui.Route
import org.jellyfin.mobile.nflix.ui.SectionHeader
import org.jellyfin.mobile.nflix.ui.value

@androidx.compose.runtime.Composable
internal fun activeKidProfile(): Boolean {
    val deps = LocalDeps.current
    val context = androidx.compose.ui.platform.LocalContext.current
    val me = FamilyBadges.me
    val id = me?.userId ?: deps.api.userId
    val knownKid = org.jellyfin.mobile.nflix.family.KidProfileCache.status(context, id) == true
    return knownKid || me?.family?.members?.any {
        it.isKid && it.userId.replace("-", "").lowercase() == id.replace("-", "").lowercase()
    } == true
}

@Composable
fun KidRequestAction(item: Item) {
    if (!activeKidProfile()) return
    val deps = LocalDeps.current
    val scope = rememberCoroutineScope()
    var blocked by remember(item.id) { mutableStateOf(false) }
    var sent by remember(item.id) { mutableStateOf(false) }
    var failure by remember(item.id) { mutableStateOf<String?>(null) }
    androidx.compose.runtime.LaunchedEffect(item.id) {
        val verdict = runCatching {
            deps.social.checkPlayback(
                item.id,
                item.officialRating,
                java.util.Calendar.getInstance().get(java.util.Calendar.HOUR_OF_DAY),
                item.seriesId,
            )
        }.getOrNull()
        blocked = verdict?.allowed == false && verdict.code in setOf("list", "rating")
    }
    if (blocked) {
        Spacer(Modifier.height(8.dp))
        Button(onClick = {
            scope.launch {
                runCatching { org.jellyfin.mobile.nflix.family.KidRequestsRepository(deps.api).create(item.id, item.name) }
                    .onSuccess { sent = true }
                    .onFailure { failure = it.message }
            }
        }, enabled = !sent, modifier = Modifier.fillMaxWidth()) {
            Text(when { sent -> "Demande envoyée"; failure != null -> "Réessayer"; else -> "Demander à un parent" })
        }
        failure?.let { Text(it, color = Nflix.Red) }
    }
}

@Composable
fun KidsHomeScreen() {
    KidsCatalogScreen(home = true)
}

@Composable
fun KidsSearchScreen() {
    val navigator = LocalNavigator.current
    Column(Modifier.fillMaxSize().padding(24.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Text("On choisit quoi ?", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Black)
        listOf("Pour toi", "Dessins animés", "Films en famille").forEachIndexed { index, label ->
            Button(onClick = { navigator.open(Route.KidsCatalog(index)) }, modifier = Modifier.fillMaxWidth()) { Text(label) }
        }
    }
}

@Composable
fun KidsCatalogScreen(home: Boolean = false, category: Int = 0) {
    val deps = LocalDeps.current
    val navigator = LocalNavigator.current
    val load = org.jellyfin.mobile.nflix.ui.rememberLoad("kids-catalog") { _ ->
        deps.jellyfin.items(
            includeTypes = "Movie,Series",
            sort = LibrarySort.Added,
            limit = 400,
            genre = "Animation|Family|Kids|Jeunesse",
        ).items
            .filter { KidsContent.isSafe(it.officialRating, it.genres) }
    }
    val all = load.value.orEmpty()
    val shelves = listOf(
        "Pour toi" to all,
        "Dessins animés" to all.filter { it.genres.any { genre -> genre.equals("Animation", true) } },
        "Films en famille" to all.filter { it.type == "Movie" && it.genres.any { genre -> genre.equals("Family", true) || genre.equals("Kids", true) || genre.equals("Jeunesse", true) } },
        "Reprendre" to all.filter { it.progress > 0f },
    )
    val visible = if (home) shelves else listOf(shelves.getOrElse(category.coerceIn(0, shelves.lastIndex)) { shelves.first() })
    if (all.isEmpty()) {
        EmptyState(Icons.Rounded.Info, "Rien à regarder pour le moment", "Demande à un parent d’ajouter des films.")
        return
    }
    LazyColumn(contentPadding = PaddingValues(bottom = ContentBottomPadding)) {
        item {
            Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(if (home) "Salut ! 👋" else visible.first().first, style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Black)
                if (home) TextButton(onClick = { navigator.open(Route.KidRequests) }) { Text("Mes demandes") }
            }
        }
    visible.forEach { (title, contents) ->
            if (contents.isNotEmpty()) {
                item(key = "header-$title") { SectionHeader(title) }
                item(key = "shelf-$title") {
                    androidx.compose.foundation.lazy.LazyRow(
                        contentPadding = PaddingValues(horizontal = 16.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        items(contents, key = { "$title-${it.id}" }) { item ->
                            val origin = "kids-${item.id}"
                            PosterCard(item, deps.jellyfin.primary(item, 400), origin, { navigator.open(Route.Item(item.id, origin)) }, subtitle = item.year?.toString())
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun KidRequestsScreen(heads: Boolean) {
    val deps = LocalDeps.current
    val scope = rememberCoroutineScope()
    var requests by remember { mutableStateOf<List<KidRequest>>(emptyList()) }
    var error by remember { mutableStateOf<String?>(null) }
    val repository = remember { org.jellyfin.mobile.nflix.family.KidRequestsRepository(deps.api) }
    androidx.compose.runtime.LaunchedEffect(Unit) {
        runCatching { repository.list() }.onSuccess { requests = it }.onFailure { error = it.message }
    }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item { Text(if (heads) "Demandes des enfants" else "Mes demandes", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Black) }
        error?.let { item { Text(it, color = Nflix.Red) } }
        items(requests, key = { it.id }) { request ->
            RequestCard(request, heads, onDecision = { approve ->
                scope.launch {
                    runCatching { repository.decide(request.id, approve) }
                        .onSuccess { updated -> requests = requests.map { if (it.id == updated.id) updated else it } }
                        .onFailure { error = it.message }
                }
            })
        }
        if (requests.isEmpty() && error == null) item { Text("Aucune demande pour le moment.", color = Nflix.Muted) }
    }
}

@Composable
private fun RequestCard(request: KidRequest, heads: Boolean, onDecision: (Boolean) -> Unit) {
    Column(Modifier.fillMaxWidth().background(Nflix.Surface, RoundedCornerShape(16.dp)).padding(16.dp)) {
        Text(request.itemName, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        if (heads) Text(request.kidName, color = Nflix.Muted)
        Text(org.jellyfin.mobile.nflix.family.KidRequestState.label(request.state), color = Nflix.Muted)
        if (heads && request.state.equals("Pending", true)) Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = { onDecision(true) }) { Text("Autoriser") }
            Button(onClick = { onDecision(false) }) { Text("Refuser") }
        }
    }
}
