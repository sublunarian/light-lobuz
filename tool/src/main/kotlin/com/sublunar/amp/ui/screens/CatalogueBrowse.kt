package com.sublunar.amp.ui.screens

import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import com.sublunar.amp.data.CataloguePrefs
import com.sublunar.amp.ui.components.AppIcon
import com.sublunar.amp.ui.components.AppIcons
import com.sublunar.amp.ui.components.ListScreen
import com.sublunar.amp.ui.components.ScrollAnchors
import com.sublunar.amp.ui.components.ScrollableList
import com.sublunar.amp.ui.components.TextRow
import com.sublunar.amp.ui.px
import com.thelightphone.sdk.SealedLightActivity

/** How a catalogue list is laid out: rows, or covers two across with their names under them. */
enum class CatalogueView { LIST, GRID }

/** One way a catalogue list can be ordered: [id] is what is kept. */
class CatalogueSortOption(val id: String, val label: String, val descendingByNature: Boolean)

/** An order chosen, and whether it runs against its nature (oldest first, least played first). */
data class CatalogueSort(val id: String, val reversed: Boolean)

/** The order kept under [key], or [default]'s, natural way round, when none is. */
@Composable
fun rememberCatalogueSort(key: String, default: CatalogueSortOption): CatalogueSort {
    val kept = CataloguePrefs.values.collectAsState().value[key]
    val id = kept?.substringBefore(':')?.takeIf { it.isNotEmpty() } ?: default.id
    return CatalogueSort(id, kept?.endsWith(":reversed") == true)
}

@Composable
fun rememberCatalogueView(key: String, default: CatalogueView = CatalogueView.LIST): CatalogueView =
    CataloguePrefs.values.collectAsState().value[key]?.let { kept -> CatalogueView.entries.firstOrNull { it.name == kept } } ?: default

/**
 * A catalogue list's More: its orders, the one in effect with its direction's
 * arrow, a tap on it turning it round; then List or Grid, where [viewKey] is
 * given. A choice closes the menu, back to the list in its new order.
 */
class CatalogueMoreScreen(
    sealed: SealedLightActivity,
    private val title: String,
    private val sortKey: String,
    private val options: List<CatalogueSortOption>,
    private val viewKey: String? = null,
    /** The list's place, forgotten with a new order: it opens at the top. */
    private val anchor: String? = null,
    /** The order in effect until one is chosen, where it isn't the first. */
    private val default: CatalogueSortOption? = null,
) : AmpScreen<Unit>(sealed) {

    @Composable
    override fun Content() {
        val sort = (default ?: options.firstOrNull())?.let { rememberCatalogueSort(sortKey, it) }
        val view = viewKey?.let { rememberCatalogueView(it) }
        ListScreen(onBack = { goBack() }, title = title, headingRows = true) {
            ScrollableList {
                if (sort != null) items(options, key = { it.id }) { option ->
                    val selected = option.id == sort.id
                    TextRow(
                        title = option.label,
                        onClick = {
                            val reversed = selected && !sort.reversed
                            CataloguePrefs.set(sortKey, if (reversed) "${option.id}:reversed" else option.id)
                            anchor?.let { ScrollAnchors.clear(it) }
                            goBack()
                        },
                        trailing = {
                            if (selected) {
                                val descending = option.descendingByNature != sort.reversed
                                AppIcon(if (descending) AppIcons.ArrowDownward else AppIcons.ArrowUpward, size = px(SORT_ARROW_PX))
                            }
                        },
                    )
                }
                if (viewKey != null && view != null) {
                    item(key = "view") {
                        TextRow(title = "View", value = if (view == CatalogueView.GRID) "Grid" else "List") {
                            CataloguePrefs.set(viewKey, if (view == CatalogueView.GRID) CatalogueView.LIST.name else CatalogueView.GRID.name)
                            goBack()
                        }
                    }
                }
            }
        }
    }
}

/**
 * [items] two across as rows of a list, each [tile] half the width less the
 * gap between them: the grid a list can scroll with whatever else it holds.
 */
fun <T> LazyListScope.catalogueGrid(
    items: List<T>,
    key: (T) -> Any,
    tile: @Composable (T, Dp) -> Unit,
) {
    val rows = items.chunked(GRID_ACROSS)
    items(rows, key = { row -> "grid-${key(row.first())}" }) { row ->
        Column {
            BoxWithConstraints(Modifier.fillMaxWidth()) {
                val gap = px(SHELF_GAP_PX)
                val cell = shelfCell(maxWidth, GRID_ACROSS.toFloat(), gap)
                Row {
                    row.forEachIndexed { i, item ->
                        if (i > 0) Spacer(Modifier.width(gap))
                        Column(Modifier.width(cell)) { tile(item, cell) }
                    }
                }
            }
            Spacer(Modifier.height(px(GRID_ROW_GAP_PX)))
        }
    }
}

/** Two across, as Qobuz's app lays out a list of releases. */
const val GRID_ACROSS = 2

/** Between one row of the grid and the next. */
private const val GRID_ROW_GAP_PX = 44
