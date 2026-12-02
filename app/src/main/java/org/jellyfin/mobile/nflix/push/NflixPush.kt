package org.jellyfin.mobile.nflix.push

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.PowerManager
import android.provider.Settings
import androidx.core.content.edit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlinx.serialization.json.buildJsonObject
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.jellyfin.mobile.BuildConfig
import org.jellyfin.mobile.nflix.alerts.AlertsClient
import java.security.SecureRandom
import java.util.concurrent.TimeUnit

/**
 * Instant notifications through the self-hosted ntfy server (push.miracloud.fr), no Google
 * services. The phone keeps a WebSocket on a private, per-device topic registered with the
 * mira-annonces backend. An ntfy message is only a doorbell (a fixed word, no content): the
 * phone then fetches its alerts from the authenticated Nflix API.
 */
object PushState {
    private const val PREFS = "nflix_push"
    private const val KEY_ENABLED = "enabled"
    private const val KEY_DEVICE = "device_id"
    private const val KEY_URL = "ntfy_url"
    private const val KEY_TOPIC = "topic"
    private const val KEY_LAST_EVENT = "last_event"
    private const val KEY_LAST_DOORBELL = "last_doorbell"

    /** Live connection label shown in the settings ("connecté", "reconnexion…"). */
    @Volatile var connection: String = "arrêté"
        private set

    private fun prefs(context: Context) = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun enabled(context: Context): Boolean = prefs(context).getBoolean(KEY_ENABLED, false)

    fun setEnabled(context: Context, value: Boolean) = prefs(context).edit(commit = true) { putBoolean(KEY_ENABLED, value) }

    /** Random, stable per install: never the Jellyfin device id, which travels in other requests. */
    fun deviceId(context: Context): String {
        val prefs = prefs(context)
        prefs.getString(KEY_DEVICE, null)?.let { return it }
        val bytes = ByteArray(16).also { SecureRandom().nextBytes(it) }
        val id = "n_" + bytes.joinToString("") { "%02x".format(it) }
        prefs.edit(commit = true) { putString(KEY_DEVICE, id) }
        return id
    }

    fun topic(context: Context): String? = prefs(context).getString(KEY_TOPIC, null)
    fun ntfyUrl(context: Context): String = prefs(context).getString(KEY_URL, null) ?: DEFAULT_NTFY

    fun saveRegistration(context: Context, url: String, topic: String) = prefs(context).edit(commit = true) {
        if (topic != prefs(context).getString(KEY_TOPIC, null)) remove(KEY_LAST_EVENT)
        putString(KEY_URL, url)
        putString(KEY_TOPIC, topic)
    }

    fun clearRegistration(context: Context) = prefs(context).edit(commit = true) {
        remove(KEY_URL); remove(KEY_TOPIC); remove(KEY_LAST_EVENT)
    }

    /** Detailed "Réception Nflix active" notification instead of the silent one (off by default). */
    fun showIndicator(context: Context): Boolean = prefs(context).getBoolean("show_indicator", false)
    fun setShowIndicator(context: Context, value: Boolean) = prefs(context).edit(commit = true) { putBoolean("show_indicator", value) }

    fun lastEventId(context: Context): String? = prefs(context).getString(KEY_LAST_EVENT, null)
    fun setLastEventId(context: Context, id: String) = prefs(context).edit { putString(KEY_LAST_EVENT, id) }

    fun lastDoorbell(context: Context): Long = prefs(context).getLong(KEY_LAST_DOORBELL, 0)
    fun markDoorbell(context: Context) = prefs(context).edit { putLong(KEY_LAST_DOORBELL, System.currentTimeMillis()) }

    fun setConnection(value: String) {
        connection = value
    }

    const val DEFAULT_NTFY = "https://push.miracloud.fr"
}

/** Pure helpers, unit tested. */
object PushProtocol {
    private val TOPIC = Regex("nflix_[A-Za-z0-9_-]{16,80}")
    private val EVENT_ID = Regex("[A-Za-z0-9]{1,32}")

    fun validTopic(topic: String?): Boolean = topic != null && TOPIC.matches(topic)

    /** Only https (or http on a loopback test server) ntfy origins without path, query or credentials. */
    fun validOrigin(url: String?): Boolean {
        val uri = runCatching { java.net.URI(url) }.getOrNull() ?: return false
        if (uri.userInfo != null || uri.rawQuery != null || uri.rawFragment != null) return false
        if (!uri.rawPath.isNullOrEmpty() && uri.rawPath != "/") return false
        return when (uri.scheme) {
            "https" -> !uri.host.isNullOrBlank()
            "http" -> uri.host == "127.0.0.1" || uri.host == "localhost"
            else -> false
        }
    }

