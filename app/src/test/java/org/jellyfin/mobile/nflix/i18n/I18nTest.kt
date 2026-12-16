package org.jellyfin.mobile.nflix.i18n

import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import java.io.File

class I18nTest {
    private val catalog = """
        {"exact":{"Qui regarde ?":"Who's watching?","Principal":"Main","Films":"Movies","Ajouter un profil":"Add profile"},
         "patterns":[["Regardez {0} films.","Watch {0} movies."],["Saison {0}","Season {0}"],["Ajouté à « {0} »","Added to \"{0}\""]]}
    """.trimIndent()

    @AfterEach
    fun reset() = I18n.loadJson("""{"exact":{},"patterns":[]}""", "fr")

    @Test
    fun `exact, uppercase, spaces and patterns`() {
        I18n.loadJson(catalog, "en")
        assertEquals("Who's watching?", I18n.tr("Qui regarde ?"))
        assertEquals("MAIN", I18n.tr("PRINCIPAL"))
        assertEquals(" Movies ", I18n.tr(" Films "))
        assertEquals("Watch 15 movies.", I18n.tr("Regardez 15 films."))
        assertEquals("Season 3", I18n.tr("Saison 3"))
        // A placeholder value that is itself a known text is translated too.
        assertEquals("Added to \"Movies\"", I18n.tr("Ajouté à « Films »"))
    }

    @Test
    fun `unknown texts and French stay untouched`() {
        I18n.loadJson(catalog, "en")
        assertEquals("Le Seigneur des anneaux", I18n.tr("Le Seigneur des anneaux"))
        assertEquals("⁠Français", I18n.tr("⁠Français"))
        I18n.loadJson(catalog, "fr")
        assertEquals("Qui regarde ?", I18n.tr("Qui regarde ?"))
    }

    @Test
    fun `shipped catalogs parse and keep placeholders`() {
        for (lang in listOf("en", "es")) {
            val file = File("src/main/assets/i18n/$lang.json")
            I18n.loadJson(file.readText(), lang)
            assertEquals(if (lang == "en") "Who's watching?" else "¿Quién está viendo?", I18n.tr("Qui regarde ?"))
        }
    }
}
