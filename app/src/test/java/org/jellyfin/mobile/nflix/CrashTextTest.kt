package org.jellyfin.mobile.nflix

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class CrashTextTest {
    @Test
    fun `keeps the readable runs of a tombstone protobuf, one per line`() {
        val bytes = byteArrayOf(0x0A, 0x07) + "SIGSEGV".toByteArray() + byteArrayOf(0x12, 0x00, 0x01) +
            "libvlc.so (es_out_Control+42)".toByteArray() + byteArrayOf(0x1A)
        assertEquals("SIGSEGV\nlibvlc.so (es_out_Control+42)\n", CrashText.printableStrings(bytes))
    }

    @Test
    fun `drops runs shorter than four characters`() {
        val bytes = "ab".toByteArray() + byteArrayOf(0x00) + "abcd".toByteArray()
        assertEquals("abcd\n", CrashText.printableStrings(bytes))
    }
}
