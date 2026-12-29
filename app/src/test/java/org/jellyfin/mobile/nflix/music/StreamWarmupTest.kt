package org.jellyfin.mobile.nflix.music

import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class StreamWarmupTest {
    private val online = "https://s/Plugins/NflixButler/music/stream?id=1"

    @Test
    fun `only online streams are warmed`() {
        assertTrue(StreamWarmup.shouldWarm(online, null, 0, false))
        assertFalse(StreamWarmup.shouldWarm("https://s/Audio/abc/universal", null, 0, false))
        assertFalse(StreamWarmup.shouldWarm(null, null, 0, false))
        assertFalse(StreamWarmup.shouldWarm(online, null, 0, true))
    }

    @Test
    fun `a warm stream is not asked again while fresh`() {
        assertFalse(StreamWarmup.shouldWarm(online, 0, StreamWarmup.FRESH_MS - 1, false))
        assertTrue(StreamWarmup.shouldWarm(online, 0, StreamWarmup.FRESH_MS, false))
    }
}
