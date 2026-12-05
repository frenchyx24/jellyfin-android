package org.jellyfin.mobile.nflix.alerts

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.core.content.edit
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import org.jellyfin.mobile.MainActivity
import org.jellyfin.mobile.R
import org.jellyfin.mobile.app.ApiClientController
import org.koin.core.component.KoinComponent
import org.koin.core.component.inject
import timber.log.Timber
import java.util.concurrent.TimeUnit

/** Per-kind switches and the small local ledger of notifications already posted. */
class AlertPrefs(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences("nflix_alerts", Context.MODE_PRIVATE)
    private val _version = MutableStateFlow(0)
    val version: StateFlow<Int> = _version.asStateFlow()

    var masterEnabled: Boolean
        get() = prefs.getBoolean(KEY_MASTER, true)
        set(value) { prefs.edit { putBoolean(KEY_MASTER, value) }; _version.value++ }

    fun isEnabled(kind: AlertKind): Boolean = masterEnabled && prefs.getBoolean("kind_${kind.wire}", true)

    /** Night do-not-disturb: chat notifications are held from 22 h to 8 h. */
    var quietNights: Boolean
        get() = prefs.getBoolean("quiet_nights", true)
        set(value) { prefs.edit { putBoolean("quiet_nights", value) }; _version.value++ }

    fun chatCursor(conversationId: String): Long = prefs.getLong("chat_$conversationId", -1)

    fun setChatCursor(conversationId: String, id: Long) = prefs.edit { putLong("chat_$conversationId", id) }

    /** Horus requests already known as available; null before the first check. */
    fun horusSeen(): Set<String>? = prefs.getStringSet("horus_seen", null)?.toSet()

    fun setHorusSeen(keys: Set<String>) = prefs.edit { putStringSet("horus_seen", keys) }

    var episodeCursor: Long?
        get() = prefs.getLong(KEY_EPISODE_CURSOR, 0).takeIf { it > 0 }
        set(value) { prefs.edit { if (value == null) remove(KEY_EPISODE_CURSOR) else putLong(KEY_EPISODE_CURSOR, value) } }

    fun seenEpisodes(): Set<String> = prefs.getStringSet(KEY_EPISODES, emptySet()).orEmpty().toSet()
    fun setSeenEpisodes(ids: Set<String>) = prefs.edit { putStringSet(KEY_EPISODES, ids) }

    fun kindSwitch(kind: AlertKind): Boolean = prefs.getBoolean("kind_${kind.wire}", true)

    fun setEnabled(kind: AlertKind, enabled: Boolean) {
        prefs.edit { putBoolean("kind_${kind.wire}", enabled) }
        _version.value++
    }

    /** Ids posted on this phone; trimmed to the most recent ones. */
    fun posted(): Set<Long> = prefs.getStringSet(KEY_POSTED, emptySet()).orEmpty().mapNotNullTo(HashSet()) { it.toLongOrNull() }

    fun markPosted(ids: Collection<Long>) {
        if (ids.isEmpty()) return
        val all = (posted() + ids).sortedDescending().take(400)
        prefs.edit { putStringSet(KEY_POSTED, all.mapTo(HashSet()) { it.toString() }) }
    }

    fun forgetPosted(ids: Collection<Long>) {
        if (ids.isEmpty()) return
        val left = posted() - ids.toSet()
        prefs.edit { putStringSet(KEY_POSTED, left.mapTo(HashSet()) { it.toString() }) }
    }

    fun history(): List<AlertHistoryEntry> = runCatching {
        Json.decodeFromString(ListSerializer(AlertHistoryEntry.serializer()), prefs.getString(KEY_HISTORY, "[]").orEmpty())
    }.getOrDefault(emptyList()).filter { System.currentTimeMillis() - it.timeMs <= HISTORY_AGE_MS }.take(200)

    fun record(alert: NflixAlert) {
        val now = System.currentTimeMillis()
        val entry = AlertHistoryEntry(
            id = "${alert.kind}:${alert.id}",
            type = alert.kind,
            title = alert.title,
            text = alert.body,
            timeMs = if (alert.createdAt > 0) alert.createdAt * 1000 else now,
            deepLink = alert.itemId,
        )
        val prior = history().firstOrNull { it.id == entry.id }
        saveHistory((history().filterNot { it.id == entry.id } + entry.copy(read = prior?.read ?: false)).sortedByDescending { it.timeMs }.take(200))
    }

    fun markRead(id: String) = saveHistory(history().map { if (it.id == id) it.copy(read = true) else it })
    fun updateText(id: String, text: String) = saveHistory(history().map { if (it.id == id) it.copy(text = text) else it })
    fun markAllRead() = saveHistory(history().map { it.copy(read = true) })
    fun deleteHistory(id: String) = saveHistory(history().filterNot { it.id == id })
    fun clearHistory() = prefs.edit { remove(KEY_HISTORY) }

    private fun saveHistory(entries: List<AlertHistoryEntry>) {
        val cutoff = System.currentTimeMillis() - HISTORY_AGE_MS
        val retained = entries.filter { it.timeMs >= cutoff }.sortedByDescending { it.timeMs }.take(200)
        prefs.edit { putString(KEY_HISTORY, Json.encodeToString(ListSerializer(AlertHistoryEntry.serializer()), retained)) }
    }

    /** Badges already reported as unlocked, so only new ones notify. */
    fun knownBadges(): Set<String>? = prefs.getStringSet(KEY_BADGES, null)

    fun setKnownBadges(ids: Set<String>) = prefs.edit { putStringSet(KEY_BADGES, ids) }

    /** Server clock of the last achievement check; null until the first (silent) check. */
    var badgeCursor: String?
        get() = prefs.getString(KEY_BADGE_CURSOR, null)
        set(value) = prefs.edit { putString(KEY_BADGE_CURSOR, value) }

    var lastRun: Long
        get() = prefs.getLong(KEY_LAST_RUN, 0)
        set(value) = prefs.edit { putLong(KEY_LAST_RUN, value) }

    fun clearAccount() = prefs.edit {
        remove(KEY_POSTED); remove(KEY_BADGES); remove(KEY_LAST_RUN); remove(KEY_BADGE_CURSOR)
        remove(KEY_EPISODE_CURSOR); remove(KEY_EPISODES); remove(KEY_HISTORY)
        prefs.all.keys.filter { it.startsWith("chat_") }.forEach { remove(it) }
    }

    private companion object {
        const val KEY_MASTER = "master"
        const val KEY_POSTED = "posted"
        const val KEY_BADGES = "known_badges"
        const val KEY_LAST_RUN = "last_run"
        const val KEY_BADGE_CURSOR = "badge_cursor"
        const val KEY_EPISODE_CURSOR = "episode_cursor"
        const val KEY_EPISODES = "episode_ids"
        const val KEY_HISTORY = "history"
        const val HISTORY_AGE_MS = 60L * 24 * 60 * 60 * 1000
    }
}

