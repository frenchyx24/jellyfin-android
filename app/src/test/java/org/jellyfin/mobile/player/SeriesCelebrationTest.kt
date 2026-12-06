package org.jellyfin.mobile.player

import org.jellyfin.mobile.nflix.data.Item
import org.jellyfin.mobile.nflix.data.UserData
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SeriesCelebrationTest {
    private fun episode(id: String, number: Int, played: Boolean = false) = Item(
        id = id,
        type = "Episode",
        seriesId = "series",
        seriesName = "Test series",
        parentIndexNumber = 1,
        indexNumber = number,
        runTimeTicks = 36_000_000_000L,
        userData = UserData(played = played, lastPlayedDate = if (played) "2026-03-04T10:00:00Z" else null),
    )

    @Test
    fun lastEpisodeRequiresCompletionAndNoLaterEpisode() {
        val final = episode("last", 3)
        assertTrue(isLastEpisodeOfSeries(final, listOf(episode("one", 1), episode("two", 2), final), 0.95))
        assertFalse(isLastEpisodeOfSeries(final, listOf(episode("one", 1), episode("two", 2), final), 0.949))
        assertFalse(isLastEpisodeOfSeries(final, listOf(final, episode("later", 4)), 1.0))
    }

    @Test
    fun celebrationSummarizesWatchedEpisodesAndDates() {
        val current = episode("last", 3)
        val summary = buildSeriesCelebration(current, listOf(episode("one", 1, true), current))

        assertEquals("Test series", summary.seriesTitle)
        assertEquals(2, summary.episodesWatched)
        assertEquals(2.0, summary.hoursWatched, 0.001)
        assertEquals("mercredi 4 mars", summary.firstDate)
        assertEquals("mercredi 4 mars", summary.lastDate)
    }
}
