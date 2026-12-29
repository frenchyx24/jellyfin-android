package org.jellyfin.mobile.nflix.data

import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File
import kotlin.random.Random
import kotlin.system.measureNanoTime

class CatalogSearchTest {
    @TempDir lateinit var dir: File

    private var now = 0L
    private fun item(id: String, name: String = id) = Item(id = id, name = name, type = "Movie")

    private suspend fun sync(user: String, maxAge: Long = 60_000, fetch: suspend () -> List<Item>) =
        CatalogCache.sync(dir, user, maxAge, { now }, fetch)

    private fun ids() = CatalogCache.state.value?.index?.items?.map { it.id }

    @Test
    fun `stored per user, refreshed when old, kept offline, gone on clear`() = runBlocking {
        CatalogCache.clear(dir)
        sync("alice") { listOf(item("a")) }
        assertEquals(listOf("a"), ids())
        // Young enough: no request.
        sync("alice") { error("must not be fetched") }
        now = 120_000
        sync("alice") { error("offline") }
        assertEquals(listOf("a"), ids())
        // Another profile never sees it.
        sync("bob") { listOf(item("b")) }
        assertEquals("bob", CatalogCache.state.value?.userId)
        assertEquals(listOf("b"), ids())
        // Back to the first one while offline: read from disk.
        sync("alice") { error("offline") }
        assertEquals(listOf("a"), ids())
        CatalogCache.clear(dir)
        assertNull(CatalogCache.state.value)
        assertTrue(!dir.exists())
    }

    @Test
    fun `an answer arriving after sign out is dropped`() = runBlocking {
        CatalogCache.clear(dir)
        sync("alice") {
            CatalogCache.clear(dir)
            listOf(item("a"))
        }
        assertNull(CatalogCache.state.value)
        assertTrue(!dir.exists())
    }

    @Test
    fun `the first letter already answers`() = runBlocking {
        val index = SearchIndex(listOf(item("s", "Supracell"), item("d", "Dune")))
        assertEquals(listOf("s"), SearchEngine.local(SearchQuery.parse("s"), index).map { it.id })
    }

    /** Prints the real filtering times; the bound only catches a runaway regression. */
    @Test
    fun `index filtering time`() = runBlocking {
        val words = listOf("Le", "La", "Retour", "Nuit", "Ombre", "Dernier", "Royaume", "Secret", "Chronique", "Empire", "Star", "Game", "Love", "Dark", "Soleil", "Voyage", "Planète", "Famille", "Guerre", "Ville")
        val random = Random(1)
        fun name() = List(random.nextInt(1, 5)) { words.random(random) }.joinToString(" ") + " " + random.nextInt(1000)
        val queries = listOf("s", "st", "sta", "star", "dernier royaume", "roayume", "lrds", "nuit 2021")
        for (size in listOf(2_000, 10_000)) {
            val items = List(size) { item("$it", name()) }
            var index = SearchIndex.Empty
            val build = measureNanoTime { index = SearchIndex(items) }
            repeat(5) { queries.forEach { SearchEngine.local(SearchQuery.parse(it), index) } }
            println("INDEX size=$size build=${build / 1_000_000}ms")
            for (query in queries) {
                val runs = 9
                val times = LongArray(runs) { measureNanoTime { SearchEngine.local(SearchQuery.parse(query), index) } }.sorted()
                println("FILTER size=$size query='$query' median=${"%.2f".format(times[runs / 2] / 1e6)}ms")
                assertTrue(times[runs / 2] < 2_000_000_000L)
            }
            assertNotNull(index)
        }
    }
}
