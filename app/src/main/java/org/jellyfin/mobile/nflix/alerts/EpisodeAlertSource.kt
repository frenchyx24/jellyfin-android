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
            addAll(query(client, "includeItemTypes" to "Series", "isFavorite" to true).map { normalize(it.id) })
            addAll(query(client, "includeItemTypes" to "Episode", "isPlayed" to true).mapNotNull { it.seriesId?.let(::normalize) })
            addAll(query(client, "includeItemTypes" to "Episode", "filters" to "IsResumable").mapNotNull { it.seriesId?.let(::normalize) })
        }
        val latest = query(
            client,
            "includeItemTypes" to "Episode",
            "sortBy" to "DateCreated",
            "sortOrder" to "Descending",
            "limit" to 250,
        )
        return plan(latest, followedSeries, prefs.episodeCursor, prefs.seenEpisodes(), System.currentTimeMillis()) { cursor, seen ->
            prefs.episodeCursor = cursor
            prefs.setSeenEpisodes(seen)
        }
    }

    private suspend fun query(api: NflixApi, vararg params: Pair<String, Any?>): List<Item> {
        val query = buildMap {
            put("userId", api.userId)
            put("recursive", true)
            put("limit", 1000)
            put("fields", "UserData,DateCreated")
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
            store: (Long, Set<String>) -> Unit,
        ): List<NflixAlert> {
            val ordered = latest.sortedByDescending { createdAt(it) ?: Long.MIN_VALUE }
            val currentSeen = seen.toMutableSet()
            val fresh = if (cursorMs == null) emptyList() else ordered.filter { item ->
                val date = createdAt(item)
                item.type == "Episode" && item.id !in currentSeen &&
                    item.seriesId?.let(::normalize)?.let(followedSeries::contains) == true &&
                    date != null && date > cursorMs
            }
            ordered.forEach { currentSeen += it.id }
            store(nowMs, currentSeen.toList().takeLast(800).toSet())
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
