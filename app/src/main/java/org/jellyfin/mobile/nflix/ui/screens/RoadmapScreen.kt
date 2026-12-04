package org.jellyfin.mobile.nflix.ui.screens

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.RadioButtonUnchecked
import androidx.compose.material.icons.rounded.Timelapse
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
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
private val PhaseColors = listOf(Color(0xFFE50914), Color(0xFF6CB6FF), Color(0xFFB388FF))

private enum class RoadmapFilter(val label: String) { All("Tout"), Planned("Prévu"), Ongoing("En cours"), Done("Ajouté") }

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
    var filter by rememberSaveable { mutableStateOf(RoadmapFilter.All) }
    var open by rememberSaveable { mutableStateOf<Int?>(null) }
    val expanded = open ?: plan.currentPhase

    Box(Modifier.fillMaxSize().background(Nflix.Night)) {
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = ContentBottomPadding)) {
            item("header") { RoadmapHeader(plan, source) }
            item("filters") {
                LazyRow(contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(RoadmapFilter.entries.toList(), key = { it.name }) { f ->
                        val count = when (f) {
                            RoadmapFilter.All -> plan.total
                            RoadmapFilter.Planned -> plan.total - plan.doneCount - plan.inProgressCount
                            RoadmapFilter.Ongoing -> plan.inProgressCount
                            RoadmapFilter.Done -> plan.doneCount
                        }
                        HubChip("${f.label} ($count)", filter == f) { filter = f }
                    }
                }
            }
            plan.phases.forEachIndexed { index, phase ->
                val color = PhaseColors[index % PhaseColors.size]
                val shown = phase.items.filter { item ->
                    when (filter) {
                        RoadmapFilter.All -> true
                        RoadmapFilter.Planned -> !item.done && !item.inProgress
                        RoadmapFilter.Ongoing -> item.inProgress
                        RoadmapFilter.Done -> item.done
                    }
                }
                val isOpen = filter != RoadmapFilter.All || expanded == phase.id
                item("phase-${phase.id}") {
                    PhaseHeader(phase, color, current = phase.id == plan.currentPhase, open = isOpen) {
                        if (filter == RoadmapFilter.All) open = if (expanded == phase.id) -1 else phase.id
                    }
                }
                if (isOpen) {
                    if (shown.isEmpty()) {
                        item("empty-${phase.id}") { EmptyLine("Rien ici pour le moment.") }
                    }
                    items(shown, key = { "item-${phase.id}-${it.id}" }) { item -> RoadmapRow(item, color) }
                }
            }
            item("footer") {
                Text(
                    "Ce plan évolue : l'ordre peut changer selon vos retours. Une fonctionnalité est cochée dès qu'elle arrive dans l'app.",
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
            .background(Brush.verticalGradient(listOf(Nflix.Red.copy(alpha = 0.32f), Nflix.Night)))
            .statusBarsPadding().padding(start = 20.dp, end = 20.dp, top = 56.dp, bottom = 8.dp),
    ) {
        Text("Plan d'évolution", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Black)
        if (plan.intro.isNotBlank()) {
            Spacer(Modifier.height(4.dp))
            Text(plan.intro, style = MaterialTheme.typography.bodyMedium, color = Nflix.Muted)
        }
        Spacer(Modifier.height(16.dp))
        Row(verticalAlignment = Alignment.Bottom) {
            Text("${plan.doneCount}", style = MaterialTheme.typography.displaySmall, fontWeight = FontWeight.Black)
            Text(" / ${plan.total} ajoutées", style = MaterialTheme.typography.titleMedium, color = Nflix.Muted, modifier = Modifier.padding(bottom = 6.dp))
            Spacer(Modifier.weight(1f))
            if (plan.inProgressCount > 0) {
                Text("${plan.inProgressCount} en cours", style = MaterialTheme.typography.labelLarge, color = Ongoing, modifier = Modifier.padding(bottom = 8.dp))
            }
        }
        Spacer(Modifier.height(8.dp))
        AchievementProgressBar(progress, Done, height = 8.dp)
        Spacer(Modifier.height(8.dp))
        val updated = plan.updated?.let { runCatching { LocalDate.parse(it) }.getOrNull() }?.let { d ->
            (if (d.dayOfMonth == 1) "1er " else "${d.dayOfMonth} ") + d.format(DateTimeFormatter.ofPattern("MMMM yyyy", Locale.FRANCE))
        }
        val origin = when (source) {
            RoadmapRepository.Source.Server -> null
            RoadmapRepository.Source.Saved -> "serveur injoignable : dernière version enregistrée"
            RoadmapRepository.Source.Bundled -> "serveur injoignable : version incluse dans l'app"
        }
        Text(
            listOfNotNull(updated?.let { "Mis à jour le $it" }, origin).joinToString(" · "),
            style = MaterialTheme.typography.labelSmall, color = Nflix.Muted,
        )
    }
}

@Composable
internal fun PhaseHeader(phase: RoadmapPhase, color: Color, current: Boolean, open: Boolean, onClick: () -> Unit) {
    val shape = RoundedCornerShape(18.dp)
    Column(
        Modifier.padding(horizontal = 16.dp, vertical = 6.dp).fillMaxWidth().clip(shape)
            .background(Brush.linearGradient(listOf(color.copy(alpha = 0.22f), Nflix.Surface)))
            .border(1.dp, color.copy(alpha = if (current) 0.6f else 0.18f), shape)
            .clickable(onClick = onClick).padding(16.dp).animateContentSize(),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(36.dp).clip(CircleShape).background(color), contentAlignment = Alignment.Center) {
                Text("${phase.id}", fontWeight = FontWeight.Black, color = Color.White)
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(phase.title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Black)
                    if (current) {
                        Spacer(Modifier.width(8.dp))
                        Text(
                            "EN COURS", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold, color = Color.White,
                            modifier = Modifier.clip(RoundedCornerShape(50)).background(color).padding(horizontal = 8.dp, vertical = 2.dp),
                        )
                    }
                }
                Text(listOf(phase.name, phase.subtitle).filter { it.isNotBlank() }.joinToString(" · "), style = MaterialTheme.typography.bodySmall, color = Nflix.Muted)
            }
            Icon(if (open) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore, if (open) "Replier" else "Déplier", tint = Nflix.Muted)
        }
        Spacer(Modifier.height(12.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.weight(1f)) { AchievementProgressBar(phase.progress, color, height = 6.dp) }
            Spacer(Modifier.width(10.dp))
            Text("${phase.doneCount}/${phase.items.size}", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
        }
    }
}

