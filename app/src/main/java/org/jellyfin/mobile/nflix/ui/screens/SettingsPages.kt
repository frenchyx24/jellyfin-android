package org.jellyfin.mobile.nflix.ui.screens

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.Brightness6
import androidx.compose.material.icons.rounded.Celebration
import androidx.compose.material.icons.rounded.ClosedCaption
import androidx.compose.material.icons.rounded.CloudUpload
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.DataSaverOn
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.FastForward
import androidx.compose.material.icons.rounded.FormatSize
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.NewReleases
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.RecordVoiceOver
import androidx.compose.material.icons.rounded.School
import androidx.compose.material.icons.rounded.ScreenRotation
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.SmartDisplay
import androidx.compose.material.icons.rounded.Subtitles
import androidx.compose.material.icons.rounded.SwipeRight
import androidx.compose.material.icons.rounded.SwipeVertical
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material.icons.rounded.Tv
import androidx.compose.material.icons.rounded.VideoLibrary
import androidx.compose.material.icons.rounded.VolumeUp
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.content.edit
import java.text.Normalizer
import kotlinx.coroutines.launch
import org.jellyfin.mobile.BuildConfig
import org.jellyfin.mobile.nflix.i18n.I18n
import org.jellyfin.mobile.nflix.i18n.Text
import org.jellyfin.mobile.nflix.i18n.tr
import org.jellyfin.mobile.nflix.playback.PlaybackMemory
import org.jellyfin.mobile.nflix.playback.PlaybackPrefs
import org.jellyfin.mobile.nflix.ui.ContentBottomPadding
import org.jellyfin.mobile.nflix.ui.LocalDeps
import org.jellyfin.mobile.nflix.ui.LocalNavigator
import org.jellyfin.mobile.nflix.ui.NflixSeason
import org.jellyfin.mobile.nflix.ui.Route
import org.jellyfin.mobile.nflix.ui.design.Ds
import org.jellyfin.mobile.nflix.ui.design.FillChips
import org.jellyfin.mobile.nflix.ui.design.GroupCard
import org.jellyfin.mobile.nflix.ui.design.GroupDivider
import org.jellyfin.mobile.nflix.ui.design.GroupRow
import org.jellyfin.mobile.nflix.ui.design.GroupSwitchRow
import org.jellyfin.mobile.nflix.ui.design.NflixCard
import org.jellyfin.mobile.nflix.ui.design.PageHeader
import org.jellyfin.mobile.nflix.ui.design.redGlow
import org.jellyfin.mobile.utils.Constants

internal enum class SettingsSection(val id: String, val label: String, val icon: ImageVector) {
    Look("apparence", "Apparence", Icons.Rounded.Palette),
    Player("lecteur", "Lecteur vidéo", Icons.Rounded.SmartDisplay),
    Sound("son", "Son et sous-titres", Icons.Rounded.VolumeUp),
    Data("donnees", "Données et qualité", Icons.Rounded.DataSaverOn),
    Alerts("notifications", "Notifications", Icons.Rounded.NotificationsActive),
    Devices("appareils", "Appareils", Icons.Rounded.Tv),
    Backup("sauvegarde", "Sauvegarde", Icons.Rounded.CloudUpload),
    App("application", "Application", Icons.Rounded.Apps),
}

/** One setting: what the search reads, and the row that changes it. */
internal class Setting(val section: SettingsSection, val title: String, val keywords: String, val row: @Composable () -> Unit)

/** Lower case without accents, so "securite" finds "Sécurité". */
internal fun searchFold(text: String): String =
    Normalizer.normalize(text, Normalizer.Form.NFD).replace(Regex("\\p{Mn}+"), "").lowercase()

/** Every word of [query] must be somewhere in one of the [texts]. */
internal fun settingMatches(query: String, vararg texts: String): Boolean {
    val haystack = searchFold(texts.joinToString(" "))
    return searchFold(query).split(' ').filter { it.isNotBlank() }.all { it in haystack }
}

