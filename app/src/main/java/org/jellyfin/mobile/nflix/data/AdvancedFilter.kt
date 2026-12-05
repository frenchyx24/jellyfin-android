package org.jellyfin.mobile.nflix.data

/** Advanced library filters mapped to Jellyfin /Items query parameters. */
data class AdvancedFilter(
    val decade: Int? = null,
    val minRating: Int? = null,
    val studioId: String? = null,
    val genre: String? = null,
    val year: Int? = null,
    val minRuntimeMinutes: Int? = null,
    val maxRuntimeMinutes: Int? = null,
    val unplayed: Boolean = false,
) {
    val active: Boolean get() = listOf(genre, decade, year, minRating, minRuntimeMinutes, maxRuntimeMinutes).any { it != null } || unplayed

    val count: Int get() = listOfNotNull(genre, decade, year, minRating, minRuntimeMinutes, maxRuntimeMinutes).size + if (unplayed) 1 else 0

    fun query(): Map<String, Any?> = buildMap {
        when {
            year != null -> put("years", year.toString())
            decade != null -> put("years", (decade..decade + 9).joinToString(","))
        }
        minRating?.let { put("minCommunityRating", it) }
        studioId?.let { put("studioIds", it) }
        genre?.let { put("genres", it) }
        minRuntimeMinutes?.let { put("minRunTimeTicks", it * TICKS_PER_MINUTE) }
        maxRuntimeMinutes?.let { put("maxRunTimeTicks", it * TICKS_PER_MINUTE) }
        if (unplayed) put("isPlayed", false)
    }

    fun serialize(): String = listOf(
        decade?.toString().orEmpty(),
        minRating?.toString().orEmpty(),
        encodePart(studioId),
        encodePart(genre),
        year?.toString().orEmpty(),
        minRuntimeMinutes?.toString().orEmpty(),
        maxRuntimeMinutes?.toString().orEmpty(),
        unplayed.toString(),
    ).joinToString("|")

    companion object {
        private const val TICKS_PER_MINUTE = 600_000_000L
        val DECADES = listOf(2020, 2010, 2000, 1990, 1980, 1970, 1960)
        val YEARS = (java.time.Year.now().value downTo 1960).toList()
        val RATINGS = listOf(6, 7, 8)

        fun deserialize(value: String): AdvancedFilter? = runCatching {
            val fields = value.split("|")
            require(fields.size == 8)
            AdvancedFilter(
                decade = fields[0].toIntOrNull(),
                minRating = fields[1].toIntOrNull(),
                studioId = decodePart(fields[2]),
                genre = decodePart(fields[3]),
                year = fields[4].toIntOrNull(),
                minRuntimeMinutes = fields[5].toIntOrNull(),
                maxRuntimeMinutes = fields[6].toIntOrNull(),
                unplayed = fields[7].toBooleanStrict(),
            )
        }.getOrNull()

        private fun encodePart(value: String?): String =
            value?.let { java.net.URLEncoder.encode(it, Charsets.UTF_8.name()) }.orEmpty()

        private fun decodePart(value: String): String? =
            value.takeIf { it.isNotEmpty() }?.let { java.net.URLDecoder.decode(it, Charsets.UTF_8.name()) }

        fun decadeLabel(decade: Int): String = if (decade >= 2000) "Années $decade" else "Années ${decade % 100}"

        fun ratingLabel(rating: Int): String = "$rating+ ★"
    }
}
