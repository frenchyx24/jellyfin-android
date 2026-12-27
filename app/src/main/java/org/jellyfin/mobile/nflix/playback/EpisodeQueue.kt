package org.jellyfin.mobile.nflix.playback

import org.jellyfin.mobile.nflix.data.Item

/**
 * Which episodes the player chains. Specials (season 0) are left out unless the episode asked for
 * is itself a special.
 */
object EpisodeQueue {
    /** Queue containing [episodeId], and its index there; null when the series does not list it. */
    fun around(episodes: List<Item>, episodeId: String): Pair<List<Item>, Int>? {
        val target = episodes.firstOrNull { it.id == episodeId } ?: return null
        val queue = episodes.filter { isSpecial(it) == isSpecial(target) }
        return queue to queue.indexOfFirst { it.id == episodeId }
    }

    /** First unwatched regular episode, else the first regular one, else whatever there is. */
    fun nextToPlay(episodes: List<Item>): Item? {
        val regular = episodes.filterNot(::isSpecial).ifEmpty { episodes }
        return regular.firstOrNull { it.userData?.played != true } ?: regular.firstOrNull()
    }

    private fun isSpecial(item: Item) = item.parentIndexNumber == 0
}
