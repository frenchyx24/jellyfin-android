package org.jellyfin.mobile.nflix.ui.design

import android.graphics.Bitmap
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AccountBox
import androidx.compose.material.icons.rounded.Cast
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.SmartDisplay
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.dp
import org.jellyfin.mobile.nflix.ui.Nflix
import org.jellyfin.mobile.nflix.ui.NflixSeason
import org.jellyfin.mobile.nflix.ui.NflixTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/**
 * Renders the redesign building blocks to PNG (build/outputs/screens) for a visual check without a
 * device. Not an assertion test: it only fails when a composable cannot be drawn.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w360dp-h780dp-xxhdpi", application = android.app.Application::class)
class DesignScreenshotTest {
    @get:Rule val compose = createComposeRule()

    /** [season] is forced so that the picture does not depend on today's date. */
    private fun shoot(name: String, season: String = NflixSeason.OFF, content: @Composable () -> Unit) {
        org.jellyfin.mobile.nflix.playback.PlaybackPrefs.ensure(androidx.test.core.app.ApplicationProvider.getApplicationContext())
        NflixSeason.updateMode(season)
        compose.mainClock.autoAdvance = false
        compose.setContent { NflixTheme { Box(Modifier.fillMaxSize().background(Nflix.Night).redGlow()) { content() } } }
        compose.mainClock.advanceTimeBy(1_700)
        val bitmap = compose.onRoot().captureToImage().asAndroidBitmap()
        val dir = File("build/outputs/screens").apply { mkdirs() }
        File(dir, "$name.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        NflixSeason.updateMode(NflixSeason.AUTO)
    }

    @Composable
    private fun Art(modifier: Modifier, index: Int = 0) =
        Box(modifier.background(Brush.linearGradient(listOf(Color(0xFF3A2A55 + index * 0x001008), Color(0xFF8C5A2A)))))

    private val bar = listOf(
        BarEntry("Accueil", Icons.Rounded.Home),
        BarEntry("Rechercher", Icons.Rounded.Search),
        BarEntry("Nouveautés", Icons.Rounded.SmartDisplay),
        BarEntry("Musique", Icons.Rounded.MusicNote),
        BarEntry("Mon Nflix", Icons.Rounded.AccountBox),
    )

    @Test
    fun `billboard, chips, sections and floating bar`() = shoot("redesign-home") { Home() }

    @Test
    fun `seasonal theme keeps its accent and decor`() = shoot("redesign-winter", "Winter") { Home() }

    @Composable
    private fun Home() {
        val expansion = SectionExpansion()
        Column {
            PageHeader("Vidéos", Modifier.padding(top = 8.dp), onBack = {}) {
                RoundIconButton(Icons.Rounded.Cast, "Diffuser", {})
                RoundIconButton(Icons.Rounded.Search, "Rechercher", {}, badge = true)
            }
            FillChips(listOf("Tout", "Séries", "Films", "Animés", "Livres"), "Tout", { it }, {})
            LazyColumn(Modifier.weight(1f)) {
                item {
                    Billboard(count = 5, onOpen = {}, height = 270.dp, art = { Art(Modifier.fillMaxSize(), it) }) {
                        Row(Modifier.fillMaxWidth().padding(16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                            RoundIconButton(Icons.Rounded.Info, "Infos", {}, size = 46.dp)
                            PillButton("Lecture", {}, Modifier.weight(1f), Icons.Rounded.PlayArrow, PillStyle.White)
                        }
                    }
                }
                posterGridSection("films", "Films récents", (1..9).toList(), { "$it" }, expansion) { item, _ ->
                    Art(Modifier.fillMaxWidth().aspectRatio(2f / 3f).clip(Ds.PosterShape), item)
                }
            }
            FloatingBottomBar(bar, 0, {}, Modifier.padding(bottom = 10.dp))
        }
    }

    @Test
    fun `cards, rows and buttons`() = shoot("redesign-components") {
        Column(Modifier.padding(top = 12.dp)) {
            SectionTitle("Reprendre", action = "Tout voir", onAction = {})
            ArtworkCard("Titre de la série", null, {}, Modifier.padding(horizontal = 16.dp), caption = "S1 É2 • Reste 22 min", progress = 0.6f)
            Spacer(Modifier.height(8.dp))
            RankCard(1, "Titre", null, {}, Modifier.padding(horizontal = 16.dp))
            SectionTitle("Application")
            GroupCard {
                GroupRow(Icons.Rounded.Notifications, "Annonces", subtitle = "Les nouvelles de Nflix", onClick = {})
                GroupDivider()
                GroupSwitchRow(Icons.Rounded.Cast, "Diffusion", true, {}, subtitle = "Sur les écrans proches")
            }
            PillButton("Surprends-moi", {}, Modifier.fillMaxWidth().padding(16.dp))
            FloatingBottomBar(bar, 4, {})
        }
    }
}
