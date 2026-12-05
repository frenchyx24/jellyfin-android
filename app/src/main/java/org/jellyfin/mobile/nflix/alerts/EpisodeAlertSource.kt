package org.jellyfin.mobile.nflix.alerts

import kotlinx.serialization.builtins.ListSerializer
import org.jellyfin.mobile.nflix.data.ItemsPage
import org.jellyfin.mobile.nflix.data.NflixApi
import org.jellyfin.mobile.nflix.data.Item
import java.time.Instant

/** Notifies about newly added episodes belonging to series the user watches or favorites. */
class EpisodeAlertSource(private val api: () -> NflixApi?) : LocalAlertSource {
    override suspend fun poll(token: String, prefs: AlertPrefs): List<NflixAlert> {
        if (!prefs.isEnabled(AlertKind.Episode)) return emptyList()
        val client = api() ?: return emptyList()
        val followedSeries = buildSet {
            addAll(query(client, 100, false, "includeItemTypes" to "Series", "isFavorite" to true).map { normalize(it.id) })
            addAll(nextUp(client).mapNotNull { it.seriesId?.let(::normalize) })
        }
        val seen = prefs.seenEpisodes()
        val cutoff = System.currentTimeMillis() - 14L * 24 * 60 * 60 * 1000
        val latest = buildList {
            for (page in 0 until 5) {
                val items = query(client, 100, false,
                    "includeItemTypes" to "Episode",
                    "sortBy" to "DateCreated",
                    "sortOrder" to "Descending",
                    "startIndex" to page * 100,
                )
                addAll(items)
                if (items.isEmpty() || items.any { it.id in seen } ||
                    items.any { (createdAt(it) ?: Long.MAX_VALUE) < cutoff }) break
            }
        }
        return plan(latest, followedSeries, prefs.episodeCursor, seen, System.currentTimeMillis(), prefs.notifiedItemIds()) { cursor, seen ->
            prefs.episodeCursor = cursor
            prefs.setSeenEpisodes(seen)
        }
    }

    private suspend fun nextUp(api: NflixApi): List<Item> =
        api.get("Shows/NextUp", ItemsPage.serializer(), mapOf("userId" to api.userId, "limit" to 100)).items

    private suspend fun query(api: NflixApi, limit: Int, includeUserData: Boolean, vararg params: Pair<String, Any?>): List<Item> {
        val query = buildMap {
            put("userId", api.userId)
            put("recursive", true)
            put("limit", limit)
            put("fields", if (includeUserData) "UserData,DateCreated" else "DateCreated")
            params.forEach { (key, value) -> put(key, value) }
        }
        return api.get("Items", ItemsPage.serializer(), query).items
    }

    companion object {
        private fun normalize(id: String) = id.replace("-", "").lowercase()
        private fun createdAt(item: Item): Long? = runCatching { Instant.parse(item.dateCreated).toEpochMilli() }.getOrNull()
        fun stableId(itemId: String): Long = -((itemId.hashCode().toLong() and 0x3fffffff) + 1)

        /** Null cursor seeds known episodes silently; subsequent passes notify once per new item. */
        fun plan(
            latest: List<Item>,
            followedSeries: Set<String>,
            cursorMs: Long?,
            seen: Set<String>,
            nowMs: Long,
            notified: Set<String> = emptySet(),
            store: (Long, List<String>) -> Unit,
        ): List<NflixAlert> {
            val ordered = latest.sortedByDescending { createdAt(it) ?: Long.MIN_VALUE }
            val currentSeen = seen.toMutableList()
            val fresh = if (cursorMs == null) emptyList() else ordered.filter { item ->
                item.type == "Episode" && item.id !in currentSeen && NflixAlerts.itemKey(item.id) !in notified &&
                    item.seriesId?.let(::normalize)?.let(followedSeries::contains) == true &&
                    createdAt(item) != null
            }
            ordered.asReversed().forEach { item ->
                currentSeen.remove(item.id)
                currentSeen += item.id
            }
            store(nowMs, currentSeen.takeLast(800))
            return fresh.distinctBy { it.id }.take(8).map { item ->
                val ep = item.episodeLabel?.let { "$it · " }.orEmpty()
                NflixAlert(
                    id = stableId(item.id),
                    kind = AlertKind.Episode.wire,
                    title = "Nouvel épisode : ${item.seriesName.orEmpty()}".trimEnd(),
                    body = "${ep}${item.name}".trim().take(300),
                    itemId = item.id,
                    createdAt = createdAt(item)?.div(1000) ?: 0,
                )
            }
        }
    }
}
