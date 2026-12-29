package org.jellyfin.mobile.nflix.ui.screens

import org.jellyfin.mobile.nflix.ui.design.Ds
import org.jellyfin.mobile.nflix.ui.design.redGlow
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Timelapse
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import org.jellyfin.mobile.nflix.i18n.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.sp
import org.jellyfin.mobile.nflix.data.Roadmap
import org.jellyfin.mobile.nflix.data.RoadmapItem
import org.jellyfin.mobile.nflix.data.RoadmapPhase
import org.jellyfin.mobile.nflix.data.RoadmapRepository
import org.jellyfin.mobile.nflix.data.roadmapStatusLabel
import org.jellyfin.mobile.nflix.ui.ContentBottomPadding
import org.jellyfin.mobile.nflix.ui.LocalDeps
import org.jellyfin.mobile.nflix.ui.Nflix
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

private val Done = Color(0xFF46D39A)
private val Ongoing = Color(0xFFFFB547)
private val PhaseColors = listOf(Color(0xFFE50914), Color(0xFF6CB6FF), Color(0xFFB388FF), Color(0xFF46D39A), Color(0xFFFFB547))

/** "5.10.7" → comparable list of numbers (newest first when sorted descending). */
internal fun versionKey(version: String?): List<Int> = version.orEmpty().split('.').map { it.toIntOrNull() ?: 0 }

private val VersionOrder = Comparator<String?> { a, b ->
    val x = versionKey(a)
    val y = versionKey(b)
    // Ties ("5.10" vs "5.10.0") fall back to the text, so a sorted map never merges two versions.
    (0 until maxOf(x.size, y.size)).map { (x.getOrElse(it) { 0 }).compareTo(y.getOrElse(it) { 0 }) }.firstOrNull { it != 0 }
        ?: a.orEmpty().compareTo(b.orEmpty())
}

/** Plan d'évolution: what is coming to Nflix, phase by phase, ticked as features ship. */
@Composable
fun RoadmapScreen() {
    val deps = LocalDeps.current
    val context = LocalContext.current
    val repo = remember(deps.api) { RoadmapRepository(deps.api, context.applicationContext) }
    var plan by remember { mutableStateOf<Roadmap?>(null) }
    var source by remember { mutableStateOf(RoadmapRepository.Source.Server) }
    LaunchedEffect(repo) {
        val (local, from) = repo.local()
        plan = local
        source = from
        repo.fetch()?.let { plan = it; source = RoadmapRepository.Source.Server }
    }
    val current = plan
    if (current == null) {
        Box(Modifier.fillMaxSize().background(Nflix.Night), contentAlignment = Alignment.Center) { androidx.compose.material3.CircularProgressIndicator(color = Nflix.Red) }
        return
    }
    RoadmapContent(current, source)
}

