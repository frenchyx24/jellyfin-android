package org.jellyfin.mobile.nflix.data

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import okhttp3.Request
import org.jellyfin.mobile.nflix.MiraAccountBridge

/** Patreon link of the Mira account, as told by the Mira server. [paidUntil] in epoch seconds. */
data class PatreonState(val linked: Boolean, val status: String?, val paidUntil: Long?, val manageUrl: String?) {
    companion object {
        const val MANAGE_URL = "https://www.patreon.com/Nflixstudio"

        /** Null on anything that is not the expected answer: the block is then hidden. */
        fun parse(body: String): PatreonState? {
            val root = runCatching { Json.parseToJsonElement(body) as? JsonObject }.getOrNull() ?: return null
            fun JsonObject.primitive(key: String) = (this[key] as? JsonPrimitive)?.takeIf { it !is JsonNull }
            val linked = root.primitive("linked")?.booleanOrNull ?: return null
            val link = (root["patreon"] as? JsonObject).takeIf { linked }
            return PatreonState(
                linked = linked,
                status = link?.primitive("status")?.content?.takeIf { it.isNotBlank() },
                paidUntil = link?.primitive("paidUntil")?.content?.toLongOrNull()?.takeIf { it > 0 },
                manageUrl = root.primitive("manageUrl")?.content?.takeIf { it.startsWith("https://www.patreon.com/") },
            )
        }
    }
}

/**
 * GET /api/patreon/me with the Mira ID token. The server currently checks this route against
 * Authentik's userinfo, which only takes access tokens: a refusal gives null. Nothing is logged.
 */
class PatreonRepository(private val api: NflixApi, private val context: Context) {
    suspend fun me(): PatreonState? = withContext(Dispatchers.IO) {
        runCatching {
            val token = MiraAccountBridge(context).account()?.idToken ?: return@runCatching null
            val request = Request.Builder()
                .url("https://annonces.miracloud.fr/api/patreon/me")
                .header("Authorization", "Bearer $token")
                .header("Accept", "application/json")
                .build()
            api.client.newCall(request).execute().use { response ->
                if (response.isSuccessful) PatreonState.parse(response.body?.string().orEmpty()) else null
            }
        }.getOrNull()
    }
}
