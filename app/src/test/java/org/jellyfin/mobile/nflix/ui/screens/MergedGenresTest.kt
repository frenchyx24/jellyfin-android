package org.jellyfin.mobile.nflix.ui.screens

import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe

class MergedGenresTest : FunSpec({
    test("spellings are one entry with the French label") {
        mergedGenres(listOf("Comedy", "Comédie", "science fiction", "Science-Fiction", "Western")) shouldBe
            listOf("Comédie" to "Comedy|Comédie", "Science-Fiction" to "science fiction|Science-Fiction", "Western" to "Western")
    }
    test("an English-only genre is still shown in French") {
        mergedGenres(listOf("Adventure")) shouldBe listOf("Aventure" to "Adventure")
        genreLabel("Adventure") shouldBe "Aventure"
    }
})
