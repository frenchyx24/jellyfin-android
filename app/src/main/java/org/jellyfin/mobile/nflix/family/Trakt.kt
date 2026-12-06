package org.jellyfin.mobile.nflix.family

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import org.jellyfin.mobile.nflix.data.NflixApi
import org.jellyfin.mobile.nflix.data.NflixHttpException

@Serializable
data class TraktPendingInfo(
    @SerialName("UserCode") val userCode: String = "",
    @SerialName("VerificationUrl") val verificationUrl: String = "https://trakt.tv/activate",
    @SerialName("ExpiresUtc") val expiresUtc: String = "",
    @SerialName("Interval") val interval: Int = 5,
)

@Serializable
data class TraktInfo(
    @SerialName("Configured") val configured: Boolean = false,
    @SerialName("Linked") val linked: Boolean = false,
    @SerialName("Username") val username: String? = null,
    @SerialName("LastSyncUtc") val lastSyncUtc: String? = null,
    @SerialName("SyncedCount") val syncedCount: Int = 0,
    @SerialName("LastError") val lastError: String? = null,
    @SerialName("Pending") val pending: TraktPendingInfo? = null,
)

/**
 * Trakt link (plugin Nflix Family 1.8). The server holds the Trakt tokens and scrobbles every
 * playback of the account, from any client; the app only starts and polls the device sign-in.
 */
class TraktRepository(private val api: NflixApi) {
    private suspend fun call(block: suspend () -> kotlinx.serialization.json.JsonElement?): TraktInfo = try {
        val e = block() ?: kotlinx.serialization.json.JsonObject(emptyMap())
        api.json.decodeFromJsonElement(TraktInfo.serializer(), e)
    } catch (e: NflixHttpException) {
        throw FamilyException(if (e.code == 404) "Mettez à jour le serveur pour utiliser Trakt." else FamilyFormat.errorMessage(e.body, e.code), e.code)
    } catch (e: java.io.IOException) {
        throw FamilyException("Connexion impossible. Vérifiez le réseau.")
    }

    suspend fun status(): TraktInfo = call { api.getJson("NflixFamily/Trakt") }
    suspend fun link(): TraktInfo = call { api.send("POST", "NflixFamily/Trakt/Link") }
    suspend fun poll(): TraktInfo = call { api.send("POST", "NflixFamily/Trakt/Link/Poll") }
    suspend fun unlink(): TraktInfo = call { api.send("DELETE", "NflixFamily/Trakt") }
}
