package org.jellyfin.mobile.nflix.data

import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File
import java.io.IOException

class PlatformClipsTest {
    @Test
    fun `still position depends on the platform, with later fallbacks`() {
        assertEquals(listOf(0.4f, 0.45f, 0.75f), PlatformStill.positions("Netflix"))
        assertEquals(listOf(0.3f, 0.45f, 0.75f), PlatformStill.positions("HBO Max"))
        assertEquals(listOf(0.75f, 0.45f), PlatformStill.positions("Prime Video"))
    }

    @Test
    fun `a dim frame is nearly black, a red mark on black is not`() {
        val black = IntArray(1000) { 0xFF101010.toInt() }
        assertTrue(PlatformStill.isNearlyBlack(PlatformStill.litShare(black)))
        val mark = black.copyOf().also { pixels -> repeat(20) { pixels[it] = 0xFFE50914.toInt() } }
        assertFalse(PlatformStill.isNearlyBlack(PlatformStill.litShare(mark)))
        assertEquals(0f, PlatformStill.litShare(IntArray(0)))
    }

    @Test
    fun `picks the first visible frame, else the least dark one`() {
        val shares = mapOf(0.4f to 0f, 0.45f to 0.5f, 0.75f to 0.9f)
        assertEquals(0.45f, PlatformStill.pick(listOf(0.4f, 0.45f, 0.75f), { it }, { shares.getValue(it) }))
        val dark = mapOf(0.4f to 0f, 0.45f to 0.005f, 0.75f to 0.001f)
        assertEquals(0.45f, PlatformStill.pick(listOf(0.4f, 0.45f, 0.75f), { it }, { dark.getValue(it) }))
        assertNull(PlatformStill.pick<Float>(listOf(0.4f), { null }, { 1f }))
    }

    @Test
    fun `fetches a clip once per version and drops older versions`(@TempDir root: File) = runBlocking {
        val store = PlatformClipStore(File(root, "clips"))
        var fetches = 0
        val fetch: suspend () -> ByteArray = { fetches++; byteArrayOf(1, 2, 3) }
        val first = store.clip("abc", 1, fetch)
        store.still("abc", 1).writeText("still")
        val other = store.clip("def", 1, fetch)
        store.clip("abc", 1, fetch)
        assertEquals(2, fetches)
        val second = store.clip("abc", 2, fetch)
        assertEquals(3, fetches)
        assertFalse(first.exists())
        assertFalse(store.still("abc", 1).exists())
        assertTrue(second.exists() && other.exists())
    }

    @Test
    fun `an empty download is not cached`(@TempDir root: File) {
        val store = PlatformClipStore(root)
        assertThrows(IOException::class.java) { runBlocking { store.clip("abc", 1) { ByteArray(0) } } }
        assertEquals(0, root.listFiles()?.size)
    }
}
