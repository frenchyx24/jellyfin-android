package org.jellyfin.mobile.nflix.data

import android.content.Context
import androidx.core.content.edit
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import timber.log.Timber
import java.time.LocalDate

/**
 * Native integration of the server plugins used by the Nflix web client, so both stay in sync:
 * Media Bar Enhanced (hero), Home Screen Sections, NflixNotice / Internal Notifications (announcements),
 * Jellyfin Enhanced (progress, languages, continue watching), Moonfin (synced preferences), LogoSwap (logo).
 */
class PluginRepository(
    context: Context,
    private val api: NflixApi,
    private val jellyfin: JellyfinRepository,
    /** Mira groups of the signed-in user, read from the identity token already on the device. */
    private val miraGroups: () -> Set<String> = { emptySet() },
) {
    private val prefs = context.getSharedPreferences("nflix_plugins", Context.MODE_PRIVATE)
    private val heroCache = TtlCache<List<Item>>(10 * 60_000L)

    private val _notices = MutableStateFlow<List<Notice>>(emptyList())
    val notices: StateFlow<List<Notice>> = _notices.asStateFlow()

    private val _dismissed = MutableStateFlow(prefs.getStringSet(KEY_DISMISSED, emptySet()).orEmpty())
    val dismissed: StateFlow<Set<String>> = _dismissed.asStateFlow()
    private val _seen = MutableStateFlow(prefs.getStringSet(KEY_SEEN, emptySet()).orEmpty())
    val seen: StateFlow<Set<String>> = _seen.asStateFlow()
    /** Notices opened in the detail view, persisted; seeded from [KEY_SEEN] so past reads stay read. */
    private val _read = MutableStateFlow(prefs.getStringSet(KEY_READ, prefs.getStringSet(KEY_SEEN, emptySet())).orEmpty())
    val read: StateFlow<Set<String>> = _read.asStateFlow()
    private val _noticesError = MutableStateFlow(false)
    val noticesError: StateFlow<Boolean> = _noticesError.asStateFlow()

    var enhanced: EnhancedConfig = EnhancedConfig()
        private set
    var moonfin: MoonfinSettings = MoonfinSettings()
        private set
    var mediaBar: MediaBarConfig = MediaBarConfig()
        private set

    /** Logo served by the LogoSwap plugin (the same one the web client shows). */
    val serverLogoUrl: String get() = api.url("logoswap/image").toString()

    /** Completed once the plugin configs were fetched (or failed) for the first time. */
    private val configsLoaded = CompletableDeferred<Unit>()

    /** The three configs load in parallel, each bounded so one slow plugin never delays the home. */
    suspend fun refreshConfigs() {
        val started = System.currentTimeMillis()
        coroutineScope {
            launch {
                runCatching { withTimeout(CONFIG_TIMEOUT_MS) { enhanced = api.get("JellyfinEnhanced/public-config", EnhancedConfig.serializer()) } }
                    .onFailure { Timber.d(it, "Jellyfin Enhanced config unavailable") }
            }
            launch {
                runCatching { withTimeout(CONFIG_TIMEOUT_MS) { moonfin = api.get("Moonfin/Settings/Resolved/mobile", MoonfinSettings.serializer()) } }
                    .onFailure { Timber.d(it, "Moonfin settings unavailable") }
            }
            launch {
                runCatching { withTimeout(CONFIG_TIMEOUT_MS) { mediaBar = api.get("MediaBarEnhanced/Config", MediaBarConfig.serializer()) } }
                    .onFailure { Timber.d(it, "Media Bar config unavailable") }
            }
        }
        configsLoaded.complete(Unit)
        Timber.i("Startup: plugin configs ready in %d ms", System.currentTimeMillis() - started)
    }

    /** Waits (bounded) for the first config fetch, so the hero and row merge use the server's settings. */
    suspend fun awaitConfigs(timeoutMs: Long = CONFIG_TIMEOUT_MS) {
        withTimeoutOrNull(timeoutMs) { configsLoaded.await() }
    }

    /**
     * Home billboard: the server's featured list, else this year's premieres, else the Media Bar rules.
     */
    suspend fun billboard(force: Boolean = false): Billboard {
        val featured = attempt {
            val entries = api.get("NflixAuth/Featured", FeaturedList.serializer(), mapOf("limit" to Billboard.SIZE)).items
            val ids = entries.map { it.itemId }.filter { it.isNotBlank() }
            if (ids.isEmpty()) return@attempt Billboard()
            Billboard.featured(entries, jellyfin.items(includeTypes = null, ids = ids, limit = ids.size, extra = mapOf("sortBy" to null), force = force).items)
        }
        if (featured != null && featured.items.isNotEmpty()) return featured
        val today = LocalDate.now()
        val premieres = attempt {
            val extra = mapOf<String, Any?>(
                "imageTypes" to "Backdrop",
                "minPremiereDate" to "${today.year}-01-01",
                "maxPremiereDate" to "${today}T23:59:59Z",
                "sortBy" to "PremiereDate,SortName",
                "sortOrder" to "Descending",
            )
            Billboard.premieres(jellyfin.items(includeTypes = "Movie,Series", limit = Billboard.SIZE, extra = extra, force = force).items, today)
        }
        if (premieres != null && premieres.items.isNotEmpty()) return premieres
        return Billboard(attempt { heroItems(force) }.orEmpty())
    }

    private suspend fun <T> attempt(block: suspend () -> T): T? = try {
        block()
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Timber.d(e, "Billboard source unavailable")
        null
    }

    /** Hero carousel built with the Media Bar Enhanced rules. */
    suspend fun heroItems(force: Boolean = false): List<Item> = heroCache.getOrLoad("hero", force) {
        awaitConfigs()
        val config = mediaBar
        if (!config.enabled) return@getOrLoad emptyList()
        val customIds = config.customMediaIds.split(',', '\n', ' ').map { it.trim() }.filter { it.length >= 32 }
        val items = if (config.enableCustomIds && customIds.isNotEmpty()) {
            jellyfin.items(ids = customIds, limit = customIds.size, extra = mapOf("sortBy" to null)).items
        } else {
            val extra = buildMap<String, Any?> {
                put("hasOverview", true)
                put("imageTypes", "Backdrop")
                if (!config.includeWatched) put("isPlayed", false)
                if (config.maxDaysRecent > 0) put("minPremiereDate", LocalDate.now().minusDays(config.maxDaysRecent.toLong()).toString())
                put("sortBy", if (config.sortBy == "Random") "Random" else "${config.sortBy},SortName")
                put("sortOrder", config.sortOrder)
            }
            val (movies, shows) = jellyfin.both(
                { jellyfin.items(includeTypes = "Movie", limit = config.maxMovies, extra = extra).items },
                { jellyfin.items(includeTypes = "Series", limit = config.maxTvShows, extra = extra).items },
            )
            (movies.zip(shows) { a, b -> listOf(a, b) }.flatten() + movies.drop(shows.size) + shows.drop(movies.size))
        }
        items.distinctBy { it.id }.filter { it.backdropTags.isNotEmpty() || it.parentBackdropTags.isNotEmpty() }
            .take(config.maxItems.coerceIn(3, moonfin.mediaBarItemCount.coerceAtLeast(3)))
    }

    /** Sections chosen by the admin in the Home Screen Sections plugin, when it is enabled. */
    suspend fun homeSections(): List<HomeSection> = runCatching {
        val meta = api.get("HomeScreen/Meta", HomeSectionsMeta.serializer())
        if (!meta.enabled) emptyList() else api.get("HomeScreen/Sections", HomeSectionsPage.serializer(), mapOf("userId" to api.userId)).items
    }.getOrDefault(emptyList())

    suspend fun homeSectionItems(section: HomeSection): List<Item> = runCatching {
        api.get(
            "HomeScreen/Section/${section.section}", ItemsPage.serializer(),
            mapOf("userId" to api.userId, "additionalData" to section.additionalData),
        ).items
    }.getOrDefault(emptyList())

    /** Announcements from NflixNotice and Internal Notifications. */
    suspend fun refreshNotices() {
        val notices = mutableListOf<Notice>()
        var failures = 0
        runCatching { notices += api.get("Plugins/NflixNotice/Feed", ListSerializer(Notice.serializer())) }
            .onFailure { failures++; Timber.d(it, "NflixNotice unavailable") }
        // Announcements pushed by Mira Connect to the NflixAuth plugin (server to server).
        runCatching { notices += MiraNotices.visible(api.get("NflixAuth/Announcements/Feed", ListSerializer(Notice.serializer())), miraGroups()) }
            .onFailure { failures++; Timber.d(it, "Mira announcements unavailable") }
        runCatching {
            val config = api.getJson("InternalNotifications/config").obj()
            (config?.get("Messages") as? JsonArray)?.forEachIndexed { index, element ->
                val message = element as? JsonObject ?: return@forEachIndexed
                val text = (message["Message"] ?: message["Texte"] ?: message["Text"]) as? JsonPrimitive
                val title = (message["Title"] ?: message["Titre"]) as? JsonPrimitive
                val id = (message["Id"] as? JsonPrimitive)?.contentOrNull ?: "internal-$index-${text?.contentOrNull?.hashCode()}"
                if (text?.contentOrNull != null) notices += Notice(id = id, title = title?.contentOrNull ?: "Message", message = text.content)
            }
        }.onFailure { failures++; Timber.d(it, "Internal notifications unavailable") }
        _noticesError.value = failures == 3
        _notices.value = notices.sortedWith(compareByDescending<Notice> { it.pinned }.thenByDescending { it.createdAt })
    }

    fun markSeen(notices: List<Notice>) {
        val next = _seen.value + notices.map { it.id }
        _seen.value = next
        prefs.edit { putStringSet(KEY_SEEN, next) }
    }

    fun markRead(notice: Notice) = markRead(listOf(notice.id))

    fun markRead(ids: Collection<String>) {
        val next = _read.value + ids
        if (next == _read.value) return
        _read.value = next
        prefs.edit { putStringSet(KEY_READ, next) }
    }

    fun dismiss(notice: Notice) {
        val next = _dismissed.value + notice.id
        _dismissed.value = next
        prefs.edit { putStringSet(KEY_DISMISSED, next) }
    }

    private companion object {
        const val KEY_DISMISSED = "dismissed_notices"
        const val KEY_SEEN = "seen_notices"
        const val KEY_READ = "read_notices"
        const val CONFIG_TIMEOUT_MS = 4_000L
    }
}
