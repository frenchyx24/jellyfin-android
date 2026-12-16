package org.jellyfin.mobile.nflix.push

import android.app.ForegroundServiceStartNotAllowedException
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.net.ConnectivityManager
import android.net.Network
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import org.jellyfin.mobile.R
import org.jellyfin.mobile.app.ApiClientController
import org.jellyfin.mobile.nflix.alerts.AlertPoller
import org.koin.core.component.KoinComponent
import org.koin.core.component.inject
import timber.log.Timber
import java.util.concurrent.TimeUnit

/**
 * Foreground service holding the ntfy WebSocket of this device's private topic, so Nflix alerts
 * ring within seconds even in Doze (with the battery exemption). Reconnects with backoff, on
 * network return and on screen on; a 30 s watchdog kills silent (zombie) sockets.
 */
class NflixPushService : Service(), KoinComponent {
    private val controller: ApiClientController by inject()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    // Socket state is only touched on the main thread (listener callbacks hop with post()).
    private val main = android.os.Handler(android.os.Looper.getMainLooper())
    private var socket: WebSocket? = null
    private var opened = false
    private var connectStartedAt = 0L
    @Volatile private var lastFrameAt = 0L
    private var reconnect: Job? = null
    private var watchdog: Job? = null
    private var backoffMs = PushProtocol.MIN_BACKOFF
    private var generation = 0
    private var networkCallback: ConnectivityManager.NetworkCallback? = null
    private var registering: Job? = null
    private var destroyed = false
    private var lastStartId = 0
    /** Network the current socket was opened on; a different default network means reconnect now. */
    private var socketNetwork: Network? = null
    private var defaultNetwork: Network? = null
    private var openedAt = 0L
    private var lastScreenWake = 0L
    private var ringJob: Job? = null
    @Volatile private var ringAgain = false

