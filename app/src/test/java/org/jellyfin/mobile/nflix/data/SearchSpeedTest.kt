package org.jellyfin.mobile.nflix.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.Request
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.net.ServerSocket

class SearchSpeedTest {
    @Test
    fun `cancelling the coroutine aborts a request the server never answers`() = runBlocking {
        ServerSocket(0).use { silent ->
            val call = OkHttpClient().newCall(Request.Builder().url("http://127.0.0.1:${silent.localPort}/").build())
            val job = launch(Dispatchers.IO) { call.executeCancellable { it.code } }
            delay(300)
            val started = System.currentTimeMillis()
            job.cancelAndJoin()
            assertTrue(call.isCanceled())
            assertTrue(System.currentTimeMillis() - started < 3_000)
        }
    }

    @Test
    fun `keeps only the most recently used answers, for a limited time`() {
        var now = 0L
        val cache = RecentResults<Int>(capacity = 2, ttlMs = 100, clock = { now })
        cache.put("a", 1)
        cache.put("b", 2)
        assertEquals(1, cache.get("a"))
        cache.put("c", 3)
        assertNull(cache.get("b"))
        assertEquals(1, cache.get("a"))
        now = 100
        assertNull(cache.get("c"))
    }
}
