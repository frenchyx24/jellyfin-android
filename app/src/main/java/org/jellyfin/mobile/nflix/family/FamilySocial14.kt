package org.jellyfin.mobile.nflix.family

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import java.time.Instant
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.JsonPrimitive
import org.jellyfin.mobile.nflix.data.NflixApi
import org.jellyfin.mobile.nflix.data.NflixHttpException
import kotlin.math.abs

/** Server verdict for a kid profile about to play a title. */
@Serializable
data class ParentalVerdict(
    @SerialName("Allowed") val allowed: Boolean = true,
    @SerialName("Reason") val reason: String? = null,
    /** 1.7: "hours", "list", "rating" or "limit". A parent's approval helps only for "list" and "rating". */
    @SerialName("Code") val code: String? = null,
    @SerialName("RemainingMinutes") val remainingMinutes: Int = -1,
)

@Serializable
data class ParentalRulesInfo(
    @SerialName("MaxRating") val maxRating: String? = null,
    @SerialName("FromHour") val fromHour: Int = 0,
    @SerialName("ToHour") val toHour: Int = 24,
    @SerialName("DailyLimitMinutes") val dailyLimitMinutes: Int = 0,
    @SerialName("AllowList") val allowList: List<String> = emptyList(),
)

@Serializable
data class UsageRowInfo(
    @SerialName("UserId") val userId: String = "",
    @SerialName("Name") val name: String = "",
    @SerialName("WeekMinutes") val weekMinutes: Int = 0,
    @SerialName("TodayMinutes") val todayMinutes: Int = 0,
    @SerialName("ActiveDays") val activeDays: Int = 0,
)

@Serializable
data class PartyMember(@SerialName("UserId") val userId: String = "", @SerialName("Name") val name: String = "")

@Serializable
data class PartyChatLine(@SerialName("Name") val name: String = "", @SerialName("Text") val text: String = "")

@Serializable
data class PartyReaction(
    @SerialName("UserId") val userId: String = "",
    @SerialName("Name") val name: String = "",
    @SerialName("Emoji") val emoji: String = "",
    @SerialName("Utc") val utc: String = "",
)

@Serializable
data class PartyInfo(
    @SerialName("Id") val id: String = "",
    @SerialName("HostId") val hostId: String = "",
    @SerialName("HostName") val hostName: String = "",
    @SerialName("ItemId") val itemId: String = "",
    @SerialName("PositionTicks") val positionTicks: Long = 0,
    @SerialName("Paused") val paused: Boolean = true,
    @SerialName("Members") val members: List<PartyMember> = emptyList(),
    @SerialName("Chat") val chat: List<PartyChatLine> = emptyList(),
    @SerialName("Reactions") val reactions: List<PartyReaction> = emptyList(),
)

@Serializable
data class WatchingItem(
    @SerialName("UserId") val userId: String = "",
    @SerialName("Name") val name: String = "",
    @SerialName("ItemId") val itemId: String = "",
    @SerialName("ItemName") val itemName: String = "",
    @SerialName("SeriesName") val seriesName: String? = null,
    @SerialName("Type") val type: String = "",
    @SerialName("SinceUtc") val sinceUtc: String = "",
)

@Serializable
data class WatchingInfo(
    @SerialName("Share") val share: Boolean = false,
    @SerialName("Items") val items: List<WatchingItem> = emptyList(),
)

object WatchingShareState {
    @Volatile var enabled: Boolean = false

    /** True once the server value was read for the current profile. */
    @Volatile var loaded: Boolean = false

    fun reset() {
        enabled = false
        loaded = false
    }
}

/** Pure watch-party sync rules (unit-tested). */
object PartySync {
    const val MAX_DRIFT_MS = 2_000L

    /** Where a follower must seek, or null when it is close enough to the host. */
    fun seekTarget(localMs: Long, party: PartyInfo): Long? {
        val hostMs = party.positionTicks / 10_000
        return if (abs(hostMs - localMs) > MAX_DRIFT_MS) hostMs else null
    }

    fun isHost(party: PartyInfo, myUserId: String) = party.hostId.equals(myUserId.replace("-", ""), ignoreCase = true)

    const val REACTION_SHOW_MS = 3_000L

    /**
     * Reactions to draw now. With [firstSeen] (remembered by the caller), the age is counted from the
     * first time this device saw the reaction, so device/server clock skew does not hide them.
     * Without it, the server timestamp is used (tests, legacy).
     */
    fun visibleReactions(
        reactions: List<PartyReaction>,
        now: Instant,
        firstSeen: MutableMap<Triple<String, String, String>, Long>? = null,
    ): List<PartyReaction> {
        val nowMs = now.toEpochMilli()
        return reactions.asSequence()
            .distinctBy { Triple(it.userId, it.utc, it.emoji) }
            .filter {
                val age = if (firstSeen != null) {
                    val key = Triple(it.userId, it.utc, it.emoji)
                    if (key !in firstSeen) {
                        if (firstSeen.size >= 500) firstSeen.keys.firstOrNull()?.let(firstSeen::remove)
                        firstSeen[key] = nowMs
                    }
                    nowMs - firstSeen.getValue(key)
                } else {
                    runCatching { nowMs - Instant.parse(it.utc).toEpochMilli() }.getOrDefault(-1)
                }
                age in 0..REACTION_SHOW_MS
            }
            .toList()
    }
}

/** Usage accounting: whole minutes watched, reported in chunks of at most 10. */
object UsageMeter {
    fun chunks(totalMs: Long): List<Int> {
        var minutes = (totalMs / 60_000).toInt()
        val out = ArrayList<Int>()
        while (minutes > 0) { val c = minOf(10, minutes); out += c; minutes -= c }
        return out
    }
}

