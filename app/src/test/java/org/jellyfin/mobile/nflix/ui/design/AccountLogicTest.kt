package org.jellyfin.mobile.nflix.ui.design

import org.jellyfin.mobile.nflix.data.PatreonState
import org.jellyfin.mobile.nflix.ui.screens.patreonStatusText
import org.jellyfin.mobile.nflix.ui.screens.planName
import org.jellyfin.mobile.nflix.ui.screens.settingMatches
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AccountLogicTest {
    @Test
    fun patreonAnswerIsRead() {
        val state = PatreonState.parse(
            """{"linked":true,"manageUrl":"https://www.patreon.com/x","patreon":{"status":"active_patron","paidUntil":1800000000}}""",
        )!!
        assertTrue(state.linked)
        assertEquals(1800000000L, state.paidUntil)
        assertEquals("Abonnement actif", patreonStatusText(state))
    }

    @Test
    fun patreonRefusalOrJunkHidesTheBlock() {
        assertNull(PatreonState.parse("""{"error":"Session Mira invalide."}"""))
        assertNull(PatreonState.parse("<html>"))
        assertNull(PatreonState.parse("""{"linked":false,"manageUrl":"http://evil"}""")!!.manageUrl)
    }

    @Test
    fun planComesFromServerThenGroups() {
        assertEquals("Pro", planName(null, setOf("plan_pro")))
        assertNull(planName(null, emptySet()))
    }

    @Test
    fun settingsSearchIgnoresAccentsAndOrder() {
        assertTrue(settingMatches("sous titres", "Style des sous-titres"))
        assertTrue(settingMatches("reseau AUTORISE", "Réseau autorisé"))
        assertFalse(settingMatches("cast", "Réseau autorisé"))
    }
}
