package org.jellyfin.mobile.nflix.ui.screens

import java.time.YearMonth
import org.jellyfin.mobile.nflix.data.Item
import org.jellyfin.mobile.nflix.data.NameId
import org.jellyfin.mobile.nflix.data.UserData
import org.junit.Assert.assertEquals
import org.junit.Test

class MusicStatsTest {
    @Test
    fun aggregatesListeningTimeMonthPlaysAndRankedGroups() {
        val items = listOf(
            Item(
                id = "a",
                name = "Track A",
                album = "Album A",
                artistItems = listOf(NameId("artist", "Artist")),
                albumArtist = "Artist",
                genres = listOf("Pop"),
                runTimeTicks = 9_000_000_000L,
                userData = UserData(playCount = 4, lastPlayedDate = "2026-03-05T12:00:00Z"),
            ),
            Item(
                id = "b",
                name = "Track B",
                album = "Album B",
                artistItems = listOf(NameId("artist", "Artist")),
                genres = listOf("Pop", "Rock"),
                runTimeTicks = 18_000_000_000L,
                userData = UserData(playCount = 2, lastPlayedDate = "2026-02-28T12:00:00Z"),
            ),
        )

        val stats = aggregateListeningStats(items, YearMonth.of(2026, 3))

        assertEquals(2.0, stats.totalHours, 0.001) // 900 s x 4 + 1800 s x 2
        assertEquals(1, stats.monthPlays)
        assertEquals("Artist" to 6, stats.artists.single())
        assertEquals("Track A" to 4, stats.tracks.first())
        assertEquals("Album A" to 4, stats.albums.first())
        assertEquals("Pop" to 6, stats.genres.first())
        assertEquals("Rock" to 2, stats.genres.last())
    }
}
