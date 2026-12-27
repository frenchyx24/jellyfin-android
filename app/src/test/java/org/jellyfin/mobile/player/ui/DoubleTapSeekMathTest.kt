package org.jellyfin.mobile.player.ui

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class DoubleTapSeekMathTest {
    @Test
    fun `left half rewinds and right half fast forwards`() {
        assertEquals(-10_000L, DoubleTapSeekMath.offsetMs(x = 100f, width = 1000, seconds = 10))
        assertEquals(30_000L, DoubleTapSeekMath.offsetMs(x = 900f, width = 1000, seconds = 30))
    }

    @Test
    fun `label carries the sign and the seconds`() {
        assertEquals("+10 s", DoubleTapSeekMath.label(10_000L))
        assertEquals("-30 s", DoubleTapSeekMath.label(-30_000L))
    }
}
