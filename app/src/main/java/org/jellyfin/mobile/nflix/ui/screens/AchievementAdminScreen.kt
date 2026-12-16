package org.jellyfin.mobile.nflix.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Toll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import org.jellyfin.mobile.nflix.i18n.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.jellyfin.mobile.nflix.data.AchievementHub
import org.jellyfin.mobile.nflix.data.BadgeCondition
import org.jellyfin.mobile.nflix.data.CustomBadgeDraft
import org.jellyfin.mobile.nflix.data.FeatureConfig
import org.jellyfin.mobile.nflix.data.MetricCatalogue
import org.jellyfin.mobile.nflix.data.MetricOption
import org.jellyfin.mobile.nflix.data.PJ
import org.jellyfin.mobile.nflix.ui.ContentBottomPadding
import org.jellyfin.mobile.nflix.ui.LocalDeps
import org.jellyfin.mobile.nflix.ui.Nflix
import org.jellyfin.mobile.nflix.ui.rememberLoad
import org.jellyfin.mobile.nflix.ui.rememberReloader
import org.jellyfin.mobile.nflix.ui.value
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.OffsetDateTime
import java.time.ZoneId
import java.time.temporal.TemporalAdjusters

/*
 * Achievements 3.3: the admin page of the app. Settings, custom badges with several conditions
 * (any metric, including the Mira Connect subscription), challenges counted from their start with
 * a credit reward, quests, the built-in catalogue, members, webhook and audit log.
 */

private val AdminSections = listOf(
    "settings" to "Réglages", "badges" to "Badges", "challenges" to "Défis", "quests" to "Quêtes",
    "catalog" to "Catalogue", "members" to "Membres", "webhook" to "Webhook", "audit" to "Journal",
)

@Composable
fun AchievementAdminScreen() {
    val deps = LocalDeps.current
    val hub = remember(deps.api) { AchievementHub(deps.api) }
    val jellyfinAdmin = rememberLoad("is-admin") { deps.admin.isAdmin(it) }
    var section by rememberSaveable { mutableStateOf("settings") }
    Box(Modifier.fillMaxSize().background(Nflix.Night)) {
        Column(Modifier.fillMaxSize()) {
            Column(Modifier.statusBarsPadding().padding(start = 64.dp, top = 12.dp, end = 16.dp)) {
                Text("Gérer les succès", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Black)
                Text("Réservé aux administrateurs", style = MaterialTheme.typography.bodySmall, color = Nflix.Muted)
            }
            val allowed = achievementAdmin(jellyfinAdmin.value == true, deps.session.lastMethod, deps.session.miraGroups)
            if (jellyfinAdmin.value == null && jellyfinAdmin !is org.jellyfin.mobile.nflix.ui.Load.Failed) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { androidx.compose.material3.CircularProgressIndicator(color = Nflix.Red) }
            } else if (!allowed) {
                Box(Modifier.fillMaxSize().padding(32.dp), contentAlignment = Alignment.Center) { Text("Cette page est réservée aux administrateurs.", color = Nflix.Muted) }
            } else {
                LazyRow(contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(AdminSections, key = { it.first }) { (id, label) -> HubChip(label, section == id) { section = id } }
                }
                Box(Modifier.weight(1f)) {
                    when (section) {
                        "settings" -> AdminSettingsV2(hub)
                        "badges" -> AdminBadgesV2(hub)
                        "challenges" -> AdminChallengesV2(hub)
                        "quests" -> AdminQuestsSection(hub)
                        "catalog" -> AdminCatalog(hub)
                        "members" -> AdminMembers(hub)
                        "webhook" -> AdminWebhook(hub)
                        else -> AdminAudit(hub)
                    }
                }
            }
        }
        BackButton()
    }
}