    fun webSocketUrl(base: String, topic: String, since: String?): String {
        val ws = base.trimEnd('/').replaceFirst(Regex("^https://"), "wss://").replaceFirst(Regex("^http://"), "ws://")
        val from = since?.takeIf { EVENT_ID.matches(it) } ?: "10m"
        return "$ws/$topic/ws?since=$from"
    }

    data class Event(val id: String, val event: String)

    fun parseEvent(text: String): Event? = runCatching {
        val o = Json.parseToJsonElement(text).jsonObject
        Event(o["id"]?.jsonPrimitive?.contentOrNull.orEmpty(), o["event"]?.jsonPrimitive?.contentOrNull.orEmpty())
    }.getOrNull()

    /** Exponential reconnect delay: 2 s, 4 s … capped at 60 s. */
    fun nextBackoff(current: Long): Long = (current * 2).coerceIn(MIN_BACKOFF, MAX_BACKOFF)

    /** A socket that sent nothing (not even the 25 s server keepalive) for this long is a zombie. */
    fun isZombie(lastFrameMs: Long, nowMs: Long): Boolean = lastFrameMs > 0 && nowMs - lastFrameMs > ZOMBIE_MS

    const val MIN_BACKOFF = 2_000L
    const val MAX_BACKOFF = 60_000L
    const val ZOMBIE_MS = 70_000L
    const val OPEN_TIMEOUT_MS = 60_000L
}

class PushHttpException(val code: Int) : Exception("HTTP $code")

/** Registration of this device's private topic with mira-annonces (Jellyfin token auth). */
object PushApi {
    private val http = OkHttpClient.Builder().connectTimeout(15, TimeUnit.SECONDS).readTimeout(20, TimeUnit.SECONDS)
        .followRedirects(false).build()

    suspend fun register(context: Context, token: String): Pair<String, String> = withContext(Dispatchers.IO) {
        val body = buildJsonObject {
            put("deviceId", PushState.deviceId(context))
            put("deviceName", (android.os.Build.MODEL ?: "Android").take(60))
            put("versionCode", BuildConfig.VERSION_CODE)
        }.toString().toRequestBody("application/json".toMediaType())
        val request = Request.Builder().url(AlertsClient.BASE + "/api/nflix/push/register")
            .header("X-Nflix-Token", token).header("Accept", "application/json").post(body).build()
        http.newCall(request).execute().use { response ->
            if (!response.isSuccessful) throw PushHttpException(response.code)
            val json = Json.parseToJsonElement(response.body?.string().orEmpty()).jsonObject
            val ntfy = json["ntfy"] as? JsonObject ?: throw PushHttpException(500)
            val url = ntfy["url"]?.jsonPrimitive?.contentOrNull
            val topic = ntfy["topic"]?.jsonPrimitive?.contentOrNull
            if (!PushProtocol.validOrigin(url) || !PushProtocol.validTopic(topic)) throw PushHttpException(500)
            url!!.trimEnd('/') to topic!!
        }
    }

    suspend fun unregister(context: Context, token: String) = withContext(Dispatchers.IO) {
        val request = Request.Builder()
            .url(AlertsClient.BASE + "/api/nflix/push/register?deviceId=" + PushState.deviceId(context))
            .header("X-Nflix-Token", token).delete().build()
        // Real 5 s cap: never blocks the toggle lock behind a slow network.
        runCatching { http.newCall(request).apply { timeout().timeout(5, TimeUnit.SECONDS) }.execute().close() }
    }
}

/** Battery optimisation exemption: without it, Doze delays the WebSocket by minutes. */
object PushBattery {
    fun exempt(context: Context): Boolean =
        context.getSystemService(PowerManager::class.java)?.isIgnoringBatteryOptimizations(context.packageName) == true

    @SuppressLint("BatteryLife")
    fun requestExemption(context: Context) {
        if (!BuildConfig.STORE_UPDATES) {
            // Play build: the direct request permission is removed, only the list can be opened.
            runCatching { context.startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
            return
        }
        val direct = Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:" + context.packageName))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        val list = Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        runCatching { context.startActivity(direct) }.onFailure { runCatching { context.startActivity(list) } }
    }
}
