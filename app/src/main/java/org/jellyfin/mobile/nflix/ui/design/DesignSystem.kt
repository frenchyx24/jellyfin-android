package org.jellyfin.mobile.nflix.ui.design

import androidx.compose.ui.graphics.Shape
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.jellyfin.mobile.nflix.i18n.Text
import org.jellyfin.mobile.nflix.ui.Nflix
import org.jellyfin.mobile.nflix.ui.SeasonSectionIcon
import org.jellyfin.mobile.nflix.ui.pressable

/** Tokens of the phone redesign. A seasonal theme keeps its own surface and accent. */
object Ds {
    val Card: Color get() = if (Nflix.Season.isSeasonal) Nflix.Surface else Color(0xFF141416)
    val Chip: Color get() = if (Nflix.Season.isSeasonal) Nflix.SurfaceHigh else Color(0xFF222226)
    val Divider = Color(0xFF222226)
    val Secondary = Color(0xFF8F8F96)
    val CardRadius = 18.dp
    val CardShape = RoundedCornerShape(CardRadius)
    val PosterShape = RoundedCornerShape(6.dp)

    /** Side margin of every page. */
    val Gutter = 16.dp
    val GridGap = 10.dp
    val RowGap = 8.dp

    val redBrush: Brush get() = Brush.verticalGradient(listOf(Nflix.Red, Nflix.Red.copy(alpha = 0.86f).over(Color.Black)))

    private fun Color.over(back: Color) = Color(red * alpha + back.red * (1 - alpha), green * alpha + back.green * (1 - alpha), blue * alpha + back.blue * (1 - alpha))
}

/** Red glow at the top of a screen. Put it on the screen root, under the content. */
fun Modifier.redGlow(height: Dp = 360.dp): Modifier = drawBehind {
    val h = height.toPx()
    val radius = size.width * 0.9f
    drawRect(
        Brush.radialGradient(listOf(Nflix.Red.copy(alpha = 0.42f), Color.Transparent), center = Offset(size.width / 2f, -h * 0.15f), radius = maxOf(radius, h)),
        size = Size(size.width, h),
    )
}

/** Heavy page title with an optional back button and trailing actions. Handles no inset. */
@Composable
fun PageHeader(title: String, modifier: Modifier = Modifier, onBack: (() -> Unit)? = null, actions: @Composable RowScope.() -> Unit = {}) {
    Row(
        modifier.fillMaxWidth().padding(horizontal = Ds.Gutter, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(9.dp),
    ) {
        if (onBack != null) RoundIconButton(Icons.AutoMirrored.Rounded.ArrowBack, "Retour", onBack)
        Text(
            title, style = MaterialTheme.typography.headlineMedium.copy(letterSpacing = (-1).sp), fontWeight = FontWeight.Black,
            maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f),
        )
        actions()
    }
}

/** Translucent round button (header actions, billboard Info / Ma liste). */
@Composable
fun RoundIconButton(
    icon: ImageVector,
    description: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    size: Dp = 40.dp,
    badge: Boolean = false,
) {
    Box(modifier.size(size)) {
        Box(
            Modifier.size(size).clip(CircleShape).background(Color.White.copy(alpha = 0.14f)).clickable(role = Role.Button, onClick = onClick),
            contentAlignment = Alignment.Center,
        ) { Icon(icon, description, tint = Color.White, modifier = Modifier.size(size * 0.5f)) }
        if (badge) Box(Modifier.align(Alignment.TopEnd).padding(3.dp).size(9.dp).clip(CircleShape).background(Nflix.Red))
    }
}

/** Plain rounded card. */
@Composable
fun NflixCard(
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    padding: PaddingValues = PaddingValues(14.dp),
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(
        modifier.clip(Ds.CardShape).background(Ds.Card).then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier).padding(padding),
        content = content,
    )
}

/** Card holding [GroupRow]s; add [GroupDivider] between them. */
@Composable
fun GroupCard(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Column(modifier.padding(horizontal = Ds.Gutter).fillMaxWidth().clip(Ds.CardShape).background(Ds.Card), content = content)
}

@Composable
fun GroupDivider() {
    Box(Modifier.fillMaxWidth().height(1.dp).background(Ds.Divider))
}

/** Grey 20 dp icon, title, one-line subtitle, then [trailing] (chevron by default when clickable). */
@Composable
fun GroupRow(
    icon: ImageVector?,
    title: String,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    onClick: (() -> Unit)? = null,
    trailing: (@Composable () -> Unit)? = null,
    subtitleLines: Int = 1,
) {
    Row(
        modifier.fillMaxWidth().then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .heightIn(min = 56.dp).padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(13.dp),
    ) {
        if (icon != null) Icon(icon, null, tint = Color(0xFFB9B9BE), modifier = Modifier.size(20.dp))
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleSmall)
            if (!subtitle.isNullOrBlank()) Text(subtitle, style = MaterialTheme.typography.bodySmall, color = Ds.Secondary, maxLines = subtitleLines, overflow = TextOverflow.Ellipsis)
        }
        when {
            trailing != null -> trailing()
            onClick != null -> Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null, tint = Ds.Secondary, modifier = Modifier.size(20.dp))
        }
    }
}

