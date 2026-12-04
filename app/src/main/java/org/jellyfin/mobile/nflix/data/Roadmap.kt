package org.jellyfin.mobile.nflix.data

import android.content.Context
import androidx.compose.runtime.Immutable
import androidx.core.content.edit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.HttpUrl.Companion.toHttpUrl

/*
 * Plan d'évolution: the features planned for Nflix, by phase, each with its status. The plan is a
 * JSON file served by Nflix Web (/NflixWeb/roadmap.json) so a feature can be ticked without an app
 * release; the last copy is cached, and a copy ships in the app for the very first launch.
 */

@Immutable
@Serializable
data class RoadmapItem(
    val id: String,
    val title: String,
    val description: String = "",
    val category: String = "",
    /** planned, in_progress or done. */
    val status: String = "planned",
    /** App version that brought the feature, when done. */
    val version: String? = null,
) {
    val done: Boolean get() = status == "done"
    val inProgress: Boolean get() = status == "in_progress"
}

@Immutable
@Serializable
data class RoadmapPhase(
    val id: Int,
    val title: String,
    val name: String = "",
    val subtitle: String = "",
    val items: List<RoadmapItem> = emptyList(),
) {
    val doneCount: Int get() = items.count { it.done }
    val progress: Float get() = if (items.isEmpty()) 0f else doneCount.toFloat() / items.size
}

@Immutable
@Serializable
data class Roadmap(
    val version: Int = 1,
    val updated: String? = null,
    val intro: String = "",
    val phases: List<RoadmapPhase> = emptyList(),
) {
    val total: Int get() = phases.sumOf { it.items.size }
    val doneCount: Int get() = phases.sumOf { it.doneCount }
    val inProgressCount: Int get() = phases.sumOf { p -> p.items.count { it.inProgress } }

    /** The phase being worked on: the first one not fully done. */
    val currentPhase: Int get() = phases.firstOrNull { it.doneCount < it.items.size }?.id ?: phases.lastOrNull()?.id ?: 1

    companion object {
        internal val json = Json { ignoreUnknownKeys = true; isLenient = true; coerceInputValues = true; explicitNulls = false }

        /** Parses a plan; null when the text is not a usable plan. */
        fun parse(text: String?): Roadmap? = text?.let { runCatching { json.decodeFromString(serializer(), it) }.getOrNull() }
            ?.takeIf { it.phases.isNotEmpty() && it.total > 0 }
    }
}

/** Loads the plan: server first, then the last good copy, then the copy shipped in the app. */
class RoadmapRepository(private val api: NflixApi, private val context: Context) {
    private val prefs get() = context.getSharedPreferences("nflix_roadmap", Context.MODE_PRIVATE)

    /** The plan to show right away (cache or shipped copy). */
    fun cached(): Roadmap = Roadmap.parse(prefs.getString(KEY, null)) ?: bundled()

    /** Fresh plan from the server; falls back to [cached] when offline. Second value: true when fresh. */
    suspend fun load(): Pair<Roadmap, Boolean> = withContext(Dispatchers.IO) {
        val fresh = runCatching {
            val url = "${api.baseUrl}/NflixWeb/roadmap.json".toHttpUrl().newBuilder()
                .addQueryParameter("t", (System.currentTimeMillis() / 60_000).toString())
                .build()
            api.raw("GET", url)
        }.getOrNull()
        val parsed = Roadmap.parse(fresh)
        if (parsed != null) {
            prefs.edit { putString(KEY, fresh) }
            parsed to true
        } else {
            cached() to false
        }
    }

    private fun bundled(): Roadmap = Roadmap.parse(
        runCatching { context.assets.open("roadmap.json").bufferedReader().use { it.readText() } }.getOrNull(),
    ) ?: Roadmap()

    private companion object {
        const val KEY = "plan"
    }
}

/** Status label shown next to a feature. */
fun roadmapStatusLabel(item: RoadmapItem): String = when {
    item.done -> item.version?.let { "Ajouté dans la $it" } ?: "Ajouté"
    item.inProgress -> "En cours"
    else -> "Prévu"
}
