package org.jellyfin.mobile.nflix.playback

import org.jellyfin.mobile.nflix.data.Item
import org.jellyfin.mobile.nflix.data.UserData
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

class EpisodeQueueTest {
    private fun episode(id: String, season: Int, played: Boolean = false) =
        Item(id = id, type = "Episode", parentIndexNumber = season, userData = UserData(played = played))

    private val series = listOf(episode("sp1", 0), episode("a", 1, played = true), episode("b", 1), episode("c", 2))

    @Test
    fun `next to play skips specials and watched episodes`() {
        assertEquals("b", EpisodeQueue.nextToPlay(series)?.id)
    }

    @Test
    fun `a fully watched series starts again at the first regular episode`() {
        val watched = listOf(episode("sp1", 0), episode("a", 1, played = true))
        assertEquals("a", EpisodeQueue.nextToPlay(watched)?.id)
    }

    @Test
    fun `queue chains across seasons without specials`() {
        val (queue, index) = EpisodeQueue.around(series, "b")!!
        assertEquals(listOf("a", "b", "c"), queue.map { it.id })
        assertEquals(1, index)
    }

    @Test
    fun `a special chains with specials only`() {
        assertEquals(listOf("sp1"), EpisodeQueue.around(series, "sp1")!!.first.map { it.id })
    }

    @Test
    fun `unknown episode gives no queue`() {
        assertNull(EpisodeQueue.around(series, "zz"))
    }
}