// ------------------------------------------------------------------------------------- settings

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AdminSettingsV2(hub: AchievementHub) {
    val reloader = rememberReloader()
    val core = rememberLoad("ab-core", reloader = reloader) { hub.coreSettings() }
    val features = rememberLoad("ab-features", reloader = reloader) { hub.featureConfig() }
    val integrity = rememberLoad("ab-integrity", reloader = reloader) { hub.integrityConfig() }
    val (busy, message, run) = rememberActionRunner { reloader.reload() }
    var welcome by remember { mutableStateOf<String?>(null) }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = ContentBottomPadding)) {
        item("msg") { Banner(message) }
        core.value?.let { c ->
            item("core-title") { SectionTitle("Général", null) }
            item("enabled") { AdminSwitch("Succès activés", PJ.bool(c, "Enabled", true), !busy) { v -> run { hub.saveCoreSettings(mapOf("Enabled" to JsonPrimitive(v))) } } }
            item("toasts") { AdminSwitch("Annonce des badges débloqués", PJ.bool(c, "EnableUnlockToasts", true), !busy) { v -> run { hub.saveCoreSettings(mapOf("EnableUnlockToasts" to JsonPrimitive(v))) } } }
            item("min-play") {
                val current = PJ.int(c, "MinimumPlaySecondsForCompletion").takeIf { it > 0 } ?: 300
                SettingBlock("Durée minimale pour compter un titre", "Un titre compte quand il est regardé au moins ce temps.") {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf(60, 120, 300, 600, 900).forEach { s ->
                            HubChip("${s / 60} min", current == s) { if (!busy) run { hub.saveCoreSettings(mapOf("MinimumPlaySecondsForCompletion" to JsonPrimitive(s))) } }
                        }
                    }
                }
            }
            item("mira") {
                val groups = PJ.strings(c, "MiraGroups")
                SettingBlock(
                    "Abonnements Mira Connect",
                    if (groups.isEmpty()) "Aucune formule lue pour l'instant (synchronisation toutes les 30 minutes)."
                    else "Formules disponibles pour les badges : ${groups.joinToString(", ")}",
                ) {}
            }
        }
        features.value?.let { config ->
            item("feat-title") { SectionTitle("Fonctions", null) }
            items(FeatureConfig.FLAGS, key = { "f-" + it.first }) { (key, label) ->
                AdminSwitch(label, config.flag(key, !key.startsWith("Force")), !busy) { v -> run { hub.saveFeatureConfig(config, mapOf(key to JsonPrimitive(v))) } }
            }
            item("max-eq") {
                val max = config.number("MaxEquippedBadges").takeIf { it > 0 } ?: 5
                SettingBlock("Badges en vitrine", "Nombre maximum de badges exposés par profil.") {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf(3, 5, 8, 10).forEach { n -> HubChip("$n", max == n) { if (!busy) run { hub.saveFeatureConfig(config, mapOf("MaxEquippedBadges" to JsonPrimitive(n))) } } }
                    }
                }
            }
            item("welcome") {
                val text = welcome ?: config.text("WelcomeMessage")
                SettingBlock("Message d'accueil", "Affiché en haut de l'écran Succès.") {
                    OutlinedTextField(text, { welcome = it.take(200) }, Modifier.fillMaxWidth(), placeholder = { Text("Aucun message") })
                    if (welcome != null && welcome != config.text("WelcomeMessage")) {
                        TextButton(onClick = { run { hub.saveFeatureConfig(config, mapOf("WelcomeMessage" to JsonPrimitive(text.trim()))) }; welcome = null }, enabled = !busy) {
                            Text("Enregistrer le message", color = Nflix.Red)
                        }
                    }
                }
            }
        }
        integrity.value?.let { i ->
            item("int-title") { SectionTitle("Équité", "Protège contre les crédits gagnés trop vite") }
            item("cap") { AdminSwitch("Plafond de crédits par jour", PJ.bool(i, "EnableDailyCreditCap", true), !busy) { v -> run { hub.saveIntegrityConfig(i, mapOf("EnableDailyCreditCap" to JsonPrimitive(v))) } } }
            if (PJ.bool(i, "EnableDailyCreditCap", true)) item("cap-value") {
                val cap = PJ.int(i, "DailyCreditCap").takeIf { it > 0 } ?: 200
                SettingBlock("Crédits maximum par jour", null) {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf(100, 200, 500, 1000).forEach { n -> HubChip("$n", cap == n) { if (!busy) run { hub.saveIntegrityConfig(i, mapOf("DailyCreditCap" to JsonPrimitive(n))) } } }
                    }
                }
            }
            item("susp") { AdminSwitch("Signaler une activité suspecte", PJ.bool(i, "EnableSuspiciousActivityFlag", true), !busy) { v -> run { hub.saveIntegrityConfig(i, mapOf("EnableSuspiciousActivityFlag" to JsonPrimitive(v))) } } }
        }
        loadingState(core) { reloader.reload() }
    }
}

/** A sheet that cannot be swiped away while a save is running (one state for the whole sheet life). */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun rememberGuardedSheet(busy: Boolean): androidx.compose.material3.SheetState {
    val busyNow by androidx.compose.runtime.rememberUpdatedState(busy)
    val guard = remember { { value: androidx.compose.material3.SheetValue -> !busyNow || value != androidx.compose.material3.SheetValue.Hidden } }
    return rememberModalBottomSheetState(skipPartiallyExpanded = true, confirmValueChange = guard)
}

@Composable
private fun SettingBlock(title: String, subtitle: String?, content: @Composable () -> Unit) {
    Column(
        Modifier.padding(horizontal = 16.dp, vertical = 4.dp).fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(Nflix.Surface).padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(title, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
        subtitle?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = Nflix.Muted) }
        content()
    }
}

