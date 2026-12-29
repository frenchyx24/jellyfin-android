package org.jellyfin.mobile.nflix.ui.screens

import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.Test

class StoryStepTest {
    @Test
    fun `steps stay inside the list and close after the last story`() {
        storyStep(0, 1, 3) shouldBe 1
        storyStep(0, -1, 3) shouldBe 0
        storyStep(2, 1, 3) shouldBe null
    }
}
