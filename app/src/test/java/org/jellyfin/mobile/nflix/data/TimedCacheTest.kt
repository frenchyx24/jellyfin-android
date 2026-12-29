package org.jellyfin.mobile.nflix.data

import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

class TimedCacheTest {
    private var now = 0L
    private val cache = TimedCache<String>(1_000L, 2) { now }

    @Test
    fun `entries expire`() {
        cache.put("a", "1")
        now = 999
        assertEquals("1", cache.get("a"))
        now = 1_000
        assertNull(cache.get("a"))
    }

    @Test
    fun `the oldest used entry goes first`() {
        cache.put("a", "1")
        cache.put("b", "2")
        cache.get("a")
        cache.put("c", "3")
        assertEquals("1", cache.get("a"))
        assertNull(cache.get("b"))
    }

    @Test
    fun `loads once, again when forced, and never keeps a failure`() = runBlocking {
        var loads = 0
        assertEquals("1", cache.getOrLoad("a") { (++loads).toString() })
        assertEquals("1", cache.getOrLoad("a") { (++loads).toString() })
        assertEquals("2", cache.getOrLoad("a", force = true) { (++loads).toString() })
        runCatching { cache.getOrLoad("b") { error("offline") } }
        assertNull(cache.get("b"))
    }
}
