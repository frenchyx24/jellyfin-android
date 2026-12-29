package org.jellyfin.mobile.nflix.data

/** Small in-memory cache: entries live [ttlMs], the oldest used goes first past [max]. Failures are never kept. */
class TimedCache<V>(private val ttlMs: Long, private val max: Int, private val clock: () -> Long = System::currentTimeMillis) {
    private val entries = object : LinkedHashMap<String, Pair<Long, V>>(16, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Pair<Long, V>>?) = size > max
    }

    @Synchronized
    fun get(key: String): V? {
        val (at, value) = entries[key] ?: return null
        if (clock() - at >= ttlMs) {
            entries.remove(key)
            return null
        }
        return value
    }

    @Synchronized
    fun put(key: String, value: V) {
        entries[key] = clock() to value
    }

    suspend fun getOrLoad(key: String, force: Boolean = false, load: suspend () -> V): V =
        (if (force) null else get(key)) ?: load().also { put(key, it) }
}
