package org.jellyfin.mobile.nflix.ui.screens

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Cake
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.VolumeUp
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Celebration
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material3.Icon
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import org.jellyfin.mobile.nflix.i18n.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.time.format.DateTimeFormatter
import kotlinx.coroutines.delay
import org.jellyfin.mobile.nflix.ui.LocalNavigator
import org.jellyfin.mobile.nflix.ui.Nflix
import org.jellyfin.mobile.nflix.ui.Route
import org.jellyfin.mobile.nflix.ui.NflixSeason
import org.jellyfin.mobile.nflix.ui.NflixSeasonTheme
import org.jellyfin.mobile.nflix.ui.SeasonBadge
import org.jellyfin.mobile.nflix.ui.SeasonGlyphIcon
import org.jellyfin.mobile.nflix.ui.SeasonBirthday
import org.jellyfin.mobile.nflix.ui.SeasonIntensity
import org.jellyfin.mobile.nflix.ui.SeasonScene

// ---- Building blocks (same language as Mira Connect) ----------------------------------------

internal object SettingTints {
    val Rose = Color(0xFFFF6B9A)
    val Mint = Color(0xFF46D39A)
    val Amber = Color(0xFFFFC05C)
    val Sky = Color(0xFF5AB4FF)
    val Violet = Color(0xFFB07CFF)
    val Coral = Color(0xFFFF7A59)
}

/** Fade + rise + slight scale, staggered by [index]. */
internal fun Modifier.settleIn(index: Int, step: Long = 55L): Modifier = composed {
    var shown by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { delay(step * index.coerceAtMost(12)); shown = true }
    val p by animateFloatAsState(if (shown) 1f else 0f, spring(dampingRatio = 0.8f, stiffness = 220f), label = "appear")
    graphicsLayer { alpha = p.coerceIn(0f, 1f); translationY = (1f - p) * 48f; val s = 0.97f + 0.03f * p; scaleX = s; scaleY = s }
}

@Composable
internal fun GlassCard(modifier: Modifier = Modifier, onClick: (() -> Unit)? = null, content: @Composable ColumnScope.() -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(if (pressed) 0.975f else 1f, spring(dampingRatio = 0.6f, stiffness = 500f), label = "card-press")
    val haptics = LocalHapticFeedback.current
    val shape = RoundedCornerShape(26.dp)
    var base = modifier.graphicsLayer { scaleX = scale; scaleY = scale }.clip(shape)
        .background(Brush.verticalGradient(listOf(Color(0xFF1C1C22), Color(0xFF131317))))
        .border(1.dp, Brush.verticalGradient(listOf(Color(0x24FFFFFF), Color(0x08FFFFFF))), shape)
    if (onClick != null) base = base.clickable(interactionSource = interaction, indication = null) {
        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove); onClick()
    }
    Column(base, content = content)
}

@Composable
internal fun SectionLabel(text: String, modifier: Modifier = Modifier) {
    Text(text.uppercase(), color = Nflix.Muted, fontSize = 11.sp, letterSpacing = 1.6.sp, fontWeight = FontWeight.SemiBold, modifier = modifier.padding(start = 6.dp, top = 10.dp, bottom = 2.dp))
}

@Composable
internal fun IconTile(icon: ImageVector, tint: Color, alpha: Float = 1f) {
    Box(Modifier.size(42.dp).clip(RoundedCornerShape(13.dp)).background(tint.copy(alpha = .14f * alpha)), contentAlignment = Alignment.Center) {
        Icon(icon, null, tint = tint.copy(alpha = alpha), modifier = Modifier.size(21.dp))
    }
}

