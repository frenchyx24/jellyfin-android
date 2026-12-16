package org.jellyfin.mobile.nflix.ui.screens

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import org.jellyfin.mobile.nflix.i18n.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.jellyfin.mobile.nflix.data.AchievementHub
import org.jellyfin.mobile.nflix.data.CosmeticSet
import org.jellyfin.mobile.nflix.data.ShopItem
import org.jellyfin.mobile.nflix.ui.Nflix
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/*
 * Achievements 3.3: draws the shop cosmetics (profile theme, animated background, profile border,
 * avatar emoji, badge frame, rank title) from the look the server describes, so the shop can show
 * an item on the member's own card before it is bought.
 */

/** Cosmetic catalogue shared by every screen (loaded once from the shop). */
internal object CosmeticCatalog {
    var items by mutableStateOf<Map<String, ShopItem>>(emptyMap())
        private set

    fun put(list: List<ShopItem>) {
        if (list.isNotEmpty()) items = list.filterNot { it.isPowerUp }.associateBy { it.id }
    }
}

/** Loads the cosmetic catalogue once per process (silent on failure). */
@Composable
internal fun rememberCosmeticCatalog(hub: AchievementHub): Map<String, ShopItem> {
    val items = CosmeticCatalog.items
    androidx.compose.runtime.LaunchedEffect(hub, items.isEmpty()) {
        if (items.isEmpty()) runCatching { hub.shop() }.onSuccess { CosmeticCatalog.put(it.cosmetics) }
    }
    return items
}

internal fun hexColor(value: String?, fallback: Color = Nflix.Red): Color =
    runCatching { Color(android.graphics.Color.parseColor(value)) }.getOrDefault(fallback)

@Immutable
internal data class Look(val colors: List<Color>, val effect: String, val emoji: String?) {
    fun at(index: Int, fallback: Color = Nflix.Red): Color = colors.getOrNull(index) ?: colors.lastOrNull() ?: fallback
}

internal fun ShopItem.look(): Look = Look(
    colors.map { hexColor(it) }.ifEmpty { listOfNotNull(color?.let { hexColor(it) }) }.ifEmpty { listOf(Nflix.Red, Nflix.RedDeep) },
    effect ?: "gradient",
    emoji ?: icon?.takeIf { it.codePoints().anyMatch { c -> c > 0x2000 } },
)

private val DefaultTheme = Look(listOf(Color(0xFF1A1A1A), Color(0xFF3A0D10), Color(0xFFE50914)), "gradient", null)

/** Seconds-long loop shared by an effect; [period] in ms. Frozen mid-way when not animated. */
@Composable
private fun loop(period: Int, animate: Boolean): State<Float> {
    val reduced = rememberAchievementReducedMotion()
    if (!animate || reduced) return remember { mutableStateOf(0.35f) }
    return rememberInfiniteTransition(label = "cosmetic").animateFloat(
        0f, 1f, infiniteRepeatable(tween(period, easing = LinearEasing), RepeatMode.Restart), label = "cosmetic-t",
    )
}

/** Stable pseudo-random numbers for particle positions. */
private class Seeds(count: Int, seed: Int) {
    val values: FloatArray = FloatArray(count * 4).also { array ->
        var x = seed * 2654435761L + 1
        for (i in array.indices) {
            x = (x * 6364136223846793005L + 1442695040888963407L)
            array[i] = ((x ushr 33) % 10_000).toFloat() / 10_000f
        }
    }

    fun at(i: Int, k: Int): Float = values[(i * 4 + k) % values.size]
}

// ------------------------------------------------------------------------------------- profile card

/**
 * The member's profile card with every equipped cosmetic: theme gradient, animated background,
 * animated border, avatar emoji and rank title. [picture] draws the member's photo or initial.
 */
