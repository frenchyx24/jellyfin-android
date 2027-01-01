package org.jellyfin.mobile.nflix.ui.design

import org.jellyfin.mobile.nflix.ui.NflixSeason
import org.jellyfin.mobile.nflix.ui.Navigator
import org.jellyfin.mobile.nflix.ui.Route
import org.jellyfin.mobile.nflix.ui.screens.homeOrder
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class RedesignLogicTest {
    @Test
    fun `bar pages stack when opened and replace the history when picked in the bar`() {
        val navigator = Navigator()
        navigator.open(Route.Search)
        assertEquals(listOf(Route.Home, Route.Search), navigator.stack.toList())
        assertEquals(Route.Search, navigator.barTab)
        navigator.open(Route.Item("a"))
        assertEquals(Route.Search, navigator.barTab)
        navigator.selectTab(Route.Profile)
        assertEquals(listOf<Route>(Route.Profile), navigator.stack.toList())
        assertTrue(navigator.back())
        assertEquals(Route.Home, navigator.current)
    }

    @Test
    fun `videos, books and Horus light Accueil`() {
        val navigator = Navigator()
        listOf(Route.Library, Route.Books, Route.Horus).forEach {
            navigator.selectTab(it)
            assertEquals(Route.Home, navigator.barTab)
        }
    }

    @Test
    fun `home rows are split without losing any`() {
        val rows = listOf("resume" to null, "nextup" to null, "fresh" to null, "episodes" to null, "top" to null, "seasons" to null,
            "favorites" to null, "section-x" to null, "latest-s" to "Series", "latest-m" to "Movie", "latest-music" to "MusicAlbum")
        val order = homeOrder(rows, { it.first }, { it.second })
        assertEquals(listOf("resume", "nextup", "fresh", "top", "seasons"), order.lead.map { it.first })
        assertEquals(listOf("latest-m", "latest-s"), order.recent.map { it.first })
        assertEquals(listOf("episodes", "favorites", "section-x", "latest-music"), order.rest.map { it.first })
    }

    @Test
    fun `the seasonal theme is off unless the user picked it`() {
        assertEquals(NflixSeason.OFF, NflixSeason.storedMode(null, legacyOn = false))
        assertEquals(NflixSeason.AUTO, NflixSeason.storedMode(null, legacyOn = true))
        assertEquals(NflixSeason.AUTO, NflixSeason.storedMode(NflixSeason.AUTO, legacyOn = false))
        assertEquals("winter", NflixSeason.storedMode("winter", legacyOn = false))
    }

    @Test
    fun `sections, chips and billboard indices`() {
        val items = (1..10).toList()
        assertEquals(6, shownItems(items, 6, expanded = false).size)
        assertEquals(10, shownItems(items, 6, expanded = true).size)
        val expansion = SectionExpansion()
        expansion.toggle("a")
        assertTrue("a" in expansion)
        expansion.toggle("a")
        assertTrue("a" !in expansion)
        assertEquals(listOf(listOf(0, 1, 2, 3), listOf(4, 5, 6)), chipLines(7, 4))
        assertEquals(0, wrapIndex(4, 1, 5))
        assertEquals(4, wrapIndex(0, -1, 5))
        assertEquals(0, wrapIndex(0, 1, 0))
    }
}
