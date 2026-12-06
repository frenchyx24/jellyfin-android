package org.jellyfin.mobile.nflix.ui.screens

import java.text.Normalizer
import java.util.Locale

/** Derives short French content notices from Jellyfin classification metadata. */
internal fun contentWarnings(rating: String?, genres: List<String>, tags: List<String>): List<String> {
    val warnings = linkedSetOf<String>()
    // Same rating parser as the kids mode ("FR-12", "FR:TP / …", "TV-MA", "PG-13"…).
    val age = org.jellyfin.mobile.nflix.family.RatingAge.age(rating) ?: 0
    if (age >= 10) warnings += "Déconseillé aux moins de $age ans"
    val genreWords = genres.map { warningWords(it) }
    if (genreWords.any { "horreur" in it || "epouvante" in it }) warnings += "Peur"
    if (age >= 12 && genreWords.any { "guerre" in it || "thriller" in it }) warnings += "Violence"
    if (genreWords.any { it.contains("drame adulte") || it.contains("erotique") }) warnings += "Drame adulte"
    val tagWords = tags.flatMap(::warningWords).toSet()
    if (listOf("violence", "violent", "gore", "sang").any(tagWords::contains)) warnings += "Violence"
    if (listOf("sex", "nudite", "erot").any { word -> tagWords.any { it.startsWith(word) } }) warnings += "Contenu sexuel"
    if (listOf("drogue", "drug", "stupefiant").any { word -> tagWords.any { it.startsWith(word) } }) warnings += "Drogues"
    if (listOf("langage", "grossieret", "vulgar").any { word -> tagWords.any { it.startsWith(word) } }) warnings += "Langage grossier"
    return warnings.toList()
}

private fun warningText(value: String): String =
    Normalizer.normalize(value.lowercase(Locale.ROOT), Normalizer.Form.NFD)
        .replace(Regex("\\p{Mn}+"), "")

private fun warningWords(value: String): List<String> = warningText(value).split(Regex("[^\\p{L}]+")).filter(String::isNotBlank)
