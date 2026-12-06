package org.jellyfin.mobile.nflix.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.activity.compose.BackHandler
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import org.jellyfin.mobile.nflix.data.Item
import org.jellyfin.mobile.nflix.data.LibrarySort
import org.jellyfin.mobile.nflix.ui.ContentBottomPadding
import org.jellyfin.mobile.nflix.ui.LocalDeps
import org.jellyfin.mobile.nflix.ui.Load
import org.jellyfin.mobile.nflix.ui.LocalNavigator
import org.jellyfin.mobile.nflix.ui.NImage
import org.jellyfin.mobile.nflix.ui.Nflix
import org.jellyfin.mobile.nflix.ui.Route
import org.jellyfin.mobile.nflix.ui.rememberLoad
import org.jellyfin.mobile.nflix.ui.rememberReloader
import org.jellyfin.mobile.nflix.ui.SeasonLoading
import org.jellyfin.mobile.nflix.ui.value

@Composable
fun DecadesScreen() {
    val deps = LocalDeps.current
    val navigator = LocalNavigator.current
    var decade by rememberSaveable { mutableIntStateOf(-1) }
    var sort by rememberSaveable { mutableStateOf(LibrarySort.Rating) }
    val reloader = rememberReloader()
    val countsLoad = rememberLoad("decade-counts", reloader = reloader) { deps.jellyfin.decadeCounts() }
    val pageLoad = rememberLoad("decade-items", decade, sort, reloader = reloader) {
        if (decade < 0) null else deps.jellyfin.decadeItems(decade, sort)
    }
    val counts = countsLoad.value.orEmpty()
    val page = pageLoad.value?.items.orEmpty()
    BackHandler(enabled = decade >= 0) { decade = -1 }

    Box(Modifier.fillMaxSize().background(Nflix.Night)) {
        if (decade < 0) {
            LazyVerticalGrid(
                columns = GridCells.Fixed(2),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = WindowInsets.statusBars.asPaddingValues().calculateTopPadding() + 56.dp, bottom = ContentBottomPadding),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                item(span = { androidx.compose.foundation.lazy.grid.GridItemSpan(maxLineSpan) }) {
                    Text("Catalogue par décennie", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold, modifier = Modifier.padding(bottom = 6.dp))
                }
                items(decadeStarts, key = { it }) { start ->
                    Column(
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(Nflix.Surface)
                            .clickable { decade = start }.padding(18.dp),
                    ) {
                        Text(decadeLabel(start), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                        Text("${counts[start] ?: 0} titres", style = MaterialTheme.typography.bodyMedium, color = Nflix.Muted)
                    }
                }
            }
        } else {
            LazyVerticalGrid(
                columns = GridCells.Adaptive(140.dp),
                contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = WindowInsets.statusBars.asPaddingValues().calculateTopPadding() + 56.dp, bottom = ContentBottomPadding),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                item(span = { androidx.compose.foundation.lazy.grid.GridItemSpan(maxLineSpan) }) {
                    Column {
                        TextButton(onClick = { decade = -1 }) { Text("‹ Décennies") }
                        if ((pageLoad.value?.total ?: 0) > 500) Text("500 premiers titres", color = Nflix.Muted, style = MaterialTheme.typography.bodySmall)
                        Text(decadeLabel(decade), style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                        androidx.compose.foundation.layout.Row {
                            TextButton(onClick = { sort = LibrarySort.Rating }) { Text("Note", color = if (sort == LibrarySort.Rating) Nflix.Red else Nflix.Muted) }
                            TextButton(onClick = { sort = LibrarySort.Year }) { Text("Date", color = if (sort == LibrarySort.Year) Nflix.Red else Nflix.Muted) }
                        }
                    }
                }
                items(page, key = { it.id }) { item ->
                    DecadeTitle(item) { navigator.open(Route.Item(item.id)) }
                }
            }
        }
        if (decade >= 0) {
            IconButton(
                onClick = { decade = -1 },
                modifier = Modifier.align(Alignment.TopStart).padding(top = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()).padding(8.dp),
            ) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Décennies", tint = Nflix.Text) }
        } else BackButton()
        val activeLoad = if (decade < 0) countsLoad else pageLoad
        when (activeLoad) {
            Load.Loading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { SeasonLoading() }
            is Load.Failed -> Column(Modifier.align(Alignment.Center).padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Text("Catalogue indisponible · Réessayer", color = Nflix.Text)
                Button(onClick = { reloader.reload() }, colors = ButtonDefaults.buttonColors(containerColor = Nflix.Red)) { Text("Réessayer") }
            }
            is Load.Ready -> Unit
        }
    }
}

@Composable
private fun DecadeTitle(item: Item, onClick: () -> Unit) {
    val deps = LocalDeps.current
    Column(Modifier.clip(RoundedCornerShape(10.dp)).clickable(onClick = onClick).padding(4.dp)) {
        NImage(deps.jellyfin.primary(item, 400), Modifier.fillMaxWidth().aspectRatio(2f / 3f).clip(RoundedCornerShape(8.dp)))
        Text(item.name, style = MaterialTheme.typography.titleSmall, maxLines = 2, modifier = Modifier.padding(top = 5.dp))
        Text("${item.year ?: item.premiereDate?.take(4).orEmpty()} · ${item.communityRating?.let { "%.1f".format(it) } ?: "—"}", style = MaterialTheme.typography.bodySmall, color = Nflix.Muted)
    }
}

internal val decadeStarts = (1960..2020 step 10).toList()

internal fun decadeRange(startYear: Int): IntRange = startYear..(startYear + 9)

internal fun decadeLabel(startYear: Int): String =
    "Années ${if (startYear >= 2000) startYear else startYear % 100}"
