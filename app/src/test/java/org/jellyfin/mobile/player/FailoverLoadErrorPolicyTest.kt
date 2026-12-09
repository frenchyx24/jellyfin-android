package org.jellyfin.mobile.player

import androidx.media3.common.C
import androidx.media3.common.ParserException
import androidx.media3.common.PlaybackException
import org.jellyfin.mobile.player.FailoverLoadErrorPolicy.Companion.MAX_NETWORK_LOAD_RETRIES
import org.jellyfin.mobile.player.FailoverLoadErrorPolicy.Companion.isNetworkFailure
import org.jellyfin.mobile.player.FailoverLoadErrorPolicy.Companion.isRetryableLoadError
import org.jellyfin.mobile.player.FailoverLoadErrorPolicy.Companion.isRetryableStatus
import org.jellyfin.mobile.player.FailoverLoadErrorPolicy.Companion.networkRetryDelayMs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException

/** A server failover holds requests up to ~45 s: playback must wait, not fail. */
class FailoverLoadErrorPolicyTest {
    @Test
    fun retryDelaysGrowCapAndLastAtLeastNinetySeconds() {
        assertEquals(1_000L, networkRetryDelayMs(1))
        assertEquals(2_000L, networkRetryDelayMs(2))
        assertEquals(4_000L, networkRetryDelayMs(3))
        assertEquals(4_000L, networkRetryDelayMs(MAX_NETWORK_LOAD_RETRIES))
        assertEquals(C.TIME_UNSET, networkRetryDelayMs(MAX_NETWORK_LOAD_RETRIES + 1))
        assertTrue((1..MAX_NETWORK_LOAD_RETRIES).sumOf { networkRetryDelayMs(it) } >= 90_000L)
        assertTrue(FailoverLoadErrorPolicy().getMinimumLoadableRetryCount(C.DATA_TYPE_MEDIA) >= MAX_NETWORK_LOAD_RETRIES)
    }

    @Test
    fun onlyFailoverStatusesAndIoAreRetried() {
        for (code in listOf(408, 429, 500, 502, 503, 504)) assertTrue("$code", isRetryableStatus(code))
        for (code in listOf(400, 401, 403, 404)) assertFalse("$code", isRetryableStatus(code))
        assertTrue(isRetryableLoadError(IOException("reset")))
        assertFalse(isRetryableLoadError(ParserException.createForMalformedContainer("bad", null)))
    }

    @Test
    fun failoverErrorsAreNetworkFailuresButRefusalsAndBadDataAreNot() {
        assertTrue(isNetworkFailure(PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED, IOException("reset")))
        assertTrue(isNetworkFailure(PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT, null))
        assertFalse(isNetworkFailure(PlaybackException.ERROR_CODE_IO_FILE_NOT_FOUND, null))
        assertFalse(isNetworkFailure(PlaybackException.ERROR_CODE_IO_NO_PERMISSION, null))
        assertFalse(isNetworkFailure(PlaybackException.ERROR_CODE_PARSING_CONTAINER_MALFORMED, ParserException.createForMalformedContainer("bad", null)))
        assertFalse(isNetworkFailure(PlaybackException.ERROR_CODE_DECODING_FAILED, null))
    }
}
