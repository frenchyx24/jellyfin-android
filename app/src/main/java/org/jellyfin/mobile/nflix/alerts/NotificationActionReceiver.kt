package org.jellyfin.mobile.nflix.alerts

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import org.jellyfin.mobile.nflix.data.NflixApi
import org.koin.core.component.KoinComponent
import org.koin.core.component.inject
import timber.log.Timber

/** Performs quick notification actions without opening an Activity. */
class NotificationActionReceiver : BroadcastReceiver(), KoinComponent {
    private val api: NflixApi by inject()

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != NflixAlerts.ACTION_ADD_TO_LIST) return
        val itemId = intent.getStringExtra(NflixAlerts.EXTRA_ACTION_ITEM)?.takeIf(ITEM_ID::matches) ?: return
        val alertId = intent.getLongExtra(NflixAlerts.EXTRA_ACTION_ALERT_ID, 0)
        val kind = intent.getStringExtra(NflixAlerts.EXTRA_ACTION_KIND) ?: return
        val pending = goAsync()
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            try {
                api.send("POST", "UserFavoriteItems/$itemId", mapOf("userId" to api.userId))
                NflixAlerts.markAddedToList(context.applicationContext, alertId, kind, itemId)
            } catch (error: Exception) {
                Timber.w(error, "Unable to add notification item to favorites")
            } finally {
                pending.finish()
            }
        }
    }

    private companion object {
        val ITEM_ID = Regex("[0-9a-fA-F]{32}")
    }
}