/** 1.4 plugin routes: presence, parental control, usage, weekly report, watch party. */
class FamilySocialRepository(private val api: NflixApi) {
    private suspend fun <T> call(block: suspend () -> T): T = try {
        block()
    } catch (e: NflixHttpException) {
        throw FamilyException(FamilyFormat.errorMessage(e.body, e.code), e.code)
    } catch (e: java.io.IOException) {
        throw FamilyException("Connexion impossible. Vérifiez le réseau.")
    }

    private fun <T> decode(s: kotlinx.serialization.KSerializer<T>, e: kotlinx.serialization.json.JsonElement?) =
        api.json.decodeFromJsonElement(s, e ?: JsonObject(emptyMap()))

    suspend fun heartbeat(): Map<String, Boolean> = call {
        val e = api.send("POST", "NflixFamily/Presence") as? JsonObject
        val online = e?.get("Online") ?: JsonObject(emptyMap())
        decode(MapSerializer(String.serializer(), Boolean.serializer()), online)
    }

    /** Fails open on network errors: offline playback must still work; the server rules apply online. */
    suspend fun checkPlayback(itemId: String, rating: String?, hour: Int = 0, seriesId: String? = null, kid: Boolean = false): ParentalVerdict = try {
        api.get("NflixFamily/Parental/Check", ParentalVerdict.serializer(), mapOf("itemId" to itemId, "rating" to rating, "seriesId" to seriesId))
    } catch (e: NflixHttpException) {
        if (e.code == 404 && !kid) ParentalVerdict()
        else if (e.code == 404) ParentalVerdict(allowed = false, reason = "Connexion nécessaire pour vérifier ce titre.", code = "offline")
        else throw FamilyException(FamilyFormat.errorMessage(e.body, e.code), e.code)
    } catch (e: java.io.IOException) {
        if (kid) ParentalVerdict(allowed = false, reason = "Connexion nécessaire pour vérifier ce titre.", code = "offline") else ParentalVerdict()
    }

    /** Current rules of a kid (server defaults when none saved); a kid may read its own. */
    suspend fun parental(userId: String): ParentalRulesInfo = call { api.get("NflixFamily/Members/$userId/Parental", ParentalRulesInfo.serializer()) }

    suspend fun setParental(userId: String, rules: ParentalRulesInfo) = call {
        api.send("POST", "NflixFamily/Members/$userId/Parental", body = buildJsonObject {
            rules.maxRating?.let { put("MaxRating", it) }
            put("FromHour", rules.fromHour)
            put("ToHour", rules.toHour)
            put("DailyLimitMinutes", rules.dailyLimitMinutes)
            putJsonArray("AllowList") { rules.allowList.forEach { add(JsonPrimitive(it)) } }
        })
    }

    suspend fun reportUsage(minutes: Int) { runCatching { api.send("POST", "NflixFamily/Usage", mapOf("minutes" to minutes)) } }

    suspend fun watching(): WatchingInfo = call { api.get("NflixFamily/Watching", WatchingInfo.serializer()) }
        .also { WatchingShareState.enabled = it.share; WatchingShareState.loaded = true }

    suspend fun setWatchingShare(on: Boolean) = call {
        api.send("POST", "NflixFamily/Watching/Share", body = buildJsonObject { put("Share", on) })
    }.also { WatchingShareState.enabled = on }

    suspend fun postWatching(itemId: String, itemName: String, seriesName: String?, type: String) = call {
        api.send("POST", "NflixFamily/Watching", body = buildJsonObject {
            put("ItemId", itemId); put("ItemName", itemName); seriesName?.let { put("SeriesName", it) }; put("Type", type)
        })
    }

    suspend fun stopWatching() = call { api.send("DELETE", "NflixFamily/Watching") }

    suspend fun weeklyReport(): List<UsageRowInfo> = call { api.get("NflixFamily/Report/Weekly", ListSerializer(UsageRowInfo.serializer())) }

    suspend fun parties(): List<PartyInfo> = runCatching { api.get("NflixFamily/Parties", ListSerializer(PartyInfo.serializer())) }.getOrDefault(emptyList())

    suspend fun createParty(itemId: String): PartyInfo = call {
        decode(PartyInfo.serializer(), api.send("POST", "NflixFamily/Parties", body = buildJsonObject { put("ItemId", itemId) }))
    }

    suspend fun party(id: String): PartyInfo = call { api.get("NflixFamily/Parties/$id", PartyInfo.serializer()) }

    suspend fun pushState(id: String, positionTicks: Long, paused: Boolean): PartyInfo = call {
        decode(PartyInfo.serializer(), api.send("POST", "NflixFamily/Parties/$id/State", body = buildJsonObject { put("PositionTicks", positionTicks); put("Paused", paused) }))
    }

    suspend fun chat(id: String, text: String): PartyInfo = call {
        decode(PartyInfo.serializer(), api.send("POST", "NflixFamily/Parties/$id/Chat", body = buildJsonObject { put("Text", text) }))
    }

    suspend fun reactParty(id: String, emoji: String): PartyInfo = call {
        decode(PartyInfo.serializer(), api.send("POST", "NflixFamily/Parties/${PathId.check(id)}/React", body = buildJsonObject { put("Emoji", emoji) }))
    }

    suspend fun leave(id: String) { runCatching { api.send("POST", "NflixFamily/Parties/$id/Leave") } }
}

/** The watch party the local player is part of, if any (set when starting or joining one). */
object PartySession {
    @Volatile var partyId: String? = null
    @Volatile var myUserId: String = ""
    val last = kotlinx.coroutines.flow.MutableStateFlow<PartyInfo?>(null)

    fun clear() { partyId = null; last.value = null }
}