@Composable
internal fun CosmeticProfileCard(
    name: String,
    subtitle: String?,
    set: CosmeticSet,
    catalog: Map<String, ShopItem>,
    modifier: Modifier = Modifier,
    height: Dp = 168.dp,
    animate: Boolean = true,
    picture: @Composable BoxScope.() -> Unit,
    extra: @Composable ColumnScope.() -> Unit = {},
) {
    val theme = set.theme?.let { catalog[it] }?.look() ?: DefaultTheme
    val background = set.background?.let { catalog[it] }?.look()
    val border = set.border?.let { catalog[it] }?.look()
    val avatar = set.avatar?.let { catalog[it] }
    val title = set.title?.let { catalog[it] }
    val shape = RoundedCornerShape(24.dp)
    Box(
        modifier
            .fillMaxWidth()
            .height(height)
            .cosmeticBorder(border, 24.dp, animate)
            .padding(3.dp)
            .clip(shape),
    ) {
        ThemeLayer(theme)
        if (background != null && background.effect != "none") BackgroundEffect(background, Modifier.fillMaxSize(), animate)
        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.55f)))))
        val avatarSize = (height - 48.dp).coerceIn(48.dp, 84.dp)
        Row(Modifier.fillMaxSize().padding(horizontal = 18.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(avatarSize)) {
                Box(Modifier.size(avatarSize).clip(CircleShape).border(2.dp, Color.White.copy(alpha = 0.85f), CircleShape)) { picture() }
                avatar?.look()?.emoji?.let { emoji ->
                    Box(
                        Modifier.align(Alignment.BottomEnd).offset(6.dp, 6.dp).size(34.dp).clip(CircleShape)
                            .background(Color.Black.copy(alpha = 0.75f)).border(1.5.dp, Color.White.copy(alpha = 0.6f), CircleShape),
                        contentAlignment = Alignment.Center,
                    ) { Text(emoji, fontSize = 18.sp) }
                }
            }
            Spacer(Modifier.width(16.dp))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(name, style = TextStyle(color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.Black, shadow = TextShadow), maxLines = 1, overflow = TextOverflow.Ellipsis)
                title?.let { RankTitleText(it.name, it.look()) }
                subtitle?.let { Text(it, style = TextStyle(color = Color.White.copy(alpha = 0.85f), fontSize = 13.sp, shadow = TextShadow), maxLines = 2, overflow = TextOverflow.Ellipsis) }
                extra()
            }
        }
    }
}

/** A rank title in its own colors (gradient text when it has two). */
@Composable
internal fun RankTitleText(text: String, look: Look, size: Int = 14) {
    val brush = if (look.colors.size >= 2) Brush.horizontalGradient(look.colors) else Brush.horizontalGradient(listOf(look.at(0, Color.White), look.at(0, Color.White)))
    Box {
        // A dark halo first, so a title stays readable on any theme.
        Text(text, style = TextStyle(color = Color.Black.copy(alpha = 0.55f), fontSize = size.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = 0.6.sp, shadow = TextShadow), maxLines = 1)
        Text(text, style = TextStyle(brush = brush, fontSize = size.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = 0.6.sp), maxLines = 1)
    }
}

private val TextShadow = androidx.compose.ui.graphics.Shadow(Color.Black.copy(alpha = 0.7f), Offset(0f, 2f), 8f)

@Composable
private fun BoxScope.ThemeLayer(theme: Look) {
    val colors = when (theme.effect) {
        "mono" -> theme.colors.map { c -> val l = 0.3f * c.red + 0.59f * c.green + 0.11f * c.blue; Color(l, l, l) }
        else -> theme.colors
    }.ifEmpty { DefaultTheme.colors }
    Box(Modifier.matchParentSize().background(Brush.linearGradient(if (colors.size == 1) listOf(colors[0], Color.Black) else colors)))
    if (theme.effect == "scanlines") {
        Canvas(Modifier.matchParentSize()) {
            var y = 0f
            while (y < size.height) {
                drawLine(Color.Black.copy(alpha = 0.18f), Offset(0f, y), Offset(size.width, y), 1.dp.toPx())
                y += 4.dp.toPx()
            }
        }
    }
}

// ------------------------------------------------------------------------------------- backgrounds

