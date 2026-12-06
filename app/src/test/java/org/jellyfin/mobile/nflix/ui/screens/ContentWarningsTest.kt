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
}
