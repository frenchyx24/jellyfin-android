package org.jellyfin.mobile.nflix.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.DeserializationStrategy
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import okhttp3.Cache
import okhttp3.CacheControl
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.jellyfin.mobile.BuildConfig
import org.jellyfin.mobile.nflix.NflixSession
import org.jellyfin.sdk.api.client.ApiClient
import org.jellyfin.sdk.api.client.util.AuthorizationHeaderBuilder
import java.io.File
import java.io.IOException
import java.util.concurrent.ConcurrentHashMap
import timber.log.Timber
import java.util.concurrent.TimeUnit

class NflixHttpException(val code: Int, message: String, val body: String? = null) : IOException(message)

/** Lightweight Jellyfin HTTP client: one OkHttp pool, HTTP cache, JSON decoding off the main thread. */
class NflixApi(
    cacheDir: File,
    private val session: NflixSession,
    private val apiClient: ApiClient,
    pinState: PinStateStore = MemoryPinStateStore(),
) {
    val baseUrl: String = BuildConfig.NFLIX_SERVER_URL.trimEnd('/')
    private val base: HttpUrl = baseUrl.toHttpUrl()

    val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
        coerceInputValues = true
        explicitNulls = false
    }

    private val pinPolicy = PinPolicy(pinState)

    /** Client without certificate pins; used only when [pinPolicy] disables or bypasses pinning. */
    private val unpinnedClient: OkHttpClient = OkHttpClient.Builder().build()

    val client: OkHttpClient = OkHttpClient.Builder()
        .cache(Cache(File(cacheDir, "nflix-http"), 50L * 1024 * 1024))
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .retryOnConnectionFailure(true)
        .addInterceptor(
            NflixHttp.PinFallbackInterceptor(pinPolicy) {
                base.newBuilder().build().let { unpinnedClient.newBuilder() }
                    .cache(Cache(File(cacheDir, "nflix-http"), 50L * 1024 * 1024))
                    .build()
            },
        )
        .addInterceptor(NflixHttp.RetryInterceptor())
        // Pull-to-refresh must hit the network: without this, OkHttp may answer GETs from its
        // disk cache (Jellyfin sends no Cache-Control on most plugin routes), so a swipe
        // appeared to do nothing. This must be an application interceptor: a network
        // interceptor runs after the cache lookup and never sees cache hits.
        .addInterceptor { chain ->
            chain.proceed(chain.request().newBuilder().cacheControl(CacheControl.FORCE_NETWORK).build())
        }
        .apply {
            if (pinPolicy.pinningEnabled()) {
                // A bad pin must never stop the app: without a pinner, system trust still applies.
                runCatching { PinPolicy.Pins.pinner() }
                    .onFailure { Timber.e(it, "Nflix certificate pins rejected, pinning disabled") }
                    .getOrNull()
                    ?.let(::certificatePinner)
            }
        }
        .build()

    val userId: String get() = session.userId ?: error("No Nflix session")
    val token: String? get() = session.accessToken

    fun authorization(): String = authorization(session.accessToken)

    /** Authorization header for an explicit token (profile switch uses the family head's token). */
    fun authorization(token: String?): String {
        val device = apiClient.deviceInfo
        val clientInfo = apiClient.clientInfo
        return AuthorizationHeaderBuilder.buildHeader(
            clientName = clientInfo.name,
            clientVersion = clientInfo.version,
            deviceId = device.id,
            deviceName = device.name.ifBlank { "Android" },
            accessToken = token,
        )
    }

    /** Same as [raw] but authenticated with [token] instead of the current session token. */
    suspend fun rawAs(method: String, url: HttpUrl, token: String, body: String? = null): String = withContext(Dispatchers.IO) {
        val payload = body?.toByteArray(Charsets.UTF_8)?.toRequestBody("application/json".toMediaType())
        val request = Request.Builder().url(url)
            .header("Authorization", authorization(token))
            .header("Accept", "application/json")
            .apply { if (method == "GET") get() else method(method, payload ?: ByteArray(0).toRequestBody(null)) }
            .build()
        client.newCall(request).execute().use { response ->
            val text = response.body?.string().orEmpty()
            if (!response.isSuccessful) throw NflixHttpException(response.code, "HTTP ${response.code} ${url.encodedPath}", text.take(2048))
            text
        }
    }

    fun url(path: String, query: Map<String, Any?> = emptyMap()): HttpUrl {
        val builder = base.newBuilder()
        path.trim('/').split('/').filter { it.isNotEmpty() }.forEach { builder.addPathSegment(it) }
        query.forEach { (key, value) ->
            when (value) {
                null -> Unit
                is Collection<*> -> if (value.isNotEmpty()) builder.addQueryParameter(key, value.joinToString(","))
                else -> builder.addQueryParameter(key, value.toString())
            }
        }
        return builder.build()
    }

    suspend fun raw(method: String, url: HttpUrl, body: String? = null): String = withContext(Dispatchers.IO) {
        val request = Request.Builder().url(url)
            .header("Authorization", authorization())
            .header("Accept", "application/json")
            .apply {
                // Bytes keep the media type verbatim: the Moonfin Seerr proxy rejects "application/json; charset=utf-8"
                // (FormatException → HTTP 500), and JSON is UTF-8 by definition.
                val payload = body?.toByteArray(Charsets.UTF_8)?.toRequestBody("application/json".toMediaType())
                when (method) {
                    "GET" -> get()
                    "DELETE" -> if (payload != null) delete(payload) else delete()
                    else -> method(method, payload ?: ByteArray(0).toRequestBody(null))
                }
            }
            .build()
        val read = { response: okhttp3.Response ->
            val text = response.body?.string().orEmpty()
            if (!response.isSuccessful) throw NflixHttpException(response.code, "HTTP ${response.code} ${url.encodedPath}", text.take(2048))
            text
        }
        val call = client.newCall(request)
        // Only reads are aborted with their caller; a write already on its way is left to finish.
        if (method == "GET") call.executeCancellable(read) else call.execute().use(read)
    }

    /** Device id of this app's Jellyfin session. */
    val deviceId: String get() = apiClient.deviceInfo.id

    /** Same as [raw] with an explicit token (background work must not rely on the in-memory session). */
    suspend fun rawWithToken(method: String, url: HttpUrl, token: String, body: String? = null): String = withContext(Dispatchers.IO) {
        val request = Request.Builder().url(url)
            .header("X-Emby-Token", token)
            .header("Accept", "application/json")
            .apply {
                val payload = body?.toByteArray(Charsets.UTF_8)?.toRequestBody("application/json".toMediaType())
                if (method == "GET") get() else method(method, payload ?: ByteArray(0).toRequestBody(null))
            }
            .build()
        client.newCall(request).execute().use { response ->
            val text = response.body?.string().orEmpty()
            if (!response.isSuccessful) throw NflixHttpException(response.code, "HTTP ${response.code} ${url.encodedPath}", text.take(2048))
            text
        }
    }

    suspend fun <T> get(path: String, strategy: DeserializationStrategy<T>, query: Map<String, Any?> = emptyMap()): T {
        val text = raw("GET", url(path, query))
        return withContext(Dispatchers.Default) { json.decodeFromString(strategy, text) }
    }

    suspend fun getJson(path: String, query: Map<String, Any?> = emptyMap()): JsonElement {
        val text = raw("GET", url(path, query))
        return withContext(Dispatchers.Default) { json.parseToJsonElement(text.ifBlank { "{}" }) }
    }

    suspend fun send(method: String, path: String, query: Map<String, Any?> = emptyMap(), body: JsonElement? = null): JsonElement? {
        val text = raw(method, url(path, query), body?.toString())
        return if (text.isBlank()) null else withContext(Dispatchers.Default) { runCatching { json.parseToJsonElement(text) }.getOrNull() }
    }

    /**
     * POST that may run for minutes (the server downloads a whole track): the shared client's
     * 30 s read timeout would abort it, so this call gets its own client.
     */
    suspend fun sendLong(method: String, path: String, query: Map<String, Any?> = emptyMap(), body: JsonElement? = null, minutes: Long = 10): JsonElement? = withContext(Dispatchers.IO) {
        val target = url(path, query)
        val payload = body?.toString()?.toByteArray(Charsets.UTF_8)?.toRequestBody("application/json".toMediaType())
        val request = Request.Builder().url(target)
            .header("Authorization", authorization())
            .header("Accept", "application/json")
            .method(method, payload ?: ByteArray(0).toRequestBody(null))
            .build()
        val longClient = client.newBuilder().readTimeout(minutes, TimeUnit.MINUTES).writeTimeout(minutes, TimeUnit.MINUTES).build()
        longClient.newCall(request).execute().use { response ->
            val text = response.body?.string().orEmpty()
            if (!response.isSuccessful) throw NflixHttpException(response.code, "HTTP ${response.code} ${target.encodedPath}", text.take(2048))
            if (text.isBlank()) null else runCatching { json.parseToJsonElement(text) }.getOrNull()
        }
    }

    /** Raw authenticated GET (chat images), size capped while streaming. */
    suspend fun getBytes(path: String, maxBytes: Int = 4 * 1024 * 1024, query: Map<String, Any?> = emptyMap()): ByteArray = withContext(Dispatchers.IO) {
        val target = url(path, query)
        val request = Request.Builder().url(target).header("Authorization", authorization()).get().build()
        client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) throw NflixHttpException(response.code, "HTTP ${response.code} ${target.encodedPath}")
            val body = response.body ?: return@use ByteArray(0)
            if (body.contentLength() > maxBytes) throw IOException("Image trop lourde")
            body.byteStream().use { readCapped(it, maxBytes) } ?: throw IOException("Image trop lourde")
        }
    }

    /** Sends raw bytes (image uploads); the media type is sent verbatim. */

    suspend fun sendBytes(method: String, path: String, bytes: ByteArray, mediaType: String, query: Map<String, Any?> = emptyMap()): JsonElement? = withContext(Dispatchers.IO) {
        val target = url(path, query)
        val request = Request.Builder().url(target)
            .header("Authorization", authorization())
            .header("Accept", "application/json")
            .method(method, bytes.toRequestBody(mediaType.toMediaType()))
            .build()
        client.newCall(request).execute().use { response ->
            val text = response.body?.string().orEmpty()
            if (!response.isSuccessful) throw NflixHttpException(response.code, "HTTP ${response.code} ${target.encodedPath}")
            if (text.isBlank()) null else runCatching { json.parseToJsonElement(text) }.getOrNull()
        }
    }

    fun imageUrl(itemId: String?, type: String = "Primary", tag: String? = null, maxWidth: Int = 400, index: Int? = null): String? {
        if (itemId == null) return null
        val path = if (index != null) "Items/$itemId/Images/$type/$index" else "Items/$itemId/Images/$type"
        return url(path, mapOf("tag" to tag, "maxWidth" to maxWidth, "quality" to 90)).toString()
    }

    fun userImageUrl(userId: String, tag: String?): String = url("Users/$userId/Images/Primary", mapOf("tag" to tag, "maxWidth" to 200)).toString()

    fun streamUrl(path: String, query: Map<String, Any?>): String =
        url(path, query + mapOf("ApiKey" to session.accessToken)).toString()
}