@Serializable
data class AlertHistoryEntry(
    val id: String,
    val type: String,
    val title: String,
    val text: String,
    val timeMs: Long,
    val deepLink: String? = null,
    val read: Boolean = false,
)

/** Android side of the alerts: channel, notifications and the periodic worker. */
object NflixAlerts {
    const val CHANNEL = "nflix_alerts"
    const val EXTRA_OPEN_ITEM = "org.jellyfin.mobile.nflix.OPEN_ITEM"
    const val ACTION_ADD_TO_LIST = "org.jellyfin.mobile.nflix.ADD_TO_LIST"
    const val EXTRA_ACTION_ITEM = "org.jellyfin.mobile.nflix.ACTION_ITEM"
    const val EXTRA_ACTION_ALERT_ID = "org.jellyfin.mobile.nflix.ACTION_ALERT_ID"
    const val EXTRA_ACTION_KIND = "org.jellyfin.mobile.nflix.ACTION_KIND"
    private const val WORK = "nflix-alerts"
    private const val WORK_NOW = "nflix-alerts-now"
    private val ITEM_ID = Regex("[0-9a-fA-F]{32}")
    const val TAG_SERVER = "nflix-alert"
    const val TAG_LOCAL = "nflix-achievement"

    /** Stable Int for a Long id, never 0 (0 is used by the player notifications' intents). */
    fun intId(id: Long): Int =
        if (id in 1..Int.MAX_VALUE.toLong()) id.toInt()
        else ((id * -7046029254386353131L) ushr 33).toInt().let { if (it == 0) 1 else -it }