// ------------------------------------------------------------------------------------- custom badges

@Composable
private fun AdminBadgesV2(hub: AchievementHub) {
    val reloader = rememberReloader()
    val list = rememberLoad("ab-custom-v2", reloader = reloader) { hub.customBadgeDrafts() }
    val catalog = rememberLoad("ab-metric-catalog") { hub.metricCatalog() }.value
    val (busy, message, run) = rememberActionRunner { reloader.reload() }
    var editing by remember { mutableStateOf<CustomBadgeDraft?>(null) }
    var deleting by remember { mutableStateOf<CustomBadgeDraft?>(null) }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = ContentBottomPadding)) {
        item("msg") { Banner(message) }
        item("new") {
            Button(
                onClick = { editing = CustomBadgeDraft() }, enabled = catalog != null,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp).fillMaxWidth(),
                colors = ButtonDefaults.buttonColors(containerColor = Nflix.Red),
            ) { Icon(Icons.Rounded.Add, null); Spacer(Modifier.width(8.dp)); Text("Créer un badge") }
        }
        item("hint") { EmptyLine("Un badge peut combiner jusqu'à 8 conditions : titres regardés, genres, horaires, ancienneté, formule Mira Connect…") }
        list.value?.let { badges ->
            if (badges.isEmpty()) item("none") { EmptyLine("Aucun badge personnalisé.") }
            items(badges, key = { "cb-${it.id}" }) { b ->
                Row(
                    Modifier.padding(horizontal = 16.dp, vertical = 4.dp).fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(Nflix.Surface)
                        .clickable { editing = b }.padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    BadgePreviewIcon(b.icon, b.rarity, 44)
                    Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                        Text(b.name, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(conditionSummary(b, catalog), style = MaterialTheme.typography.bodySmall, color = Nflix.Muted, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        Text(rarityName(b.rarity) + if (b.enabled) "" else " · désactivé", style = MaterialTheme.typography.labelSmall, color = rarityColor(b.rarity))
                    }
                    Switch(b.enabled, { v -> run { hub.saveCustomBadge(b.copy(enabled = v)) } }, enabled = !busy, colors = SwitchDefaults.colors(checkedTrackColor = Nflix.Red))
                    IconButton(onClick = { deleting = b }, enabled = !busy) { Icon(Icons.Rounded.Delete, "Supprimer", tint = Nflix.Muted) }
                }
            }
        }
        loadingState(list) { reloader.reload() }
    }
    deleting?.let { b ->
        ConfirmDialog("Supprimer « ${b.name} » ?", "Le badge est retiré de tous les profils qui l'ont gagné. Cette action est définitive.", "Supprimer", { deleting = null }) {
            b.id?.let { id -> run { hub.deleteCustomBadge(id) } }
            deleting = null
        }
    }
    val draft = editing
    if (draft != null && catalog != null) {
        BadgeEditorSheet(draft, catalog, busy, onDismiss = { editing = null }) { saved ->
            run { hub.saveCustomBadge(saved).also { if (it.success) editing = null } }
        }
    }
}

private fun conditionSummary(b: CustomBadgeDraft, catalog: MetricCatalogue?): String {
    if (b.complex) return "Conditions avancées (créées ailleurs)"
    return b.conditions.joinToString(if (b.all) " et " else " ou ") { c ->
        val m = catalog?.find(c.metric)
        val param = c.parameter?.takeIf { it.isNotBlank() }?.let { p -> catalog?.choices(m?.parameter)?.firstOrNull { it.first == p }?.second ?: p }
        val label = m?.label ?: c.metric
        "$label${param?.let { " ($it)" } ?: ""} ≥ ${c.threshold}"
    }
}

