package org.jellyfin.mobile.nflix.ui.screens

import org.junit.Assert.assertEquals
import org.junit.Test

class ContentWarningsTest {
    @Test fun combinesRatingGenresAndTagsWithoutDuplicates() {
        assertEquals(
            listOf("Déconseillé aux moins de 16 ans", "Peur", "Violence", "Contenu sexuel", "Drogues"),
            contentWarnings("16+", listOf("Horreur", "Action"), listOf("gore", "Sexualité", "drug use")),
        )
    }

    @Test fun unknownMetadataProducesNoWarning() {
        assertEquals(emptyList<String>(), contentWarnings(null, listOf("Comédie"), listOf("famille")))
    }

    @Test
    fun adultRatingsAndAccentedWordsMatch() {
        assertEquals(listOf("Déconseillé aux moins de 18 ans"), contentWarnings("R18", emptyList(), emptyList()))
        assertEquals(listOf("Déconseillé aux moins de 18 ans"), contentWarnings("NC-17", emptyList(), emptyList()))
        assertEquals(listOf("Déconseillé aux moins de 16 ans"), contentWarnings("R", emptyList(), emptyList()))
        assertEquals(listOf("Peur", "Contenu sexuel"), contentWarnings(null, listOf("Épouvante"), listOf("nudité")))
    }
}
