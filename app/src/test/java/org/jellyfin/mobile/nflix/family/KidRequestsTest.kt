package org.jellyfin.mobile.nflix.family

import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe

class KidRequestsTest : FunSpec({
    test("known ratings decide classification before genres") {
        KidsContent.isSafe("PG", emptyList()) shouldBe true
        KidsContent.isSafe("TV-Y", emptyList()) shouldBe true
        KidsContent.isSafe(null, listOf("Animation")) shouldBe true
        KidsContent.isSafe(null, listOf("Jeunesse")) shouldBe true
        KidsContent.isSafe("", listOf("Family")) shouldBe true
        KidsContent.isSafe("R", listOf("Animation")) shouldBe false
        KidsContent.isSafe("R", listOf("Drama")) shouldBe false
    }

    test("request states map to French labels") {
        KidRequestState.label("Pending") shouldBe "En attente"
        KidRequestState.label("Approved") shouldBe "Autorisé"
        KidRequestState.label("Denied") shouldBe "Refusé"
        KidRequestState.label("unknown") shouldBe "En attente"
    }
})
