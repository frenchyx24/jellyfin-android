package org.jellyfin.mobile.downloads

object DownloadProgress {
    /** Whole percent of a running download, capped at 99 until the queue marks it done. */
    fun percent(doneBytes: Long, totalBytes: Long): Int =
        if (totalBytes <= 0) 0 else (doneBytes * 100 / totalBytes).toInt().coerceIn(0, 99)
}
