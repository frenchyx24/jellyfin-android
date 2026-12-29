package org.jellyfin.mobile.nflix.data

import android.content.Context
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import timber.log.Timber
import java.io.File

/**
 * The films, series and collections of one user, kept on the device so search answers from the first
 * letter. The list comes from the server with that user's token, so library access and parental limits
 * apply to it. One file per user; dropped on sign-out and on profile switch.
 */
object CatalogCache {
    /** [index] is null only while nothing was ever read or fetched for [userId]. */
    class Snapshot(val userId: String, val savedAt: Long, val index: SearchIndex)

    @Serializable
    private data class Stored(val userId: String, val savedAt: Long, val items: List<Item>)

    private const val DIR = "search_catalog"
    private val json = Json {
        ignoreUnknownKeys = true
        coerceInputValues = true
        explicitNulls = false
        encodeDefaults = false
    }

    private val current = MutableStateFlow<Snapshot?>(null)
    val state: StateFlow<Snapshot?> = current.asStateFlow()

    private val mutex = Mutex()
    private val lock = Any()

    /** Bumped by [clear]: an answer requested before a sign-out or profile switch is thrown away. */
    @Volatile
    private var generation = 0

    fun dir(context: Context): File = File(context.noBackupFilesDir, DIR)

    private fun file(dir: File, userId: String) = File(dir, userId.filter { it.isLetterOrDigit() || it == '-' } + ".json")

    /**
     * Publishes the stored list of [userId] at once, then replaces it with [fetch] when older than
     * [maxAgeMs]. A failed fetch keeps what is there.
     */
    suspend fun sync(
        dir: File,
        userId: String,
        maxAgeMs: Long,
        clock: () -> Long = System::currentTimeMillis,
        fetch: suspend () -> List<Item>,
    ) = mutex.withLock {
        withContext(Dispatchers.Default) {
            val started = generation
            if (current.value?.userId != userId) {
                read(dir, userId)?.let { publish(started, it) }
            }
            val known = current.value?.takeIf { it.userId == userId }
            if (known != null && clock() - known.savedAt < maxAgeMs) return@withContext
            val items = try {
                fetch()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Timber.w(e, "Search catalogue not refreshed")
                return@withContext
            }
            val savedAt = clock()
            if (publish(started, Snapshot(userId, savedAt, SearchIndex(items)))) write(dir, started, Stored(userId, savedAt, items))
        }
    }

    private fun publish(started: Int, snapshot: Snapshot): Boolean = synchronized(lock) {
        (started == generation).also { if (it) current.value = snapshot }
    }

    private suspend fun read(dir: File, userId: String): Snapshot? = withContext(Dispatchers.IO) {
        val file = file(dir, userId)
        if (!file.exists()) return@withContext null
        runCatching { json.decodeFromString(Stored.serializer(), file.readText()) }
            .onFailure { Timber.w(it, "Search catalogue unreadable, dropped"); file.delete() }
            .getOrNull()
            ?.takeIf { it.userId == userId }
            ?.let { Snapshot(it.userId, it.savedAt, SearchIndex(it.items)) }
    }

    private suspend fun write(dir: File, started: Int, stored: Stored) = withContext(Dispatchers.IO) {
        runCatching {
            val text = json.encodeToString(Stored.serializer(), stored)
            synchronized(lock) {
                if (started != generation) return@synchronized
                dir.mkdirs()
                val target = file(dir, stored.userId)
                val tmp = File(dir, target.name + ".tmp")
                tmp.writeText(text)
                if (!tmp.renameTo(target)) {
                    target.delete()
                    tmp.renameTo(target)
                }
            }
        }.onFailure { Timber.w(it, "Search catalogue not saved") }
        Unit
    }

    fun clear(dir: File) {
        synchronized(lock) {
            generation++
            current.value = null
            runCatching { dir.deleteRecursively() }
        }
    }

    fun clear(context: Context) = clear(dir(context))
}
