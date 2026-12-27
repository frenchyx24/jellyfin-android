package org.jellyfin.mobile.nflix.data

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import java.time.LocalDate

/** One title of `NflixAuth/Featured`, in priority order. */
@Serializable
data class FeaturedEntry(
    @SerialName("ItemId") val itemId: String = "",
    @SerialName("Badge") val badge: String? = null,
    @SerialName("Big") val big: Boolean = false,
)

@Serializable
data class FeaturedList(@SerialName("Items") val items: List<FeaturedEntry> = emptyList())

@Serializable
data class HeroBadge(val text: String, val big: Boolean = false)

/** The home billboard: its titles in display order and the label of those that carry one. */
data class Billboard(val items: List<Item> = emptyList(), val badges: Map<String, HeroBadge> = emptyMap()) {
    companion object {
        const val SIZE = 10
        const val JUST_RELEASED = "Vient de sortir"
        private const val RECENT_DAYS = 30L

        private fun key(id: String) = id.replace("-", "").lowercase()

        /** [items] put in the order of [entries], big ones first; entries the user cannot see are dropped. */
        fun featured(entries: List<FeaturedEntry>, items: List<Item>): Billboard {
            val byId = items.associateBy { key(it.id) }
            val found = entries.sortedByDescending { it.big }.mapNotNull { entry -> byId[key(entry.itemId)]?.let { it to entry } }
                .distinctBy { it.first.id }
            return Billboard(
                found.map { it.first },
                found.mapNotNull { (item, entry) -> entry.badge?.takeIf { it.isNotBlank() }?.let { item.id to HeroBadge(it, entry.big) } }.toMap(),
            )
        }

        /** Fallback: the titles premiered this year, newest first. */
        fun premieres(items: List<Item>, today: LocalDate): Billboard {
            val dated = items.mapNotNull { item -> premiere(item)?.let { item to it } }
                .filter { it.second.year == today.year && !it.second.isAfter(today) }
                .sortedByDescending { it.second }
                .distinctBy { it.first.id }
                .take(SIZE)
            return Billboard(
                dated.map { it.first },
                dated.filter { !it.second.isBefore(today.minusDays(RECENT_DAYS)) }.associate { it.first.id to HeroBadge(JUST_RELEASED) },
            )
        }

        private fun premiere(item: Item): LocalDate? = item.premiereDate?.let { runCatching { LocalDate.parse(it.take(10)) }.getOrNull() }
    }
}
