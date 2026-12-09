package org.jellyfin.mobile.player

import android.content.Context
import androidx.media3.common.C
import androidx.media3.common.ParserException
import androidx.media3.common.PlaybackException
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.datasource.HttpDataSource
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.exoplayer.upstream.DefaultLoadErrorHandlingPolicy
import androidx.media3.exoplayer.upstream.LoadErrorHandlingPolicy
import java.io.IOException

/**
 * Nflix server failover (HA cluster): for up to ~45 s requests are held by the front proxy, or fail
 * with a reset, a timeout or 502/503/504. Playback must wait through it, never stop on an error:
 * network-type load errors are retried 1 s, 2 s, then every 4 s, for at least 90 s of waiting.
 */
class FailoverLoadErrorPolicy : DefaultLoadErrorHandlingPolicy() {
    override fun getMinimumLoadableRetryCount(dataType: Int): Int = MAX_NETWORK_LOAD_RETRIES

    override fun getRetryDelayMsFor(loadErrorInfo: LoadErrorHandlingPolicy.LoadErrorInfo): Long {
        if (!isRetryableLoadError(loadErrorInfo.exception)) return super.getRetryDelayMsFor(loadErrorInfo)
        return networkRetryDelayMs(loadErrorInfo.errorCount)
    }

    companion object {
        const val MAX_NETWORK_LOAD_RETRIES = 24 // 1 + 2 + 22 x 4 s = 91 s of delays
        const val SILENT_RECOVERY_WINDOW_MS = 90_000L

        fun networkRetryDelayMs(errorCount: Int): Long = when {
            errorCount > MAX_NETWORK_LOAD_RETRIES -> C.TIME_UNSET
            errorCount == 1 -> 1_000L
            errorCount == 2 -> 2_000L
            else -> 4_000L
        }

        /** HTTP statuses a failover produces (held, overloaded, gateway). */
        fun isRetryableStatus(code: Int): Boolean = code == 408 || code == 429 || code in 500..599

        fun isRetryableLoadError(error: Throwable): Boolean = when (error) {
            is ParserException -> false
            is HttpDataSource.InvalidResponseCodeException -> isRetryableStatus(error.responseCode)
            else -> error is IOException
        }

        fun isNetworkPlaybackError(error: PlaybackException): Boolean = isNetworkFailure(error.errorCode, error.cause)

        /** Network trouble a failover can cause; a real refusal (401, 404...) or bad data is not one. */
        fun isNetworkFailure(errorCode: Int, firstCause: Throwable?): Boolean {
            var cause = firstCause
            while (cause != null) {
                if (cause is ParserException) return false
                if (cause is HttpDataSource.InvalidResponseCodeException) return isRetryableStatus(cause.responseCode)
                cause = cause.cause
            }
            return errorCode in 2_000..2_999 && errorCode != PlaybackException.ERROR_CODE_IO_FILE_NOT_FOUND &&
                errorCode != PlaybackException.ERROR_CODE_IO_NO_PERMISSION
        }

        /** Media source for players built outside Koin (music service): same timeouts and policy. */
        fun mediaSourceFactory(context: Context): DefaultMediaSourceFactory = DefaultMediaSourceFactory(context)
            .setDataSourceFactory(
                DefaultDataSource.Factory(
                    context,
                    DefaultHttpDataSource.Factory().setConnectTimeoutMs(15_000).setReadTimeoutMs(50_000),
                ),
            )
            .setLoadErrorHandlingPolicy(FailoverLoadErrorPolicy())
    }
}
