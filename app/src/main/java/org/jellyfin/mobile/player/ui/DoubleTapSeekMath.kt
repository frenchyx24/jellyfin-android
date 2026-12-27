package org.jellyfin.mobile.player.ui

/** Double tap on the video: left half rewinds, right half fast forwards. */
object DoubleTapSeekMath {
    fun offsetMs(x: Float, width: Int, seconds: Int): Long = if (x > width / 2) seconds * 1000L else -seconds * 1000L

    fun label(offsetMs: Long): String = (if (offsetMs >= 0) "+" else "-") + "${kotlin.math.abs(offsetMs) / 1000} s"
}
