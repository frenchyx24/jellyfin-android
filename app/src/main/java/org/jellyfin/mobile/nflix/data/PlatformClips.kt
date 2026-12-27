package org.jellyfin.mobile.nflix.data

import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.io.File
import java.io.IOException
import java.util.concurrent.ConcurrentHashMap

/** Which frame of a platform clip becomes its still. */
object PlatformStill {
    /** Positions (share of the duration) to try in order; the first frame that is not nearly black wins. */
    fun positions(name: String): List<Float> {
        val first = when {
            name.contains("netflix", ignoreCase = true) -> 0.4f
            name.contains("hbo", ignoreCase = true) -> 0.3f
            else -> 0.75f
        }
        return listOf(first, 0.45f, 0.75f).distinct()
    }

    /**
     * Share of ARGB [pixels] that show something. The brightest channel counts, not the luminance,
     * so a saturated red or blue mark on black is not taken for a black frame.
     */
    fun litShare(pixels: IntArray): Float {
        if (pixels.isEmpty()) return 0f
        val lit = pixels.count { maxOf(it shr 16 and 0xFF, it shr 8 and 0xFF, it and 0xFF) > LIT_CHANNEL }
        return lit.toFloat() / pixels.size
    }

    fun isNearlyBlack(litShare: Float): Boolean = litShare < MIN_LIT_SHARE

    /** The first readable frame that is not nearly black, or else the least dark one. */
    fun <T : Any> pick(positions: List<Float>, frame: (Float) -> T?, litShare: (T) -> Float): T? {
        var best: T? = null
        var bestShare = -1f
        for (position in positions) {
            val candidate = frame(position) ?: continue
            val share = litShare(candidate)
            if (!isNearlyBlack(share)) return candidate
            if (share > bestShare) {
                best = candidate
                bestShare = share
            }
        }
        return best
    }

    private const val LIT_CHANNEL = 48
    private const val MIN_LIT_SHARE = 0.01f
}

/**
 * Platform clips and their stills on disk, one pair per (distributor id, logo version). The clip is
 * downloaded once and read from disk both by the still extraction and by the players.
 */
class PlatformClipStore(private val directory: File) {
    private val locks = ConcurrentHashMap<String, Mutex>()

    fun still(id: String, version: Long): File = File(directory, "${prefix(id)}$version.jpg")

    /** The clip file, fetched on first use; a new version drops the files of the older ones. */
    suspend fun clip(id: String, version: Long, fetch: suspend () -> ByteArray): File {
        val target = File(directory, "${prefix(id)}$version.clip")
        return locks.getOrPut(id) { Mutex() }.withLock {
            if (target.length() > 0) return@withLock target
            val bytes = fetch()
            if (bytes.isEmpty()) throw IOException("Empty platform clip")
            directory.mkdirs()
            directory.listFiles()?.filter { it.name.startsWith(prefix(id)) && !it.name.startsWith("${prefix(id)}$version.") }?.forEach { it.delete() }
            val partial = File(directory, "${target.name}.part")
            partial.writeBytes(bytes)
            if (!partial.renameTo(target)) throw IOException("Cannot store platform clip")
            target
        }
    }

    private fun prefix(id: String) = id.filter { it.isLetterOrDigit() || it == '-' } + "_"
}
