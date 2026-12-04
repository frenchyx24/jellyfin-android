package org.jellyfin.mobile.nflix.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class RoadmapTest {
    private val shipped = File("src/main/assets/roadmap.json").readText()

    @Test
    fun shippedPlanHasThreePhasesAndUniqueIds() {
        val plan = Roadmap.parse(shipped)
        assertNotNull(plan)
        plan!!
        assertEquals(7, plan.phases.size)
        assertEquals(110, plan.total)
        val ids = plan.phases.flatMap { p -> p.items.map { it.id } }
        assertEquals(ids.size, ids.toSet().size)
        assertTrue(plan.phases.all { p -> p.items.all { it.title.isNotBlank() && it.status in setOf("planned", "in_progress", "done") } })
        // Phases 1 to 4 are what already shipped; the work goes on in phase 5.
        assertTrue(plan.phases.take(4).all { p -> p.items.all { it.done && it.version != null } })
        assertEquals(5, plan.currentPhase)
    }

    @Test
    fun statusAndProgress() {
        val plan = Roadmap.parse(
            """{"phases":[{"id":1,"title":"Phase 1","items":[{"id":"a","title":"A","status":"done","version":"5.11.0"},{"id":"b","title":"B","status":"in_progress"}]},
               {"id":2,"title":"Phase 2","items":[{"id":"c","title":"C","unknown":1}]}]}""",
        )!!
        assertEquals(1, plan.doneCount)
        assertEquals(1, plan.inProgressCount)
        assertEquals(1, plan.currentPhase)
        assertEquals("Ajouté dans la 5.11.0", roadmapStatusLabel(plan.phases[0].items[0]))
        assertEquals("En cours", roadmapStatusLabel(plan.phases[0].items[1]))
        assertEquals("Prévu", roadmapStatusLabel(plan.phases[1].items[0]))
        assertEquals(0.5f, plan.phases[0].progress)
    }

    @Test
    fun brokenPlansAreRejected() {
        assertNull(Roadmap.parse(null))
        assertNull(Roadmap.parse("<html>"))
        assertNull(Roadmap.parse("""{"phases":[]}"""))
    }

    @Test
    fun duplicatesAndUntitledItemsAreDropped() {
        val plan = Roadmap.parse(
            """{"phases":[{"id":1,"title":"P1","items":[{"id":"a","title":"A"},{"id":"a","title":"A bis"},{"id":"b"}]},
               {"id":1,"title":"Doublon","items":[{"id":"c","title":"C"}]}]}""",
        )!!
        assertEquals(1, plan.phases.size)
        assertEquals(listOf("a"), plan.phases[0].items.map { it.id })
    }
}
