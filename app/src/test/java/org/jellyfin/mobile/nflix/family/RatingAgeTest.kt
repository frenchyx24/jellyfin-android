package org.jellyfin.mobile.nflix.family

import org.junit.Assert.assertEquals
import org.junit.Test

class RatingAgeTest {
    @Test
    fun serverRatingsMapToExpectedAges() {
        val cases = mapOf(
            "FR-12" to 12, "FR-TP" to 0, "FR-16" to 16, "FR-U" to 0, "R" to 18,
            "FR:TP / FR:Tous Publics / FR:Tous Publics avec avertissement" to 0,
            "PG-13" to 12, "FR:12 / FR:-12" to 12, "TV-14" to 16, "TV-MA" to 16,
            "FR:16 / FR:-16" to 16, "FR:U" to 0, "NR" to null, "FR-10" to 10,
            "FR:10 / FR:-10" to 10, "PG" to 10, "FR-18" to 18, "G" to 0,
            "TV-PG" to 10, "TV-G" to 0, "FR:18 / FR:-18" to 18, "16" to 16,
            "TP" to 0, "FR-NR" to null, "-16" to 16, "14" to 16, "12" to 12,
            "TV-Y7" to 6, "Public Averti" to null, "NC-17" to 18,
            "FR:Tous Publics avec avertissement" to 0, "TV-Y" to 0, "ALL" to 0,
            "0" to 0, "0+" to 0, "6" to 6, "7" to 6, "6+" to 6,
            "9" to 10, "10" to 10, "13" to 16, "15" to 16, "18" to 18, "X" to 18,
            "UNRATED" to null, "NOT RATED" to null, "" to null, "unknown" to null,
        )
        cases.forEach { (rating, expected) ->
            assertEquals("rating=$rating", expected, RatingAge.age(rating))
        }
        assertEquals(null, RatingAge.age(null))
    }

    @Test
    fun unknownRatingsRequireFamilyGenre() {
        assertEquals(true, KidsContent.isSafe("NR", listOf("Animation")))
        assertEquals(false, KidsContent.isSafe("NR", listOf("Drama")))
        assertEquals(false, KidsContent.isSafe("FR-12", listOf("Animation"), maxAge = 10))
        assertEquals(true, KidsContent.isSafe("FR-12", listOf("Animation"), maxAge = 12))
        assertEquals(false, KidsContent.isSafe("FR-12", emptyList(), maxAge = 10))
    }
}