@Composable
private fun RoadmapContent(plan: Roadmap, source: RoadmapRepository.Source) {
    var shipped by rememberSaveable { mutableStateOf(false) }
    val upcoming = plan.phases.filter { p -> p.items.any { !it.done } }
    val delivered = remember(plan) {
        plan.phases.flatMap { it.items }.filter { it.done }
            .groupBy { it.version?.trim().orEmpty() }
            .toSortedMap(VersionOrder.reversed())
            .toList()
    }
    Box(Modifier.fillMaxSize().background(Nflix.Night)) {
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = ContentBottomPadding)) {
            item("header") { RoadmapHeader(plan, source) }
            item("tabs") {
                Row(
                    Modifier.padding(horizontal = 16.dp, vertical = 8.dp).fillMaxWidth().clip(RoundedCornerShape(50)).background(Nflix.Surface).padding(4.dp)
                        .selectableGroup(),
                ) {
                    listOf(false to "À venir (${plan.total - plan.doneCount})", true to "Déjà livré (${plan.doneCount})").forEach { (value, label) ->
                        val selected = shipped == value
                        Box(
                            Modifier.weight(1f).clip(RoundedCornerShape(50)).background(if (selected) Color.White else Color.Transparent)
                                .selectable(selected, role = Role.Tab) { shipped = value }.padding(vertical = 10.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(label, fontWeight = FontWeight.Bold, color = if (selected) Color.Black else Nflix.Muted, style = MaterialTheme.typography.labelLarge)
                        }
                    }
                }
            }
            if (!shipped) {
                upcoming.forEachIndexed { index, phase ->
                    // Upcoming phases: red, blue, violet (green stays for what shipped).
                    val color = PhaseColors[index % 3]
                    val left = phase.items.filter { !it.done }.sortedBy { if (it.inProgress) 0 else 1 }
                    item("phase-${phase.id}") { PhaseHeader(phase, color, current = phase.id == plan.currentPhase) }
                    items(left, key = { "up-${phase.id}-${it.id}" }) { item -> RoadmapRow(item, color) }
                    item("gap-${phase.id}") { Spacer(Modifier.height(12.dp)) }
                }
                if (upcoming.isEmpty()) item("all-done") { EmptyLine("Tout est livré ! De nouvelles idées arrivent bientôt.") }
            } else {
                delivered.forEach { (version, list) ->
                    item("v-$version") { VersionHeader(version, list.size) }
                    items(list, key = { "done-$version-${it.id}" }) { item -> DeliveredRow(item) }
                }
            }
            item("footer") {
                Text(
                    "Ce plan évolue : l'ordre peut changer selon vos retours. Une fonctionnalité passe dans « Déjà livré » dès qu'elle arrive dans l'app.",
                    style = MaterialTheme.typography.bodySmall, color = Nflix.Muted,
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 16.dp),
                )
            }
        }
        BackButton()
    }
}

@Composable
internal fun RoadmapHeader(plan: Roadmap, source: RoadmapRepository.Source) {
    val progress = if (plan.total > 0) plan.doneCount.toFloat() / plan.total else 0f
    Column(
        Modifier.fillMaxWidth()
            .redGlow()
            .statusBarsPadding().padding(start = 20.dp, end = 20.dp, top = 56.dp, bottom = 4.dp),
    ) {
        Text("Plan d'évolution", style = MaterialTheme.typography.headlineMedium.copy(letterSpacing = (-1).sp), fontWeight = FontWeight.Black)
        Spacer(Modifier.height(4.dp))
        Text("Ce qui est arrivé dans Nflix et ce qui arrive ensuite.", style = MaterialTheme.typography.bodyMedium, color = Nflix.Muted)
        Spacer(Modifier.height(16.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Counter("${plan.doneCount}", "livrées", Done, Modifier.weight(1f))
            Counter("${plan.inProgressCount}", "en cours", Ongoing, Modifier.weight(1f))
            Counter("${plan.total - plan.doneCount - plan.inProgressCount}", "prévues", Nflix.Text, Modifier.weight(1f))
        }
        Spacer(Modifier.height(12.dp))
        AchievementProgressBar(progress, Done, height = 6.dp)
        val updated = plan.updated?.let { runCatching { LocalDate.parse(it) }.getOrNull() }?.let { d ->
            (if (d.dayOfMonth == 1) "1er " else "${d.dayOfMonth} ") + d.format(DateTimeFormatter.ofPattern("MMMM yyyy", org.jellyfin.mobile.nflix.i18n.I18n.locale))
        }
        val origin = when (source) {
            RoadmapRepository.Source.Server -> null
            RoadmapRepository.Source.Saved -> "serveur injoignable : dernière version enregistrée"
            RoadmapRepository.Source.Bundled -> "serveur injoignable : version incluse dans l'app"
        }
        val note = listOfNotNull(updated?.let { "Mis à jour le $it" }, origin).joinToString(" · ")
        if (note.isNotEmpty()) {
            Spacer(Modifier.height(6.dp))
            Text(note, style = MaterialTheme.typography.labelSmall, color = Nflix.Muted)
        }
    }
}

@Composable
private fun Counter(value: String, label: String, color: Color, modifier: Modifier = Modifier) {
    Column(modifier.clip(Ds.CardShape).background(Ds.Card).padding(vertical = 12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Text(value, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Black, color = color)
        Text(label, style = MaterialTheme.typography.labelMedium, color = Nflix.Muted)
    }
}

@Composable
internal fun PhaseHeader(phase: RoadmapPhase, color: Color, current: Boolean) {
    Column(Modifier.padding(start = 20.dp, end = 20.dp, top = 18.dp, bottom = 8.dp).fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(10.dp).clip(CircleShape).background(color))
            Spacer(Modifier.width(10.dp))
            Text(phase.title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Black)
            if (current) {
                Spacer(Modifier.width(10.dp))
                Text(
                    "EN COURS", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold, color = Color.White,
                    modifier = Modifier.clip(RoundedCornerShape(50)).background(color).padding(horizontal = 8.dp, vertical = 3.dp),
                )
            }
            Spacer(Modifier.weight(1f))
            Text("${phase.doneCount}/${phase.items.size}", style = MaterialTheme.typography.labelLarge, color = Nflix.Muted)
        }
        if (phase.name.isNotBlank()) {
            Text(phase.name, style = MaterialTheme.typography.titleSmall, color = color, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(start = 20.dp, top = 2.dp))
        }
        Spacer(Modifier.height(8.dp))
        Box(Modifier.padding(start = 20.dp)) { AchievementProgressBar(phase.progress, color, height = 4.dp) }
    }
}

