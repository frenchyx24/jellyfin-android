package org.jellyfin.mobile.nflix.data


import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import java.net.URLEncoder

/** One screen in use by the Mira account (Nflix Family 1.9 stream limit). */

data class StreamScreen(
    val sessionId: String?,
    val deviceName: String?,
    val client: String?,
    val profileName: String?,
    val itemName: String?,
    val seriesName: String?,
    val paused: Boolean,
    val current: Boolean,
    val starting: Boolean,
) {
    val device: String get() = deviceName ?: client ?: "Un autre appareil"
    val detail: String get() {
        val title = if (seriesName != null && itemName != null) "$seriesName · $itemName" else itemName ?: seriesName
        val state = if (starting) "Démarrage…" else if (paused) "En pause" else null
        return listOfNotNull(profileName, title, state).joinToString(" — ")
    }
    val canStop: Boolean get() = sessionId != null && !current && !starting
}

/** Stream limit of the account: plan, screens allowed (0 = unlimited) and screens in use. */

data class StreamLimit(
    val plan: String,
    val planLabel: String,
    val limit: Int,
    val used: Int,
    val message: String?,
    val screens: List<StreamScreen>,
) {
    val text: String get() = message ?: if (planLabel.isNotEmpty() && limit > 0) {
        "Votre abonnement $planLabel permet ${if (limit == 1) "1 écran" else "$limit écrans"} à la fois."
    } else "Trop de lectures en cours sur ce compte."
}

object StreamLimits {
    const val EVICTED_TEXT = "Lecture arrêtée depuis un autre écran de votre compte."

    /** Case-insensitive member (the server answers PascalCase or camelCase). */
    private fun JsonElement?.at(key: String): JsonElement? =
        (this as? JsonObject)?.entries?.firstOrNull { it.key.equals(key, ignoreCase = true) }?.value

    private fun JsonElement?.str(): String? = (this as? JsonPrimitive)?.takeIf { it.isString }?.contentOrNull?.takeIf { it.isNotBlank() }
    private fun JsonElement?.bool(): Boolean = (this as? JsonPrimitive)?.booleanOrNull == true

    fun parse(raw: JsonElement?): StreamLimit? {
        if (raw !is JsonObject) return null
        val screens = (raw.at("Screens") as? JsonArray).orEmpty().map { s ->
            StreamScreen(
                s.at("SessionId").str(), s.at("DeviceName").str(), s.at("Client").str(), s.at("ProfileName").str(),
                s.at("ItemName").str(), s.at("SeriesName").str(), s.at("Paused").bool(), s.at("Current").bool(), s.at("Starting").bool(),
            )
        }
        val limit = (raw.at("Limit") as? JsonPrimitive)?.intOrNull ?: 0
        return StreamLimit(
            raw.at("Plan").str() ?: "standard", raw.at("PlanLabel").str() ?: "Standard", limit,
            (raw.at("Used") as? JsonPrimitive)?.intOrNull ?: screens.size, raw.at("Message").str(), screens,
        )
    }

    /** The limit carried by a refused PlaybackInfo answer, or null when playback was allowed. */
    fun refusal(playbackInfo: String): StreamLimit? {
        val root = runCatching { Json.parseToJsonElement(playbackInfo) }.getOrNull() ?: return null
        root.at("NflixStreamLimit")?.let { return parse(it) }
        return if (root.at("ErrorCode").str().equals("RateLimitExceeded", ignoreCase = true)) {
            StreamLimit("standard", "", 0, 0, null, emptyList())
        } else null
    }

    suspend fun current(api: NflixApi): StreamLimit? = parse(api.getJson("NflixFamily/Streams"))

    /** Stops a screen of the account; "already over" (404) counts as stopped. */
    suspend fun stop(api: NflixApi, sessionId: String) {
        try {
            api.send("POST", "NflixFamily/Streams/" + URLEncoder.encode(sessionId, "UTF-8") + "/Stop")
        } catch (e: NflixHttpException) {
            if (e.code != 404) throw e
        }
    }
}
