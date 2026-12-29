package org.jellyfin.mobile.nflix.ui.screens

import android.graphics.Bitmap
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.jellyfin.mobile.nflix.data.ChallengeRow
import org.jellyfin.mobile.nflix.data.ChallengeView
import org.jellyfin.mobile.nflix.data.CosmeticSet
import org.jellyfin.mobile.nflix.data.ShopItem
import org.jellyfin.mobile.nflix.ui.Nflix
import org.jellyfin.mobile.nflix.ui.NflixTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/**
 * Renders the Achievements 3.3 pieces to PNG (build/outputs/screens) for a visual check without a
 * device. Not an assertion test: it only fails when a composable cannot be drawn.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-xxhdpi", application = android.app.Application::class)
class AchievementScreenshotTest {
    @get:Rule val compose = createComposeRule()

    private fun item(id: String, kind: String, name: String, effect: String, rarity: String, vararg colors: String, emoji: String? = null) =
        ShopItem(id, kind, name, "", 300, colors = colors.toList(), effect = effect, emoji = emoji, rarity = rarity)

    private val catalog = listOf(
        item("theme-default", "ProfileTheme", "Nflix", "gradient", "Common", "#1a1a1a", "#3a0d10", "#e50914"),
        item("theme-cyberpunk", "ProfileTheme", "Cyberpunk", "scanlines", "Rare", "#ff00e5", "#00f0ff", "#12001f"),
        item("theme-sakura", "ProfileTheme", "Sakura", "gradient", "Rare", "#831843", "#f472b6", "#fce7f3"),
        item("theme-gold-noir", "ProfileTheme", "Or noir", "gradient", "Legendary", "#000000", "#3f2f00", "#facc15"),
        item("theme-ocean", "ProfileTheme", "Océan", "gradient", "Rare", "#082f49", "#0369a1", "#2dd4bf"),
        item("bg-matrix", "Background", "Matrice", "matrix", "Epic", "#000000", "#22c55e"),
        item("bg-petals", "Background", "Pétales", "petals", "Epic", "#1f0a14", "#f9a8d4"),
        item("bg-starfield", "Background", "Champ d’étoiles", "stars", "Rare", "#020617", "#ffffff"),
        item("bg-blackhole", "Background", "Trou noir", "blackhole", "Legendary", "#000000", "#f97316", "#7c3aed"),
        item("bg-aurora", "Background", "Aurore boréale", "aurora", "Epic", "#020617", "#22c55e", "#8b5cf6"),
        item("bg-waves", "Background", "Vagues", "waves", "Rare", "#082f49", "#0ea5e9", "#67e8f9"),
        item("bg-confetti", "Background", "Confettis", "confetti", "Epic", "#111827", "#f43f5e", "#facc15", "#22d3ee", "#a3e635"),
        item("bg-galaxy", "Background", "Galaxie", "galaxy", "Epic", "#05010f", "#a855f7", "#38bdf8"),
        item("border-plasma", "ProfileBorder", "Plasma", "plasma", "Epic", "#a855f7", "#ec4899"),
        item("border-rainbow", "ProfileBorder", "Arc-en-ciel", "rainbow", "Legendary", "#ef4444", "#f59e0b", "#22c55e", "#3b82f6", "#a855f7"),
        item("border-gold-shimmer", "ProfileBorder", "Éclat d’or", "shimmer", "Rare", "#facc15", "#fff7cc"),
        item("border-pulse", "ProfileBorder", "Pulsation", "pulse", "Rare", "#e50914"),
        item("avatar-dragon", "Avatar", "Dragon", "emoji", "Epic", "#ffffff", emoji = "🐉"),
        item("avatar-crown", "Avatar", "Couronne", "emoji", "Rare", "#ffffff", emoji = "👑"),
        item("title-legend", "RankTitle", "Légende", "text", "Legendary", "#facc15", "#f97316"),
        item("title-night-owl", "RankTitle", "Oiseau de nuit", "text", "Rare", "#60a5fa", "#1e3a8a"),
        item("frame-holo", "BadgeFrame", "Holographique", "holo", "Rare", "#22d3ee", "#a855f7", "#f472b6"),
        item("frame-emerald", "BadgeFrame", "Émeraude", "gem", "Epic", "#10b981", "#064e3b"),
        item("frame-neon", "BadgeFrame", "Néon", "neon", "Rare", "#ff2d55"),
    )
    private val byId = catalog.associateBy { it.id }

    private fun shoot(name: String, content: @Composable () -> Unit) {
        org.jellyfin.mobile.nflix.playback.PlaybackPrefs.ensure(androidx.test.core.app.ApplicationProvider.getApplicationContext())
        compose.mainClock.autoAdvance = false
        compose.setContent { NflixTheme { Box(Modifier.background(Nflix.Night).padding(12.dp)) { content() } } }
        compose.mainClock.advanceTimeBy(1_700)
        val bitmap = compose.onRoot().captureToImage().asAndroidBitmap()
        val dir = File("build/outputs/screens").apply { mkdirs() }
        File(dir, "$name.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    @Composable
    private fun Card(name: String, set: CosmeticSet) = CosmeticProfileCard(
        name = name, subtitle = "Niveau 12 · Cinéphile confirmé", set = set, catalog = byId,
        picture = { Box(Modifier.matchParentSize().background(Color(0xFFE50914)), contentAlignment = Alignment.Center) { Text(name.take(1), fontSize = 30.sp, color = Color.White) } },
    )

    @Test
    fun profileCards() = shoot("profile-cards") {
        Column(Modifier.width(387.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Card("Sans cosmétique", CosmeticSet())
            Card("Néo", CosmeticSet(theme = "theme-cyberpunk", background = "bg-matrix", border = "border-plasma", avatar = "avatar-dragon", title = "title-legend"))
            Card("Emma", CosmeticSet(theme = "theme-sakura", background = "bg-petals", border = "border-rainbow", avatar = "avatar-crown", title = "title-night-owl"))
            Card("Frenchyx", CosmeticSet(theme = "theme-gold-noir", background = "bg-blackhole", border = "border-gold-shimmer", title = "title-legend"))
        }
    }

    @OptIn(ExperimentalLayoutApi::class)
    @Test
    fun swatches() = shoot("swatches") {
        FlowRow(Modifier.width(387.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            catalog.forEach { CosmeticSwatch(it) }
        }
    }

    @Test
    fun backgrounds() = shoot("backgrounds") {
        Column(Modifier.width(387.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            listOf("bg-starfield", "bg-aurora", "bg-waves", "bg-confetti", "bg-galaxy").forEach { bg ->
                CosmeticProfileCard(bg, null, CosmeticSet(theme = "theme-ocean", background = bg), byId, height = 110.dp, picture = {})
            }
        }
    }

    @Test
    fun challenges() = shoot("challenges") {
        val board = listOf(
            ChallengeRow(1, "a", "Emma", 7, true, false), ChallengeRow(2, "b", "Frenchyx", 5, false, true), ChallengeRow(3, "c", "Léo", 2, false, false),
        )
        val now = java.time.OffsetDateTime.now()
        Column(Modifier.width(411.dp)) {
            ChallengeCard(
                ChallengeView("c1", "Marathon de la semaine", "Regardez 7 titres avant dimanche soir.", "local_fire_department", "Epic", "Épique", "Titres regardés", "titres", null,
                    7, 5, false, null, "active", now.minusDays(2).toString(), now.plusDays(4).plusHours(3).toString(), 250, 2, 6, 1, board),
                Modifier,
            ) {}
            ChallengeCard(
                ChallengeView("c2", "Nuit de l'horreur", "", "bedtime", "Rare", "Rare", "Titres d’un genre", "titres", "Horreur",
                    3, 0, false, null, "upcoming", now.plusDays(2).toString(), now.plusDays(3).toString(), 100, null, 0, 0, emptyList()),
                Modifier,
            ) {}
        }
    }

    @Test
    fun duel() = shoot("duel") {
        Column(Modifier.width(411.dp)) {
            DuelBar("Titres regardés", 182, 140, "")
            DuelBar("Heures regardées", 96, 131, "h")
            DuelBar("Séances de nuit", 0, 12, "")
        }
    }

    @Test
    fun roadmap() = shoot("roadmap") {
        val plan = org.jellyfin.mobile.nflix.data.Roadmap.parse(File("src/main/assets/roadmap.json").readText())!!
        val next = plan.phases.first { p -> p.items.any { !it.done } }
        Column(Modifier.width(411.dp)) {
            RoadmapHeader(plan, org.jellyfin.mobile.nflix.data.RoadmapRepository.Source.Server)
            PhaseHeader(next, Color(0xFF46D39A), current = true)
            next.items.filter { !it.done }.take(3).forEach { RoadmapRow(it.copy(status = if (it.id == "end-time") "in_progress" else it.status), Color(0xFF46D39A)) }
            plan.phases.flatMap { it.items }.filter { it.done }.take(2).forEach { DeliveredRow(it) }
        }
    }

    // Redesign renders: fixture data lives in this test only.
    private fun badge(id: String, title: String, rarity: String, unlocked: Boolean, category: String = "Movies", current: Long = 3) =
        org.jellyfin.mobile.nflix.data.AchievementBadge(
            id = id, title = title, description = "Regarder des films.", category = category, unlocked = unlocked,
            currentValue = if (unlocked) 10 else current, targetValue = 10, rarity = rarity,
        )

    private val badges = listOf(
        badge("a", "Première séance", "Common", true),
        badge("b", "Nuit blanche", "Rare", true, "Night Watching"),
        badge("c", "Saga bouclée", "Epic", true, "Series"),
        badge("d", "Légende vivante", "Legendary", true, "Loyalty"),
        badge("e", "Mélomane", "Mythic", true, "Music"),
        badge("f", "Marathon", "Epic", false, "Binge", 6),
    )

    @Test
    fun medalsAndPlayerCard() = shoot("redesign-overview") {
        Column(Modifier.width(387.dp)) {
            PlayerCard(
                null,
                org.jellyfin.mobile.nflix.data.NflixAchievements(
                    org.jellyfin.mobile.nflix.data.NflixLevel(14, 14500, 500, 1000, "Cinéphile"), org.jellyfin.mobile.nflix.data.NflixStreak(21, 41),
                    emptyList(), emptyList(), org.jellyfin.mobile.nflix.data.NflixSeasonal(false, null, null), "Habitué", 5, 12,
                ),
                org.jellyfin.mobile.nflix.data.Cosmetics(emptySet(), emptyMap(), 640, 900), byId, "Test", null, onShare = {}, onCustomize = {},
            )
            ChunkedGrid(badges, 3) { HexBadgeCell(it) {} }
        }
    }

    @Test
    fun podiumAndSeasonTrack() = shoot("redesign-ranking") {
        Column(Modifier.width(387.dp)) {
            Podium(listOf("Ana" to 420, "Bob" to 390, "Cléo" to 260).map { (n, v) -> PodiumEntry(n, n, "$v XP", n == "Bob") {} })
            SeasonTrack(
                org.jellyfin.mobile.nflix.data.SeasonPass(
                    "hiver", "Hiver", null, 3, 350, 100,
                    listOf(
                        org.jellyfin.mobile.nflix.data.SeasonTier(2, 200, org.jellyfin.mobile.nflix.data.SeasonReward("frame", "cadre-argent", "Cadre argent"), true),
                        org.jellyfin.mobile.nflix.data.SeasonTier(5, 500, org.jellyfin.mobile.nflix.data.SeasonReward("title", "t", "Maître de l'hiver"), false),
                    ),
                ),
                2..6,
            )
        }
    }

    @Test
    fun badgeDetail() = shoot("redesign-badge") {
        BadgePage(badges[5], 12.5, null, {}) {}
    }
}