@Composable
internal fun PrefSwitch(icon: ImageVector, tint: Color, title: String, subtitle: String, checked: Boolean, enabled: Boolean = true, onChange: (Boolean) -> Unit) {
    val alpha by animateFloatAsState(if (enabled) 1f else .45f, label = "setting-alpha")
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).clickable(enabled = enabled) { onChange(!checked) }.padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        IconTile(icon, tint, alpha)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(title, fontWeight = FontWeight.SemiBold, color = Nflix.Text.copy(alpha = alpha))
            Text(subtitle, fontSize = 12.sp, color = Nflix.Muted.copy(alpha = alpha), lineHeight = 17.sp)
        }
        Switch(
            checked = checked, onCheckedChange = onChange, enabled = enabled,
            colors = SwitchDefaults.colors(checkedTrackColor = Nflix.Red, checkedThumbColor = Color.White, uncheckedTrackColor = Nflix.Night, uncheckedBorderColor = Nflix.Outline),
        )
    }
}

@Composable
internal fun SettingLink(icon: ImageVector, tint: Color, title: String, subtitle: String, external: Boolean = false, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).clickable(onClick = onClick).padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        IconTile(icon, tint)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(title, fontWeight = FontWeight.SemiBold, color = Nflix.Text)
            Text(subtitle, fontSize = 12.sp, color = Nflix.Muted, lineHeight = 17.sp)
        }
        Icon(if (external) Icons.AutoMirrored.Rounded.OpenInNew else Icons.Rounded.ChevronRight, null, tint = Nflix.Muted, modifier = Modifier.size(if (external) 18.dp else 24.dp))
    }
}

/** Segmented choice: the selection pill slides with a spring. */
@Composable
internal fun <T> SettingChoice(icon: ImageVector, tint: Color, title: String, subtitle: String, options: List<Pair<T, String>>, selected: T, enabled: Boolean = true, onSelect: (T) -> Unit) {
    val alpha by animateFloatAsState(if (enabled) 1f else .45f, label = "choice-alpha")
    Column(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            IconTile(icon, tint, alpha)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(title, fontWeight = FontWeight.SemiBold, color = Nflix.Text.copy(alpha = alpha))
                Text(subtitle, fontSize = 12.sp, color = Nflix.Muted.copy(alpha = alpha), lineHeight = 17.sp)
            }
        }
        Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(Nflix.Night.copy(alpha = 0.6f)).padding(4.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            options.forEach { (value, label) ->
                val on = value == selected
                val bg by animateColorAsState(if (on) Nflix.Red.copy(alpha = alpha) else Color.Transparent, label = "choice-bg")
                val fg by animateColorAsState(if (on) Color.White else Nflix.Muted.copy(alpha = alpha), label = "choice-fg")
                Box(
                    Modifier.weight(1f).clip(RoundedCornerShape(11.dp)).background(bg).clickable(enabled = enabled) { onSelect(value) }.padding(vertical = 9.dp),
                    contentAlignment = Alignment.Center,
                ) { Text(label, color = fg, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 1) }
            }
        }
    }
}

