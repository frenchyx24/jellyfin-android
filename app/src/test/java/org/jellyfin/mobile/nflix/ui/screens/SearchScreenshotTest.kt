package org.jellyfin.mobile.nflix.ui.screens

import android.graphics.Bitmap
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import org.jellyfin.mobile.nflix.alerts.CalendarEvent
import org.jellyfin.mobile.nflix.alerts.CalendarModel
import org.jellyfin.mobile.nflix.data.Item
import org.jellyfin.mobile.nflix.ui.Nflix
import org.jellyfin.mobile.nflix.ui.NflixSeason
import org.jellyfin.mobile.nflix.ui.NflixTheme
import org.jellyfin.mobile.nflix.ui.design.Ds
import org.jellyfin.mobile.nflix.ui.design.SectionExpansion
import org.jellyfin.mobile.nflix.ui.design.redGlow
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/** Renders search (before typing) and Nouveautés to build/outputs/screens for a visual check. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w360dp-h780dp-xxhdpi", application = android.app.Application::class)
class SearchScreenshotTest {
    @get:Rule val compose = createComposeRule()

    private fun shoot(name: String, content: @androidx.compose.runtime.Composable () -> Unit) {
        org.jellyfin.mobile.nflix.playback.PlaybackPrefs.ensure(androidx.test.core.app.ApplicationProvider.getApplicationContext())
        NflixSeason.updateMode(NflixSeason.OFF)
        compose.mainClock.autoAdvance = false
        compose.setContent { NflixTheme { Box(Modifier.fillMaxSize().background(Nflix.Night).redGlow()) { content() } } }
        compose.mainClock.advanceTimeBy(1_700)
        val bitmap = compose.onRoot().captureToImage().asAndroidBitmap()
        val dir = File("build/outputs/screens").apply { mkdirs() }
        File(dir, "$name.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        NflixSeason.updateMode(NflixSeason.AUTO)
    }

    @Test
    fun `before typing`() = shoot("redesign-search-idle") {
        SearchIdle(
            recent = listOf("supracell s1e3", "dune 2021", "one piece"),
            genres = listOf("Action", "Drame", "Comédie", "Science-Fiction", "Animation", "Thriller", "Horreur", "Familial", "Crime", "Mystère"),
            ideas = (1..6).map { Item(id = "$it", name = "Titre $it", type = "Movie") },
            ytHistory = emptyList(),
            expansion = SectionExpansion(),
            onPick = {}, onClear = {}, onExplore = {},
        ) { Box(Modifier.fillMaxWidth().aspectRatio(2f / 3f).clip(Ds.PosterShape).background(Ds.Chip)) }
    }

    @Test
    fun `nouveautes header and event`() = shoot("redesign-releases") {
        Column {
            ReleasesHeader(true, CalendarModel.Filter.All, false, {}, {}, {}, {}, {})
            EventCardRow(CalendarEvent(id = "1", kind = "episode", title = "Titre de la série", subtitle = "S2 É4 · Titre de l'épisode", releaseAt = 1_800_000_000L, followed = true), null, {})
        }
    }
}