@Composable
internal fun RoadmapRow(item: RoadmapItem, color: Color) {
    val status = roadmapStatusLabel(item)
    Row(
        Modifier.padding(start = 28.dp, end = 16.dp, top = 3.dp, bottom = 3.dp).fillMaxWidth().clip(RoundedCornerShape(14.dp))
            .background(if (item.done) Done.copy(alpha = 0.08f) else Nflix.Surface).padding(12.dp)
            .semantics(mergeDescendants = true) { contentDescription = "${item.title}, $status" },
        verticalAlignment = Alignment.Top,
    ) {
        Icon(
            when {
                item.done -> Icons.Rounded.CheckCircle
                item.inProgress -> Icons.Rounded.Timelapse
                else -> Icons.Rounded.RadioButtonUnchecked
            },
            null,
            tint = when {
                item.done -> Done
                item.inProgress -> Ongoing
                else -> Nflix.Muted
            },
            modifier = Modifier.size(24.dp),
        )
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(
                item.title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold,
            )
            if (item.description.isNotBlank()) {
                Text(item.description, style = MaterialTheme.typography.bodySmall, color = Nflix.Muted)
            }
            Spacer(Modifier.height(6.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                if (item.category.isNotBlank()) Tag(item.category, color)
                Tag(status, if (item.done) Done else if (item.inProgress) Ongoing else Nflix.Muted)
            }
        }
    }
}

@Composable
private fun Tag(text: String, color: Color) {
    Text(
        text, style = MaterialTheme.typography.labelSmall, color = color, fontWeight = FontWeight.SemiBold,
        modifier = Modifier.clip(RoundedCornerShape(50)).background(color.copy(alpha = 0.14f)).padding(horizontal = 8.dp, vertical = 2.dp),
    )
}
