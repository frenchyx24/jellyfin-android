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
import kotlinx.serialization.builtins.serializer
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

    fun seenEpisodes(): Set<String> = try {
        Json.decodeFromString(ListSerializer(String.serializer()), prefs.getString(KEY_EPISODES, "[]").orEmpty()).toCollection(LinkedHashSet())
    } catch (_: ClassCastException) {
        prefs.edit { remove(KEY_EPISODES); remove(KEY_EPISODE_CURSOR) }
        emptySet()
    } catch (_: Exception) {
        emptySet()
    }
    fun setSeenEpisodes(ids: List<String>) = prefs.edit {
        putString(KEY_EPISODES, Json.encodeToString(ListSerializer(String.serializer()), ids.takeLast(800)))
    }

    fun notifiedItemIds(): Set<String> = runCatching {
        Json.decodeFromString(ListSerializer(String.serializer()), prefs.getString(KEY_NOTIFIED_ITEMS, "[]").orEmpty()).toSet()
    }.getOrDefault(emptySet())

    fun markNotifiedItemIds(ids: Collection<String>) {
        if (ids.isEmpty()) return
        val normalized = ids.map { NflixAlerts.itemKey(it) }
        val ordered = (notifiedItemIds().filterNot { it in normalized } + normalized).takeLast(800)
        prefs.edit { putString(KEY_NOTIFIED_ITEMS, Json.encodeToString(ListSerializer(String.serializer()), ordered)) }
    }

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

    fun history(): List<AlertHistoryEntry> = synchronized(historyLock) { runCatching {
        Json.decodeFromString(ListSerializer(AlertHistoryEntry.serializer()), prefs.getString(KEY_HISTORY, "[]").orEmpty())
    }.getOrDefault(emptyList()).filter { System.currentTimeMillis() - it.timeMs <= HISTORY_AGE_MS }.take(200) }

    fun record(alert: NflixAlert) {
        synchronized(historyLock) {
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
    }

    fun markRead(id: String) = synchronized(historyLock) { saveHistory(history().map { if (it.id == id) it.copy(read = true) else it }) }
    fun updateText(id: String, text: String) = synchronized(historyLock) { saveHistory(history().map { if (it.id == id) it.copy(text = text) else it }) }
    fun markAllRead() = synchronized(historyLock) { saveHistory(history().map { it.copy(read = true) }) }
    fun deleteHistory(id: String) = synchronized(historyLock) { saveHistory(history().filterNot { it.id == id }) }
    fun restoreHistory(entry: AlertHistoryEntry) = synchronized(historyLock) {
        saveHistory((history().filterNot { it.id == entry.id } + entry).sortedByDescending { it.timeMs })
    }
    fun clearHistory() = synchronized(historyLock) { prefs.edit { remove(KEY_HISTORY) } }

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
        remove(KEY_EPISODE_CURSOR); remove(KEY_EPISODES); remove(KEY_NOTIFIED_ITEMS); remove(KEY_HISTORY)
        prefs.all.keys.filter { it.startsWith("chat_") }.forEach { remove(it) }
    }

    private companion object {
        val historyLock = Any()
        const val KEY_MASTER = "master"
        const val KEY_POSTED = "posted"
        const val KEY_BADGES = "known_badges"
        const val KEY_LAST_RUN = "last_run"
        const val KEY_BADGE_CURSOR = "badge_cursor"
        const val KEY_EPISODE_CURSOR = "episode_cursor"
        const val KEY_EPISODES = "episode_ids"
        const val KEY_NOTIFIED_ITEMS = "notified_item_ids"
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
    const val EXTRA_PLAY_ITEM = "org.jellyfin.mobile.nflix.PLAY_ITEM"
    const val ACTION_ADD_TO_LIST = "org.jellyfin.mobile.nflix.ADD_TO_LIST"
    const val EXTRA_ACTION_ITEM = "org.jellyfin.mobile.nflix.ACTION_ITEM"
    const val EXTRA_ACTION_ALERT_ID = "org.jellyfin.mobile.nflix.ACTION_ALERT_ID"
    const val EXTRA_ACTION_KIND = "org.jellyfin.mobile.nflix.ACTION_KIND"
    private const val WORK = "nflix-alerts"
    private const val WORK_NOW = "nflix-alerts-now"
    const val TAG_SERVER = "nflix-alert"
    const val TAG_LOCAL = "nflix-achievement"

    /** Stable Int for a Long id, never 0 (0 is used by the player notifications' intents). */
    fun intId(id: Long): Int =
        if (id in 1..Int.MAX_VALUE.toLong()) id.toInt()
        else ((id * -7046029254386353131L) ushr 33).toInt().let { if (it == 0) 1 else -it }

    private const val CHAT_SUMMARY_ID = 0x4ff1a5

    fun isJellyfinId(id: String): Boolean = id.replace("-", "").matches(Regex("[0-9a-fA-F]{32}"))
    fun itemKey(id: String): String = id.replace("-", "").lowercase()

    fun createChannel(context: Context) {
        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        val oldChannel = manager.getNotificationChannel(CHANNEL)
        val importance = if (oldChannel?.importance == NotificationManager.IMPORTANCE_NONE) {
            NotificationManager.IMPORTANCE_NONE
        } else NotificationManager.IMPORTANCE_DEFAULT
        AlertKind.entries.forEach { kind ->
            if (manager.getNotificationChannel(channelId(kind)) == null) manager.createNotificationChannel(
                NotificationChannel(channelId(kind), kind.label, importance).apply {
                    description = kind.description
                },
            )
        }
        manager.deleteNotificationChannel(CHANNEL)
    }

    fun channelId(kind: AlertKind): String = "nflix_alert_${kind.wire}"

    fun permissionGranted(context: Context): Boolean =
        Build.VERSION.SDK_INT < 33 || ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED

    fun canNotify(context: Context): Boolean {
        if (!permissionGranted(context) || !NotificationManagerCompat.from(context).areNotificationsEnabled()) return false
        val channel = context.getSystemService(NotificationManager::class.java)?.getNotificationChannel(channelId(AlertKind.Announcement))
        return channel == null || channel.importance != NotificationManager.IMPORTANCE_NONE
    }

    /** Opens the title page of [itemId] when tapped; falls back to the app home. */
    fun post(context: Context, alert: NflixAlert, tag: String = TAG_SERVER): Boolean {
        val intent = Intent(context, MainActivity::class.java)
            .setData(android.net.Uri.parse("nflix://alert/$tag/${alert.id}"))
            .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_NEW_TASK)
        alert.itemId?.takeIf(::isJellyfinId)?.let { intent.putExtra(EXTRA_OPEN_ITEM, it) }
        val open = PendingIntent.getActivity(context, intId(alert.id), intent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val kind = AlertKind.of(alert.kind)
        val channel = kind?.let(::channelId) ?: channelId(AlertKind.Announcement)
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
                .putExtra(EXTRA_PLAY_ITEM, true)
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
            if (alert.kind == AlertKind.Episode.wire && alert.itemId != null) {
                AlertPrefs(context).markNotifiedItemIds(listOf(alert.itemId))
            }
            val lines = manager.activeNotifications.orEmpty()
                .filter { it.notification.group == group && it.id != CHAT_SUMMARY_ID && (it.notification.flags and android.app.Notification.FLAG_GROUP_SUMMARY) == 0 }
                .mapNotNull { it.notification.extras?.getCharSequence(android.app.Notification.EXTRA_TEXT)?.toString() }
                .plus(alert.body).distinct().takeLast(5)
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
        val prefs = AlertPrefs(context)
        val key = "$kindWire:$alertId"
        prefs.updateText(key, "Ajouté à ma liste")
        val entry = prefs.history().firstOrNull { it.id == key } ?: return
        val manager = context.getSystemService(NotificationManager::class.java)
        val originalTag = manager?.activeNotifications?.firstOrNull { it.id == intId(alertId) }?.tag ?: TAG_LOCAL
        val intent = Intent(context, MainActivity::class.java)
            .setData(android.net.Uri.parse("nflix://alert/$originalTag/$alertId"))
            .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_NEW_TASK)
        entry.deepLink?.takeIf(::isJellyfinId)?.let { intent.putExtra(EXTRA_OPEN_ITEM, it) }
        val open = PendingIntent.getActivity(context, intId(alertId), intent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val notification = NotificationCompat.Builder(context, AlertKind.of(kindWire)?.let(::channelId) ?: channelId(AlertKind.Announcement))
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(entry.title)
            .setContentText(entry.text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(entry.text))
            .setWhen(entry.timeMs)
            .setShowWhen(true)
            .setOnlyAlertOnce(true)
            .setGroup("nflix_$kindWire")
            .setContentIntent(open)
            .setAutoCancel(true)
            .build()
        @Suppress("MissingPermission")
        NotificationManagerCompat.from(context).notify(originalTag, intId(alertId), notification)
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
        val notifiedItems = prefs.notifiedItemIds()
        val duplicateEpisodes = plan.notify.filter {
            it.kind == AlertKind.Episode.wire && it.itemId != null && NflixAlerts.itemKey(it.itemId) in notifiedItems
        }
        val toNotify = plan.notify - duplicateEpisodes.toSet()
        val posted = toNotify.filter { NflixAlerts.post(context, it) }.map { it.id }
        prefs.markPosted(posted)
        val handled = plan.ack + duplicateEpisodes.map { it.id } + posted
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
                    local.filter { alert ->
                        AlertKind.of(alert.kind)?.let(prefs::isEnabled) == true &&
                            !(alert.kind == AlertKind.Episode.wire && alert.itemId?.let(NflixAlerts::itemKey)?.let { it in prefs.notifiedItemIds() } == true)
                    }
                        .forEach { NflixAlerts.post(context, it, NflixAlerts.TAG_LOCAL) }
                }
            }
        }
        prefs.lastRun = now
        return androidx.work.ListenableWorker.Result.success()
    }

}