/** Animated background of a profile card (stars, nebula, rain, snow...). */
@Composable
internal fun BackgroundEffect(look: Look, modifier: Modifier, animate: Boolean = true) {
    val t by loop(
        when (look.effect) {
            "matrix", "rain" -> 2_400
            "confetti", "snow", "petals", "embers", "bubbles" -> 9_000
            "blackhole", "galaxy" -> 14_000
            else -> 12_000
        },
        animate,
    )
    val seeds = remember(look.effect) { Seeds(64, look.effect.hashCode()) }
    Canvas(modifier) {
        when (look.effect) {
            "stars" -> stars(seeds, t, look)
            "nebula" -> nebula(t, look)
            "blackhole" -> { stars(seeds, t, look); blackHole(t, look) }
            "matrix" -> matrix(seeds, t, look)
            "aurora" -> aurora(t, look)
            "fireflies" -> fireflies(seeds, t, look)
            "galaxy" -> galaxy(seeds, t, look)
            "rain" -> rain(seeds, t, look)
            "snow" -> falling(seeds, t, look, shape = 0)
            "petals" -> falling(seeds, t, look, shape = 1)
            "confetti" -> falling(seeds, t, look, shape = 2)
            "embers" -> rising(seeds, t, look, bubbles = false)
            "bubbles" -> rising(seeds, t, look, bubbles = true)
            "waves" -> waves(t, look)
            else -> Unit
        }
    }
}

private fun DrawScope.stars(s: Seeds, t: Float, look: Look) {
    val color = look.at(1, Color.White)
    for (i in 0 until 48) {
        val x = ((s.at(i, 0) + t * 0.05f * (0.5f + s.at(i, 3))) % 1f) * size.width
        val y = s.at(i, 1) * size.height
        val twinkle = 0.35f + 0.65f * ((sin((t * 2 * PI + s.at(i, 2) * 6.28).toFloat()) + 1f) / 2f)
        drawCircle(color.copy(alpha = twinkle), radius = (0.6f + s.at(i, 3) * 1.6f).dp.toPx(), center = Offset(x, y))
    }
}

private fun DrawScope.nebula(t: Float, look: Look) {
    val a = t * 2 * PI
    listOf(1, 2, 1).forEachIndexed { i, idx ->
        val cx = size.width * (0.3f + 0.4f * i / 2f) + cos(a + i * 2.1).toFloat() * size.width * 0.12f
        val cy = size.height * 0.5f + sin(a * (1 + i * 0.3) + i).toFloat() * size.height * 0.25f
        val r = size.maxDimension * (0.35f + 0.1f * i)
        drawCircle(Brush.radialGradient(listOf(look.at(idx).copy(alpha = 0.45f), Color.Transparent), Offset(cx, cy), r), r, Offset(cx, cy))
    }
}

private fun DrawScope.blackHole(t: Float, look: Look) {
    val c = Offset(size.width * 0.9f, size.height * 0.5f)
    val r = size.height * 0.3f
    rotate(t * 360f, c) {
        drawCircle(Brush.sweepGradient(listOf(look.at(1), look.at(2), look.at(1), Color.Transparent, look.at(1)), c), r * 1.25f, c, style = Stroke(r * 0.32f))
    }
    drawCircle(Brush.radialGradient(listOf(Color.Black, Color.Black, Color.Transparent), c, r * 1.05f), r * 1.05f, c)
}

private fun DrawScope.matrix(s: Seeds, t: Float, look: Look) {
    val color = look.at(1, Color(0xFF22C55E))
    val columns = 22
    val step = size.width / columns
    for (i in 0 until columns) {
        val speed = 0.6f + s.at(i, 0)
        val head = ((t * speed + s.at(i, 1)) % 1f) * (size.height + 80.dp.toPx())
        for (k in 0 until 9) {
            val y = head - k * 9.dp.toPx()
            if (y < 0 || y > size.height) continue
            drawRect(color.copy(alpha = (1f - k / 9f) * 0.8f), Offset(i * step + step * 0.3f, y), Size(step * 0.35f, 6.dp.toPx()))
        }
    }
}

private fun DrawScope.aurora(t: Float, look: Look) {
    for (band in 0 until 3) {
        val path = Path()
        val base = size.height * (0.25f + band * 0.18f)
        path.moveTo(0f, size.height)
        var x = 0f
        while (x <= size.width) {
            val y = base + sin((x / size.width * 4 + t * 2 * PI * (1 + band * 0.4) + band).toDouble()).toFloat() * size.height * 0.08f
            path.lineTo(x, y)
            x += 8f
        }
        path.lineTo(size.width, size.height)
        path.close()
        drawPath(path, Brush.verticalGradient(listOf(look.at(1 + band % 2).copy(alpha = 0.38f), Color.Transparent), base - size.height * 0.1f, size.height))
    }
}

