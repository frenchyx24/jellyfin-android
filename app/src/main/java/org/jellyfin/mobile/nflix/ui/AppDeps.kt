package org.jellyfin.mobile.nflix.ui

import androidx.compose.runtime.Stable
import androidx.compose.runtime.staticCompositionLocalOf
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import org.jellyfin.mobile.events.ActivityEvent
import org.jellyfin.mobile.events.ActivityEventHandler
import org.jellyfin.mobile.nflix.NflixSession
import org.jellyfin.mobile.nflix.NflixUpdater
import org.jellyfin.mobile.nflix.data.HorusRepository
import org.jellyfin.mobile.nflix.data.Item
import org.jellyfin.mobile.nflix.data.JellyfinRepository
import org.jellyfin.mobile.nflix.data.NflixApi
import org.jellyfin.mobile.nflix.data.PluginRepository
import org.jellyfin.mobile.nflix.music.MusicController
import org.jellyfin.mobile.app.StorageManager
import org.jellyfin.mobile.data.dao.DownloadDao
import org.jellyfin.mobile.data.entity.DownloadFiles
import org.jellyfin.mobile.downloads.DownloadStatus
import org.jellyfin.mobile.player.interaction.PlayOptions
import org.jellyfin.sdk.model.extensions.ticks
import org.jellyfin.sdk.model.serializer.toUUIDOrNull
import timber.log.Timber

