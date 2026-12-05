package org.jellyfin.mobile.nflix.alerts

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/** « Regarder » from a notification: the item to play once the Nflix UI is ready. */
object PendingPlay {
    private val _request = MutableStateFlow<String?>(null)
    val request: StateFlow<String?> get() = _request

    fun request(itemId: String) {
        _request.value = itemId
    }

    /** Returns the pending item once, then clears it. */
    fun take(): String? = _request.value.also { _request.value = null }
}