private fun DrawScope.fireflies(s: Seeds, t: Float, look: Look) {
    val color = look.at(1, Color(0xFFFDE047))
    for (i in 0 until 18) {
        val a = (t + s.at(i, 0)) * 2 * PI
        val x = size.width * (s.at(i, 1) + 0.08f * sin(a * (1 + s.at(i, 2))).toFloat())
        val y = size.height * (s.at(i, 2) + 0.1f * cos(a).toFloat())
        val glow = 0.3f + 0.7f * ((sin(a * 3 + i).toFloat() + 1f) / 2f)
        val r = 7.dp.toPx()
        drawCircle(Brush.radialGradient(listOf(color.copy(alpha = glow), Color.Transparent), Offset(x, y), r), r, Offset(x, y))
        drawCircle(color.copy(alpha = glow), 1.5.dp.toPx(), Offset(x, y))
    }
}

private fun DrawScope.galaxy(s: Seeds, t: Float, look: Look) {
    val c = Offset(size.width * 0.72f, size.height * 0.5f)
    for (i in 0 until 64) {
        val arm = i % 3
        val d = s.at(i, 0)
        val angle = d * 7f + arm * 2.09f + t * 2 * PI.toFloat() * 0.5f
        val radius = d * size.height * 0.75f
        val p = Offset(c.x + cos(angle) * radius * 1.4f, c.y + sin(angle) * radius * 0.6f)
        drawCircle(look.at(1 + i % 2, Color.White).copy(alpha = 0.4f + 0.6f * (1 - d)), (1f + (1 - d) * 1.6f).dp.toPx(), p)
    }
    drawCircle(Brush.radialGradient(listOf(Color.White.copy(alpha = 0.7f), look.at(1).copy(alpha = 0.3f), Color.Transparent), c, size.height * 0.2f), size.height * 0.2f, c)
}

private fun DrawScope.rain(s: Seeds, t: Float, look: Look) {
    val color = look.at(1, Color(0xFF38BDF8))
    for (i in 0 until 40) {
        val x = s.at(i, 0) * size.width
        val y = ((t * (1 + s.at(i, 1)) + s.at(i, 2)) % 1f) * (size.height + 30.dp.toPx()) - 15.dp.toPx()
        drawLine(color.copy(alpha = 0.35f + s.at(i, 3) * 0.4f), Offset(x, y), Offset(x - 3.dp.toPx(), y + 14.dp.toPx()), 1.dp.toPx(), StrokeCap.Round)
    }
}

/** 0 = snow, 1 = petals, 2 = confetti. */
private fun DrawScope.falling(s: Seeds, t: Float, look: Look, shape: Int) {
    for (i in 0 until 34) {
        val fall = (t * (0.6f + s.at(i, 1) * 0.8f) + s.at(i, 2)) % 1f
        val sway = sin((fall * 6 + i) * 1.0).toFloat() * 14.dp.toPx()
        val p = Offset(s.at(i, 0) * size.width + sway, fall * (size.height + 20.dp.toPx()) - 10.dp.toPx())
        val color = if (shape == 2) look.at(1 + i % (look.colors.size - 1).coerceAtLeast(1)) else look.at(1, Color.White)
        when (shape) {
            0 -> drawCircle(color.copy(alpha = 0.85f), (1.5f + s.at(i, 3) * 2.2f).dp.toPx(), p)
            else -> rotate(fall * 720f * (if (i % 2 == 0) 1 else -1), p) {
                val w = if (shape == 1) 8.dp.toPx() else 6.dp.toPx()
                val h = if (shape == 1) 5.dp.toPx() else 3.dp.toPx()
                if (shape == 1) drawOval(color.copy(alpha = 0.85f), Offset(p.x - w / 2, p.y - h / 2), Size(w, h))
                else drawRect(color, Offset(p.x - w / 2, p.y - h / 2), Size(w, h))
            }
        }
    }
}

