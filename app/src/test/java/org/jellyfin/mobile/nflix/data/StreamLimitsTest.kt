package org.jellyfin.mobile.nflix.data


import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class StreamLimitsTest {
    private val refused = """{"MediaSources":[],"PlaySessionId":null,"ErrorCode":"RateLimitExceeded","NflixStreamLimit":{
        "Plan":"standard","PlanLabel":"Standard","Limit":1,"Used":2,"Unlimited":false,"Message":"Votre abonnement Standard…",
        "Screens":[
          {"SessionId":"s1","DeviceName":"Pixel 8","Client":"Nflix","ProfileName":"Emma","ItemName":"Épisode 3","SeriesName":"Arcane","Paused":true,"Current":false,"Starting":false},
          {"SessionId":null,"DeviceName":null,"Client":"Nflix Web","Starting":true},
          {"SessionId":"s3","DeviceName":"Salon","Current":true}]}}"""

    @Test fun readsARefusedStart() {
        val l = StreamLimits.refusal(refused)!!
        assertEquals(1, l.limit)
        assertEquals("Votre abonnement Standard…", l.text)
        assertEquals(3, l.screens.size)
        assertEquals("Pixel 8", l.screens[0].device)
        assertEquals("Emma — Arcane · Épisode 3 — En pause", l.screens[0].detail)
        assertTrue(l.screens[0].canStop)
        assertEquals("Nflix Web", l.screens[1].device)
        assertEquals("Démarrage…", l.screens[1].detail)
        assertFalse(l.screens[1].canStop) // starting: nothing to stop yet
        assertFalse(l.screens[2].canStop) // this TV
    }

    @Test fun camelCaseAndDefaults() {
        val l = StreamLimits.parse(kotlinx.serialization.json.Json.parseToJsonElement(
            """{"plan":"plus","planLabel":"Plus","limit":3,"screens":[{"sessionId":"a","itemName":"Dune"}]}"""))!!
        assertEquals(3, l.limit)
        assertEquals("a", l.screens[0].sessionId)
        assertEquals("Un autre appareil", l.screens[0].device)
        assertEquals("Votre abonnement Plus permet 3 écrans à la fois.", l.text)
    }

    @Test fun allowedStartIsNotARefusal() {
        assertNull(StreamLimits.refusal("""{"MediaSources":[{"Id":"x"}],"PlaySessionId":"p"}"""))
        assertNull(StreamLimits.refusal("not json"))
        val bare = StreamLimits.refusal("""{"MediaSources":[],"ErrorCode":"RateLimitExceeded"}""")!!
        assertTrue(bare.screens.isEmpty())
        assertEquals("Trop de lectures en cours sur ce compte.", bare.text)
    }
}
