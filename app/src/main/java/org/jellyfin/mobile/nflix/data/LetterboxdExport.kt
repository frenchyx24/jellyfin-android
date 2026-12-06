package org.jellyfin.mobile.nflix.data

import android.content.Context
import android.content.Intent
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Export Letterboxd: Letterboxd has no public API, but its importer
 * (letterboxd.com/import) reads a CSV of watched films. One row per movie watched on Nflix:
 * Title, Year, imdbID, tmdbID, WatchedDate (yyyy-MM-dd).
 */
object LetterboxdExport {
    /** CSV text for [movies] (pure, unit-tested). */
    fun csv(movies: List<Item>): String = buildString {
        append("Title,Year,imdbID,tmdbID,WatchedDate\n")
        movies.filter { it.type == "Movie" }.forEach { m ->
            val date = m.userData?.lastPlayedDate?.take(10)?.takeIf { it.length == 10 }.orEmpty()
            append(listOf(m.name, m.year?.toString().orEmpty(), m.providerIds["Imdb"].orEmpty(), m.providerIds["Tmdb"].orEmpty(), date).joinToString(",", transform = ::cell))
            append('\n')
        }
    }

    private fun cell(value: String): String =
        if (value.any { it == ',' || it == '"' || it == '\n' || it == '\r' }) "\"" + value.replace("\"", "\"\"") + "\"" else value

    /** Builds the CSV of every watched movie and opens the Android share sheet. Returns the count. */
    suspend fun share(context: Context, repo: JellyfinRepository): Int {
        val movies = repo.watchedMovies()
        if (movies.none { it.type == "Movie" }) return 0
        val file = withContext(Dispatchers.IO) {
            File(context.cacheDir, "share").apply { mkdirs() }.resolve("nflix-letterboxd.csv").apply { writeText(csv(movies)) }
        }
        val uri = FileProvider.getUriForFile(context, context.packageName + ".share", file)
        val send = Intent(Intent.ACTION_SEND).apply {
            type = "text/csv"
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_SUBJECT, "Mes films vus sur Nflix (Letterboxd)")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(Intent.createChooser(send, "Exporter pour Letterboxd").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        return movies.count { it.type == "Movie" }
    }
}