    private val screenReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            // Screen back on: the radio may have slept. Refetch at once, and reconnect only a socket
            // that is not open or has been silent; debounced so unlocks do not storm the servers.
            main.post {
                if (destroyed) return@post
                val now = System.currentTimeMillis()
                if (now - lastScreenWake < SCREEN_DEBOUNCE_MS) return@post
                lastScreenWake = now
                if (!opened || now - lastFrameAt > SCREEN_SILENT_MS) reconnectNow(resetBackoff = true)
                ring()
            }
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        createChannel(this)
        val notification = buildNotification(this)
        val type = if (Build.VERSION.SDK_INT >= 34) ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE else 0
        try {
            ServiceCompat.startForeground(this, ID_SERVICE, notification, type)
        } catch (error: Exception) {
            // Background/sticky restart refused (Android 12+ without the battery exemption): quit
            // cleanly; the app, the boot receiver or the watchdog start it again later.
            Timber.w("Nflix push foreground refused: %s", error.javaClass.simpleName)
            destroyed = true
            stopSelf()
            return
        }
        val connectivity = getSystemService(ConnectivityManager::class.java)
        networkCallback = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) {
                // Also called right after registration: a socket on this same network stays as it is.
                main.post {
                    if (destroyed) return@post
                    defaultNetwork = network
                    if (socket == null || (socketNetwork != null && socketNetwork != network)) reconnectNow(resetBackoff = true)
                    else if (socketNetwork == null) socketNetwork = network
                }
            }

            override fun onLost(network: Network) {
                main.post {
                    if (destroyed) return@post
                    if (defaultNetwork == network) defaultNetwork = null
                    if (socketNetwork == network) {
                        socketNetwork = null
                        reconnectNow(resetBackoff = true)
                    }
                }
            }
        }.also { callback -> runCatching { connectivity?.registerDefaultNetworkCallback(callback) } }
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_SCREEN_ON)
        }
        ContextCompat.registerReceiver(this, screenReceiver, filter, ContextCompat.RECEIVER_NOT_EXPORTED)
        startWatchdog()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        lastStartId = startId
        if (destroyed || !PushState.enabled(this)) {
            stopSelf()
            return START_NOT_STICKY
        }
        // Registration is an idempotent upsert (same topic for this install): it also moves the
        // topic to the account in use after a sign-in or a family profile switch.
        if (socket == null && PushState.topic(this) != null) connect()
        ensureRegistered()
        ring()
        return START_STICKY
    }

    /** Registers the topic (first start, or after a revocation) then connects. */
    private fun ensureRegistered() {
        if (registering?.isActive == true) return
        registering = scope.launch {
            val token = currentToken()
            if (token == null) {
                // Signed out: nothing to listen to.
                PushState.setConnection("hors connexion")
                main.post { stopSelf(lastStartId) }
                return@launch
            }
            try {
                val (url, topic) = PushApi.register(this@NflixPushService, token)
                val changed = topic != PushState.topic(this@NflixPushService) || url != PushState.ntfyUrl(this@NflixPushService)
                PushState.saveRegistration(this@NflixPushService, url, topic)
                main.post { if (!destroyed && (changed || socket == null)) reconnectNow(resetBackoff = false) }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: PushHttpException) {
                Timber.w("Nflix push registration refused: %d", error.code)
                if (PushState.topic(this@NflixPushService) == null) PushState.setConnection("enregistrement impossible")
            } catch (error: Exception) {
                // Offline: keep the known topic, the socket reconnects on its own.
                Timber.w("Nflix push registration failed: %s", error.javaClass.simpleName)
                if (PushState.topic(this@NflixPushService) == null) PushState.setConnection("enregistrement impossible")
            }
        }
    }

    private fun reconnectNow(resetBackoff: Boolean) {
        if (destroyed) return
        if (resetBackoff) backoffMs = PushProtocol.MIN_BACKOFF
        reconnect?.cancel()
        generation++
        socket?.cancel()
        socket = null
        connect()
    }

    private fun connect() {
        if (destroyed || socket != null) return
        val topic = PushState.topic(this)
        if (!PushProtocol.validTopic(topic)) {
            ensureRegistered()
            return
        }
        val base = PushState.ntfyUrl(this).takeIf(PushProtocol::validOrigin) ?: PushState.DEFAULT_NTFY
        val current = ++generation
        opened = false
        socketNetwork = defaultNetwork
        connectStartedAt = System.currentTimeMillis()
        PushState.setConnection("connexion…")
        val request = Request.Builder().url(PushProtocol.webSocketUrl(base, topic!!, PushState.lastEventId(this)))
            .header("User-Agent", "Nflix Android").build()
        socket = client.newWebSocket(request, object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) {
                main.post {
                    if (current != generation) return@post
                    opened = true
                    openedAt = System.currentTimeMillis()
                    lastFrameAt = openedAt
                    PushState.setConnection("connecté")
                }
            }

            override fun onMessage(webSocket: WebSocket, text: String) {
                lastFrameAt = System.currentTimeMillis()
                val event = PushProtocol.parseEvent(text) ?: return
                if (event.event != "message") return
                main.post {
                    if (current != generation) return@post
                    if (event.id.isNotBlank()) PushState.setLastEventId(this@NflixPushService, event.id)
                    PushState.markDoorbell(this@NflixPushService)
                    ring()
                }
            }

            override fun onClosing(webSocket: WebSocket, code: Int, reason: String) {
                webSocket.close(1000, null)
                main.post { scheduleReconnect(current) }
            }

            override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
                main.post { scheduleReconnect(current) }
            }

            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                val code = response?.code
                main.post {
                    if (current != generation) return@post
                    // Topic revoked or unknown: drop it; the next connect (after the backoff) registers again.
                    if (code == 403 || code == 404) PushState.clearRegistration(this@NflixPushService)
                    scheduleReconnect(current)
                }
            }
        })
    }

    private fun scheduleReconnect(current: Int) {
        if (destroyed || current != generation) return
        // onClosing then onClosed for one close: count it once.
        if (socket == null && reconnect?.isActive == true) return
        socket = null
        opened = false
        PushState.setConnection("reconnexion…")
        val wait = backoffMs
        backoffMs = PushProtocol.nextBackoff(backoffMs)
        reconnect?.cancel()
        reconnect = scope.launch {
            delay(wait)
            main.post { if (current == generation && PushState.enabled(this@NflixPushService)) connect() }
        }
    }

    /** Every 30 s: reconnect a socket stuck opening or silent past the server keepalive. */
    private fun startWatchdog() {
        watchdog = scope.launch {
            while (isActive) {
                delay(WATCHDOG_MS)
                main.post {
                    if (destroyed) return@post
                    val now = System.currentTimeMillis()
                    // Backoff resets only once a socket proved stable, never on a bare open.
                    if (opened && now - openedAt > STABLE_MS) backoffMs = PushProtocol.MIN_BACKOFF
                    val stuck = socket != null && !opened && now - connectStartedAt > PushProtocol.OPEN_TIMEOUT_MS
                    val zombie = socket != null && opened && PushProtocol.isZombie(lastFrameAt, now)
                    when {
                        stuck || zombie -> {
                            Timber.i("Nflix push socket %s, reconnecting", if (zombie) "silent" else "stuck")
                            reconnectNow(resetBackoff = false)
                        }
                        socket == null && reconnect?.isActive != true && registering?.isActive != true -> connect()
                    }
                }
            }
        }
    }

    /** Doorbell: fetch alerts from the API under a short wake lock. The ntfy body is never trusted. */
    private fun ring() {
        if (destroyed) return
        // Coalesced: a burst of doorbells gives one poll, plus one more if a bell came during it.
        if (ringJob?.isActive == true) {
            ringAgain = true
            return
        }
        val wake = getSystemService(PowerManager::class.java)
            ?.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "nflix:push-doorbell")?.apply { acquire(WAKE_MS) }
        ringJob = scope.launch {
            try {
                do {
                    ringAgain = false
                    AlertPoller.run(applicationContext)
                } while (ringAgain)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                Timber.w("Nflix push fetch failed: %s", error.javaClass.simpleName)
            } finally {
                runCatching { if (wake?.isHeld == true) wake.release() }
                // A bell that came after the last check is not lost.
                val self = coroutineContext[Job]
                main.post {
                    if (ringJob === self) ringJob = null
                    if (ringJob == null && ringAgain && !destroyed) ring()
                }
            }
        }
    }

    private suspend fun currentToken(): String? = runCatching {
        controller.loadSavedUser()?.accessToken?.takeIf { it.isNotBlank() }
    }.getOrNull()

    override fun onDestroy() {
        destroyed = true
        main.removeCallbacksAndMessages(null)
        generation++
        socket?.cancel()
        socket = null
        runCatching { unregisterReceiver(screenReceiver) }
        networkCallback?.let { callback -> runCatching { getSystemService(ConnectivityManager::class.java)?.unregisterNetworkCallback(callback) } }
        scope.cancel()
        PushState.setConnection("arrêté")
        super.onDestroy()
    }

    companion object {
        const val CHANNEL_SILENT = "nflix_push_silent"
        const val CHANNEL_INDICATOR = "nflix_push_indicator"
        private const val ID_SERVICE = 7501
        private const val WATCHDOG_MS = 30_000L
        private const val WAKE_MS = 15_000L
        private const val STABLE_MS = 60_000L
        private const val SCREEN_DEBOUNCE_MS = 30_000L
        private const val SCREEN_SILENT_MS = 30_000L

        /** One client for every service instance (no thread pools left behind); ntfy keepalive is 25 s. */
        private val client: OkHttpClient by lazy {
            OkHttpClient.Builder().pingInterval(60, TimeUnit.SECONDS)
                .connectTimeout(15, TimeUnit.SECONDS).readTimeout(0, TimeUnit.MILLISECONDS).build()
        }

        fun createChannel(context: Context) {
            val manager = context.getSystemService(NotificationManager::class.java) ?: return
            manager.createNotificationChannel(NotificationChannel(CHANNEL_SILENT, "Service de réception (silencieux)",
                NotificationManager.IMPORTANCE_MIN).apply {
                description = "Exigé par Android pour recevoir les alertes Nflix en direct. Vous pouvez désactiver cette catégorie : la réception continue."
                setShowBadge(false); setSound(null, null); enableVibration(false); enableLights(false)
                lockscreenVisibility = android.app.Notification.VISIBILITY_SECRET
            })
            manager.createNotificationChannel(NotificationChannel(CHANNEL_INDICATOR, "Indicateur de réception",
                NotificationManager.IMPORTANCE_LOW).apply {
                description = "Affiche l'état de la réception (option des notifications Nflix)."
                setShowBadge(false); setSound(null, null); enableVibration(false)
                lockscreenVisibility = android.app.Notification.VISIBILITY_SECRET
            })
        }

        fun buildNotification(context: Context): android.app.Notification {
            val open = context.packageManager.getLaunchIntentForPackage(context.packageName)
            // Android requires a notification for a foreground service and never lets an app hide it.
            // Default: silent channel (minimum importance, no badge, sound or vibration, never on the lock
            // screen), the app name only, swipeable on Android 13+ (the service keeps running); the user
            // can switch the channel off. The detailed indicator is opt-in (same as Mira Connect 1.2.1).
            val indicator = PushState.showIndicator(context)
            return NotificationCompat.Builder(context, if (indicator) CHANNEL_INDICATOR else CHANNEL_SILENT)
                .setSmallIcon(R.drawable.ic_notification)
                .setPriority(NotificationCompat.PRIORITY_MIN).setShowWhen(false).setSilent(true)
                .setCategory(NotificationCompat.CATEGORY_SERVICE).setVisibility(NotificationCompat.VISIBILITY_SECRET)
                .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_DEFERRED)
                .apply {
                    if (indicator) setContentTitle(org.jellyfin.mobile.nflix.i18n.tr("Réception Nflix active")).setContentText(org.jellyfin.mobile.nflix.i18n.tr("Alertes reçues en direct."))
                    else setContentTitle(org.jellyfin.mobile.nflix.i18n.tr("Nflix"))
                    if (open != null) setContentIntent(PendingIntent.getActivity(context, 41, open,
                        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT))
                }
                .build()
        }

        /** Re-posts the live service notification on the chosen channel, without touching the socket. */
        fun refreshNotification(context: Context) {
            if (!PushState.enabled(context)) return
            createChannel(context)
            try {
                androidx.core.app.NotificationManagerCompat.from(context).notify(ID_SERVICE, buildNotification(context))
            } catch (_: SecurityException) {
                // Notifications not allowed: nothing to update.
            }
        }

        /** Android settings of the silent channel: the user can switch it off, reception continues. */
        fun openChannelSettings(context: Context) {
            createChannel(context)
            val intent = Intent(android.provider.Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS)
                .putExtra(android.provider.Settings.EXTRA_APP_PACKAGE, context.packageName)
                .putExtra(android.provider.Settings.EXTRA_CHANNEL_ID, CHANNEL_SILENT)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            runCatching { context.startActivity(intent) }
        }

        /** Starts (or nudges) the service when instant notifications are on. Never throws. */
        fun start(context: Context) {
            if (!PushState.enabled(context)) return
            try {
                ContextCompat.startForegroundService(context, Intent(context, NflixPushService::class.java))
            } catch (error: Exception) {
                // Android 12+ refuses background starts unless exempt; the watchdog and boot receiver retry.
                if (Build.VERSION.SDK_INT >= 31 && error is ForegroundServiceStartNotAllowedException) Timber.w("Nflix push start deferred")
                else Timber.w("Nflix push start failed: %s", error.javaClass.simpleName)
            }
            PushWatchdog.schedule(context)
        }

        fun stop(context: Context) {
            context.stopService(Intent(context, NflixPushService::class.java))
            WorkManager.getInstance(context).cancelUniqueWork(PushWatchdog.WORK)
        }
    }
}

