package org.jellyfin.mobile.nflix

import kotlinx.serialization.SerializationException
import org.jellyfin.mobile.downloads.DownloadProgress
import org.jellyfin.mobile.nflix.data.NflixHttpException
import org.jellyfin.mobile.nflix.data.NoticeFormat
import org.jellyfin.mobile.nflix.data.UserMessages
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import java.net.UnknownHostException

class ScreenTextTest {
    @Test
    fun `network and parser errors never reach the screen raw`() {
        assertEquals(UserMessages.OFFLINE, UserMessages.of(UnknownHostException("Unable to resolve host")))
        assertEquals("Le serveur a répondu par une erreur (500).", UserMessages.of(NflixHttpException(500, "HTTP 500 /Items")))
        assertEquals(UserMessages.GENERIC, UserMessages.of(SerializationException("Unexpected JSON token")))
        assertEquals("Code PIN incorrect.", UserMessages.of(IllegalStateException("Code PIN incorrect.")))
    }

    @Test
    fun `announcement preview drops an empty name and line breaks`() {
        assertEquals("Bonjour, votre abonnement", NoticeFormat.preview("Bonjour ,\n\nvotre abonnement"))
        assertEquals("Hello, la suite", NoticeFormat.preview("Hello {name} , la suite"))
        assertEquals("Bonjour Marie, la suite", NoticeFormat.preview("Bonjour Marie, la suite"))
    }

    @Test
    fun `download percent stays below 100 until done`() {
        assertEquals(50, DownloadProgress.percent(50, 100))
        assertEquals(99, DownloadProgress.percent(120, 100))
        assertEquals(0, DownloadProgress.percent(10, 0))
    }
}