/** Tiny TTL cache so back navigation and tab switches render instantly. */
class TtlCache<V : Any>(private val ttlMs: Long) {
    private data class Entry<V>(val value: V, val at: Long)

    private val map = ConcurrentHashMap<String, Entry<V>>()

    fun peek(key: String): V? = map[key]?.value

    fun fresh(key: String): V? = map[key]?.takeIf { System.currentTimeMillis() - it.at < ttlMs }?.value

    fun put(key: String, value: V) {
        map[key] = Entry(value, System.currentTimeMillis())
    }

    fun invalidate(prefix: String = "") {
        if (prefix.isEmpty()) map.clear() else map.keys.removeAll { it.startsWith(prefix) }
    }

    suspend fun getOrLoad(key: String, force: Boolean = false, loader: suspend () -> V): V {
        if (!force) fresh(key)?.let { return it }
        return loader().also { put(key, it) }
    }
}

internal fun JsonElement?.obj(): JsonObject? = runCatching { this?.jsonObject }.getOrNull()

/** Reads at most [maxBytes] from [input]; null when the stream is longer. */
fun readCapped(input: java.io.InputStream, maxBytes: Int): ByteArray? {
    val out = java.io.ByteArrayOutputStream()
    val buffer = ByteArray(16 * 1024)
    var total = 0
    while (true) {
        val n = input.read(buffer)
        if (n < 0) break
        total += n
        if (total > maxBytes) return null
        out.write(buffer, 0, n)
    }
    return out.toByteArray()
}
