package org.jellyfin.mobile.nflix.family

import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe

class ProfileNamesTest : FunSpec({
    test("technical profile names show the profile part") {
        ProfileNames.pretty("nfp.Frenchyx.Elodie-1a2b3c") shouldBe "Elodie"
        ProfileNames.pretty("nfp.x.Leo-0f0f") shouldBe "Leo"
    }

    test("real account names stay as they are") {
        ProfileNames.pretty("papa") shouldBe "papa"
        ProfileNames.pretty("jean.dupont") shouldBe "jean.dupont"
        ProfileNames.pretty(null) shouldBe ""
    }
})
