package org.jellyfin.mobile.nflix.music

import java.net.HttpURLConnection
import java.net.URL

/**
 * The server only finds the audio of an online track when its stream is first asked for, which
 * takes a while. Asking for one byte of the next track of the queue makes that work happen while
 * the current one still plays. The server forgets the answer after five minutes.
 */
internal object StreamWarmup {
    const val FRESH_MS = 4 * 60_000L

    /** Only online streams need it; library files start at once. */
    fun shouldWarm(url: String?, warmedAt: Long?, now: Long, dataSaver: Boolean): Boolean =
        !dataSaver && url != null &&
            (url.contains("/NflixButler/music/stream") || url.contains("/NflixButler/yt/stream")) &&
            (warmedAt == null || now - warmedAt >= FRESH_MS)

    /** Blocking; true when the server answered with audio. */
    fun warm(url: String): Boolean {
        val connection = URL(url).openConnection() as HttpURLConnection
        return try {
            connection.connectTimeout = 10_000
            connection.readTimeout = 45_000
            connection.setRequestProperty("Range", "bytes=0-0")
            val ok = connection.responseCode in 200..299
            if (ok) connection.inputStream.use { it.read() }
            ok
        } finally {
            connection.disconnect()
        }
    }
}