    private const val CHAT_SUMMARY_ID = 0x4ff1a5

    fun createChannel(context: Context) {
        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        AlertKind.entries.forEach { kind ->
            manager.createNotificationChannel(
                NotificationChannel(channelId(kind), kind.label, NotificationManager.IMPORTANCE_DEFAULT).apply {
                    description = kind.description
                },
            )
        }
        manager.createNotificationChannel(
            NotificationChannel(CHANNEL, "Alertes Nflix", NotificationManager.IMPORTANCE_DEFAULT).apply {
                description = "Ancien canal d'alertes Nflix."
            },
        )
    }

    fun channelId(kind: AlertKind): String = "nflix_alert_${kind.wire}"

    fun permissionGranted(context: Context): Boolean =
        Build.VERSION.SDK_INT < 33 || ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED

    fun canNotify(context: Context): Boolean {
        if (!permissionGranted(context) || !NotificationManagerCompat.from(context).areNotificationsEnabled()) return false
        val channel = context.getSystemService(NotificationManager::class.java)?.getNotificationChannel(CHANNEL)
        return channel == null || channel.importance != NotificationManager.IMPORTANCE_NONE
    }

    /** Opens the title page of [itemId] when tapped; falls back to the app home. */
    fun post(context: Context, alert: NflixAlert, tag: String = TAG_SERVER): Boolean {
        val intent = Intent(context, MainActivity::class.java)
            .setData(android.net.Uri.parse("nflix://alert/$tag/${alert.id}"))
            .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_NEW_TASK)
        alert.itemId?.takeIf { ITEM_ID.matches(it) }?.let { intent.putExtra(EXTRA_OPEN_ITEM, it) }
        val open = PendingIntent.getActivity(context, intId(alert.id), intent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val kind = AlertKind.of(alert.kind)
        val channel = kind?.let(::channelId) ?: CHANNEL
        val group = "nflix_${alert.kind}"
        val builder = NotificationCompat.Builder(context, channel)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(alert.title)
            .setContentText(alert.body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(alert.body))
            .setColor(0xFFE50914.toInt())
            .setCategory(NotificationCompat.CATEGORY_RECOMMENDATION)
            .setOnlyAlertOnce(true)
            .setGroup(group)
            .setContentIntent(open)
            .setAutoCancel(true)
        if (kind == AlertKind.Episode || kind == AlertKind.Horus) {
            val watchIntent = Intent(context, MainActivity::class.java)
                .setData(android.net.Uri.parse("nflix://notification/watch/${alert.kind}/${alert.id}"))
                .putExtra(EXTRA_OPEN_ITEM, alert.itemId)
                .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_NEW_TASK)
            val watch = PendingIntent.getActivity(context, intId(alert.id) xor 0x51000000, watchIntent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
            val listIntent = Intent(context, NotificationActionReceiver::class.java)
                .setAction(ACTION_ADD_TO_LIST)
                .putExtra(EXTRA_ACTION_ITEM, alert.itemId)
                .putExtra(EXTRA_ACTION_ALERT_ID, alert.id)
                .putExtra(EXTRA_ACTION_KIND, alert.kind)
            val addToList = PendingIntent.getBroadcast(context, intId(alert.id) xor 0x52000000, listIntent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
            builder.addAction(0, "Regarder", watch).addAction(0, "Ma liste", addToList)
        }
        val notification = builder.build()
        @Suppress("MissingPermission")
        return runCatching {
            val manager = NotificationManagerCompat.from(context)
            manager.notify(tag, intId(alert.id), notification)
            AlertPrefs(context).record(alert)
            val lines = manager.activeNotifications.orEmpty()
                .filter { it.notification.group == group && it.id != CHAT_SUMMARY_ID }
                .mapNotNull { it.notification.extras?.getCharSequence(android.app.Notification.EXTRA_TEXT)?.toString() }
                .distinct().takeLast(5)
            val summary = NotificationCompat.Builder(context, channel)
                .setSmallIcon(R.drawable.ic_notification)
                .setContentTitle(kind?.label ?: alert.title)
                .setContentText(if (lines.size == 1) lines.single() else "${lines.size} notifications")
                .setStyle(NotificationCompat.InboxStyle().setSummaryText(kind?.label).also { style -> lines.forEach(style::addLine) })
                .setColor(0xFFE50914.toInt())
                .setGroup(group)
                .setGroupSummary(true)
                .setOnlyAlertOnce(true)
                .setAutoCancel(true)
                .build()
            manager.notify(tag, CHAT_SUMMARY_ID xor (kind?.ordinal ?: 0), summary)
        }
            .onFailure { Timber.w(it, "Alert notification refused") }
            .isSuccess
    }

    fun schedule(context: Context) {
        val request = PeriodicWorkRequestBuilder<NflixAlertWorker>(15, TimeUnit.MINUTES)
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
            .build()
        WorkManager.getInstance(context.applicationContext).enqueueUniquePeriodicWork(WORK, ExistingPeriodicWorkPolicy.UPDATE, request)
    }

    /**
     * Extra passes after a Horus request (2, 6, 15, 30 and 60 min): a title is often ready within
     * minutes, sooner than the 15 min periodic run that Android may also delay.
     */
    fun followUp(context: Context) {
        val manager = WorkManager.getInstance(context.applicationContext)
        listOf(2L, 6L, 15L, 30L, 60L).forEach { minutes ->
            val request = OneTimeWorkRequestBuilder<NflixAlertWorker>()
                .setInitialDelay(minutes, TimeUnit.MINUTES)
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
                .build()
            manager.enqueueUniqueWork("$WORK_NOW-horus-$minutes", ExistingWorkPolicy.REPLACE, request)
        }
    }

    /** One immediate pass, e.g. right after the user allowed notifications. */
    fun runNow(context: Context) {
        val request = OneTimeWorkRequestBuilder<NflixAlertWorker>()
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
            .build()
        WorkManager.getInstance(context.applicationContext).enqueueUniqueWork(WORK_NOW, ExistingWorkPolicy.REPLACE, request)
    }

    fun cancel(context: Context) {
        WorkManager.getInstance(context.applicationContext).run {
            cancelUniqueWork(WORK)
            cancelUniqueWork(WORK_NOW)
        }
        AlertPrefs(context).clearAccount()
        // Posted alerts deep-link into the previous account: remove them from the tray.
        runCatching {
            val manager = context.getSystemService(NotificationManager::class.java)
            manager?.activeNotifications?.filter { it.tag == TAG_SERVER || it.tag == TAG_LOCAL }?.forEach { manager.cancel(it.tag, it.id) }
        }
    }

    /** Settings page where the user can turn Nflix notifications back on. */
    fun openSettings(context: Context) {
        val intent = Intent(android.provider.Settings.ACTION_APP_NOTIFICATION_SETTINGS)
            .putExtra(android.provider.Settings.EXTRA_APP_PACKAGE, context.packageName)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        runCatching { context.startActivity(intent) }
    }

    fun markAddedToList(context: Context, alertId: Long, kindWire: String, itemId: String) {
        val alert = NflixAlert(alertId, kindWire, "Ajouté à ma liste", "Ajouté à ma liste", itemId)
        AlertPrefs(context).updateText("$kindWire:$alertId", "Ajouté à ma liste")
        post(context, alert, TAG_LOCAL)
    }
}

/**
 * Hook for alerts produced on the phone itself (achievement unlocks): returns the alerts to post.
 * Registered by the app; absent in a cold worker process it simply yields nothing.
 */
fun interface LocalAlertSource {
    suspend fun poll(token: String, prefs: AlertPrefs): List<NflixAlert>
}

/** Koin holder: generic lists cannot be told apart by type. */
class LocalAlertSources(val sources: List<LocalAlertSource>)

/** Polls the alerts service, posts notifications and acknowledges what was handled. */
class NflixAlertWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result = AlertPoller.runForWork(applicationContext)
}

