package org.jellyfin.mobile.nflix.data

import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.maps.shouldBeEmpty
import io.kotest.matchers.shouldBe
import org.jellyfin.mobile.nflix.data.Item
import org.jellyfin.mobile.nflix.ui.screens.selectNewSinceVisit

class AdvancedFilterTest : FunSpec({
    test("empty filter adds no query parameter") {
        AdvancedFilter().query().shouldBeEmpty()
        AdvancedFilter().active shouldBe false
    }

    test("decade expands to ten years and rating to minCommunityRating") {
        val q = AdvancedFilter(decade = 1990, minRating = 7).query()
        q["years"] shouldBe "1990,1991,1992,1993,1994,1995,1996,1997,1998,1999"
        q["minCommunityRating"] shouldBe 7
        AdvancedFilter(decade = 1990, minRating = 7).count shouldBe 2
    }

    test("studio is a query parameter but not a user-visible active filter") {
        val f = AdvancedFilter(studioId = "abc")
        f.query()["studioIds"] shouldBe "abc"
        f.active shouldBe false
    }

    test("decade labels are French") {
        AdvancedFilter.decadeLabel(1980) shouldBe "Années 80"
        AdvancedFilter.decadeLabel(2010) shouldBe "Années 2010"
    }

    test("combined filter survives serialization") {
        val filter = AdvancedFilter(
            decade = 1990,
            minRating = 7,
            studioId = "studio|id",
            genre = "Science-fiction",
            year = 1997,
            minRuntimeMinutes = 90,
            maxRuntimeMinutes = 150,
            unplayed = true,
        )
        AdvancedFilter.deserialize(filter.serialize()) shouldBe filter
    }

    test("new since visit keeps recent videos, newest per series, capped at 30") {
        val threshold = java.time.Instant.parse("2025-01-01T00:00:00Z").toEpochMilli()
        val result = selectNewSinceVisit(
            listOf(
                Item(id = "old", type = "Movie", dateCreated = "2024-12-31T23:59:59Z"),
                Item(id = "new", type = "Movie", dateCreated = "2025-01-02T00:00:00Z"),
                Item(id = "series", type = "Series", dateCreated = "2025-01-03T00:00:00Z"),
                Item(id = "episode-1", type = "Episode", seriesId = "series", dateCreated = "2025-01-04T00:00:00Z"),
                Item(id = "episode-2", type = "Episode", seriesId = "series", dateCreated = "2025-01-05T00:00:00Z"),
                Item(id = "music", type = "Audio", dateCreated = "2025-01-06T00:00:00Z"),
            ),
            threshold,
        )
        result.map { it.id } shouldBe listOf("episode-2", "new")
    }
})