@Composable
private fun BadgePreviewIcon(icon: String, rarity: String, size: Int) {
    val color = rarityColor(rarity)
    Box(
        Modifier.size(size.dp).clip(CircleShape).background(Brush.radialGradient(listOf(color.copy(alpha = 0.55f), color.copy(alpha = 0.12f))))
            .border(2.dp, color, CircleShape),
        contentAlignment = Alignment.Center,
    ) { Icon(badgeIconFor(icon), null, tint = Color.White, modifier = Modifier.size((size * 0.52f).dp)) }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun BadgeEditorSheet(start: CustomBadgeDraft, catalog: MetricCatalogue, busy: Boolean, onDismiss: () -> Unit, onSave: (CustomBadgeDraft) -> Unit) {
    var draft by remember(start) { mutableStateOf(start) }
    var picking by remember { mutableStateOf<Int?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    ModalBottomSheet(onDismissRequest = { if (!busy) onDismiss() }, containerColor = Nflix.Surface, sheetState = rememberGuardedSheet(busy)) {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).imePadding().padding(horizontal = 20.dp).padding(bottom = 32.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(if (start.id == null) "Nouveau badge" else "Modifier le badge", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Black)
            // Live preview
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(Nflix.Night).padding(14.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                BadgePreviewIcon(draft.icon, draft.rarity, 64)
                Column(Modifier.padding(start = 14.dp)) {
                    Text(draft.name.ifBlank { "Nom du badge" }, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    Text(draft.description.ifBlank { "Description visible par les membres" }, style = MaterialTheme.typography.bodySmall, color = Nflix.Muted, maxLines = 2)
                    Text(rarityName(draft.rarity), style = MaterialTheme.typography.labelSmall, color = rarityColor(draft.rarity), fontWeight = FontWeight.Bold)
                }
            }
            OutlinedTextField(draft.name, { draft = draft.copy(name = it.take(80)) }, Modifier.fillMaxWidth(), label = { Text("Nom") }, singleLine = true)
            OutlinedTextField(draft.description, { draft = draft.copy(description = it.take(300)) }, Modifier.fillMaxWidth(), label = { Text("Description") }, minLines = 2)
            Text("Icône", style = MaterialTheme.typography.labelLarge, color = Nflix.Muted)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                BadgeIcons.forEach { (name, vector) ->
                    val selected = draft.icon == name
                    Box(
                        Modifier.size(42.dp).clip(CircleShape).background(if (selected) rarityColor(draft.rarity).copy(alpha = 0.35f) else Nflix.SurfaceHigh)
                            .border(if (selected) 2.dp else 0.dp, if (selected) rarityColor(draft.rarity) else Color.Transparent, CircleShape)
                            .clickable { draft = draft.copy(icon = name) },
                        contentAlignment = Alignment.Center,
                    ) { Icon(vector, name, tint = if (selected) Color.White else Nflix.Muted, modifier = Modifier.size(22.dp)) }
                }
            }
            Text("Rareté", style = MaterialTheme.typography.labelLarge, color = Nflix.Muted)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                AchievementHub.RARITIES.forEach { r -> HubChip(rarityName(r), draft.rarity == r) { draft = draft.copy(rarity = r) } }
            }
            OutlinedTextField(draft.category, { draft = draft.copy(category = it.take(40)) }, Modifier.fillMaxWidth(), label = { Text("Catégorie") }, singleLine = true)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("Custom", "Mira Connect", "Famille", "Événement").forEach { c -> HubChip(categoryName(c).ifBlank { c }, draft.category == c) { draft = draft.copy(category = c) } }
            }
            if (draft.complex) {
                Text(
                    "Ce badge a des conditions imbriquées créées depuis la page web. Elles sont gardées tant que vous ne modifiez pas les conditions ci-dessous.",
                    style = MaterialTheme.typography.bodySmall, color = Nflix.Warning,
                )
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Conditions", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                if (draft.conditions.size > 1) {
                    HubChip("Toutes (ET)", draft.all) { draft = draft.copy(all = true) }
                    Spacer(Modifier.width(6.dp))
                    HubChip("Une seule (OU)", !draft.all) { draft = draft.copy(all = false) }
                }
            }
            draft.conditions.forEachIndexed { index, condition ->
                androidx.compose.runtime.key(condition.uid) { ConditionCard(
                    condition, catalog, canRemove = draft.conditions.size > 1,
                    onPickMetric = { picking = index },
                    onChange = { c -> draft = draft.copy(conditions = draft.conditions.toMutableList().also { it[index] = c }, complex = false) },
                    onRemove = { draft = draft.copy(conditions = draft.conditions.filterIndexed { i, _ -> i != index }, complex = false) },
                ) }
            }
            if (draft.conditions.size < 8) {
                OutlinedButton(onClick = { draft = draft.copy(conditions = draft.conditions + BadgeCondition("TotalItemsWatched", null, 10), complex = false) }, modifier = Modifier.fillMaxWidth()) {
                    Icon(Icons.Rounded.Add, null, tint = Nflix.Text); Spacer(Modifier.width(6.dp)); Text("Ajouter une condition", color = Nflix.Text)
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Badge actif", modifier = Modifier.weight(1f))
                Switch(draft.enabled, { draft = draft.copy(enabled = it) }, colors = SwitchDefaults.colors(checkedTrackColor = Nflix.Red))
            }
            error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            Button(
                onClick = {
                    error = validateDraft(draft, catalog)
                    if (error == null) onSave(draft)
                },
                enabled = !busy, modifier = Modifier.fillMaxWidth(), colors = ButtonDefaults.buttonColors(containerColor = Nflix.Red),
            ) { Text(if (start.id == null) "Créer le badge" else "Enregistrer") }
        }
    }
    picking?.let { index ->
        MetricPickerDialog(catalog, challengeOnly = false, onDismiss = { picking = null }) { metric ->
            val updated = draft.conditions.toMutableList()
            updated[index] = BadgeCondition(metric.id, catalog.choices(metric.parameter).firstOrNull()?.first, if (metric.id == "MiraPlanMember") 1 else updated[index].threshold)
            draft = draft.copy(conditions = updated, complex = false)
            picking = null
        }
    }
}

