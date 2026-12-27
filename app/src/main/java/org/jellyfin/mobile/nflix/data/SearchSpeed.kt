package org.jellyfin.mobile.nflix.data

import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import okhttp3.Call
import okhttp3.Response
import java.io.IOException

/**
 * Runs a blocking call that is aborted as soon as the coroutine is cancelled, so a stale request
 * never holds back the one that replaces it. Must run on an IO dispatcher.
 */
internal suspend fun <T> Call.executeCancellable(read: (Response) -> T): T = coroutineScope {
    val watcher = launch(start = CoroutineStart.UNDISPATCHED) {
        try {
            awaitCancellation()
        } finally {
            cancel()
        }
    }
    try {
        execute().use(read)
    } catch (e: IOException) {
        // The error of an aborted call is a cancellation, not a network failure.
        ensureActive()
        throw e
    } finally {
        watcher.cancel()
    }
}

/** The last few search answers, so going back to a query shows it at once. */
class RecentResults<V : Any>(private val capacity: Int = 24, private val ttlMs: Long = 5 * 60_000L, private val clock: () -> Long = System::currentTimeMillis) {
    private class Entry<V>(val value: V, val at: Long)

    private val map = object : LinkedHashMap<String, Entry<V>>(capacity, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Entry<V>>): Boolean = size > capacity
    }

    @Synchronized
    fun get(key: String): V? = map[key]?.takeIf { clock() - it.at < ttlMs }?.value

    @Synchronized
    fun put(key: String, value: V) {
        map[key] = Entry(value, clock())
    }

    @Synchronized
    fun clear() = map.clear()
}