@Composable
fun GroupSwitchRow(
    icon: ImageVector?,
    title: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    subtitle: String? = null,
    enabled: Boolean = true,
    subtitleLines: Int = 1,
) {
    GroupRow(icon, title, subtitle = subtitle, subtitleLines = subtitleLines, onClick = if (enabled) { { onCheckedChange(!checked) } } else null, trailing = {
        Switch(checked, onCheckedChange, enabled = enabled, colors = SwitchDefaults.colors(checkedTrackColor = Nflix.Red, checkedThumbColor = Color.White, uncheckedTrackColor = Ds.Chip))
    })
}

enum class PillStyle { Primary, White, Tonal, Grey }

@Composable
fun PillButton(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    style: PillStyle = PillStyle.Primary,
    enabled: Boolean = true,
    shape: Shape = CircleShape,
) {
    val content = if (style == PillStyle.White) Color.Black else Color.White
    Row(
        modifier.pressable({ if (enabled) onClick() }).clip(shape)
            .then(
                when (style) {
                    PillStyle.Primary -> Modifier.background(Ds.redBrush)
                    PillStyle.White -> Modifier.background(Color.White)
                    PillStyle.Tonal -> Modifier.background(Color.White.copy(alpha = 0.14f))
                    PillStyle.Grey -> Modifier.background(Color(0xCC56565A))
                },
            )
            .heightIn(min = 46.dp).padding(horizontal = 20.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
    ) {
        val tint = if (enabled) content else content.copy(alpha = 0.5f)
        if (icon != null) {
            Icon(icon, null, tint = tint, modifier = Modifier.size(22.dp))
            Spacer(Modifier.width(7.dp))
        }
        Text(label, color = tint, fontWeight = FontWeight.ExtraBold, style = MaterialTheme.typography.labelLarge, maxLines = 1)
    }
}

/** Indices of the chips of each line: [count] chips, at most [perRow] per line, in order. */
fun chipLines(count: Int, perRow: Int): List<List<Int>> = (0 until count).chunked(perRow.coerceAtLeast(1))

/**
 * Chips that share the whole width and wrap on several lines, never scrolling sideways.
 * [modifierOf] decorates one chip (seasonal glow).
 */
@Composable
fun <T> FillChips(
    options: List<T>,
    selected: T?,
    label: (T) -> String,
    onSelect: (T) -> Unit,
    modifier: Modifier = Modifier,
    perRow: Int = options.size,
    modifierOf: @Composable (T) -> Modifier = { Modifier },
) {
    Column(modifier.fillMaxWidth().padding(horizontal = Ds.Gutter), verticalArrangement = Arrangement.spacedBy(7.dp)) {
        chipLines(options.size, perRow).forEach { line ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                line.forEach { index ->
                    val option = options[index]
                    val chosen = option == selected
                    val background by animateColorAsState(if (chosen) Color.White else Color.White.copy(alpha = 0.13f), tween(180), label = "chip-bg")
                    Box(
                        Modifier.weight(1f).then(modifierOf(option)).clip(CircleShape).background(background)
                            .clickable(role = Role.Tab) { onSelect(option) }
                            .semantics { this.selected = chosen }
                            .heightIn(min = 36.dp).padding(horizontal = 4.dp, vertical = 8.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            label(option), color = if (chosen) Color.Black else Color.White, style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center,
                        )
                    }
                }
            }
        }
    }
}

/** Section heading with an optional action on the right ("Tout voir"). */
@Composable
fun SectionTitle(title: String, modifier: Modifier = Modifier, action: String? = null, onAction: (() -> Unit)? = null) {
    Row(modifier.fillMaxWidth().padding(start = Ds.Gutter, end = 8.dp, top = 20.dp, bottom = 6.dp).heightIn(min = 32.dp), verticalAlignment = Alignment.CenterVertically) {
        SeasonSectionIcon()
        Text(
            title, style = MaterialTheme.typography.titleLarge.copy(letterSpacing = (-0.5).sp), fontWeight = FontWeight.Black,
            maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f),
        )
        if (onAction != null && action != null) {
            Box(Modifier.clip(CircleShape).clickable(onClick = onAction).padding(horizontal = 8.dp, vertical = 8.dp)) {
                Text(action, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold, color = Color.White.copy(alpha = 0.6f))
            }
        }
    }
}

/** Outlined chip of the home header and shortcuts; filled white once selected. */
@Composable
fun OutlineChip(label: String, onClick: () -> Unit, modifier: Modifier = Modifier, selected: Boolean = false, icon: ImageVector? = null) {
    val content = if (selected) Color.Black else Color.White
    Row(
        modifier.clip(CircleShape).background(if (selected) Color.White else Color.Transparent)
            .border(1.dp, Color.White.copy(alpha = if (selected) 1f else 0.5f), CircleShape)
            .clickable(role = Role.Tab, onClick = onClick)
            .semantics { this.selected = selected }
            .heightIn(min = 34.dp).padding(horizontal = 14.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, color = content, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold, maxLines = 1)
        if (icon != null) Icon(icon, null, tint = content, modifier = Modifier.padding(start = 3.dp).size(16.dp))
    }
}
