package org.jellyfin.mobile.nflix.ui.screens

import java.text.Normalizer
import java.util.Locale

/** Derives short French content notices from Jellyfin classification metadata. */
internal fun contentWarnings(rating: String?, genres: List<String>, tags: List<String>): List<String> {
    val warnings = linkedSetOf<String>()
    val normalizedRating = rating.orEmpty().uppercase(Locale.ROOT)
    when {
        Regex("(?:16|TV-MA|R18|18\\+)").containsMatchIn(normalizedRating) -> warnings += "Déconseillé aux moins de 16 ans"
        Regex("(?:18|NC-17)").containsMatchIn(normalizedRating) -> warnings += "Déconseillé aux moins de 18 ans"
        Regex("(?:12|TV-14|PG-13)").containsMatchIn(normalizedRating) -> warnings += "Déconseillé aux moins de 12 ans"
        Regex("(?:10|PG)").containsMatchIn(normalizedRating) -> warnings += "Déconseillé aux moins de 10 ans"
    }
    val genreWords = genres.map(::warningText)
    if (genreWords.any { it.contains("horreur") || it.contains("épouvante") }) warnings += "Peur"
    if (genreWords.any { it.contains("guerre") || it.contains("action") || it.contains("thriller") }) warnings += "Violence"
    if (genreWords.any { it.contains("drame adulte") || it.contains("érotique") }) warnings += "Drame adulte"
    val tagWords = tags.map(::warningText).joinToString(" ")
    if (listOf("violence", "violent", "gore", "sang").any(tagWords::contains)) warnings += "Violence"
    if (listOf("sex", "nudité", "érot").any(tagWords::contains)) warnings += "Contenu sexuel"
    if (listOf("drogue", "drug", "stupéfiant").any(tagWords::contains)) warnings += "Drogues"
    if (listOf("langage", "grossièret", "vulgar").any(tagWords::contains)) warnings += "Langage grossier"
    return warnings.toList()
}

private fun warningText(value: String): String =
    Normalizer.normalize(value.lowercase(Locale.ROOT), Normalizer.Form.NFD)
        .replace(Regex("\\p{Mn}+"), "")
