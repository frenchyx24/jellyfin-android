package org.jellyfin.mobile.nflix.ui.screens

import org.jellyfin.mobile.downloads.DownloadStatus
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

class DownloadSummaryTest {
    @Test
    fun `nothing asked for gives no summary`() {
        assertNull(downloadSummary(emptyList(), emptyMap()))
        assertNull(downloadSummary(listOf("a"), mapOf("b" to DownloadStatus.DOWNLOADED)))
    }

    @Test
    fun `counts finished tracks once, with or without dashes`() {
        val states = mapOf("ab" to DownloadStatus.DOWNLOADED)
        assertEquals(1 to 2, downloadSummary(listOf("a-b", "ab", "cd"), states))
    }
}
