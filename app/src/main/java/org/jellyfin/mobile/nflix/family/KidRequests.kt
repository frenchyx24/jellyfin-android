package org.jellyfin.mobile.nflix.family

import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import android.content.Context
import androidx.core.content.edit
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
    private val genres = setOf("animation", "familial", "famille", "family", "kids", "enfants", "jeunesse")

    /** Max age per kid user id (from its parental rules), Compose state; server default 12. */
    private val ages = androidx.compose.runtime.mutableStateMapOf<String, Int>()
    @Volatile private var activeUser: String = ""

    /** Max age of the active kid profile. */
    val maxAge: Int get() = ages[activeUser] ?: 12

    fun setMaxAge(userId: String, age: Int) {
        val key = userId.replace("-", "").lowercase()
        activeUser = key
        ages[key] = age
    }

    /** The active profile changed: forget which kid's age applies until it is loaded again. */
    fun activate(userId: String) {
        activeUser = userId.replace("-", "").lowercase()
    }

    /** "TP"/"10"/"12"/"16"/"18" (server rule) → age; null (no limit) → 18. */
    fun ageOfRule(maxRating: String?): Int = when (maxRating) {
        "TP" -> 0
        null -> 18
        else -> maxRating.toIntOrNull() ?: 12
    }

    fun isSafe(rating: String?, itemGenres: List<String>, maxAge: Int = this.maxAge): Boolean =
        RatingAge.age(rating)?.let { it <= maxAge }
            ?: itemGenres.any { it.trim().lowercase() in genres }
}

object RatingAge {
    fun age(rating: String?): Int? {
        var value = rating?.substringBefore(" / ")?.trim()?.uppercase().orEmpty()
        if (value.isBlank()) return null
        // Country prefix ("FR-12", "FR:TP"), but not the US systems "TV-MA", "PG-13", "NC-17".
        if (!value.startsWith("TV-") && !value.startsWith("PG-") && !value.startsWith("NC-")) value = value.replace(Regex("^[A-Z]{2}[-:]"), "")
        value = value.trim().removePrefix("-").removePrefix("–").trim()
        when (value) {
            "TP", "U", "G", "TV-Y", "TV-G", "ALL", "0", "TOUS PUBLICS", "0+" -> return 0
            "TV-Y7", "6", "7", "6+" -> return 6
            "PG", "TV-PG", "10", "9" -> return 10
            "PG-13", "12" -> return 12
            "TV-14", "13", "14", "15", "TV-MA", "16" -> return 16
            "R", "NC-17", "18", "X" -> return 18
            // « Public averti » flags sensitive content in France: unknown, never all audiences.
            "NR", "UNRATED", "NOT RATED", "PUBLIC AVERTI" -> return null
        }
        if (value.startsWith("TOUS PUBLICS")) return 0
        // "12+", and systems like "R18" / "M18": the first number is the age.
        val number = value.removeSuffix("+").toIntOrNull() ?: Regex("\\d+").find(value)?.value?.toIntOrNull() ?: return null
        return when {
            number <= 0 -> 0
            number <= 6 -> 6
            number <= 10 -> 10
            number <= 12 -> 12
            number <= 16 -> 16
            else -> 18
        }
    }
}

object KidProfileCache {
    // Compose state: screens reading status() recompose when FamilyHost records a value.
    private val known = androidx.compose.runtime.mutableStateMapOf<String, Boolean>()
    @Volatile private var appContext: Context? = null

    fun attach(context: Context) { appContext = context.applicationContext }

    fun record(userId: String, isKid: Boolean) {
        appContext?.let { record(it, userId, isKid) } ?: run {
            val key = userId.replace("-", "").lowercase()
            if (key.isNotEmpty()) known[key] = isKid
        }
    }

    fun record(context: Context, userId: String, isKid: Boolean) {
        val key = userId.replace("-", "").lowercase()
        if (key.isEmpty()) return
        known[key] = isKid
        // Always persisted (a context-less record may have filled the map first).
        context.getSharedPreferences("nflix_kid_profiles", Context.MODE_PRIVATE)
            .edit { putBoolean(key, isKid) }
    }

    /** Same as [status] with the attached application context (null when unknown). */
    fun status(userId: String): Boolean? = appContext?.let { status(it, userId) } ?: known[userId.replace("-", "").lowercase()]

    fun status(context: Context, userId: String): Boolean? {
        val key = userId.replace("-", "").lowercase()
        if (key.isEmpty()) return null
        known[key]?.let { return it }
        val prefs = context.getSharedPreferences("nflix_kid_profiles", Context.MODE_PRIVATE)
        return if (prefs.contains(key)) prefs.getBoolean(key, false) else null
    }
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
