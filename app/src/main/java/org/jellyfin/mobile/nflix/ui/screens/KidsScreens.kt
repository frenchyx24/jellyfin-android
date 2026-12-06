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
import androidx.compose.ui.unit.sp
import androidx.compose.ui.graphics.Color
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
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
import org.jellyfin.mobile.nflix.ui.rememberReloader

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

/** For a kid profile: the server verdict for [item] (null while loading or for adults). */
@Composable
fun rememberKidVerdict(item: Item): org.jellyfin.mobile.nflix.family.ParentalVerdict? {
    val kid = activeKidProfile()
    val deps = LocalDeps.current
    var verdict by remember(item.id, kid) { mutableStateOf<org.jellyfin.mobile.nflix.family.ParentalVerdict?>(null) }
    if (kid) {
        androidx.compose.runtime.LaunchedEffect(item.id) {
            verdict = runCatching { deps.social.checkPlayback(item.id, item.officialRating, seriesId = item.seriesId, kid = true) }
                .getOrElse { org.jellyfin.mobile.nflix.family.ParentalVerdict(allowed = false, reason = "Connexion nécessaire pour vérifier ce titre.", code = "offline") }
        }
    }
    return verdict
}

/** Pure: whether asking a parent can unblock this verdict (approvals lift the list and the age, not hours or limits). */
internal fun canAskParent(verdict: org.jellyfin.mobile.nflix.family.ParentalVerdict?): Boolean =
    verdict != null && !verdict.allowed && verdict.code in setOf("list", "rating")

/** Kid profile, title refused: « Demander à un parent » (or the reason when a parent can't help). */
@Composable
fun KidRequestAction(item: Item, verdict: org.jellyfin.mobile.nflix.family.ParentalVerdict?) {
    if (verdict == null || verdict.allowed) return
    val deps = LocalDeps.current
    val scope = rememberCoroutineScope()
    var sent by remember(item.id) { mutableStateOf(false) }
    var failure by remember(item.id) { mutableStateOf<String?>(null) }
    val requestId = item.seriesId ?: item.id
    if (canAskParent(verdict)) {
        // Already asked? Show it instead of offering the button again.
        androidx.compose.runtime.LaunchedEffect(requestId) {
            val repo = org.jellyfin.mobile.nflix.family.KidRequestsRepository(deps.api)
            sent = runCatching { repo.list().any { it.itemId.equals(requestId.replace("-", ""), ignoreCase = true) && it.state == "Pending" } }.getOrDefault(false)
        }
        Text(
            if (sent) "Un parent va regarder ta demande." else "Ce titre n'est pas encore autorisé pour toi.",
            color = Nflix.Muted, fontSize = 14.sp, modifier = Modifier.padding(bottom = 8.dp),
        )
        Button(
            onClick = {
                scope.launch {
                    runCatching { org.jellyfin.mobile.nflix.family.KidRequestsRepository(deps.api).create(requestId, item.seriesName ?: item.name) }
                        .onSuccess { sent = true; failure = null }
                        .onFailure { e ->
                            // 409: already asked, that's fine.
                            if ((e as? org.jellyfin.mobile.nflix.family.FamilyException)?.code == 409) sent = true else failure = e.message
                        }
                }
            },
            enabled = !sent,
            colors = ButtonDefaults.buttonColors(containerColor = Nflix.Red, contentColor = Color.White),
            shape = RoundedCornerShape(8.dp),
            modifier = Modifier.fillMaxWidth().height(52.dp),
        ) {
            Text(if (sent) "Demande envoyée ✓" else "🙋 Demander à un parent", fontWeight = FontWeight.Bold, fontSize = 17.sp)
        }
        failure?.let { Text(it, color = Nflix.Red, fontSize = 13.sp, modifier = Modifier.padding(top = 6.dp)) }
    } else {
        Text(verdict.reason ?: "Pas maintenant.", color = Nflix.Muted, fontSize = 15.sp, modifier = Modifier.padding(vertical = 8.dp))
    }
}

@Composable
fun KidsHomeScreen() {
    KidsCatalogScreen(home = true)
}

@Composable
fun KidsSearchScreen() {
    val deps = LocalDeps.current
    val navigator = LocalNavigator.current
    var query by remember { mutableStateOf("") }
    val load = org.jellyfin.mobile.nflix.ui.rememberLoad("kids-search", query) { _ ->
        if (query.isBlank()) emptyList() else deps.jellyfin.items(
            includeTypes = "Movie,Series",
            searchTerm = query.trim(),
            limit = 100,
        ).items.filter { KidsContent.isSafe(it.officialRating, it.genres) }
    }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item { Text("On choisit quoi ?", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Black) }
        item {
            OutlinedTextField(query, { query = it }, modifier = Modifier.fillMaxWidth(), label = { Text("Rechercher") }, leadingIcon = { Icon(Icons.Rounded.Search, null) }, singleLine = true)
        }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("Pour toi", "Dessins animés", "Films en famille", "Séries").forEachIndexed { index, label ->
                    TextButton(onClick = { navigator.open(Route.KidsCatalog(index + 1)) }) { Text(label) }
                }
            }
        }
        if (query.isNotBlank()) {
            when (load) {
                is org.jellyfin.mobile.nflix.ui.Load.Loading -> item { CircularProgressIndicator() }
                is org.jellyfin.mobile.nflix.ui.Load.Failed -> item { Text(load.message, color = Nflix.Red) }
                is org.jellyfin.mobile.nflix.ui.Load.Ready -> {
                    if (load.value.isEmpty()) item { Text("Aucun résultat sûr.", color = Nflix.Muted) }
                    items(load.value, key = { "kid-search-${it.id}" }) { item ->
                        val origin = "kids-search-${item.id}"
                        PosterCard(item, deps.jellyfin.primary(item, 400), origin, { navigator.open(Route.Item(item.id, origin)) }, subtitle = item.year?.toString())
                    }
                }
            }
        }
    }
}