private fun validateDraft(d: CustomBadgeDraft, catalog: MetricCatalogue): String? = when {
    d.name.isBlank() -> "Donnez un nom au badge."
    d.conditions.any { c -> catalog.find(c.metric)?.parameter != null && c.parameter.isNullOrBlank() } -> "Choisissez une valeur pour chaque condition qui en demande une."
    d.conditions.any { it.threshold < 1 && it.metric != "MiraPlanMember" } -> "Chaque seuil doit être au moins 1."
    else -> null
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ConditionCard(
    condition: BadgeCondition,
    catalog: MetricCatalogue,
    canRemove: Boolean,
    onPickMetric: () -> Unit,
    onChange: (BadgeCondition) -> Unit,
    onRemove: () -> Unit,
) {
    val metric = catalog.find(condition.metric)
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(Nflix.Night).padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(
                Modifier.weight(1f).clip(RoundedCornerShape(12.dp)).background(Nflix.SurfaceHigh).clickable(onClick = onPickMetric).padding(10.dp),
            ) {
                Text(catalog.groupOf(condition.metric) ?: "Métrique", style = MaterialTheme.typography.labelSmall, color = Nflix.Muted)
                Text(metric?.label ?: condition.metric, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
            }
            if (canRemove) IconButton(onClick = onRemove) { Icon(Icons.Rounded.Close, "Retirer la condition", tint = Nflix.Muted) }
        }
        metric?.parameter?.let { kind ->
            val choices = catalog.choices(kind)
            Text(metric.parameterLabel ?: "Valeur", style = MaterialTheme.typography.labelMedium, color = Nflix.Muted)
            if (kind == "mira-group" && choices.isEmpty()) {
                Text("Aucune formule Mira lue pour l'instant : saisissez le nom du groupe (ex. plan_premium).", style = MaterialTheme.typography.bodySmall, color = Nflix.Warning)
            }
            if (choices.isNotEmpty()) {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(choices, key = { "p-" + it.first }) { (value, label) -> HubChip(label, condition.parameter == value) { onChange(condition.copy(parameter = value)) } }
                }
            }
            if (kind != "day") {
                OutlinedTextField(
                    condition.parameter.orEmpty(), { onChange(condition.copy(parameter = it.take(120))) }, Modifier.fillMaxWidth(),
                    singleLine = true, placeholder = { Text("Ou tapez une valeur") },
                )
            }
        }
        if (condition.metric == "MiraPlanMember") {
            Text("Le badge se débloque dès que le membre a cette formule Mira Connect.", style = MaterialTheme.typography.bodySmall, color = Nflix.Muted)
        } else {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Au moins", modifier = Modifier.padding(end = 10.dp))
                var text by remember(condition.metric) { mutableStateOf(condition.threshold.toString()) }
                OutlinedTextField(
                    // An empty or zero field saves as 0, which the editor refuses: never a stale number.
                    text, { v -> text = v.filter(Char::isDigit).take(7); onChange(condition.copy(threshold = text.toIntOrNull() ?: 0)) },
                    Modifier.width(120.dp), singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    isError = text.toIntOrNull()?.let { it < 1 } ?: true,
                )
                Text(metric?.unit.orEmpty(), modifier = Modifier.padding(start = 10.dp), color = Nflix.Muted)
            }
        }
    }
}

@Composable
private fun MetricPickerDialog(catalog: MetricCatalogue, challengeOnly: Boolean, onDismiss: () -> Unit, onPick: (MetricOption) -> Unit) {
    var query by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = Nflix.SurfaceHigh,
        title = { Text("Que faut-il mesurer ?") },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Fermer", color = Nflix.Red) } },
        text = {
            Column {
                OutlinedTextField(query, { query = it }, Modifier.fillMaxWidth(), singleLine = true, leadingIcon = { Icon(Icons.Rounded.Search, null) }, placeholder = { Text("Rechercher") })
                Spacer(Modifier.height(8.dp))
                LazyColumn(Modifier.heightIn(max = 420.dp)) {
                    catalog.groups.forEach { group ->
                        val metrics = group.metrics.filter { (!challengeOnly || it.usableInChallenge) && (query.isBlank() || it.label.contains(query.trim(), true) || group.name.contains(query.trim(), true)) }
                        if (metrics.isNotEmpty()) {
                            item("g-${group.name}") { Text(group.name, style = MaterialTheme.typography.labelLarge, color = Nflix.Red, modifier = Modifier.padding(top = 12.dp, bottom = 4.dp)) }
                            items(metrics, key = { "m-${group.name}-${it.id}" }) { m ->
                                Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).clickable { onPick(m) }.padding(vertical = 8.dp, horizontal = 6.dp)) {
                                    Text(m.label, style = MaterialTheme.typography.bodyMedium)
                                    m.parameterLabel?.let { Text("Choix : ${it.lowercase()}", style = MaterialTheme.typography.labelSmall, color = Nflix.Muted) }
                                }
                            }
                        }
                    }
                }
            }
        },
    )
}