/** Everything screens need, provided once through a composition local. */
@Stable
class AppDeps(
    val api: NflixApi,
    val jellyfin: JellyfinRepository,
    val plugins: PluginRepository,
    val horus: HorusRepository,
    val music: MusicController,
    val events: ActivityEventHandler,
    val session: NflixSession,
    val updater: NflixUpdater,
    val alerts: org.jellyfin.mobile.nflix.alerts.AlertsRepository,
    val alertPrefs: org.jellyfin.mobile.nflix.alerts.AlertPrefs,
    val cast: org.jellyfin.mobile.nflix.cast.CastManager,
    private val downloadDao: DownloadDao,
    private val storageManager: StorageManager,
    val onSignOut: () -> Unit,
    val onOpenWeb: () -> Unit,
    /** Nflix Family: families, friends, messages and the profile switch. */
    val switcher: org.jellyfin.mobile.nflix.family.FamilySwitcher,
) {
    val family: org.jellyfin.mobile.nflix.family.FamilyRepository get() = switcher.repo

    /** Family 1.4: presence, parental control, usage, weekly report, watch party. */
    val social15: org.jellyfin.mobile.nflix.family.FamilySocial15Repository by lazy { org.jellyfin.mobile.nflix.family.FamilySocial15Repository(api) }

    val social: org.jellyfin.mobile.nflix.family.FamilySocialRepository by lazy { org.jellyfin.mobile.nflix.family.FamilySocialRepository(api) }

    /** Administration tools; the server enforces rights, the app only hides what a member cannot use. */
    val admin: org.jellyfin.mobile.nflix.data.AdminRepository by lazy { org.jellyfin.mobile.nflix.data.AdminRepository(api, jellyfin, horus) }

    /** Nflix Butler plugin: new media, targeted refresh, identification repair. */
    val butler: org.jellyfin.mobile.nflix.data.ButlerRepository by lazy { org.jellyfin.mobile.nflix.data.ButlerRepository(api) }

    /** YouTube Music search + stream proxy (Nflix Butler plugin). */
    val yt: org.jellyfin.mobile.nflix.data.YtMusicRepository by lazy { org.jellyfin.mobile.nflix.data.YtMusicRepository(api) }

    /** Online music catalogue (clean metadata, covers, library downloads). */
    val online: org.jellyfin.mobile.nflix.data.OnlineMusicRepository by lazy { org.jellyfin.mobile.nflix.data.OnlineMusicRepository(api) }

    fun playOnline(tracks: List<org.jellyfin.mobile.nflix.data.OnlineTrack>, index: Int = 0) =
        music.playOnline(tracks, index) { online.streamUrl(it) }

    /** Deezer/Spotify account linking and playlist sync. */
    val sync: org.jellyfin.mobile.nflix.data.SyncRepository by lazy { org.jellyfin.mobile.nflix.data.SyncRepository(api) }

    /** Starts the right native player for any item. */
    fun play(scope: CoroutineScope, item: Item, fromStart: Boolean = false, navigator: Navigator? = null) {
        scope.launch {
            runCatching {
                when (item.type) {
                    "Episode" -> {
                        val (queue, index) = episodeQueue(item)
                        playVideos(scope, queue, index, if (fromStart) null else item.userData?.positionTicks)
                    }
                    "Movie", "Video", "MusicVideo", "Trailer" -> playVideos(scope, listOf(item.id), 0, if (fromStart) null else item.userData?.positionTicks)
                    "Series" -> {
                        val next = jellyfin.items(parentId = item.id, includeTypes = "Episode", extra = mapOf("sortBy" to "ParentIndexNumber,IndexNumber", "sortOrder" to "Ascending", "isPlayed" to false), limit = 1).items.firstOrNull()
                            ?: jellyfin.items(parentId = item.id, includeTypes = "Episode", extra = mapOf("sortBy" to "ParentIndexNumber,IndexNumber", "sortOrder" to "Ascending"), limit = 1).items.firstOrNull()
                        next?.let { playVideos(scope, listOf(it.id), 0, if (fromStart) null else it.userData?.positionTicks) }
                    }
                    "Season" -> {
                        val episodes = jellyfin.episodes(item.seriesId ?: return@runCatching, item.id)
                        val start = episodes.indexOfFirst { it.userData?.played != true }.coerceAtLeast(0)
                        playVideos(scope, episodes.map { it.id }, start, episodes.getOrNull(start)?.userData?.positionTicks)
                    }
                    "Audio", "AudioBook" -> music.play(listOf(item))
                    "MusicAlbum" -> music.play(jellyfin.albumTracks(item.id))
                    "MusicArtist" -> music.play(jellyfin.instantMix(item.id))
                    "Playlist" -> {
                        val items = jellyfin.playlistItems(item.id)
                        if (items.any { it.type == "Audio" }) music.play(items) else playVideos(scope, items.filter { it.isPlayableVideo }.map { it.id }, 0, null)
                    }
                    "BoxSet" -> {
                        val items = jellyfin.children(item.id, "ProductionYear,SortName").filter { it.isPlayableVideo }
                        playVideos(scope, items.map { it.id }, 0, null)
                    }
                    "Book" -> navigator?.open(Route.Reader(item.id))
                    else -> Unit
                }
            }.onFailure { Timber.e(it, "Unable to play %s", item.id) }
        }
    }

    /**
     * The queue and start index for [item]: its whole season from that episode on, so the player
     * can chain into the next one and offer "Épisode suivant". Falls back to the episode alone.
     */
    private suspend fun episodeQueue(item: Item): Pair<List<String>, Int> {
        val seriesId = item.seriesId
        val seasonId = item.seasonId
        if (seriesId != null && seasonId != null) {
            val episodes = runCatching { jellyfin.episodes(seriesId, seasonId) }.getOrDefault(emptyList())
            val index = episodes.indexOfFirst { it.id == item.id }
            if (index >= 0) return episodes.map { it.id } to index
        }
        return listOf(item.id) to 0
    }

    fun playVideos(scope: CoroutineScope, ids: List<String>, startIndex: Int, resumeTicks: Long?) {
        val uuids = ids.mapNotNull { it.toUUIDOrNull() }
        if (uuids.isEmpty()) return
        val selectedId = uuids.getOrNull(startIndex.coerceIn(0, uuids.lastIndex)) ?: uuids.first()
        scope.launch {
            val cached = jellyfin.cachedItem(selectedId.toString())
            val userId = session.userId ?: api.userId
            val kid = runCatching {
                org.jellyfin.mobile.nflix.family.KidProfileCache.status(
                    org.jellyfin.mobile.nflix.playback.PlaybackPrefs.appContext,
                    userId,
                ) == true
            }.getOrDefault(false)
            val verdict = runCatching {
                social.checkPlayback(
                    selectedId.toString(),
                    cached?.officialRating,
                    java.util.Calendar.getInstance().get(java.util.Calendar.HOUR_OF_DAY),
                    cached?.seriesId,
                    kid,
                )
            }.getOrElse {
                if (kid) org.jellyfin.mobile.nflix.family.ParentalVerdict(
                    allowed = false,
                    reason = "Connexion nécessaire pour vérifier ce titre.",
                    code = "offline",
                ) else org.jellyfin.mobile.nflix.family.ParentalVerdict()
            }
            if (!verdict.allowed) {
                Toasts.show(verdict.reason ?: "Lecture non autorisée sur ce profil.", ToastKind.Warning)
                return@launch
            }
            // A screen is connected: it plays, the phone becomes the remote.
            if (cast.connected) {
                val validIds = uuids.map { it.toString() }
                val selected = ids.getOrNull(startIndex.coerceIn(0, ids.lastIndex))?.toUUIDOrNull()?.toString()
                val castStartIndex = validIds.indexOf(selected).coerceAtLeast(0)
                val castIds = if (kid) listOf(validIds[castStartIndex]) else validIds.drop(castStartIndex).take(50)
                val queue = castIds.map { id -> jellyfin.cachedItem(id) ?: Item(id = id, type = "Video", mediaType = "Video") }
                if (!cast.play(queue, resumeTicks ?: 0)) Timber.w("Cast play refused")
                return@launch
            }
            // Opt-in friends wall (the server ignores it when the user did not opt in).
            jellyfin.cachedItem(selectedId.toString())?.let {
                launch { social15.watched(it.id, it.seriesName ?: it.name) }
                org.jellyfin.mobile.nflix.widget.ResumeWidget.onTitleStarted(org.jellyfin.mobile.nflix.playback.PlaybackPrefs.appContext, it.seriesId ?: it.id, it.seriesName ?: it.name)
            }
            val local = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                val download = downloadDao.getDownloadByItemId(selectedId) ?: return@withContext false
                if (download.status != DownloadStatus.DOWNLOADED) return@withContext false
                storageManager.verify(DownloadFiles(download, downloadDao.getFiles(download.id)))
            }
            events.emit(
                ActivityEvent.LaunchNativePlayer(
                    PlayOptions(
                        ids = if (local) listOf(selectedId) else uuids,
                        mediaSourceId = selectedId.takeIf { local }?.toString(),
                        startIndex = if (local) 0 else startIndex,
                        startPosition = resumeTicks?.takeIf { it > 0 }?.ticks,
                        audioStreamIndex = null,
                        subtitleStreamIndex = null,
                        playFromDownloads = local,
                    ),
                ),
            )
        }
    }

    fun download(item: Item) {
        item.id.toUUIDOrNull()?.let { events.emit(ActivityEvent.DownloadItems(listOf(it))) }
    }

    suspend fun downloadComplete(item: Item) {
        val items = when (item.type) {
            "Series" -> jellyfin.items(parentId = item.id, includeTypes = "Episode", limit = 10_000).items
            "Season" -> item.seriesId?.let { jellyfin.episodes(it, item.id) }.orEmpty()
            "MusicAlbum" -> jellyfin.albumTracks(item.id)
            "MusicArtist" -> jellyfin.artistAlbums(item.id).flatMap { jellyfin.albumTracks(it.id) }
            "Playlist" -> jellyfin.playlistItems(item.id)
            else -> listOf(item)
        }
        downloadItems(items.map { it.id })
    }

    fun downloadItems(ids: Collection<String>) {
        ids.mapNotNull { it.toUUIDOrNull() }.distinct().takeIf { it.isNotEmpty() }
            ?.let { events.emit(ActivityEvent.DownloadItems(it)) }
    }

    fun openUrl(url: String) = events.emit(ActivityEvent.OpenUrl(url))
    fun openDownloads() = events.emit(ActivityEvent.OpenDownloads)
    fun openSettings() = events.emit(ActivityEvent.OpenSettings)
}

val LocalDeps = staticCompositionLocalOf<AppDeps> { error("No AppDeps") }
