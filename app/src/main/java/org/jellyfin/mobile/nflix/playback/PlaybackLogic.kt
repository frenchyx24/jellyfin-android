package org.jellyfin.mobile.nflix.playback

import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/** Pure playback calculations shared by player code. */
object PlaybackLogic {
    const val MAX_DELAY_MS = 5_000
    const val DELAY_STEP_MS = 50

    fun clampDelay(valueMs: Int): Int = valueMs.coerceIn(-MAX_DELAY_MS, MAX_DELAY_MS)

    fun stepDelay(valueMs: Int, direction: Int): Int =
        clampDelay(valueMs + direction.coerceIn(-1, 1) * DELAY_STEP_MS)

    fun endTime(nowMs: Long, remainingMs: Long, speed: Float, zoneId: ZoneId = ZoneId.systemDefault()): String {
        val effectiveSpeed = speed.takeIf { it.isFinite() && it > 0f } ?: 1f
        val finishMs = nowMs + (remainingMs.coerceAtLeast(0L) / effectiveSpeed).toLong()
        return DateTimeFormatter.ofPattern("HH 'h' mm", Locale.FRANCE)
            .withZone(zoneId)
            .format(Instant.ofEpochMilli(finishMs))
    }

    fun isFaceDown(x: Float, y: Float, z: Float, threshold: Float = 7.5f): Boolean =
        x.isFinite() && y.isFinite() && z.isFinite() && z < -threshold

    fun transcodeReason(reason: String): String = when (reason.uppercase(Locale.ROOT)) {
        "CONTAINERNOTSUPPORTED", "VIDEOCODECNOTSUPPORTED" -> "Format vidéo incompatible"
        "VIDEOSUBTITLETRANSCODE" -> "Sous-titres intégrés à l’image"
        "AUDIOCODECNOTSUPPORTED" -> "Format audio incompatible"
        "SUBTITLECODECNOTSUPPORTED" -> "Format de sous-titres incompatible"
        "UNKNOWN" -> "Conversion demandée par le serveur"
        else -> "Conversion demandée par le serveur"
    }
}
