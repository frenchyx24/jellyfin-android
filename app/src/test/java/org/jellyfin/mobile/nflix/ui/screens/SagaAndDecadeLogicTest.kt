package org.jellyfin.mobile.nflix.ui.screens

import org.jellyfin.mobile.nflix.data.Item
import org.jellyfin.mobile.nflix.data.UserData
import org.junit.Assert.assertEquals
import org.junit.Test

class SagaAndDecadeLogicTest {
    @Test fun sagaReleaseSortUsesPremiereDateAndSagaOrderPreservesServerOrder() {
        val later = Item("later", name = "Later", premiereDate = "2001-01-01")
        val earlier = Item("earlier", name = "Earlier", premiereDate = "1999-01-01")
        val collectionOrder = listOf(later, earlier)
        assertEquals(listOf("later", "earlier"), sagaOrder(collectionOrder, false).map { it.id })
        assertEquals(listOf("earlier", "later"), sagaOrder(collectionOrder, true).map { it.id })
    }

    @Test fun sagaProgressCountsPlayedTitlesOnly() {
        val movies = listOf(
            Item("seen", userData = UserData(played = true)),
            Item("not-seen", userData = UserData(played = false)),
            Item("unknown"),
        )
        assertEquals(1, sagaProgress(movies))
    }

    @Test fun decadeRangeCoversTenYearsAndKnownDecades() {
        assertEquals(1960..1969, decadeRange(1960))
        assertEquals(2020..2029, decadeRange(2020))
        assertEquals(listOf(1960, 1970, 1980, 1990, 2000, 2010, 2020), decadeStarts)
        assertEquals("Années 60", decadeLabel(1960))
        assertEquals("Années 2020", decadeLabel(2020))
    }
}