@Composable
internal fun SettingsHeader(title: String, subtitle: String, modifier: Modifier = Modifier) {
    Column(modifier.statusBarsPadding().padding(start = 4.dp, top = 52.dp, bottom = 6.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(title, fontSize = 32.sp, lineHeight = 38.sp, fontWeight = FontWeight.SemiBold, letterSpacing = (-.8).sp, color = Nflix.Text)
        Text(subtitle, color = Nflix.Muted, fontSize = 14.sp, lineHeight = 22.sp)
    }
}

// ---- Settings ---------------------------------------------------------------------------------

// ---- Seasonal themes --------------------------------------------------------------------------

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun SeasonalSettingsScreen() {
    val navigator = LocalNavigator.current
    val theme = NflixSeason.theme
    val shown = theme.takeIf { it.isSeasonal } ?: NflixSeason.automatic
    val mode = NflixSeason.mode
    val year = NflixSeason.today.year
    Box(Modifier.fillMaxSize()) {
        LazyColumn(contentPadding = PaddingValues(start = 18.dp, end = 18.dp, bottom = 140.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            item { SettingsHeader("Thème saisonnier", "Saisons et fêtes françaises : décor animé, couleurs et icônes sur toute l'application.", Modifier.settleIn(0)) }
            item {
                GlassCard(Modifier.fillMaxWidth().settleIn(1)) {
                    Box(Modifier.fillMaxWidth().aspectRatio(1.5f)) {
                        SeasonScene(shown, Modifier.fillMaxSize(), animated = true)
                        Column(Modifier.align(Alignment.BottomStart).padding(start = 14.dp, end = 14.dp, bottom = 46.dp)) {
                            SeasonBadge(shown)
                            Spacer(Modifier.height(4.dp))
                            Text(
                                when (mode) {
                                    NflixSeason.OFF -> "Désactivé · aperçu du thème automatique"
                                    NflixSeason.AUTO -> "Automatique · ${shown.periodIn(year)}"
                                    else -> "Choisi · ${shown.periodIn(year)}"
                                },
                                color = Color.White.copy(alpha = 0.8f), fontSize = 12.sp,
                            )
                        }
                    }
                }
            }
            item { SectionLabel("Mode", Modifier.settleIn(2)) }
            item {
                GlassCard(Modifier.fillMaxWidth().settleIn(2)) {
                    Column(Modifier.padding(horizontal = 18.dp, vertical = 6.dp)) {
                        SeasonModeRow("Automatique", "Suit la date : ${NflixSeason.automatic.label} aujourd'hui. Les fêtes passent avant la saison.", mode == NflixSeason.AUTO) { NflixSeason.updateMode(NflixSeason.AUTO) }
                        SeasonModeRow("Choisir un thème", if (mode != NflixSeason.AUTO && mode != NflixSeason.OFF) "${theme.label}, quelle que soit la date." else "Touchez un thème ci-dessous.", mode != NflixSeason.AUTO && mode != NflixSeason.OFF) {
                            if (mode == NflixSeason.AUTO || mode == NflixSeason.OFF) NflixSeason.updateMode(NflixSeason.automatic.key)
                        }
                        SeasonModeRow("Désactivé", "Toujours l'apparence Nflix d'origine.", mode == NflixSeason.OFF) { NflixSeason.updateMode(NflixSeason.OFF) }
                    }
                }
            }
            item { SectionLabel("Saisons", Modifier.settleIn(3)) }
            NflixSeasonTheme.seasons.chunked(2).forEachIndexed { row, pair ->
                item(key = "season-$row") { ThemeRow(pair, mode, year, Modifier.settleIn(3 + row)) }
            }
            item { SectionLabel("Fêtes", Modifier.settleIn(5)) }
            NflixSeasonTheme.holidays.chunked(2).forEachIndexed { row, pair ->
                item(key = "holiday-$row") { ThemeRow(pair, mode, year, Modifier.settleIn(5 + row.coerceAtMost(4))) }
            }
            item { SectionLabel("Calendrier $year", Modifier.settleIn(8)) }
            item {
                GlassCard(Modifier.fillMaxWidth().settleIn(8), onClick = { navigator.open(Route.SeasonalCalendar) }) {
                    Row(Modifier.padding(horizontal = 18.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                        IconTile(Icons.Rounded.CalendarMonth, shown.accent)
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                            Text("12 prochains mois", fontWeight = FontWeight.SemiBold)
                            Text("Toutes les fêtes et saisons à venir, avec aperçu animé.", fontSize = 12.sp, color = Nflix.Muted, lineHeight = 17.sp)
                        }
                        Icon(Icons.Rounded.ChevronRight, null, tint = Nflix.Muted)
                    }
                }
            }
            item {
                GlassCard(Modifier.fillMaxWidth().settleIn(8)) {
                    Column(Modifier.padding(horizontal = 18.dp, vertical = 8.dp)) {
                        org.jellyfin.mobile.nflix.ui.FrenchCalendar.year(year).forEach { (event, _) ->
                            val option = NflixSeasonTheme.forEvent(event)
                            Row(
                                Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).clickable { NflixSeason.updateMode(option.key) }.padding(vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                SeasonGlyphIcon(option.decor.badgeGlyph, option, Modifier.size(20.dp))
                                Spacer(Modifier.width(12.dp))
                                Text(option.label, fontSize = 14.sp, modifier = Modifier.weight(1f))
                                Text(option.periodIn(year), fontSize = 12.sp, color = Nflix.Muted)
                            }
                        }
                    }
                }
            }
            item { SectionLabel("Options", Modifier.settleIn(9)) }
            item {
                GlassCard(Modifier.fillMaxWidth().settleIn(9)) {
                    Column(Modifier.padding(horizontal = 18.dp, vertical = 10.dp)) {
                        PrefSwitch(Icons.Rounded.Celebration, shown.accent, "Fêtes", "Noël, 14 Juillet, Pâques… remplacent la saison en mode automatique.", NflixSeason.events, onChange = NflixSeason::updateEvents)
                        PrefSwitch(Icons.Rounded.Celebration, SettingTints.Sky, "Décor", "Ciel, coins décorés, bouton Lecture et silhouette au-dessus de la barre. Désactivé : seulement les couleurs.", NflixSeason.decorations, onChange = NflixSeason::updateDecorations)
                        PrefSwitch(Icons.Rounded.Celebration, SettingTints.Sky, "Animations", "Chauves-souris, neige, feux d'artifice… Figées seulement si « Supprimer les animations » est activé dans Android ; allégées en économie de batterie.", NflixSeason.ambient, onChange = NflixSeason::updateAmbient)
                        SettingChoice(
                            Icons.Rounded.Speed, SettingTints.Violet, "Intensité des effets",
                            "Nombre de particules et amplitude des mouvements.", 
                            SeasonIntensity.entries.map { it to it.label }, NflixSeason.intensity,
                            enabled = NflixSeason.ambient,
                        ) { NflixSeason.updateIntensity(it) }
                        PrefSwitch(
                            Icons.Rounded.VolumeUp, SettingTints.Sky, "Sons discrets",
                            "Petit carillon sur le bouton Lecture et au changement de thème. Jamais pendant la lecture, muet en silencieux.",
                            NflixSeason.sounds, enabled = NflixSeason.ambient, onChange = NflixSeason::updateSounds,
                        )
                    }
                }
            }
            item { SectionLabel("Anniversaire", Modifier.settleIn(10)) }
            item {
                GlassCard(Modifier.fillMaxWidth().settleIn(10)) {
                    var picking by remember { mutableStateOf(false) }
                    Row(
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).clickable { picking = true }.padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp),
                    ) {
                        IconTile(Icons.Rounded.Cake, NflixSeasonTheme.Birthday.accent)
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                            Text("Date d'anniversaire", fontWeight = FontWeight.SemiBold)
                            Text(
                                NflixSeason.birthday?.let { day ->
                                    val d = SeasonBirthday.inYear(day, year)
                                    "${DateTimeFormatter.ofPattern("d MMMM", org.jellyfin.mobile.nflix.i18n.I18n.locale).format(d)} · thème « Joyeux anniversaire » ce jour-là, prioritaire sur les autres."
                                } ?: "Jour et mois seulement, gardés sur cet appareil. Ballons et confettis ce jour-là.",
                                fontSize = 12.sp, color = Nflix.Muted, lineHeight = 17.sp,
                            )
                        }
                        if (NflixSeason.birthday != null) {
                            Text("Retirer", fontSize = 12.sp, color = Nflix.Muted, modifier = Modifier.clickable { NflixSeason.updateBirthday(null) })
                        }
                    }
                    if (picking) {
                        val picker = androidx.compose.material3.rememberDatePickerState(
                            initialSelectedDateMillis = NflixSeason.birthday?.let { SeasonBirthday.inYear(it, 2000).atStartOfDay(java.time.ZoneOffset.UTC).toInstant().toEpochMilli() },
                        )
                        androidx.compose.material3.DatePickerDialog(
                            onDismissRequest = { picking = false },
                            confirmButton = {
                                TextButton(onClick = {
                                    picker.selectedDateMillis?.let { millis ->
                                        val date = java.time.Instant.ofEpochMilli(millis).atZone(java.time.ZoneOffset.UTC).toLocalDate()
                                        NflixSeason.updateBirthday(java.time.MonthDay.of(date.month, date.dayOfMonth))
                                    }
                                    picking = false
                                }) { Text("Enregistrer") }
                            },
                            dismissButton = { TextButton(onClick = { picking = false }) { Text("Annuler", color = Nflix.Muted) } },
                        ) {
                            androidx.compose.material3.DatePicker(
                                state = picker,
                                title = { Text("Votre anniversaire", modifier = Modifier.padding(start = 24.dp, top = 16.dp)) },
                                showModeToggle = false,
                            )
                        }
                    }
                }
            }
        }
        BackButton()
    }
}

