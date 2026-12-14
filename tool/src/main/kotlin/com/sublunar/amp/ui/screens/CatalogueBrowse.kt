package com.sublunar.amp.ui.screens

import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import com.sublunar.amp.ui.components.listPadding
import com.thelightphone.sdk.SimpleLightScreen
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

/** How a catalogue list is laid out: rows, or covers in a grid with their names under them. */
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
 * A catalogue list's More, as Amp's: View, then Sort by, each with its value,
 * each opening a picker whose choice closes both, back to the list in its new
 * order or layout. A row with nothing to choose isn't there.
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
    /** Genres to narrow the list to, where it offers them (a label's releases): [genre] the one chosen, null all. */
    private val genres: List<String> = emptyList(),
    private val genre: String? = null,
    private val onGenre: (String?) -> Unit = {},
) : AmpScreen<Unit>(sealed) {

    @Composable
    override fun Content() {
        val fallback = default ?: options.firstOrNull()
        val sort = fallback?.let { rememberCatalogueSort(sortKey, it) }
        val view = viewKey?.let { rememberCatalogueView(it) }
        ListScreen(onBack = { goBack() }, title = title, headingRows = true) {
            ScrollableList {
                if (viewKey != null && view != null) {
                    item(key = "view") {
                        TextRow(title = "View", value = if (view == CatalogueView.GRID) "Grid" else "List") {
                            change { CatalogueViewScreen(it, title, viewKey) }
                        }
                    }
                }
                if (sort != null && fallback != null) {
                    item(key = "sort") {
                        val option = options.firstOrNull { it.id == sort.id } ?: fallback
                        TextRow(
                            title = "Sort by",
                            value = option.label,
                            valueTrailing = { SortArrow(option, sort) },
                        ) {
                            change { CatalogueSortScreen(it, title, sortKey, options, anchor, fallback) }
                        }
                    }
                }
                if (genres.size >= 2) {
                    item(key = "genre") {
                        TextRow(title = "Genre", value = genre ?: "All") {
                            change { CatalogueGenreScreen(it, title, genres, genre, anchor, onGenre) }
                        }
                    }
                }
            }
        }
    }

    /** A picker, left with once it has been used — see MoreScreen.change. */
    private fun change(factory: (SealedLightActivity) -> SimpleLightScreen<Unit>) {
        navigateTo(factory, resultCallback = { goBack() })
    }
}

/** A list's genre, picked: All, or one, applies and closes, back through its More, the list from the top. */
class CatalogueGenreScreen(
    sealed: SealedLightActivity,
    private val pageTitle: String,
    private val genres: List<String>,
    private val current: String?,
    private val anchor: String?,
    private val onPick: (String?) -> Unit,
) : AmpScreen<Unit>(sealed) {

    @Composable
    override fun Content() {
        ListScreen(onBack = { goBack() }, title = "Genre", subtitle = pageTitle, headingRows = true) {
            ScrollableList {
                item(key = "all") { TextRow(title = "All", checked = current == null) { choose(null) } }
                items(genres, key = { it }) { genre -> TextRow(title = genre, checked = genre == current) { choose(genre) } }
            }
        }
    }

    private fun choose(genre: String?) {
        anchor?.let { ScrollAnchors.clear(it) }
        onPick(genre)
        goBack(Unit)
    }
}

/** List or Grid for a catalogue list: picking one keeps it and closes, back through its More. */
class CatalogueViewScreen(
    sealed: SealedLightActivity,
    private val pageTitle: String,
    private val viewKey: String,
) : AmpScreen<Unit>(sealed) {

    @Composable
    override fun Content() {
        val view = rememberCatalogueView(viewKey)
        ListScreen(onBack = { goBack() }, title = "View", subtitle = pageTitle, headingRows = true) {
            Column(modifier = Modifier.fillMaxSize().padding(listPadding())) {
                TextRow(title = "List", checked = view == CatalogueView.LIST) { choose(CatalogueView.LIST) }
                TextRow(title = "Grid", checked = view == CatalogueView.GRID) { choose(CatalogueView.GRID) }
            }
        }
    }

    private fun choose(view: CatalogueView) {
        CataloguePrefs.set(viewKey, view.name)
        goBack(Unit)
    }
}

/**
 * Sort by for a catalogue list, as a tab's: a new order applies and closes, the
 * one in effect again turns it round, and its arrow says which way it runs.
 */
class CatalogueSortScreen(
    sealed: SealedLightActivity,
    private val pageTitle: String,
    private val sortKey: String,
    private val options: List<CatalogueSortOption>,
    private val anchor: String?,
    private val default: CatalogueSortOption,
) : AmpScreen<Unit>(sealed) {

    @Composable
    override fun Content() {
        val sort = rememberCatalogueSort(sortKey, default)
        ListScreen(onBack = { goBack() }, title = "Sort by", subtitle = pageTitle, headingRows = true) {
            ScrollableList {
                items(options, key = { it.id }) { option ->
                    val selected = option.id == sort.id
                    TextRow(
                        title = option.label,
                        onClick = {
                            val reversed = selected && !sort.reversed
                            CataloguePrefs.set(sortKey, if (reversed) "${option.id}:reversed" else option.id)
                            anchor?.let { ScrollAnchors.clear(it) }
                            goBack(Unit)
                        },
                        trailing = { if (selected) SortArrow(option, sort) },
                    )
                }
            }
        }
    }
}

@Composable
private fun SortArrow(option: CatalogueSortOption, sort: CatalogueSort) {
    val descending = option.descendingByNature != sort.reversed
    AppIcon(if (descending) AppIcons.ArrowDownward else AppIcons.ArrowUpward, size = px(SORT_ARROW_PX))
}

/**
 * [items] [GRID_ACROSS] across as rows of a list, each [tile] its share of the
 * width less the gaps between them: the grid a list can scroll with whatever else it holds.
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

/** Two across: three left a name too little room. */
const val GRID_ACROSS = 2

/** Between one row of the grid and the next. */
private const val GRID_ROW_GAP_PX = 44