private fun DrawScope.rising(s: Seeds, t: Float, look: Look, bubbles: Boolean) {
    for (i in 0 until 30) {
        val rise = (t * (0.5f + s.at(i, 1)) + s.at(i, 2)) % 1f
        val p = Offset(s.at(i, 0) * size.width + sin((rise * 5 + i).toDouble()).toFloat() * 8.dp.toPx(), size.height * (1f - rise))
        val alpha = if (bubbles) 0.5f else (1f - rise) * 0.95f
        if (bubbles) {
            drawCircle(look.at(1, Color.White).copy(alpha = alpha), (3f + s.at(i, 3) * 6f).dp.toPx(), p, style = Stroke(1.dp.toPx()))
        } else {
            val color = look.at(1 + i % 2, Color(0xFFF97316))
            drawCircle(Brush.radialGradient(listOf(color.copy(alpha = alpha), Color.Transparent), p, 4.dp.toPx()), 4.dp.toPx(), p)
        }
    }
}

private fun DrawScope.waves(t: Float, look: Look) {
    for (w in 0 until 3) {
        val path = Path()
        val base = size.height * (0.55f + w * 0.14f)
        path.moveTo(0f, size.height)
        var x = 0f
        while (x <= size.width) {
            path.lineTo(x, base + sin((x / size.width * 6 + t * 2 * PI * (1 + w * 0.5) + w * 1.3).toDouble()).toFloat() * 8.dp.toPx())
            x += 6f
        }
        path.lineTo(size.width, size.height)
        path.close()
        drawPath(path, look.at(1 + w % 2).copy(alpha = 0.22f + w * 0.08f))
    }
}

// ------------------------------------------------------------------------------------- borders

/** Animated border of a profile card (shimmer, plasma, ember, holo, crystal, pulse, rainbow). */
@Composable
internal fun Modifier.cosmeticBorder(look: Look?, radius: Dp, animate: Boolean = true): Modifier {
    if (look == null || look.effect == "none") return this.border(1.dp, Color.White.copy(alpha = 0.08f), RoundedCornerShape(radius))
    val t by loop(if (look.effect == "pulse" || look.effect == "ember") 1_800 else 4_000, animate && look.effect != "crystal")
    return drawWithContent {
        drawContent()
        val stroke = 3.dp.toPx()
        val corner = CornerRadius(radius.toPx())
        val inset = stroke / 2
        val topLeft = Offset(inset, inset)
        val box = Size(size.width - stroke, size.height - stroke)
        val center = Offset(size.width / 2, size.height / 2)
        val pulse = (sin(t * 2 * PI).toFloat() + 1f) / 2f
        when (look.effect) {
            "pulse", "ember" -> {
                val color = look.at(0)
                drawRoundRect(color.copy(alpha = 0.25f + 0.5f * pulse), topLeft, box, corner, style = Stroke(stroke + 4.dp.toPx() * pulse))
                drawRoundRect(look.at(if (look.effect == "ember") 1 else 0), topLeft, box, corner, style = Stroke(stroke))
            }
            "crystal" -> {
                drawRoundRect(Brush.linearGradient(listOf(look.at(0), Color.White, look.at(1)), Offset(size.width * t, 0f), Offset(size.width * t + size.width / 2, size.height)), topLeft, box, corner, style = Stroke(stroke))
            }
            else -> {
                val colors = when (look.effect) {
                    "shimmer" -> listOf(look.at(0), look.at(1, Color.White), look.at(0), look.at(0).copy(alpha = 0.6f), look.at(0))
                    "plasma" -> listOf(look.at(0), look.at(1), look.at(0), look.at(1), look.at(0))
                    else -> (look.colors + look.colors.take(1)).ifEmpty { listOf(Nflix.Red, Nflix.Red) }
                }
                val brush = Brush.sweepGradient(colors.rotateBy(t), center)
                if (look.effect == "plasma") drawRoundRect(brush, topLeft, box, corner, alpha = 0.45f, style = Stroke(stroke + 5.dp.toPx()))
                drawRoundRect(brush, topLeft, box, corner, style = Stroke(stroke))
            }
        }
    }
}