/** Restarts the service after boot and after an update of Nflix. */
class NflixPushBootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == Intent.ACTION_BOOT_COMPLETED || intent.action == Intent.ACTION_MY_PACKAGE_REPLACED) {
            NflixPushService.start(context)
        }
    }
}

/** Safety net every 15 min: restarts the service if Android stopped it. */
class PushWatchdog(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        if (PushState.enabled(applicationContext)) NflixPushService.start(applicationContext)
        return Result.success()
    }

    companion object {
        const val WORK = "nflix-push-watchdog"

        fun schedule(context: Context) {
            val request = PeriodicWorkRequestBuilder<PushWatchdog>(15, TimeUnit.MINUTES)
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()).build()
            WorkManager.getInstance(context).enqueueUniquePeriodicWork(WORK, ExistingPeriodicWorkPolicy.KEEP, request)
        }
    }
}

/**
 * Turns instant notifications on or off. Changes run one at a time in an app-wide scope, so a
 * fast toggle or leaving the screen never leaves the phone and the server out of step.
 */
object NflixPush {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val lock = kotlinx.coroutines.sync.Mutex()

    /** Not offered in the Google Play build (store policy on long-running services). */
    val available: Boolean get() = org.jellyfin.mobile.BuildConfig.STORE_UPDATES