@Composable
private fun SwitchSetting(icon: ImageVector, title: String, subtitle: String, checked: Boolean, enabled: Boolean = true, onChange: (Boolean) -> Unit) {
    GroupSwitchRow(icon, title, checked, onChange, subtitle = subtitle, enabled = enabled, subtitleLines = 4)
}

@Composable
private fun <T> ChoiceSetting(icon: ImageVector, title: String, subtitle: String, options: List<Pair<T, String>>, selected: T, perRow: Int = options.size, onSelect: (T) -> Unit) {
    Column(Modifier.fillMaxWidth().padding(bottom = 10.dp)) {
        GroupRow(icon, title, subtitle = subtitle, subtitleLines = 4)
        FillChips(options, options.firstOrNull { it.first == selected }, { it.second }, { onSelect(it.first) }, perRow = perRow)
    }
}

@Composable
private fun LinkSetting(icon: ImageVector, title: String, subtitle: String, external: Boolean = false, onClick: () -> Unit) {
    GroupRow(
        icon, title, subtitle = subtitle, subtitleLines = 4, onClick = onClick,
        trailing = if (external) { { Icon(Icons.AutoMirrored.Rounded.OpenInNew, null, tint = Ds.Secondary, modifier = Modifier.size(18.dp)) } } else null,
    )
}

