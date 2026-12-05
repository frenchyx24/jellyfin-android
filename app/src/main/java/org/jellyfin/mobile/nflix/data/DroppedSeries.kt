package org.jellyfin.mobile.nflix.data

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.edit

/**
 * Séries abandonnées (plan d'évolution, phase 5): a series the member gave up stays in the watch
 * history but leaves « Reprendre » / « À suivre ». Stored per Jellyfin user on the device; [version]
 * is Compose state so rows refilter as soon as a series is dropped or restored.
 */
object DroppedSeries {
    private const val PREFS = "nflix_dropped_series"
    private var context: Context? = null

    /** Bumped on every change (read it in composition to refilter). */
    var version by mutableStateOf(0)
        private set

    fun init(context: Context) {
        this.context = context.applicationContext
    }

    private fun key(userId: String?) = "u:" + userId.orEmpty().replace("-", "").lowercase()

    private fun norm(id: String) = id.replace("-", "").lowercase()

    /** Ids (normalized, no dashes) of the series this user dropped. */
    fun ids(userId: String?): Set<String> =
        context?.getSharedPreferences(PREFS, Context.MODE_PRIVATE)?.getStringSet(key(userId), emptySet()).orEmpty()

    fun isDropped(userId: String?, seriesId: String?): Boolean = seriesId != null && norm(seriesId) in ids(userId)

    fun drop(userId: String?, seriesId: String) = update(userId) { it + norm(seriesId) }

    fun restore(userId: String?, seriesId: String) = update(userId) { it - norm(seriesId) }

    private fun update(userId: String?, change: (Set<String>) -> Set<String>) {
        val prefs = context?.getSharedPreferences(PREFS, Context.MODE_PRIVATE) ?: return
        prefs.edit { putStringSet(key(userId), change(prefs.getStringSet(key(userId), emptySet()).orEmpty())) }
        version++
    }
}
