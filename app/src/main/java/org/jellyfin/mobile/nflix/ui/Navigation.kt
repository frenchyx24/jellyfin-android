package org.jellyfin.mobile.nflix.ui

import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import org.jellyfin.mobile.nflix.data.HorusType

/** Destinations of the native Nflix app. */
sealed class Route(val key: String) {
    /**
     * A destination of the bottom bar or a top section. A [section] replaces the whole history when
     * opened from a page; the others stack on top like any page (and still go back where they came from).
     */
    sealed class Tab(key: String, val section: Boolean = true) : Route(key)
    data object Home : Tab("home")
    data object Library : Tab("library")
    data object Music : Tab("music")
    data object Books : Tab("books")
    data object Horus : Tab("horus")

    /** [origin] is the shared element key of the card that opened the page (poster morph). */
    data class Item(val id: String, val origin: String? = null) : Route("item/$id")
    data class Person(val id: String, val name: String) : Route("person/$id")
    data class Album(val id: String) : Route("album/$id")
    data class Artist(val id: String) : Route("artist/$id")
    data class Playlist(val id: String) : Route("playlist/$id")
    data class Reader(val id: String) : Route("reader/$id")
    data class HorusDetail(val type: HorusType, val id: String) : Route("horus/${type.api}/$id")
    data class Browse(val viewId: String, val title: String, val types: String?, val genre: String? = null, val studioId: String? = null) : Route("browse/$viewId/$genre/$studioId")
    data object Search : Tab("search", section = false)
    data object NowPlaying : Route("nowplaying")
    data object Notices : Route("notices")
    data class NoticeDetail(val id: String) : Route("notices/$id")
    data object Support : Route("support")
    data object Profile : Tab("profile", section = false)
    data object Badges : Route("badges")
    data class Audiobook(val id: String) : Route("audiobook/$id")
    data object LikedSongs : Route("liked-songs")
    data class Distributor(val id: String) : Route("distributor/$id")
    data object Admin : Route("admin")
    data object AdminDistributors : Route("admin/distributors")
    data class AdminDistributorEdit(val id: String?) : Route("admin/distributor/${id ?: "new"}")
    data object AdminRequests : Route("admin/requests")
    data object AdminActivity : Route("admin/activity")
    data object AdminButler : Route("admin/butler")
    data object SyncAccounts : Route("sync-accounts")
    data object Settings : Route("settings")
    data class SettingsCategory(val id: String) : Route("settings/$id")
    data object MiraAccount : Route("mira-account")
    data object Subscription : Route("subscription")
    data object Family : Route("family")
    data object Wrapped : Route("wrapped")
    data class FamilyChat(val id: String, val title: String, val peer: String? = null) : Route("family-chat/$id")
    data object SeasonalSettings : Route("seasonal-settings")
    /** Annual preview of the themes of the coming 12 months. */
    data object SeasonalCalendar : Route("seasonal-calendar")
    /** YouTube Music artist page (search by artist name). */
    data class YtArtist(val name: String) : Route("ytartist/${java.net.URLEncoder.encode(name, "UTF-8")}")
    /** YouTube Music album page (MPREb browse id). */
    data class YtAlbum(val browseId: String, val title: String) : Route("ytalbum/$browseId/${java.net.URLEncoder.encode(title, "UTF-8")}")
    /** Online catalogue artist (id when known, otherwise looked up by name). */
    data class OnlineArtist(val id: String?, val name: String) : Route("online-artist/${id ?: java.net.URLEncoder.encode(name, "UTF-8")}")
    data class OnlineAlbum(val id: String) : Route("online-album/$id")
    data class Saga(val name: String, val audio: Boolean) : Route("saga/$audio/$name")
    data object HorusRequests : Route("horus-requests")
    data object Releases : Tab("releases", section = false)
    data object AlertSettings : Route("alert-settings")
    data class AchievementHub(val tab: String = "Quests") : Route("achievement-hub/$tab")
    /** "Mes stats": activity heatmap, records, recap, goals, categories, suggestions, comparisons. */
    data object AchievementStats : Route("achievement-stats")
    data object AchievementAdmin : Route("achievement-admin")
    data object Roadmap : Route("roadmap")
    data class AchievementCompare(val userId: String) : Route("achievement-compare/$userId")
    data object SeasonPass : Route("season-pass")

    val isTab: Boolean get() = this is Tab
}

/** Entries of the bottom bar, in order. */
val barTabs: List<Route.Tab> get() = listOf(Route.Home, Route.Search, Route.Releases, Route.Music, Route.Profile)

@Stable
class Navigator {
    val stack = mutableStateListOf<Route>(Route.Home)
    var forward: Boolean = true
        private set

    val current: Route get() = stack.last()
    val currentTab: Route.Tab get() = stack.firstOrNull() as? Route.Tab ?: Route.Home

    /** Bottom bar entry to light: the closest one in the history. Videos, books and Horus belong to Accueil. */
    val barTab: Route.Tab
        get() = stack.asReversed().firstNotNullOfOrNull { route -> barTabs.firstOrNull { it == route } } ?: Route.Home

    fun open(route: Route) {
        if (route == current) return
        forward = true
        if (route is Route.Tab && route.section) {
            stack.clear()
            stack.add(route)
        } else {
            stack.add(route)
        }
    }

    fun selectTab(tab: Route.Tab) {
        forward = true
        if (stack.size == 1 && stack.first() == tab) return
        stack.clear()
        stack.add(tab)
    }

    /**
     * Goes up to a parent page (breadcrumb), with the "back" animation. Back to it when it is in the
     * history; otherwise the pages below it ([descendants], e.g. the season and episode) leave the
     * history first, so Back from the parent never returns down to them.
     */
    fun up(route: Route, descendants: Set<String> = emptySet()) {
        if (route.key == current.key) return
        forward = false
        val index = stack.indexOfLast { it.key == route.key }
        if (index >= 0) {
            while (stack.lastIndex > index) stack.removeAt(stack.lastIndex)
            return
        }
        val drop = descendants + current.key
        while (stack.size > 1 && stack.last().key in drop) stack.removeAt(stack.lastIndex)
        stack.add(route)
    }

    /** Sideways move (another season or episode of the same show): no history entry piles up. */
    fun replace(route: Route) {
        if (route.key == current.key) return
        forward = true
        if (stack.size > 1 && !current.isTab) stack[stack.lastIndex] = route else stack.add(route)
    }

    fun back(): Boolean {
        if (stack.size <= 1) {
            if (current != Route.Home) {
                forward = false
                stack.clear()
                stack.add(Route.Home)
                return true
            }
            return false
        }
        forward = false
        stack.removeAt(stack.lastIndex)
        return true
    }
}

val LocalNavigator = staticCompositionLocalOf<Navigator> { error("No navigator") }

@OptIn(ExperimentalSharedTransitionApi::class)
val LocalSharedScope = staticCompositionLocalOf<SharedTransitionScope?> { null }
val LocalScreenScope = staticCompositionLocalOf<AnimatedVisibilityScope?> { null }

/** Poster morph between lists and detail pages. */
@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
fun Modifier.sharedPoster(key: String?): Modifier {
    val shared = LocalSharedScope.current ?: return this
    val screen = LocalScreenScope.current ?: return this
    if (key == null) return this
    return with(shared) {
        this@sharedPoster.sharedElement(rememberSharedContentState("poster-$key"), animatedVisibilityScope = screen)
    }
}
