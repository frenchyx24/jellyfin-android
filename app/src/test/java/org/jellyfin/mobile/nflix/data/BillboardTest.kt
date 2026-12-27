package org.jellyfin.mobile.nflix.data

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import java.time.LocalDate

class BillboardTest {
    private val today = LocalDate.of(2026, 12, 27)

    private fun item(id: String, premiere: String? = null) = Item(id = id, premiereDate = premiere?.let { "${it}T00:00:00.0000000Z" })

    @Test
    fun `keeps the server priority, big titles first, and matches dashed ids`() {
        val entries = listOf(
            FeaturedEntry("aa-01", "Nouveau", false),
            FeaturedEntry("bb02", "Événement", true),
            FeaturedEntry("gone", "Perdu", true),
            FeaturedEntry("cc03", "", false),
        )
        val billboard = Billboard.featured(entries, listOf(item("cc03"), item("AA01"), item("bb02")))
        assertEquals(listOf("bb02", "AA01", "cc03"), billboard.items.map { it.id })
        assertEquals(mapOf("bb02" to HeroBadge("Événement", true), "AA01" to HeroBadge("Nouveau")), billboard.badges)
    }

    @Test
    fun `falls back to this year's premieres, newest first, flagging the last thirty days`() {
        val billboard = Billboard.premieres(
            listOf(
                item("old", "2025-12-31"),
                item("spring", "2026-04-01"),
                item("edge", "2026-11-27"),
                item("fresh", "2026-12-20"),
                item("later", "2026-12-28"),
                item("unknown"),
            ),
            today,
        )
        assertEquals(listOf("fresh", "edge", "spring"), billboard.items.map { it.id })
        assertEquals(setOf("fresh", "edge"), billboard.badges.keys)
    }
}
