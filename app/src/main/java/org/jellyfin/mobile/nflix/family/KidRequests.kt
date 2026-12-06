package org.jellyfin.mobile.nflix.family

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.jellyfin.mobile.nflix.data.NflixApi
import org.jellyfin.mobile.nflix.data.NflixHttpException

@Serializable
data class KidRequest(
    @SerialName("Id") val id: String = "",
    @SerialName("KidId") val kidId: String = "",
    @SerialName("KidName") val kidName: String = "",
    @SerialName("ItemId") val itemId: String = "",
    @SerialName("ItemName") val itemName: String = "",
    @SerialName("Note") val note: String? = null,
    @SerialName("State") val state: String = "Pending",
    @SerialName("CreatedUtc") val createdUtc: String? = null,
    @SerialName("DecidedUtc") val decidedUtc: String? = null,
    @SerialName("DeciderName") val deciderName: String? = null,
)

object KidRequestState {
    fun label(state: String): String = when (state.lowercase()) {
        "approved" -> "Autorisé"
        "denied" -> "Refusé"
        else -> "En attente"
    }
}

object KidsContent {
    private val ratings = setOf("TP", "G", "PG", "U", "0", "6", "10", "TOUS PUBLICS", "TV-Y", "TV-G", "TV-Y7", "TV-PG")
    private val genres = setOf("animation", "family", "kids", "jeunesse")

    fun isSafe(rating: String?, itemGenres: List<String>): Boolean =
        rating?.trim()?.uppercase()?.let { it in ratings } == true || itemGenres.any { it.trim().lowercase() in genres }
}

class KidRequestsRepository(private val api: NflixApi) {
    private suspend fun <T> call(block: suspend () -> T): T = try {
        block()
    } catch (e: NflixHttpException) {
        throw FamilyException(FamilyFormat.errorMessage(e.body, e.code), e.code)
    } catch (e: java.io.IOException) {
        throw FamilyException("Connexion impossible. Vérifiez le réseau.")
    }

    private fun decode(element: kotlinx.serialization.json.JsonElement?) =
        api.json.decodeFromJsonElement(KidRequest.serializer(), element ?: JsonObject(emptyMap()))

    suspend fun list(): List<KidRequest> = call { api.get("NflixFamily/KidRequests", ListSerializer(KidRequest.serializer())) }

    suspend fun create(itemId: String, itemName: String): KidRequest = call {
        decode(api.send("POST", "NflixFamily/KidRequests", body = buildJsonObject {
            put("ItemId", itemId)
            put("ItemName", itemName)
        }))
    }

    suspend fun decide(id: String, approve: Boolean): KidRequest = call {
        decode(api.send("POST", "NflixFamily/KidRequests/$id/${if (approve) "approve" else "deny"}"))
    }
}
