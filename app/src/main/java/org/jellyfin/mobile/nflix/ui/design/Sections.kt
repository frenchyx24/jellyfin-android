package org.jellyfin.mobile.nflix.ui.design

import androidx.compose.ui.unit.Dp
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

/** Which sections are expanded ("Tout voir"); survives navigation. */
@Stable
class SectionExpansion(initial: Set<String> = emptySet()) {
    var expanded by mutableStateOf(initial)
        private set

    operator fun contains(key: String): Boolean = key in expanded

    fun toggle(key: String) {
        expanded = if (key in expanded) expanded - key else expanded + key
    }
}

@Composable
fun rememberSectionExpansion(): SectionExpansion = rememberSaveable(
    saver = Saver<SectionExpansion, ArrayList<String>>(save = { ArrayList(it.expanded) }, restore = { SectionExpansion(it.toSet()) }),
) { SectionExpansion() }

/** Items on screen: the first [visible] until the section is expanded. */
fun <T> shownItems(items: List<T>, visible: Int, expanded: Boolean): List<T> = if (expanded) items else items.take(visible)

/** Width of a poster in a row: a bit more than three are visible, the next one peeks. */
@Composable
fun posterWidth(): Dp = (LocalConfiguration.current.screenWidthDp.dp - Ds.Gutter - Ds.RowGap * 3) / 3.3f

/** Width of a wide (16:9 or list-like) card in a row. */
@Composable
fun wideCardWidth(): Dp = LocalConfiguration.current.screenWidthDp.dp * 0.66f

/** Section header + one row scrolling sideways; "Tout voir" opens the full page when there is one. */
fun <T> LazyListScope.posterRowSection(
    key: String,
    title: String,
    items: List<T>,
    itemKey: (T) -> String,
    onOpenAll: (() -> Unit)? = null,
    width: @Composable () -> Dp = { posterWidth() },
    cell: @Composable (item: T, index: Int) -> Unit,
) {
    if (items.isEmpty()) return
    val unique = items.distinctBy(itemKey)
    item(key = "header-$key", contentType = "header") {
        SectionTitle(title, action = onOpenAll?.let { "Tout voir" }, onAction = onOpenAll)
    }
    item(key = "row-$key", contentType = "row") {
        val cellWidth = width()
        LazyRow(
            contentPadding = PaddingValues(horizontal = Ds.Gutter),
            horizontalArrangement = Arrangement.spacedBy(Ds.RowGap),
            verticalAlignment = Alignment.Top,
        ) {
            itemsIndexed(unique, key = { _, value -> itemKey(value) }) { index, value -> Box(Modifier.width(cellWidth)) { cell(value, index) } }
        }
    }
}

/** A row of wide cards (upcoming, next badges, books in progress). */
fun <T> LazyListScope.cardRowSection(
    key: String,
    title: String,
    items: List<T>,
    itemKey: (T) -> String,
    onOpenAll: (() -> Unit)? = null,
    card: @Composable (item: T, index: Int) -> Unit,
) = posterRowSection(key, title, items, itemKey, onOpenAll, { wideCardWidth() }, card)

/**
 * Section header + rows of [columns] tiles (genres). [visible] items until "Tout voir", which expands.
 * One lazy item per line.
 */
fun <T> LazyListScope.posterGridSection(
    key: String,
    title: String,
    items: List<T>,
    itemKey: (T) -> String,
    expansion: SectionExpansion,
    columns: Int = 2,
    visible: Int = 6,
    cell: @Composable (item: T, index: Int) -> Unit,
) {
    if (items.isEmpty()) return
    val unique = items.distinctBy(itemKey)
    val open = key in expansion
    item(key = "header-$key", contentType = "header") {
        val expandable = unique.size > visible
        SectionTitle(
            title,
            action = if (expandable) (if (open) "Réduire" else "Tout voir") else null,
            onAction = if (expandable) { { expansion.toggle(key) } } else null,
        )
    }
    shownItems(unique, visible, open).chunked(columns).forEachIndexed { line, chunk ->
        item(key = "grid-$key-${itemKey(chunk.first())}", contentType = "grid-$columns") {
            Row(Modifier.fillMaxWidth().padding(horizontal = Ds.Gutter, vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(Ds.GridGap), verticalAlignment = Alignment.Top) {
                chunk.forEachIndexed { index, value -> Box(Modifier.weight(1f)) { cell(value, line * columns + index) } }
                repeat(columns - chunk.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}
