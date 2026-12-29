package org.jellyfin.mobile.nflix.ui.screens

import org.jellyfin.mobile.nflix.ui.design.rememberSectionExpansion
import org.jellyfin.mobile.nflix.ui.design.posterGridSection
import org.jellyfin.mobile.nflix.ui.design.SectionExpansion
import org.jellyfin.mobile.nflix.ui.Route
import org.jellyfin.mobile.nflix.ui.LocalNavigator
import androidx.compose.ui.unit.Dp
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Person
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import org.jellyfin.mobile.nflix.data.OnlineFeedSection
import org.jellyfin.mobile.nflix.data.OnlineTrack
import org.jellyfin.mobile.nflix.ui.AppDeps
import org.jellyfin.mobile.nflix.ui.ContentBottomPadding
import org.jellyfin.mobile.nflix.ui.EmptyState
import org.jellyfin.mobile.nflix.ui.Load
import org.jellyfin.mobile.nflix.ui.LocalDeps
import org.jellyfin.mobile.nflix.ui.Skeleton
import org.jellyfin.mobile.nflix.ui.SkeletonRow
import org.jellyfin.mobile.nflix.ui.rememberLoad
import org.jellyfin.mobile.nflix.ui.value

/** Library states of every track of the feed, then live updates while some are being added. */
@Composable
internal fun TrackFeedStates(sections: List<OnlineFeedSection>?) {
    val deps = LocalDeps.current
    val tracks = remember(sections) {
        sections.orEmpty().flatMap { s -> s.tracks + s.mixes.flatMap { it.tracks } }.distinctBy { it.id }
    }
    LaunchedEffect(tracks) {
        if (tracks.isEmpty()) return@LaunchedEffect
        OnlineLibrary.seed(tracks)
        OnlineLibrary.refresh(deps, tracks.map { it.id })
    }
}

/**
 * Online suggestion blocks as LazyColumn items, shared by "Accueil" and "Pour toi": tap plays, long
 * press opens the track menu, the corner button adds the track to the server.
 */
internal fun LazyListScope.onlineFeedSections(
    sections: List<OnlineFeedSection>,
    deps: AppDeps,
    keyPrefix: String,
    expansion: SectionExpansion,
    onMenu: (OnlineTrack) -> Unit,
) {
    sections.forEach { section ->
        val key = "$keyPrefix-${section.key}"
        when (section.type) {
            "mixes" -> posterGridSection(key, section.title, section.mixes, { it.id }, expansion, visible = 3) { mix, _ ->
                SquareTile(mix.title, mix.subtitle, mix.cover.ifBlank { null }, { deps.playOnline(mix.tracks.withLibrary(), 0) }, placeholder = Icons.Rounded.Person) { PlayBadge() }
            }
            "albums" -> posterGridSection(key, section.title, section.albums, { it.id }, expansion) { album, _ ->
                OnlineAlbumCard(album, width = Dp.Unspecified)
            }
            "artists" -> posterGridSection(key, section.title, section.artists, { it.id }, expansion, visible = 3) { artist, _ ->
                val navigator = LocalNavigator.current
                SquareTile(artist.name, null, artist.picture.ifBlank { null }, { navigator.open(Route.OnlineArtist(artist.id, artist.name)) }, round = true, placeholder = Icons.Rounded.Person)
            }
            else -> posterGridSection(key, section.title, section.tracks, { it.id }, expansion) { track, _ ->
                SquareTile(
                    track.title, track.artist, track.cover.ifBlank { null },
                    { deps.playOnline(section.tracks.withLibrary(), section.tracks.indexOfFirst { it.id == track.id }) }, onLongClick = { onMenu(track) },
                ) {
                    OnlineAddButton(track, Modifier.align(Alignment.TopEnd).padding(4.dp).clip(CircleShape).background(Color.Black.copy(alpha = 0.55f)))
                }
            }
        }
    }
}

/** "Pour toi" tab: every online suggestion. */
@Composable
fun OnlineForYouScreen() {
    val deps = LocalDeps.current
    val load = rememberLoad("music-online-feed", initial = deps.online.cachedFeed()) { force -> deps.online.feed(refresh = force) }
    val sections = load.value
    val expansion = rememberSectionExpansion()
    var menu by remember { mutableStateOf<OnlineTrack?>(null) }
    TrackFeedStates(sections)
    Box(Modifier.fillMaxSize()) {
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = ContentBottomPadding)) {
            when {
                sections == null && load is Load.Failed -> item(key = "error") { EmptyState(Icons.Rounded.MusicNote, "Suggestions indisponibles", "Réessayez dans un instant.") }
                sections == null -> {
                    item(key = "sk-title") { Skeleton(Modifier.padding(16.dp).width(160.dp).height(22.dp)) }
                    items(3, key = { "sk$it" }) { SkeletonRow(3, 110.dp, 1f) }
                }
                sections.isEmpty() -> item(key = "empty") { EmptyState(Icons.Rounded.MusicNote, "Rien pour l'instant", "Écoutez quelques titres pour remplir vos suggestions.") }
                else -> onlineFeedSections(sections, deps, "fy", expansion) { menu = it }
            }
        }
        OnlineTrackMenu(menu) { menu = null }
    }
}