/**
 * One alerts pass, shared by the periodic worker and the instant push doorbell. Periodic,
 * immediate and push runs never overlap: the same alert is never posted twice.
 */
object AlertPoller : KoinComponent {
    private val controller: ApiClientController by inject()
    private val client: AlertsClient by inject()
    private val localSources: LocalAlertSources by inject()
    private val runLock = Mutex()

    suspend fun runForWork(context: Context): androidx.work.ListenableWorker.Result = runLock.withLock { work(context) }

    /** Push doorbell: returns quietly, failures wait for the next doorbell or the 15 min worker. */
    suspend fun run(context: Context) {
        runLock.withLock { work(context) }
    }

    private suspend fun currentToken(): String? = try {
        controller.loadSavedUser()?.accessToken?.takeIf { it.isNotBlank() }
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (e: Exception) {
        null
    }

    private suspend fun work(context: Context): androidx.work.ListenableWorker.Result {
        val token = currentToken() ?: return androidx.work.ListenableWorker.Result.success()
        val prefs = AlertPrefs(context)
        NflixAlerts.createChannel(context)
        val canNotify = NflixAlerts.canNotify(context)
        val now = System.currentTimeMillis() / 1000
        val remote = try {
            client.alerts(token)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (e: AlertsHttpException) {
            Timber.w("Alerts service answered %d", e.code)
            return if (e.code == 401) androidx.work.ListenableWorker.Result.success() else androidx.work.ListenableWorker.Result.retry()
        } catch (e: java.io.IOException) {
            return androidx.work.ListenableWorker.Result.retry()
        } catch (e: IllegalArgumentException) {
            Timber.w("Alerts answer unreadable")
            return androidx.work.ListenableWorker.Result.retry()
        }
        // Master switch off: alerts are consumed silently, like a disabled kind.
        val plan = AlertDispatch.plan(remote, { prefs.isEnabled(it) }, canNotify, prefs.posted(), now)
        // Signed out meanwhile: post nothing for the previous account.
        if (currentToken() != token) return androidx.work.ListenableWorker.Result.success()
        val posted = plan.notify.filter { NflixAlerts.post(context, it) }.map { it.id }
        prefs.markPosted(posted)
        val handled = plan.ack + posted
        try {
            client.ack(token, handled)
            prefs.forgetPosted(handled)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (e: Exception) {
            Timber.w("Alerts ack failed, retried next run")
        }
        if (canNotify && prefs.masterEnabled) {
            localSources.sources.forEach { source ->
                val local = try {
                    source.poll(token, prefs)
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (e: Exception) {
                    emptyList()
                }
                if (currentToken() == token) {
                    local.filter { alert -> AlertKind.of(alert.kind)?.let(prefs::isEnabled) == true }
                        .forEach { NflixAlerts.post(context, it, NflixAlerts.TAG_LOCAL) }
                }
            }
        }
        prefs.lastRun = now
        return androidx.work.ListenableWorker.Result.success()
    }

}