@Composable
@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
fun KidsCatalogScreen(home: Boolean = false, category: Int = 0) {
    val deps = LocalDeps.current
    val activeKidId = if (activeKidProfile()) org.jellyfin.mobile.nflix.family.FamilyBadges.me?.userId ?: deps.api.userId else null
    val navigator = LocalNavigator.current
    val reloader = rememberReloader()
    val load = org.jellyfin.mobile.nflix.ui.rememberLoad("kids-catalog", reloader = reloader) { force ->
        // The kid's own rule (set by a parent) decides what the catalogue shows.
        if (activeKidId != null) {
            KidsContent.activate(activeKidId)
            runCatching { deps.social.parental(activeKidId) }.onSuccess { KidsContent.setMaxAge(activeKidId, KidsContent.ageOfRule(it.maxRating)) }
        }
        val catalog = deps.jellyfin.items(
            includeTypes = "Movie,Series",
            sort = LibrarySort.Added,
            limit = 1000,
            force = force,
        ).items.filter { KidsContent.isSafe(it.officialRating, it.genres) }
        val seriesRatings = catalog.filter { it.type == "Series" }.associateBy { it.id }
        val resume = deps.jellyfin.resume(mediaTypes = "Video", limit = 100, force = force)
            .filter { it.type == "Movie" || it.type == "Episode" }
            .filter { item -> KidsContent.isSafe(item.officialRating ?: item.seriesId?.let(seriesRatings::get)?.officialRating, item.genres) }
        catalog to resume
    }
    val all = load.value?.first.orEmpty()
    val resume = load.value?.second.orEmpty()
    val shelves = listOf(
        "Reprendre" to resume,
        "Pour toi" to all,
        "Dessins animés" to all.filter { it.genres.any { genre -> genre.equals("Animation", true) } },
        "Films en famille" to all.filter { it.type == "Movie" && it.genres.any { genre -> genre.equals("Familial", true) || genre.equals("Family", true) || genre.equals("Kids", true) || genre.equals("Comédie", true) } },
        "Séries" to all.filter { it.type == "Series" },
    )
    val visible = if (home) shelves else listOf(shelves.getOrElse(category.coerceIn(0, shelves.lastIndex)) { shelves.first() })
    var showProfile by remember { mutableStateOf(false) }
    LazyColumn(contentPadding = PaddingValues(bottom = ContentBottomPadding)) {
        item {
            Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 12.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(if (home) "Salut ! 👋" else visible.first().first, style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Black)
                Row {
                    if (home) TextButton(onClick = { navigator.open(Route.KidRequests) }) { Text("Mes demandes") }
                    IconButton(onClick = { navigator.open(Route.Search) }) { Icon(Icons.Rounded.Search, "Rechercher") }
                    IconButton(onClick = { showProfile = true }) { Icon(Icons.Rounded.Person, "Profil") }
                }
            }
        }
        when (load) {
            is org.jellyfin.mobile.nflix.ui.Load.Loading -> item { androidx.compose.foundation.layout.Box(Modifier.fillMaxWidth().padding(32.dp), androidx.compose.ui.Alignment.Center) { CircularProgressIndicator() } }
            is org.jellyfin.mobile.nflix.ui.Load.Failed -> item {
                Column(Modifier.fillMaxWidth().padding(24.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(load.message, color = Nflix.Red)
                    Button(onClick = { reloader.reload() }) { Text("Réessayer") }
                }
            }
            is org.jellyfin.mobile.nflix.ui.Load.Ready -> if (all.isEmpty()) item {
                EmptyState(Icons.Rounded.Info, "Rien à regarder pour le moment", "Demande à un parent d’ajouter des films.")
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
    if (showProfile) ModalBottomSheet(onDismissRequest = { showProfile = false }) {
        Column(Modifier.fillMaxWidth().padding(20.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            TextButton(onClick = { showProfile = false; navigator.open(Route.KidRequests) }) { Text("Mes demandes") }
            TextButton(onClick = {
                showProfile = false
                org.jellyfin.mobile.nflix.ui.requestFamilyPicker()
            }) { Text("Changer de profil") }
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
