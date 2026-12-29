package org.jellyfin.mobile.nflix.ui.design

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

/**
 * Section header + rows of [columns] cells. [visible] items until "Tout voir"; once expanded, [onOpenAll]
 * (the full catalogue page) is offered under the grid. One lazy item per line.
 */
fun <T> LazyListScope.posterGridSection(
    key: String,
    title: String,
    items: List<T>,
    itemKey: (T) -> String,
    expansion: SectionExpansion,
    onOpenAll: (() -> Unit)? = null,
    columns: Int = 3,
    visible: Int = 6,
    cell: @Composable (item: T, index: Int) -> Unit,
) {
    if (items.isEmpty()) return
    val unique = items.distinctBy(itemKey)
    val open = key in expansion
    header(key, title, unique.size > visible, open, expansion, onOpenAll, visible)
    shownItems(unique, visible, open).chunked(columns).forEachIndexed { line, chunk ->
        item(key = "grid-$key-${itemKey(chunk.first())}", contentType = "grid-$columns") {
            Row(Modifier.fillMaxWidth().padding(horizontal = Ds.Gutter, vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(Ds.GridGap), verticalAlignment = Alignment.Top) {
                chunk.forEachIndexed { index, value -> Box(Modifier.weight(1f)) { cell(value, line * columns + index) } }
                repeat(columns - chunk.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
    footer(key, open, onOpenAll)
}

/** Section header + full-width cards, [visible] until "Tout voir". */
fun <T> LazyListScope.cardListSection(
    key: String,
    title: String,
    items: List<T>,
    itemKey: (T) -> String,
    expansion: SectionExpansion,
    onOpenAll: (() -> Unit)? = null,
    visible: Int = 3,
    card: @Composable (item: T, index: Int) -> Unit,
) {
    if (items.isEmpty()) return
    val unique = items.distinctBy(itemKey)
    val open = key in expansion
    header(key, title, unique.size > visible, open, expansion, onOpenAll, visible)
    shownItems(unique, visible, open).forEachIndexed { index, value ->
        item(key = "card-$key-${itemKey(value)}", contentType = "card-$key") {
            Box(Modifier.fillMaxWidth().padding(horizontal = Ds.Gutter, vertical = 6.dp)) { card(value, index) }
        }
    }
    footer(key, open, onOpenAll)
}

/**
 * "Tout voir" expands; with nothing to expand it opens the full page directly, so a page reachable
 * before is still reachable.
 */
private fun LazyListScope.header(
    key: String,
    title: String,
    expandable: Boolean,
    open: Boolean,
    expansion: SectionExpansion,
    onOpenAll: (() -> Unit)?,
    visible: Int,
) {
    item(key = "header-$key", contentType = "header") {
        SectionTitle(
            title,
            action = when {
                expandable -> if (open) "Réduire" else "Tout voir"
                onOpenAll != null -> "Tout voir"
                else -> null
            },
            onAction = when {
                expandable -> { { expansion.toggle(key) } }
                else -> onOpenAll
            },
        )
    }
}

private fun LazyListScope.footer(key: String, open: Boolean, onOpenAll: (() -> Unit)?) {
    if (!open || onOpenAll == null) return
    item(key = "footer-$key", contentType = "footer") {
        PillButton("Tout parcourir", onOpenAll, Modifier.fillMaxWidth().padding(horizontal = Ds.Gutter, vertical = 6.dp), style = PillStyle.Tonal)
    }
}
