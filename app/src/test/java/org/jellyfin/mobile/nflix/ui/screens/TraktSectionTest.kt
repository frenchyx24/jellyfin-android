package org.jellyfin.mobile.nflix.ui.screens

import org.jellyfin.mobile.nflix.family.TraktInfo
import org.jellyfin.mobile.nflix.family.TraktPendingInfo
import org.junit.Assert.assertEquals
import org.junit.Test

class TraktSectionTest {
    @Test
    fun subtitleFollowsState() {
        assertEquals("Pas encore activé sur ce serveur.", traktSubtitle(TraktInfo(configured = false)))
        assertEquals("Entrez le code sur trakt.tv/activate.", traktSubtitle(TraktInfo(configured = true, pending = TraktPendingInfo(userCode = "AB12CD34"))))
        assertEquals("Relié à lea · 1 titre envoyé", traktSubtitle(TraktInfo(configured = true, linked = true, username = "lea", syncedCount = 1)))
        assertEquals("Relié à lea · 3 titres envoyés", traktSubtitle(TraktInfo(configured = true, linked = true, username = "lea", syncedCount = 3)))
    }
}