@Composable
internal fun RoadmapRow(item: RoadmapItem, color: Color) {
    val status = roadmapStatusLabel(item)
    Row(
        Modifier.padding(horizontal = 16.dp, vertical = 4.dp).fillMaxWidth().clip(Ds.CardShape).background(Ds.Card)
            .padding(horizontal = 14.dp, vertical = 14.dp)
            .semantics(mergeDescendants = true) { contentDescription = "${item.title}, $status" },
        verticalAlignment = Alignment.Top,
    ) {
        Box(Modifier.width(3.dp).height(38.dp).clip(RoundedCornerShape(50)).background(if (item.inProgress) Ongoing else color.copy(alpha = 0.7f)))
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(item.title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                if (item.inProgress) {
                    Icon(Icons.Rounded.Timelapse, null, tint = Ongoing, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("En cours", style = MaterialTheme.typography.labelMedium, color = Ongoing, fontWeight = FontWeight.Bold)
                }
            }
            if (item.description.isNotBlank()) {
                Spacer(Modifier.height(2.dp))
                Text(item.description, style = MaterialTheme.typography.bodyMedium, color = Nflix.Muted)
            }
            if (item.category.isNotBlank()) {
                Spacer(Modifier.height(6.dp))
                Text(item.category.uppercase(Locale.FRANCE), style = MaterialTheme.typography.labelSmall, color = color, fontWeight = FontWeight.Bold, letterSpacing = 0.8.sp)
            }
        }
    }
}

@Composable
private fun VersionHeader(version: String, count: Int) {
    Row(Modifier.padding(start = 20.dp, end = 20.dp, top = 18.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(if (version.isBlank()) "Autres" else "Version $version", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Black)
        Spacer(Modifier.weight(1f))
        Text("$count nouveauté${if (count > 1) "s" else ""}", style = MaterialTheme.typography.labelMedium, color = Nflix.Muted)
    }
}

@Composable
internal fun DeliveredRow(item: RoadmapItem) {
    Row(
        Modifier.padding(horizontal = 16.dp, vertical = 3.dp).fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(Nflix.Surface)
            .padding(horizontal = 14.dp, vertical = 12.dp)
            .semantics(mergeDescendants = true) { contentDescription = "${item.title}, livré" },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.Rounded.CheckCircle, null, tint = Done, modifier = Modifier.size(22.dp))
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(item.title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
            if (item.description.isNotBlank()) Text(item.description, style = MaterialTheme.typography.bodySmall, color = Nflix.Muted, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
    }
}
