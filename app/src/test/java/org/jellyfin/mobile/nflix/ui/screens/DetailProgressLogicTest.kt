package org.jellyfin.mobile.nflix.ui.screens

import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.shouldBe
import org.jellyfin.mobile.nflix.data.seasonUndoSet
import java.time.LocalTime

class DetailProgressLogicTest : FunSpec({
    test("end time uses remaining runtime and French clock format") {
        endTimeText(90, 0, null, LocalTime.of(21, 17)) shouldBe "22 h 47"
        endTimeText(90, 30 * 600_000_000L, null, LocalTime.of(21, 17)) shouldBe "22 h 17"
        endTimeText(90, 0, 50.0, LocalTime.of(21, 17)) shouldBe "22 h 02"
        endTimeText(null, 0, null, LocalTime.of(21, 17)) shouldBe null
    }

    test("season progress counts played episodes") {
        seasonProgressCounts(listOf(true, false, true, false)) shouldBe (2 to 4)
        seasonProgressCounts(emptyList()) shouldBe (0 to 0)
    }

    test("season undo snapshot retains only episodes previously watched") {
        seasonUndoSet(listOf("episode-1", "episode-3", "episode-1")).shouldContainExactly("episode-1", "episode-3")
        seasonUndoSet(emptyList()) shouldBe emptySet()
    }
})