    fun setEnabled(context: Context, enabled: Boolean, token: String?) {
        val app = context.applicationContext
        scope.launch {
            lock.withLockCompat {
                PushState.setEnabled(app, enabled)
                if (enabled) {
                    main { NflixPushService.start(app) }
                } else {
                    main { NflixPushService.stop(app) }
                    if (token != null) kotlinx.coroutines.withTimeoutOrNull(5_000) { PushApi.unregister(app, token) }
                    PushState.clearRegistration(app)
                }
            }
        }
    }

    /**
     * Sign-out: the topic belongs to the account; the next account opts in again. Fire and forget,
     * never delays the sign-out (5 s cap on the network call).
     */
    fun onSignOut(context: Context, token: String?) {
        val app = context.applicationContext
        val hadTopic = PushState.topic(app) != null
        PushState.setEnabled(app, false)
        NflixPushService.stop(app)
        scope.launch {
            lock.withLockCompat {
                if (hadTopic && token != null) kotlinx.coroutines.withTimeoutOrNull(5_000) { PushApi.unregister(app, token) }
                PushState.clearRegistration(app)
            }
        }
    }

    private suspend inline fun kotlinx.coroutines.sync.Mutex.withLockCompat(crossinline block: suspend () -> Unit) {
        lock()
        try { block() } finally { unlock() }
    }

    private suspend fun main(block: () -> Unit) = kotlinx.coroutines.withContext(Dispatchers.Main) { block() }
}
