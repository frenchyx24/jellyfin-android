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
    val title: String = "",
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

        /**
         * Parses a plan; null when the text is not a usable plan. Phases with a repeated id, items
         * without title and repeated items are dropped, so the list never has duplicate keys.
         */
        fun parse(text: String?): Roadmap? {
            val raw = text?.let { runCatching { json.decodeFromString(serializer(), it) }.getOrNull() } ?: return null
            val seen = HashSet<String>()
            val phases = raw.phases.distinctBy { it.id }.map { p ->
                // An id appears once in the whole plan (the first phase wins).
                p.copy(items = p.items.filter { it.id.isNotBlank() && it.title.isNotBlank() && seen.add(it.id) })
            }.filter { it.items.isNotEmpty() }
            return raw.copy(phases = phases).takeIf { it.phases.isNotEmpty() }
        }
    }
}

/** Loads the plan: server first, then the last good copy, then the copy shipped in the app. */
class RoadmapRepository(private val api: NflixApi, private val context: Context) {
    private val prefs get() = context.getSharedPreferences("nflix_roadmap", Context.MODE_PRIVATE)

    /** Where the plan shown comes from. */
    enum class Source { Server, Saved, Bundled }

    /** Plan to show before the server answers (cache, else the copy shipped in the app). Off the main thread. */
    suspend fun local(): Pair<Roadmap, Source> = withContext(Dispatchers.IO) {
        Roadmap.parse(prefs.getString(KEY, null))?.let { it to Source.Saved } ?: (bundled() to Source.Bundled)
    }

    /** Fresh plan from the server; null when the server is unreachable or sends something unusable. */
    suspend fun fetch(): Roadmap? = withContext(Dispatchers.IO) {
        val text = try {
            val url = "${api.baseUrl}/NflixWeb/roadmap.json".toHttpUrl().newBuilder()
                .addQueryParameter("t", (System.currentTimeMillis() / 60_000).toString())
                .build()
            api.raw("GET", url)
        } catch (cancelled: kotlinx.coroutines.CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            null
        }
        Roadmap.parse(text)?.also { prefs.edit { putString(KEY, text) } }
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