/** Every app setting, in the order of the category pages. Same preference keys as before. */
@Composable
private fun rememberSettings(): List<Setting> {
    val deps = LocalDeps.current
    val navigator = LocalNavigator.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val prefs = remember { context.getSharedPreferences("${context.packageName}_preferences", Context.MODE_PRIVATE) }
    fun bool(key: String, default: Boolean) = prefs.getBoolean(key, default)
    var landscape by remember { mutableStateOf(bool(Constants.PREF_EXOPLAYER_START_LANDSCAPE_VIDEO_IN_LANDSCAPE, false)) }
    var swipe by remember { mutableStateOf(bool(Constants.PREF_EXOPLAYER_ALLOW_SWIPE_GESTURES, true)) }
    var brightness by remember { mutableStateOf(bool(Constants.PREF_EXOPLAYER_REMEMBER_BRIGHTNESS, false)) }
    var speedUp by remember { mutableStateOf(bool(Constants.PREF_EXOPLAYER_ALLOW_PRESS_SPEED_UP, true)) }
    var background by remember { mutableStateOf(bool(Constants.PREF_EXOPLAYER_ALLOW_BACKGROUND_AUDIO, false)) }
    var horizontal by remember { mutableStateOf(bool(Constants.PREF_EXOPLAYER_ALLOW_HORIZONTAL_GESTURE, true)) }
    var ass by remember { mutableStateOf(bool(Constants.PREF_EXOPLAYER_DIRECT_PLAY_ASS, true)) }
    var buffer by remember { mutableStateOf(prefs.getString(Constants.PREF_EXOPLAYER_NETWORK_BUFFER, Constants.NETWORK_BUFFER_AUTO) ?: Constants.NETWORK_BUFFER_AUTO) }
    var dismissible by remember { mutableStateOf(bool(Constants.PREF_MUSIC_NOTIFICATION_ALWAYS_DISMISSIBLE, false)) }
    var download by remember { mutableStateOf(prefs.getInt(Constants.PREF_DOWNLOAD_METHOD, 0).coerceIn(0, 2)) }
    var ask by remember { mutableStateOf(PlaybackPrefs.alwaysAsk) }
    var seek by remember { mutableStateOf(PlaybackPrefs.doubleTapSeek) }
    var amoled by remember { mutableStateOf(PlaybackPrefs.amoledBlack) }
    var textScale by remember { mutableStateOf(PlaybackPrefs.textScale) }
    var dataSaver by remember { mutableStateOf(PlaybackPrefs.dataSaver) }
    var vlc by remember { mutableStateOf(PlaybackPrefs.vlcEngine) }
    var boost by remember { mutableStateOf(PlaybackPrefs.dialogueBoost) }
    var changelog by remember { mutableStateOf(false) }
    fun put(key: String, value: Boolean) = prefs.edit { putBoolean(key, value) }

    if (changelog) {
        AlertDialog(
            onDismissRequest = { changelog = false },
            title = { Text("Nouveautés — Nflix ${BuildConfig.VERSION_NAME}") },
            text = {
                LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    org.jellyfin.mobile.nflix.Changelog.entries.forEach { entry ->
                        item {
                            Column {
                                Text(entry.title, fontWeight = FontWeight.Bold)
                                entry.lines.forEach { Text("• $it", style = MaterialTheme.typography.bodySmall, color = Ds.Secondary) }
                            }
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { changelog = false }) { Text("Fermer") } },
        )
    }

    return buildList {
        fun add(section: SettingsSection, title: String, keywords: String, row: @Composable () -> Unit) = add(Setting(section, title, keywords, row))

        add(SettingsSection.Look, "Thème saisonnier", "saisons fêtes Noël Halloween Décor Animations Intensité des effets Sons discrets Date d'anniversaire Calendrier") {
            LinkSetting(Icons.Rounded.Celebration, "Thème saisonnier", NflixSeason.summary) { navigator.open(Route.SeasonalSettings) }
        }
        add(SettingsSection.Look, "Langue de l'application", "language français english español") {
            // Language names are written in their own language and never translated (U+2060 prefix).
            ChoiceSetting(
                Icons.Rounded.Language, "Langue de l'application", "Textes de Nflix, des succès et des messages du serveur. L'application redémarre.",
                listOf(I18n.AUTO to "Auto", "fr" to "\u2060Français", "en" to "\u2060English", "es" to "\u2060Español"), I18n.choice, perRow = 2,
            ) { choice ->
                generateSequence(context) { (it as? android.content.ContextWrapper)?.baseContext }
                    .filterIsInstance<android.app.Activity>().firstOrNull()?.let { I18n.change(it, choice) }
            }
        }
        add(SettingsSection.Look, "Noir AMOLED", "OLED fond noir") {
            SwitchSetting(Icons.Rounded.DarkMode, "Noir AMOLED", "Fonds vraiment noirs, économes sur les écrans OLED.", amoled) { amoled = it; PlaybackPrefs.amoledBlack = it }
        }
        add(SettingsSection.Look, "Taille du texte", "police lisibilité") {
            ChoiceSetting(
                Icons.Rounded.FormatSize, "Taille du texte", "${(textScale * 100).toInt()} % de la taille normale.",
                listOf(0.85f to "Petit", 1f to "Normal", 1.15f to "Grand", 1.35f to "Très grand"), textScale,
            ) { textScale = it; PlaybackPrefs.textScale = it }
        }

        add(SettingsSection.Player, "Démarrer en paysage", "rotation plein écran") {
            SwitchSetting(Icons.Rounded.ScreenRotation, "Démarrer en paysage", "Les vidéos horizontales s'ouvrent directement en plein écran paysage.", landscape) { landscape = it; put(Constants.PREF_EXOPLAYER_START_LANDSCAPE_VIDEO_IN_LANDSCAPE, it) }
        }
        add(SettingsSection.Player, "Gestes luminosité et volume", "glisser swipe") {
            SwitchSetting(Icons.Rounded.SwipeVertical, "Gestes luminosité et volume", "Glissez à gauche pour la luminosité, à droite pour le volume.", swipe) { swipe = it; put(Constants.PREF_EXOPLAYER_ALLOW_SWIPE_GESTURES, it) }
        }
        add(SettingsSection.Player, "Retenir la luminosité", "écran") {
            SwitchSetting(Icons.Rounded.Brightness6, "Retenir la luminosité", "Garde la luminosité choisie d'une vidéo à l'autre.", brightness, enabled = swipe) {
                brightness = it; put(Constants.PREF_EXOPLAYER_REMEMBER_BRIGHTNESS, it)
                if (!it) prefs.edit { putFloat(Constants.PREF_EXOPLAYER_BRIGHTNESS, -1f) }
            }
        }
        add(SettingsSection.Player, "Glisser pour avancer", "geste horizontal") {
            SwitchSetting(Icons.Rounded.SwipeRight, "Glisser pour avancer", "Un glissement horizontal déplace la lecture.", horizontal) { horizontal = it; put(Constants.PREF_EXOPLAYER_ALLOW_HORIZONTAL_GESTURE, it) }
        }
        add(SettingsSection.Player, "Appui long : vitesse x2", "accélérer") {
            SwitchSetting(Icons.Rounded.FastForward, "Appui long : vitesse x2", "Maintenez l'écran pour accélérer temporairement.", speedUp) { speedUp = it; put(Constants.PREF_EXOPLAYER_ALLOW_PRESS_SPEED_UP, it) }
        }
        add(SettingsSection.Player, "Double appui : avance de", "secondes reculer") {
            ChoiceSetting(
                Icons.Rounded.FastForward, "Double appui : avance de", "Un double appui sur la gauche ou la droite de la vidéo avance ou recule la lecture.",
                PlaybackMemory.DoubleTapSeek.entries.map { it to it.label }, seek,
            ) { seek = it; PlaybackPrefs.doubleTapSeek = it }
        }
        add(SettingsSection.Player, "« Êtes-vous toujours là ? »", "épisodes pause confirmation piste audio reprise") {
            Column {
                SwitchSetting(Icons.Rounded.VideoLibrary, "« Êtes-vous toujours là ? »", "Après 3 épisodes enchaînés, la lecture se met en pause et demande confirmation.", ask) { ask = it; PlaybackPrefs.alwaysAsk = it }
                Text("Piste audio et sous-titres mémorisées par série, et reprise exacte après un crash : activés.", style = MaterialTheme.typography.bodySmall, color = Ds.Secondary, modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp))
            }
        }
        add(SettingsSection.Player, "Lecteur VLC", "formats moteur") {
            SwitchSetting(Icons.Rounded.SmartDisplay, "Lecteur VLC", "Lit presque tous les formats sans conversion par le serveur. Désactivé : ancien lecteur.", vlc) { vlc = it; PlaybackPrefs.vlcEngine = it }
        }
        add(SettingsSection.Player, "Mémoire tampon", "buffer coupures réseau") {
            ChoiceSetting(
                Icons.Rounded.Memory, "Mémoire tampon", "Plus grand = moins de coupures sur une connexion instable.",
                listOf(Constants.NETWORK_BUFFER_AUTO to "Auto", Constants.NETWORK_BUFFER_LARGE to "Grande", Constants.NETWORK_BUFFER_EXTRA_LARGE to "Très grande"), buffer,
            ) { buffer = it; prefs.edit { putString(Constants.PREF_EXOPLAYER_NETWORK_BUFFER, it) } }
        }

        add(SettingsSection.Sound, "Son en arrière-plan", "audio") {
            SwitchSetting(Icons.Rounded.Headphones, "Son en arrière-plan", "La lecture continue quand vous quittez l'application.", background) { background = it; put(Constants.PREF_EXOPLAYER_ALLOW_BACKGROUND_AUDIO, it) }
        }
        add(SettingsSection.Sound, "Dialogues renforcés", "voix volume audio") {
            SwitchSetting(Icons.Rounded.RecordVoiceOver, "Dialogues renforcés", "Voix plus audibles sur les films mixés trop bas.", boost) { boost = it; PlaybackPrefs.dialogueBoost = it }
        }
        add(SettingsSection.Sound, "Sous-titres stylés natifs", "ASS SSA") {
            SwitchSetting(Icons.Rounded.Subtitles, "Sous-titres stylés natifs", "Affiche les sous-titres ASS/SSA avec leur mise en forme d'origine.", ass) { ass = it; put(Constants.PREF_EXOPLAYER_DIRECT_PLAY_ASS, it) }
        }
        add(SettingsSection.Sound, "Style des sous-titres", "taille couleur fond") {
            LinkSetting(Icons.Rounded.ClosedCaption, "Style des sous-titres", "Taille, couleur et fond, dans les réglages d'Android.", external = true) {
                runCatching { context.startActivity(Intent(android.provider.Settings.ACTION_CAPTIONING_SETTINGS)) }
            }
        }
        add(SettingsSection.Sound, "Notification toujours effaçable", "musique") {
            SwitchSetting(Icons.Rounded.MusicNote, "Notification toujours effaçable", "Balayez la notification de lecture même pendant la musique.", dismissible) { dismissible = it; put(Constants.PREF_MUSIC_NOTIFICATION_ALWAYS_DISMISSIBLE, it) }
        }

        add(SettingsSection.Data, "Économiseur de données", "qualité images mobile") {
            SwitchSetting(Icons.Rounded.DataSaverOn, "Économiseur de données", "Les images sont téléchargées en plus petit, les aperçus et vidéos en fond sont coupés.", dataSaver) { dataSaver = it; PlaybackPrefs.dataSaver = it }
        }
        add(SettingsSection.Data, "Réseau autorisé", "téléchargements Wi-Fi mobile itinérance hors ligne") {
            ChoiceSetting(
                Icons.Rounded.Download, "Réseau autorisé",
                when (download) { 0 -> "Wi-Fi uniquement : aucune donnée mobile utilisée."; 1 -> "Wi-Fi et données mobiles."; else -> "Wi-Fi, données mobiles et itinérance." },
                listOf(0 to "Wi-Fi", 1 to "Mobile", 2 to "Itinérance"), download,
            ) { download = it; prefs.edit { putInt(Constants.PREF_DOWNLOAD_METHOD, it) } }
        }

        add(SettingsSection.Alerts, "Notifications", "alertes demandes séries suivies succès") {
            LinkSetting(Icons.Rounded.NotificationsActive, "Notifications", "Demandes, séries suivies, succès") { navigator.open(Route.AlertSettings) }
        }
        add(SettingsSection.Devices, "Connecter une TV", "télévision code Wi-Fi") {
            LinkSetting(Icons.Rounded.Tv, "Connecter une TV", "Recherchez les TV Nflix sur votre Wi-Fi, ou saisissez leur code.") { org.jellyfin.mobile.nflix.tv.TvLink.openDiscovery() }
        }
        add(SettingsSection.Backup, "Réglages synchronisés", "sauvegarde enregistrer restaurer exporter importer") {
            Box(Modifier.padding(horizontal = 14.dp, vertical = 6.dp)) { SettingsBackupRow() }
        }

        if (BuildConfig.STORE_UPDATES) add(SettingsSection.App, "Rechercher une mise à jour", "version") {
            LinkSetting(Icons.Rounded.SystemUpdate, "Rechercher une mise à jour", "Version ${BuildConfig.VERSION_NAME}") { scope.launch { deps.updater.check(force = true) } }
        }
        add(SettingsSection.App, "Didacticiel", "aide présentation") {
            LinkSetting(Icons.Rounded.School, "Didacticiel", "Revoir la présentation de Nflix") { org.jellyfin.mobile.nflix.ui.tutorial.Tutorial.open() }
        }
        add(SettingsSection.App, "Nouveautés de la version", "changements journal") {
            LinkSetting(Icons.Rounded.NewReleases, "Nouveautés de la version", "Ce qui change dans cette version de Nflix") { changelog = true }
        }
        add(SettingsSection.App, "Réglages Android de l'app", "autorisations stockage") {
            LinkSetting(Icons.AutoMirrored.Rounded.OpenInNew, "Réglages Android de l'app", "Autorisations, stockage, notifications", external = true) {
                runCatching { context.startActivity(Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${context.packageName}"))) }
            }
        }
    }
}

@Composable
private fun SettingsCard(settings: List<Setting>) {
    GroupCard {
        settings.forEachIndexed { index, setting ->
            androidx.compose.runtime.key(setting.title) {
                if (index > 0) GroupDivider()
                setting.row()
            }
        }
    }
}

/** « Réglages »: search, profile card and the eight categories. */
@Composable
fun SettingsScreen() {
    val deps = LocalDeps.current
    val navigator = LocalNavigator.current
    val context = LocalContext.current
    val settings = rememberSettings()
    var query by rememberSaveable { mutableStateOf("") }
    Box(Modifier.fillMaxSize().redGlow()) {
        LazyColumn(Modifier.fillMaxSize().statusBarsPadding(), contentPadding = PaddingValues(bottom = ContentBottomPadding), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            item(key = "header") { PageHeader("Réglages", onBack = { navigator.back() }) }
            item(key = "search") {
                OutlinedTextField(
                    query, { query = it.take(60) }, singleLine = true, shape = Ds.CardShape,
                    placeholder = { Text("Chercher un réglage") },
                    leadingIcon = { Icon(Icons.Rounded.Search, null) },
                    modifier = Modifier.fillMaxWidth().padding(horizontal = Ds.Gutter),
                )
            }
            if (query.isNotBlank()) {
                val found = settings.filter { settingMatches(query, it.title, tr(it.title), it.keywords, it.section.label, tr(it.section.label)) }
                item(key = "results") {
                    if (found.isEmpty()) Text("Aucun réglage trouvé.", color = Ds.Secondary, modifier = Modifier.padding(horizontal = Ds.Gutter)) else SettingsCard(found)
                }
            } else {
                item(key = "profile") {
                    val name = deps.session.miraName?.takeIf { it.isNotBlank() } ?: deps.session.userName.orEmpty()
                    GroupCard {
                        GroupRow(null, "\u2060$name", subtitle = deps.session.miraEmail?.takeIf { it.isNotBlank() } ?: "Mon compte", onClick = { navigator.open(Route.MiraAccount) })
                    }
                }
                item(key = "tiles") {
                    Column(Modifier.padding(horizontal = Ds.Gutter), verticalArrangement = Arrangement.spacedBy(Ds.GridGap)) {
                        SettingsSection.entries.chunked(2).forEach { pair ->
                            Row(horizontalArrangement = Arrangement.spacedBy(Ds.GridGap)) {
                                pair.forEach { section ->
                                    // Notifications has its own full page: open it directly.
                                    val target = if (section == SettingsSection.Alerts) Route.AlertSettings else Route.SettingsCategory(section.id)
                                    NflixCard(Modifier.weight(1f), onClick = { navigator.open(target) }) {
                                        Icon(section.icon, null, tint = Color(0xFFB9B9BE), modifier = Modifier.size(24.dp))
                                        Text(section.label, style = MaterialTheme.typography.titleSmall, maxLines = 2, minLines = 2, modifier = Modifier.padding(top = 10.dp))
                                    }
                                }
                            }
                        }
                    }
                }
                item(key = "version") {
                    val coldStart = remember { org.jellyfin.mobile.nflix.perf.PerfWatch.medianColdStart(context) }
                    Text(
                        "Nflix ${BuildConfig.VERSION_NAME}" + (coldStart?.let { " · démarrage $it ms" } ?: ""),
                        color = Ds.Secondary, style = MaterialTheme.typography.labelSmall, textAlign = TextAlign.Center,
                        modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                    )
                }
            }
        }
    }
}

/** The rows of one category. */
@Composable
fun SettingsCategoryScreen(id: String) {
    val navigator = LocalNavigator.current
    val section = SettingsSection.entries.firstOrNull { it.id == id } ?: SettingsSection.App
    val rows = rememberSettings().filter { it.section == section }
    Box(Modifier.fillMaxSize().redGlow()) {
        LazyColumn(Modifier.fillMaxSize().statusBarsPadding(), contentPadding = PaddingValues(bottom = ContentBottomPadding)) {
            item { PageHeader(section.label, onBack = { navigator.back() }) }
            item { SettingsCard(rows) }
        }
    }
}
