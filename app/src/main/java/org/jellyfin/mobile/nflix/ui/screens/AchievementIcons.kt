package org.jellyfin.mobile.nflix.ui.screens

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.MenuBook
import androidx.compose.material.icons.rounded.AcUnit
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Bedtime
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.CardMembership
import androidx.compose.material.icons.rounded.Celebration
import androidx.compose.material.icons.rounded.Diamond
import androidx.compose.material.icons.rounded.EmojiEvents
import androidx.compose.material.icons.rounded.Explore
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.Groups
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.LiveTv
import androidx.compose.material.icons.rounded.LocalFireDepartment
import androidx.compose.material.icons.rounded.LocalMovies
import androidx.compose.material.icons.rounded.LocalPizza
import androidx.compose.material.icons.rounded.Loyalty
import androidx.compose.material.icons.rounded.MilitaryTech
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.Park
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Pets
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.RocketLaunch
import androidx.compose.material.icons.rounded.School
import androidx.compose.material.icons.rounded.SportsEsports
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material.icons.rounded.Tv
import androidx.compose.material.icons.rounded.Verified
import androidx.compose.material.icons.rounded.WbSunny
import androidx.compose.material.icons.rounded.Weekend
import androidx.compose.material.icons.rounded.WorkspacePremium
import androidx.compose.ui.graphics.vector.ImageVector

/**
 * Icons a badge can use (plugin material names), in the order the badge editor shows them.
 * Unknown names fall back to the trophy.
 */
internal val BadgeIcons: List<Pair<String, ImageVector>> = listOf(
    "emoji_events" to Icons.Rounded.EmojiEvents,
    "military_tech" to Icons.Rounded.MilitaryTech,
    "workspace_premium" to Icons.Rounded.WorkspacePremium,
    "verified" to Icons.Rounded.Verified,
    "star" to Icons.Rounded.Star,
    "auto_awesome" to Icons.Rounded.AutoAwesome,
    "diamond" to Icons.Rounded.Diamond,
    "card_membership" to Icons.Rounded.CardMembership,
    "loyalty" to Icons.Rounded.Loyalty,
    "movie" to Icons.Rounded.Movie,
    "local_movies" to Icons.Rounded.LocalMovies,
    "live_tv" to Icons.Rounded.LiveTv,
    "tv" to Icons.Rounded.Tv,
    "music_note" to Icons.Rounded.MusicNote,
    "headphones" to Icons.Rounded.Headphones,
    "menu_book" to Icons.AutoMirrored.Rounded.MenuBook,
    "sports_esports" to Icons.Rounded.SportsEsports,
    "local_fire_department" to Icons.Rounded.LocalFireDepartment,
    "bolt" to Icons.Rounded.Bolt,
    "rocket_launch" to Icons.Rounded.RocketLaunch,
    "timer" to Icons.Rounded.Timer,
    "calendar_month" to Icons.Rounded.CalendarMonth,
    "bedtime" to Icons.Rounded.Bedtime,
    "wb_sunny" to Icons.Rounded.WbSunny,
    "weekend" to Icons.Rounded.Weekend,
    "celebration" to Icons.Rounded.Celebration,
    "ac_unit" to Icons.Rounded.AcUnit,
    "favorite" to Icons.Rounded.Favorite,
    "explore" to Icons.Rounded.Explore,
    "public" to Icons.Rounded.Public,
    "palette" to Icons.Rounded.Palette,
    "park" to Icons.Rounded.Park,
    "pets" to Icons.Rounded.Pets,
    "local_pizza" to Icons.Rounded.LocalPizza,
    "school" to Icons.Rounded.School,
    "person" to Icons.Rounded.Person,
    "groups" to Icons.Rounded.Groups,
)

private val BadgeIconAliases: Map<String, ImageVector> = BadgeIcons.toMap() + mapOf(
    "theaters" to Icons.Rounded.Movie,
    "auto_stories" to Icons.AutoMirrored.Rounded.MenuBook,
    "visibility" to Icons.Rounded.Tv,
    "group" to Icons.Rounded.Groups,
    "nightlight" to Icons.Rounded.Bedtime,
    "dark_mode" to Icons.Rounded.Bedtime,
    "stars" to Icons.Rounded.AutoAwesome,
    "whatshot" to Icons.Rounded.LocalFireDepartment,
    "event" to Icons.Rounded.CalendarMonth,
    "schedule" to Icons.Rounded.Timer,
    "language" to Icons.Rounded.Public,
)

internal fun badgeIconFor(value: String?): ImageVector = value?.let { BadgeIconAliases[it] } ?: Icons.Rounded.EmojiEvents