@Composable
private fun ThemeRow(pair: List<NflixSeasonTheme>, mode: String, year: Int, modifier: Modifier) {
    Row(modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        pair.forEach { option -> SeasonThemeCard(option, mode == option.key, year, Modifier.weight(1f)) }
        if (pair.size == 1) Spacer(Modifier.weight(1f))
    }
}

/** Live miniature of [theme]: sky, corners, silhouette and particles. */
@Composable
private fun SeasonPreview(theme: NflixSeasonTheme, modifier: Modifier, animated: Boolean) {
    SeasonScene(theme, modifier, animated = animated)
}

@Composable
private fun SeasonModeRow(title: String, subtitle: String, selected: Boolean, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable(onClick = onClick).padding(vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(title, fontWeight = FontWeight.SemiBold)
            Text(subtitle, fontSize = 12.sp, color = Nflix.Muted, lineHeight = 17.sp)
        }
        androidx.compose.material3.RadioButton(
            selected = selected, onClick = onClick,
            colors = androidx.compose.material3.RadioButtonDefaults.colors(selectedColor = Nflix.Red, unselectedColor = Nflix.Muted),
        )
    }
}

@Composable
private fun SeasonThemeCard(theme: NflixSeasonTheme, selected: Boolean, year: Int, modifier: Modifier) {
    val border by animateColorAsState(if (selected) theme.accent else Color(0x18FFFFFF), label = "season-border")
    val shape = RoundedCornerShape(theme.cardRadius + 8.dp)
    Column(
        modifier.clip(shape).border(BorderStroke(if (selected) 2.dp else 1.dp, border), shape)
            .background(theme.surface).clickable { NflixSeason.updateMode(if (selected) NflixSeason.AUTO else theme.key) },
    ) {
        Box(Modifier.fillMaxWidth().aspectRatio(1.3f)) {
            // Only the chosen card animates; the others stay still to keep the list light.
            SeasonPreview(theme, Modifier.fillMaxSize(), animated = selected)
            if (theme.key == NflixSeason.automatic.key) Text(
                "AUJOURD'HUI", color = Color.White, fontSize = 10.sp, fontWeight = FontWeight.Black, letterSpacing = 1.sp,
                modifier = Modifier.align(Alignment.TopStart).padding(8.dp).clip(theme.chipShape).background(theme.accent).padding(horizontal = 6.dp, vertical = 2.dp),
            )
        }
        Row(Modifier.padding(horizontal = 12.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            SeasonGlyphIcon(theme.decor.badgeGlyph, theme, Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
            Column {
                Text(theme.label, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, maxLines = 1)
                Text(if (selected) "Choisi · toucher pour l'auto" else theme.periodIn(year), fontSize = 11.sp, color = if (selected) theme.accentSoft else theme.muted, maxLines = 1)
            }
        }
    }
}
