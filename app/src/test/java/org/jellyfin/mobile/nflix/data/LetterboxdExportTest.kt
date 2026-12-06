package org.jellyfin.mobile.nflix.data

import org.junit.Assert.assertEquals
import org.junit.Test

class LetterboxdExportTest {
    @Test
    fun csvHasLetterboxdColumnsAndEscapes() {
        val movies = listOf(
            Item(id = "a", name = "Le Bon, la Brute et le Truand", type = "Movie", year = 1966, providerIds = mapOf("Imdb" to "tt0060196", "Tmdb" to "429"), userData = UserData(lastPlayedDate = "2026-11-02T20:31:00.0000000Z")),
            Item(id = "b", name = "Épisode", type = "Episode"),
            Item(id = "c", name = "Sans \"date\"", type = "Movie"),
        )
        assertEquals(
            "Title,Year,imdbID,tmdbID,WatchedDate\n" +
                "\"Le Bon, la Brute et le Truand\",1966,tt0060196,429,2026-11-02\n" +
                "\"Sans \"\"date\"\"\",,,,\n",
            LetterboxdExport.csv(movies),
        )
    }
}
