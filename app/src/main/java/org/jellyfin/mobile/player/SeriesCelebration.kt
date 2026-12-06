package org.jellyfin.mobile.player

import org.jellyfin.mobile.nflix.data.Item

data class SeriesCelebration(
    val seriesTitle: String,
    val episodesWatched: Int,
    val hoursWatched: Double,
    val firstDate: String?,
    val lastDate: String?,
)

fun isLastEpisodeOfSeries(current: Item, episodes: List<Item>, playedFraction: Double): Boolean {
    if (current.type != "Episode" || playedFraction < 0.95) return false
    val seriesEpisodes = episodes.filter { it.type == "Episode" && it.seriesId == current.seriesId }
    if (seriesEpisodes.none { it.id == current.id }) return false
    val currentSeason = current.parentIndexNumber ?: 0
    val currentNumber = current.indexNumber ?: 0
    return seriesEpisodes.none {
        val season = it.parentIndexNumber ?: 0
        val number = it.indexNumber ?: 0
        season > currentSeason || (season == currentSeason && number > currentNumber)
    }
}

fun buildSeriesCelebration(current: Item, episodes: List<Item>): SeriesCelebration {
    val watched = (episodes.filter { it.userData?.played == true } + current).distinctBy { it.id }
    val dates = watched.mapNotNull { it.userData?.lastPlayedDate }.sorted()
    val ticks = watched.sumOf { (it.runTimeTicks ?: 0L).coerceAtLeast(0L) }
    return SeriesCelebration(
        seriesTitle = current.seriesName.orEmpty(),
        episodesWatched = watched.size,
        hoursWatched = ticks / 36_000_000_000.0,
        firstDate = dates.firstOrNull()?.substringBefore('T')?.let(::frenchDate),
        lastDate = dates.lastOrNull()?.substringBefore('T')?.let(::frenchDate),
    )
}

private fun frenchDate(value: String): String = runCatching {
    java.time.LocalDate.parse(value).format(java.time.format.DateTimeFormatter.ofPattern("EEEE d MMMM", java.util.Locale.FRANCE))
}.getOrDefault(value)
