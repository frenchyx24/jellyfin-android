package org.jellyfin.mobile.nflix

import org.jellyfin.mobile.nflix.playback.PlaybackLogic
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.ZoneId

class PlaybackLogicTest {
    @Test fun delayStepsClampToFiveSeconds() {
        assertEquals(5_000, PlaybackLogic.stepDelay(4_999, 1))
        assertEquals(-5_000, PlaybackLogic.stepDelay(-4_999, -1))
        assertEquals(50, PlaybackLogic.stepDelay(0, 1))
        assertEquals(-50, PlaybackLogic.stepDelay(0, -1))
    }

    @Test fun endTimeUsesLocalClockAndPlaybackSpeed() {
        assertEquals("22 h 47", PlaybackLogic.endTime(0L, 22 * 60 * 60_000L + 47 * 60_000L, 1f, ZoneId.of("UTC")))
        assertEquals("00 h 01", PlaybackLogic.endTime(0L, 120_000L, 2f, ZoneId.of("UTC")))
    }

    @Test fun faceDownRequiresNegativeGravityAxis() {
        assertTrue(PlaybackLogic.isFaceDown(0f, 0f, -9.8f))
        assertFalse(PlaybackLogic.isFaceDown(0f, 0f, 9.8f))
        assertFalse(PlaybackLogic.isFaceDown(0f, 0f, Float.NaN))
    }

    @Test fun transcodeReasonsAreReadableFrench() {
        assertEquals("Sous-titres intégrés à l’image", PlaybackLogic.transcodeReason("VideoSubtitleTranscode"))
        assertEquals("Conversion demandée par le serveur", PlaybackLogic.transcodeReason("unmapped"))
    }
}