// ------------------------------------------------------------------------------------- challenges

/** A challenge as the editor sees it; [raw] keeps fields the app does not edit. */
private data class ChallengeDraft(
    val id: String? = null,
    val title: String = "",
    val description: String = "",
    val icon: String = "emoji_events",
    val rarity: String = "Rare",
    val metric: String = "TotalItemsWatched",
    val parameter: String? = null,
    val target: Int = 5,
    val start: OffsetDateTime = OffsetDateTime.now(),
    val end: OffsetDateTime = OffsetDateTime.now().plusDays(7),
    val reward: Int = 100,
    val raw: JsonObject? = null,
) {
    fun toJson(): JsonObject {
        val base = raw?.filterKeys { k -> k !in setOf("Id", "Key", "Title", "Description", "Icon", "Rarity", "Metric", "MetricParameter", "TargetValue", "ChallengeStart", "ChallengeEnd", "RewardScore", "CountFromStart", "IsChallenge", "Category", "RarityLabel") }.orEmpty()
        val id = this.id ?: ("nflix-challenge-" + System.currentTimeMillis().toString(36))
        return JsonObject(
            base + buildJsonObject {
                put("Id", id)
                put("Key", id)
                put("Title", title.trim())
                put("Description", description.trim())
                put("Icon", icon)
                put("Rarity", rarity)
                put("Category", "Challenge")
                put("Metric", metric)
                parameter?.takeIf { it.isNotBlank() }?.let { put("MetricParameter", it.trim()) }
                put("TargetValue", target.coerceIn(1, 1_000_000))
                put("IsChallenge", true)
                // Saved from this editor, a challenge always counts from its start (as the editor says).
                put("CountFromStart", true)
                put("RewardScore", reward.coerceIn(0, 100_000))
                put("ChallengeStart", start.toString())
                put("ChallengeEnd", end.toString())
            },
        )
    }

    companion object {
        fun parse(o: JsonObject): ChallengeDraft {
            fun date(key: String) = PJ.str(o, key)?.let { runCatching { OffsetDateTime.parse(it) }.getOrNull() }
            return ChallengeDraft(
                id = PJ.str(o, "Id") ?: PJ.str(o, "Key"),
                title = PJ.str(o, "Title").orEmpty(),
                description = PJ.str(o, "Description").orEmpty(),
                icon = PJ.str(o, "Icon") ?: "emoji_events",
                rarity = PJ.str(o, "Rarity") ?: "Rare",
                metric = PJ.str(o, "Metric") ?: "TotalItemsWatched",
                parameter = PJ.str(o, "MetricParameter"),
                target = PJ.int(o, "TargetValue").coerceAtLeast(1),
                start = date("ChallengeStart") ?: OffsetDateTime.now(),
                end = date("ChallengeEnd") ?: OffsetDateTime.now().plusDays(7),
                reward = PJ.int(o, "RewardScore"),
                raw = o,
            )
        }
    }
}