/** Shifts gradient stops so a sweep gradient looks like it turns ([t] in 0..1). */
private fun List<Color>.rotateBy(t: Float): List<Color> {
    if (size < 2) return this
    val shift = (t * (size - 1)).toInt() % (size - 1)
    val core = dropLast(1)
    val rotated = core.drop(shift) + core.take(shift)
    return rotated + rotated.first()
}

// ------------------------------------------------------------------------------------- badge frames

/** A showcase badge inside the equipped frame (solid, holo, neon, frost, gem). */
@Composable
internal fun CosmeticFrame(frame: ShopItem?, size: Dp, animate: Boolean = true, content: @Composable BoxScope.() -> Unit) {
    val look = frame?.look()?.let { if (it.colors.isEmpty()) it.copy(colors = listOf(Nflix.Red, Nflix.RedDeep)) else it }
    // Only the holographic frame moves; the others are drawn once.
    val t by loop(5_000, animate && look?.effect == "holo")
    Box(
        Modifier.size(size).drawWithContent {
            drawContent()
            if (look == null) return@drawWithContent
            val stroke = (size.toPx() * 0.06f).coerceAtLeast(2.dp.toPx())
            val r = this.size.minDimension / 2 - stroke / 2
            val c = Offset(this.size.width / 2, this.size.height / 2)
            when (look.effect) {
                "holo" -> drawCircle(Brush.sweepGradient((look.colors + look.colors.take(1)).rotateBy(t), c), r, c, style = Stroke(stroke))
                "neon" -> {
                    drawCircle(look.at(0).copy(alpha = 0.35f), r, c, style = Stroke(stroke * 2.6f))
                    drawCircle(look.at(0), r, c, style = Stroke(stroke))
                }
                "frost" -> {
                    drawCircle(Color.White.copy(alpha = 0.25f), r, c, style = Stroke(stroke * 1.8f))
                    drawCircle(look.at(1, Color.White), r, c, style = Stroke(stroke * 0.6f))
                }
                "gem" -> drawCircle(Brush.linearGradient(listOf(look.at(0), Color.White.copy(alpha = 0.85f), look.at(0), look.at(1)), Offset(0f, 0f), Offset(this.size.width, this.size.height)), r, c, style = Stroke(stroke * 1.2f))
                else -> drawCircle(Brush.linearGradient(listOf(look.at(0), look.at(1, look.at(0)))), r, c, style = Stroke(stroke))
            }
        },
        contentAlignment = Alignment.Center,
        content = content,
    )
}

/** Swatch used in shop rows: a mini rendering of the cosmetic itself. */
@Composable
internal fun CosmeticSwatch(item: ShopItem, modifier: Modifier = Modifier, animate: Boolean = false) {
    val look = item.look().let { if (it.colors.isEmpty()) it.copy(colors = listOf(Nflix.Red, Nflix.RedDeep)) else it }
    val shape = RoundedCornerShape(14.dp)
    Box(modifier.size(56.dp).clip(shape), contentAlignment = Alignment.Center) {
        when (item.kind) {
            "Avatar" -> {
                Box(Modifier.matchParentSize().background(Nflix.Surface))
                Text(look.emoji ?: "🏅", fontSize = 28.sp)
            }
            "Background" -> {
                Box(Modifier.matchParentSize().background(Brush.linearGradient(listOf(look.at(0, Color.Black), Color.Black))))
                BackgroundEffect(look, Modifier.matchParentSize(), animate)
            }
            "ProfileBorder" -> Box(Modifier.matchParentSize().background(Nflix.Surface).cosmeticBorder(look, 14.dp, animate))
            "BadgeFrame" -> {
                Box(Modifier.matchParentSize().background(Nflix.Surface))
                CosmeticFrame(item, 44.dp, animate) { Text("🏆", fontSize = 18.sp) }
            }
            "RankTitle" -> {
                Box(Modifier.matchParentSize().background(Color(0xFF111111)))
                RankTitleText("Aa", look, 20)
            }
            else -> Box(Modifier.matchParentSize().background(Brush.linearGradient(look.colors.ifEmpty { DefaultTheme.colors }.let { if (it.size == 1) it + Color.Black else it })))
        }
    }
}
