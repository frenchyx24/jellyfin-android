package org.jellyfin.mobile.nflix.ui.screens

import java.text.Normalizer
import java.util.Locale

/** Derives short French content notices from Jellyfin classification metadata. */
internal fun contentWarnings(rating: String?, genres: List<String>, tags: List<String>): List<String> {
    val warnings = linkedSetOf<String>()
    val normalizedRating = rating.orEmpty().uppercase(Locale.ROOT)
    when {
        Regex("(?:18|NC-17|\\bX\\b)").containsMatchIn(normalizedRating) -> warnings += "Déconseillé aux moins de 18 ans"
        Regex("(?:16|TV-MA|\\bR\\b)").containsMatchIn(normalizedRating) -> warnings += "Déconseillé aux moins de 16 ans"
        Regex("(?:12|TV-14|PG-13)").containsMatchIn(normalizedRating) -> warnings += "Déconseillé aux moins de 12 ans"
        Regex("(?:10|PG)").containsMatchIn(normalizedRating) -> warnings += "Déconseillé aux moins de 10 ans"
    }
    val genreWords = genres.map(::warningText)
    if (genreWords.any { it.contains("horreur") || it.contains("epouvante") }) warnings += "Peur"
    if (genreWords.any { it.contains("guerre") || it.contains("action") || it.contains("thriller") }) warnings += "Violence"
    if (genreWords.any { it.contains("drame adulte") || it.contains("erotique") }) warnings += "Drame adulte"
    val tagWords = tags.map(::warningText).joinToString(" ")
    if (listOf("violence", "violent", "gore", "sang").any(tagWords::contains)) warnings += "Violence"
    if (listOf("sex", "nudite", "erot").any(tagWords::contains)) warnings += "Contenu sexuel"
    if (listOf("drogue", "drug", "stupefiant").any(tagWords::contains)) warnings += "Drogues"
    if (listOf("langage", "grossieret", "vulgar").any(tagWords::contains)) warnings += "Langage grossier"
    return warnings.toList()
}

private fun warningText(value: String): String =
    Normalizer.normalize(value.lowercase(Locale.ROOT), Normalizer.Form.NFD)
        .replace(Regex("\\p{Mn}+"), "")
