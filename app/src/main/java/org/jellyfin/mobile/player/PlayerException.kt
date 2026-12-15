package org.jellyfin.mobile.player

sealed class PlayerException(cause: Throwable?) : Exception(cause) {
    class InvalidPlayOptions(cause: Throwable? = null) : PlayerException(cause)
    class NetworkFailure(cause: Throwable? = null) : PlayerException(cause)
    class UnsupportedContent(cause: Throwable? = null) : PlayerException(cause)

    /** Every screen of the Mira account is in use (Nflix Family 1.9 stream limit, ErrorCode RateLimitExceeded). */
    class StreamLimit : PlayerException(null)
}