@Composable
private fun AdminChallengesV2(hub: AchievementHub) {
    val reloader = rememberReloader()
    val load = rememberLoad("ab-challenges", reloader = reloader) { hub.challenges() }
    val catalog = rememberLoad("ab-metric-catalog") { hub.metricCatalog() }.value
    val (busy, message, run) = rememberActionRunner { reloader.reload() }
    var editing by remember { mutableStateOf<ChallengeDraft?>(null) }
    var removing by remember { mutableStateOf<JsonObject?>(null) }
    val now = OffsetDateTime.now()
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = ContentBottomPadding)) {
        item("msg") { Banner(message) }
        item("new") {
            Button(
                onClick = { editing = ChallengeDraft() }, enabled = catalog != null,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp).fillMaxWidth(),
                colors = ButtonDefaults.buttonColors(containerColor = Nflix.Red),
            ) { Icon(Icons.Rounded.Add, null); Spacer(Modifier.width(8.dp)); Text("Lancer un défi") }
        }
        item("hint") { EmptyLine("Un défi ne compte que ce que les membres font entre son début et sa fin. Ceux qui le réussissent gagnent un badge et des crédits.") }
        load.value?.let { list ->
            if (list.isEmpty()) item("none") { EmptyLine("Aucun défi.") }
            items(list.mapIndexed { i, o -> i to o }, key = { (i, o) -> "ch-$i-" + (PJ.str(o, "Id") ?: "") }) { (_, o) ->
                val d = ChallengeDraft.parse(o)
                val status = when { d.start > now -> "À venir"; d.end < now -> "Terminé"; else -> "En cours" }
                Row(
                    Modifier.padding(horizontal = 16.dp, vertical = 4.dp).fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(Nflix.Surface)
                        .clickable { editing = d }.padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    BadgePreviewIcon(d.icon, d.rarity, 44)
                    Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                        Text(d.title.ifBlank { "Défi" }, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(
                            "$status · ${catalog?.find(d.metric)?.label ?: d.metric} : ${d.target}" + if (d.reward > 0) " · +${d.reward} crédits" else "",
                            style = MaterialTheme.typography.bodySmall, color = Nflix.Muted, maxLines = 2,
                        )
                        Text("${d.start.toLocalDate().format(ShortDate)} → ${d.end.toLocalDate().format(ShortDate)}", style = MaterialTheme.typography.labelSmall, color = Nflix.Muted)
                    }
                    IconButton(onClick = { editing = d }, enabled = !busy) { Icon(Icons.Rounded.Edit, "Modifier", tint = Nflix.Muted) }
                    IconButton(onClick = { removing = o }, enabled = !busy) { Icon(Icons.Rounded.Delete, "Retirer", tint = Nflix.Muted) }
                }
            }
        }
        loadingState(load) { reloader.reload() }
    }
    val current = load.value
    removing?.let { o ->
        ConfirmDialog("Retirer ce défi ?", "Il disparaît pour tous les membres. Ceux qui l'ont réussi gardent leur badge.", "Retirer", { removing = null }) {
            current?.let { list -> run { hub.saveChallenges(list.filter { it !== o }) } }
            removing = null
        }
    }
    val draft = editing
    if (draft != null && catalog != null && current != null) {
        ChallengeEditorSheet(draft, catalog, busy, onDismiss = { editing = null }) { saved ->
            val json = saved.toJson()
            val next = if (saved.id == null) current + json else current.map { if ((PJ.str(it, "Id") ?: PJ.str(it, "Key")) == saved.id) json else it }
            run { hub.saveChallenges(next).also { if (it.success) editing = null } }
        }
    }
}

private val ShortDate = java.time.format.DateTimeFormatter.ofPattern("d MMM", org.jellyfin.mobile.nflix.i18n.I18n.locale)

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun ChallengeEditorSheet(start: ChallengeDraft, catalog: MetricCatalogue, busy: Boolean, onDismiss: () -> Unit, onSave: (ChallengeDraft) -> Unit) {
    var draft by remember(start) { mutableStateOf(start) }
    var picking by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val zone = ZoneId.systemDefault()
    val metric = catalog.find(draft.metric)
    val days = java.time.Duration.between(draft.start, draft.end).toDays().coerceAtLeast(1)
    ModalBottomSheet(onDismissRequest = { if (!busy) onDismiss() }, containerColor = Nflix.Surface, sheetState = rememberGuardedSheet(busy)) {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).imePadding().padding(horizontal = 20.dp).padding(bottom = 32.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(if (start.id == null) "Nouveau défi" else "Modifier le défi", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Black)
            OutlinedTextField(draft.title, { draft = draft.copy(title = it.take(80)) }, Modifier.fillMaxWidth(), label = { Text("Titre") }, singleLine = true)
            OutlinedTextField(draft.description, { draft = draft.copy(description = it.take(300)) }, Modifier.fillMaxWidth(), label = { Text("Description (facultatif)") }, minLines = 2)
            Text("Objectif", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(Nflix.SurfaceHigh).clickable { picking = true }.padding(12.dp)) {
                Text(catalog.groupOf(draft.metric) ?: "Métrique", style = MaterialTheme.typography.labelSmall, color = Nflix.Muted)
                Text(metric?.label ?: draft.metric, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
            }
            metric?.parameter?.let { kind ->
                val choices = catalog.choices(kind)
                if (choices.isNotEmpty()) {
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        items(choices, key = { "p-" + it.first }) { (value, label) -> HubChip(label, draft.parameter == value) { draft = draft.copy(parameter = value) } }
                    }
                }
                if (kind != "day") OutlinedTextField(draft.parameter.orEmpty(), { draft = draft.copy(parameter = it.take(120)) }, Modifier.fillMaxWidth(), singleLine = true, label = { Text(metric.parameterLabel ?: "Valeur") })
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("À atteindre", modifier = Modifier.padding(end = 10.dp))
                var targetText by remember { mutableStateOf(draft.target.toString()) }
                OutlinedTextField(
                    targetText, { v -> targetText = v.filter(Char::isDigit).take(7); draft = draft.copy(target = targetText.toIntOrNull() ?: 0) },
                    Modifier.width(120.dp), singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    isError = targetText.toIntOrNull()?.let { it < 1 } ?: true,
                )
                Text(metric?.unit.orEmpty(), modifier = Modifier.padding(start = 10.dp), color = Nflix.Muted)
            }
            Text("Dates", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            Text("Début", style = MaterialTheme.typography.labelLarge, color = Nflix.Muted)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                val today = LocalDate.now(zone)
                val options = listOf(
                    "Maintenant" to OffsetDateTime.now(),
                    "Demain" to today.plusDays(1).atStartOfDay(zone).toOffsetDateTime(),
                    "Lundi prochain" to today.with(TemporalAdjusters.next(DayOfWeek.MONDAY)).atStartOfDay(zone).toOffsetDateTime(),
                    "1er du mois prochain" to today.with(TemporalAdjusters.firstDayOfNextMonth()).atStartOfDay(zone).toOffsetDateTime(),
                )
                options.forEach { (label, at) ->
                    val selected = kotlin.math.abs(java.time.Duration.between(draft.start, at).toMinutes()) < 5
                    HubChip(label, selected) { draft = draft.copy(start = at, end = at.plusDays(days)) }
                }
            }
            Text("Durée", style = MaterialTheme.typography.labelLarge, color = Nflix.Muted)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(1L to "1 jour", 3L to "3 jours", 7L to "1 semaine", 14L to "2 semaines", 30L to "1 mois").forEach { (n, label) ->
                    HubChip(label, days == n) { draft = draft.copy(end = draft.start.plusDays(n)) }
                }
            }
            Text("Du ${draft.start.atZoneSameInstant(zone).format(LongDate)} au ${draft.end.atZoneSameInstant(zone).format(LongDate)}", style = MaterialTheme.typography.bodySmall, color = Nflix.Muted)
            Text("Récompense", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(0, 50, 100, 250, 500, 1000).forEach { n -> HubChip(if (n == 0) "Aucune" else "$n crédits", draft.reward == n) { draft = draft.copy(reward = n) } }
            }
            Text("Badge du défi", style = MaterialTheme.typography.labelLarge, color = Nflix.Muted)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                BadgeIcons.take(18).forEach { (name, vector) ->
                    val selected = draft.icon == name
                    Box(
                        Modifier.size(40.dp).clip(CircleShape).background(if (selected) rarityColor(draft.rarity).copy(alpha = 0.35f) else Nflix.SurfaceHigh).clickable { draft = draft.copy(icon = name) },
                        contentAlignment = Alignment.Center,
                    ) { Icon(vector, name, tint = if (selected) Color.White else Nflix.Muted, modifier = Modifier.size(20.dp)) }
                }
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                AchievementHub.RARITIES.forEach { r -> HubChip(rarityName(r), draft.rarity == r) { draft = draft.copy(rarity = r) } }
            }
            Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(Nflix.Warning.copy(alpha = 0.12f)).padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.Toll, null, tint = Nflix.Warning)
                Spacer(Modifier.width(10.dp))
                Text("Seul ce qui est fait pendant le défi compte, pour tout le monde à égalité.", style = MaterialTheme.typography.bodySmall)
            }
            error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            Button(
                onClick = {
                    error = when {
                        draft.title.isBlank() -> "Donnez un titre au défi."
                        draft.target < 1 -> "L'objectif doit être au moins 1."
                        metric?.parameter != null && draft.parameter.isNullOrBlank() -> "Choisissez une valeur pour l'objectif."
                        !draft.end.isAfter(draft.start) -> "La fin doit être après le début."
                        (start.id == null || draft.end != start.end) && draft.end.isBefore(OffsetDateTime.now()) -> "Ce défi serait déjà terminé."
                        else -> null
                    }
                    if (error == null) onSave(draft)
                },
                enabled = !busy, modifier = Modifier.fillMaxWidth(), colors = ButtonDefaults.buttonColors(containerColor = Nflix.Red),
            ) { Text(if (start.id == null) "Lancer le défi" else "Enregistrer") }
        }
    }
    if (picking) {
        MetricPickerDialog(catalog, challengeOnly = true, onDismiss = { picking = false }) { m ->
            draft = draft.copy(metric = m.id, parameter = catalog.choices(m.parameter).firstOrNull()?.first)
            picking = false
        }
    }
}

private val LongDate = java.time.format.DateTimeFormatter.ofPattern("EEEE d MMMM '" + org.jellyfin.mobile.nflix.i18n.I18n.at + "' HH'h'mm", org.jellyfin.mobile.nflix.i18n.I18n.locale)
