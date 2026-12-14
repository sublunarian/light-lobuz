package com.sublunar.amp.ui.screens

import com.sublunar.amp.data.CatalogueFilter
import com.thelightphone.sdk.ui.LightBarButton
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.Dp
import com.sublunar.amp.App
import com.sublunar.amp.data.Catalogue
import com.sublunar.amp.data.CatalogueHit
import com.sublunar.amp.data.CatalogueHome
import com.sublunar.amp.data.CataloguePrefs
import com.sublunar.amp.data.CatalogueServer
import com.sublunar.amp.data.Playlist
import com.sublunar.amp.data.Track
import com.sublunar.amp.log.Log
import com.sublunar.amp.log.logName
import com.sublunar.amp.ui.LightType
import com.sublunar.amp.ui.components.AppIcons
import com.sublunar.amp.ui.components.AppText
import com.sublunar.amp.ui.components.AutoScroll
import com.sublunar.amp.ui.components.CenteredNote
import com.sublunar.amp.ui.components.DragHandle
import com.sublunar.amp.ui.components.EmptyState
import com.sublunar.amp.ui.components.HeaderAction
import com.sublunar.amp.ui.components.LIST_EDGE_PX
import com.sublunar.amp.ui.components.ListScreen
import com.sublunar.amp.ui.components.SCROLLBAR_LANE_PX
import com.sublunar.amp.ui.components.SEVEN_ROW_PX
import com.sublunar.amp.ui.components.ScrollableList
import com.sublunar.amp.ui.components.TextRole
import com.sublunar.amp.ui.components.TextRow
import com.sublunar.amp.ui.components.appClickable
import com.sublunar.amp.ui.components.dragReorderContainer
import com.sublunar.amp.ui.components.gapShift
import com.sublunar.amp.ui.components.listPadding
import com.sublunar.amp.ui.components.rememberDragReorderState
import com.sublunar.amp.ui.components.rememberListAnchor
import com.sublunar.amp.ui.px
import com.sublunar.amp.ui.pxSp
import com.thelightphone.sdk.SealedLightActivity
import com.thelightphone.sdk.SimpleLightScreen
import com.thelightphone.sdk.ui.LightIcons
import com.thelightphone.sdk.ui.LightThemeTokens
import com.thelightphone.sdk.ui.LocalLightColors
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.withContext

/**
 * The library home's filters, in their first order: the kinds of thing, then
 * what narrows them. Stored by name: never rename one.
 */
enum class HomeChip(val title: String, val isKind: Boolean) {
    PLAYLISTS("Playlists", true),
    RELEASES("Releases", true),
    TRACKS("Tracks", true),
    ARTISTS("Artists", true),
    LABELS("Labels", true),
    DOWNLOADED("Downloaded", false),
    PURCHASED("Purchased", false),
    FOLLOWED("Followed", false),
}

private val KINDS = HomeChip.entries.filterTo(mutableSetOf()) { it.isKind }

/** The switch in Settings > Library: the home as one list, a catalogue's alone. */
private const val HOME_TEST = "home.test"
private const val HOME_CHIPS = "home.chips"
private const val HOME_PICKED = "home.picked"

/** Whether the library home is the one list (the test layout): a catalogue's, switched on in Settings. */
@Composable
fun catalogueHomeShown(): Boolean {
    val source by App.source.collectAsState()
    return source.supportsCatalogue && CataloguePrefs.values.collectAsState().value[HOME_TEST] == "on"
}

/** Its switch, for Settings > Library. */
@Composable
fun CatalogueHomeToggle() {
    val on = CataloguePrefs.values.collectAsState().value[HOME_TEST] == "on"
    ToggleRow("Library Home Test", on, subtitle = "One list, with filters") {
        CataloguePrefs.set(HOME_TEST, if (on) "off" else "on")
    }
}

/** What the home shows, and whether a search is the library's and what it looks through: see [CatalogueHomeResults]. */
internal object CatalogueHomeState {
    /** Set by a library page's search or the footer's switch; cleared by the footer's search: Qobuz's again. */
    val searching = MutableStateFlow(false)

    /** The whole library, marked for the chips, for its search; and the chips picked there (none: all of it). */
    val searchData = MutableStateFlow<HomeData?>(null)
    val searchPicked = MutableStateFlow<Set<HomeChip>>(emptySet())

    /** The last read, so the home opens at once on what it showed. */
    @Volatile var home: CatalogueHome? = null
}

/** One thing on the home's list, with what the filters and sorts ask of it. */
internal class HomeEntry(
    val hit: CatalogueHit,
    val chip: HomeChip,
    val title: String,
    val subtitle: String,
    val added: Long,
    val played: Long,
    val downloaded: Boolean,
    val followed: Boolean,
)

/** What the library holds, and what was bought: Purchased chooses which a filter reads. */
internal class HomeData(val owned: List<HomeEntry>, val bought: List<HomeEntry>) {

    /**
     * The kinds picked (all of them, none picked) from the library, or from
     * what was bought; then only those downloaded, or followed, as picked.
     */
    fun matching(picked: Set<HomeChip>): List<HomeEntry> {
        val kinds = picked.filterTo(mutableSetOf()) { it.isKind }.ifEmpty { KINDS }
        val pool = if (HomeChip.PURCHASED in picked) bought else owned
        val downloaded = HomeChip.DOWNLOADED in picked
        val followed = HomeChip.FOLLOWED in picked
        return pool.filter { it.chip in kinds && (!downloaded || it.downloaded) && (!followed || it.followed) }
    }
}

private class HomeResult(val list: List<HomeEntry>, val dimmed: Set<HomeChip>)

/**
 * The library and what was bought as rows, each marked with what the filters
 * read: downloaded (anything of it on the phone), followed (a playlist not the
 * account's own, an artist or label followed).
 */
private fun homeData(
    home: CatalogueHome,
    downloaded: Set<String>,
    roomTracks: List<Track>,
    roomPlaylists: List<Playlist>,
    playlistPlays: Map<String, Long>,
): HomeData {
    val library = home.library
    val onPhone = roomTracks.filter { it.id in downloaded }
    val albumsOnPhone = onPhone.mapNotNullTo(HashSet()) { it.albumId }
    val namesOnPhone = onPhone.flatMapTo(HashSet()) { listOf(it.artist.lowercase(), it.albumArtist.lowercase()) }
    val keysOnPhone = downloaded.map { "tr-$it" } + albumsOnPhone.map { "al-$it" }
    val artistsOnPhone = keysOnPhone.flatMapTo(HashSet()) { library.artistsOf[it].orEmpty() }
    val labelsOnPhone = keysOnPhone.mapNotNullTo(HashSet()) { library.labelOf[it] }
    val following = library.following.mapTo(HashSet()) { it.key }
    val playlistTracks = roomPlaylists.associate { it.id to it.trackIds }

    fun release(album: com.sublunar.amp.data.Album, added: Long, played: Long) = HomeEntry(
        CatalogueHit.OfRelease(album), HomeChip.RELEASES, album.title, album.artist, added, played,
        downloaded = album.id in albumsOnPhone, followed = false,
    )
    fun track(track: Track, added: Long, played: Long) = HomeEntry(
        CatalogueHit.OfTrack(track), HomeChip.TRACKS, track.title, track.artist, added, played,
        downloaded = track.id in downloaded, followed = false,
    )
    fun artist(artist: com.sublunar.amp.data.CatalogueArtist, added: Long) = HomeEntry(
        CatalogueHit.OfArtist(artist), HomeChip.ARTISTS, artist.name, "Artist", added, library.playedAt["ar-${artist.id}"] ?: 0,
        downloaded = artist.id in artistsOnPhone || artist.name.lowercase() in namesOnPhone,
        followed = "ar-${artist.id}" in following,
    )
    fun label(label: com.sublunar.amp.data.CatalogueLabel, added: Long) = HomeEntry(
        CatalogueHit.OfLabel(label), HomeChip.LABELS, label.name, "Label", added, library.playedAt["lb-${label.id}"] ?: 0,
        downloaded = label.id in labelsOnPhone, followed = "lb-${label.id}" in following,
    )

    val owned = buildList {
        home.playlists.forEach { list ->
            add(
                HomeEntry(
                    CatalogueHit.OfPlaylist(list, owner = ""), HomeChip.PLAYLISTS, list.name, "Playlist",
                    added = home.playlistAddedAt["pl-${list.id}"] ?: 0,
                    played = playlistPlays[list.id] ?: 0,
                    downloaded = playlistTracks[list.id].orEmpty().any { it in downloaded },
                    followed = list.readOnly,
                ),
            )
        }
        library.releases.forEach { add(release(it, library.addedAt["al-${it.id}"] ?: 0, library.playedAt["al-${it.id}"] ?: 0)) }
        library.tracks.forEach { add(track(it, library.addedAt["tr-${it.id}"] ?: 0, library.playedAt["tr-${it.id}"] ?: 0)) }
        library.artists.forEach { add(artist(it, library.addedAt["ar-${it.id}"] ?: 0)) }
        library.labels.forEach { add(label(it, library.addedAt["lb-${it.id}"] ?: 0)) }
    }
    val bought = buildList {
        home.boughtReleases.forEach { add(release(it, home.boughtAt["al-${it.id}"] ?: 0, library.playedAt["al-${it.id}"] ?: 0)) }
        home.boughtTracks.forEach { add(track(it, home.boughtAt["tr-${it.id}"] ?: 0, library.playedAt["tr-${it.id}"] ?: 0)) }
        home.boughtArtists.forEach { add(artist(it, home.boughtAt["ar-${it.id}"] ?: 0)) }
        home.boughtLabels.forEach { add(label(it, home.boughtAt["lb-${it.id}"] ?: 0)) }
    }
    return HomeData(owned.distinctBy { it.hit.key }, bought.distinctBy { it.hit.key })
}

private val RECENTLY_ADDED = CatalogueSortOption("added", "Recently Added", descendingByNature = true)
private val RECENTLY_PLAYED = CatalogueSortOption("played", "Recently Played", descendingByNature = true)
private val ALPHABETICAL = CatalogueSortOption("name", "Alphabetical", descendingByNature = false)
private val HOME_SORTS = listOf(RECENTLY_ADDED, RECENTLY_PLAYED, ALPHABETICAL)

private fun CatalogueSort.comparator(): Comparator<HomeEntry> {
    val byName = compareBy<HomeEntry> { it.title.lowercase() }
    val natural = when (id) {
        RECENTLY_PLAYED.id -> compareByDescending<HomeEntry> { it.played }.thenByDescending { it.added }.then(byName)
        ALPHABETICAL.id -> byName
        else -> compareByDescending<HomeEntry> { it.added }.then(byName)
    }
    return if (reversed) natural.reversed() else natural
}

/** The chips in their order, each shown or not, as `PLAYLISTS,-PURCHASED,…`: one the text doesn't name joins at the end, shown. */
private fun chipLayout(raw: String?): Pair<List<HomeChip>, Set<HomeChip>> {
    val order = mutableListOf<HomeChip>()
    val shown = mutableSetOf<HomeChip>()
    raw.orEmpty().split(',').forEach { part ->
        val name = part.trim()
        val chip = HomeChip.entries.firstOrNull { it.name == name.removePrefix("-") } ?: return@forEach
        if (chip in order) return@forEach
        order += chip
        if (!name.startsWith("-")) shown += chip
    }
    HomeChip.entries.filter { it !in order }.forEach {
        order += it
        shown += it
    }
    return order.shownFirst(shown) to shown
}

private fun List<HomeChip>.shownFirst(shown: Set<HomeChip>) = filter { it in shown } + filter { it !in shown }

private fun encodeChips(order: List<HomeChip>, shown: Set<HomeChip>) =
    order.joinToString(",") { if (it in shown) it.name else "-${it.name}" }

/** The chips picked, of those shown. */
private fun pickedOf(prefs: Map<String, String>): Set<HomeChip> {
    val shown = chipLayout(prefs[HOME_CHIPS]).second
    return prefs[HOME_PICKED].orEmpty().split(',').mapNotNullTo(mutableSetOf()) { name ->
        HomeChip.entries.firstOrNull { it.name == name }?.takeIf { it in shown }
    }
}

/** Each set of chips picked keeps its own sort and view. */
private fun comboKey(picked: Set<HomeChip>) =
    if (picked.isEmpty()) "all" else picked.sortedBy { it.ordinal }.joinToString("+") { it.name.lowercase() }

/** The home header's corner: the sort and view of the chips picked. */
@Composable
internal fun SimpleLightScreen<*>.catalogueHomeCorner(): HeaderAction {
    val combo = comboKey(pickedOf(CataloguePrefs.values.collectAsState().value))
    return HeaderAction(AppIcons.Sort) {
        go { CatalogueMoreScreen(it, "Library", "home.sort.$combo", HOME_SORTS, viewKey = "home.view.$combo", anchor = "home-list:$combo") }
    }
}

/**
 * The library home as one list, as Qobuz's app has it: filters in a row that
 * slides sideways, then search, then everything they leave, newest first or
 * as More chooses, a list or two across.
 */
@Composable
internal fun SimpleLightScreen<*>.CatalogueHomeList() {
    val changes by Catalogue.libraryChanges.collectAsState()
    var home by remember { mutableStateOf(CatalogueHomeState.home) }
    var failed by remember { mutableStateOf(false) }
    LaunchedEffect(changes) {
        val catalogue = App.serverClient.value as? CatalogueServer ?: return@LaunchedEffect
        try {
            catalogue.catalogueHome()?.let {
                home = it
                CatalogueHomeState.home = it
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w("AmpSync", "library home failed: ${e.logName()}")
            failed = home == null
        }
    }
    val downloaded by App.library.downloadedTrackIds.collectAsState()
    val roomTracks by App.library.fullTracks.collectAsState()
    val roomPlaylists by App.playlists.allPlaylists.collectAsState()
    val plays by App.settings.playlistPlays.state.collectAsState()
    val sourceId = App.source.collectAsState().value.id
    val prefs by CataloguePrefs.values.collectAsState()
    val (order, shownChips) = remember(prefs[HOME_CHIPS]) { chipLayout(prefs[HOME_CHIPS]) }
    val picked = remember(prefs) { pickedOf(prefs) }
    val combo = comboKey(picked)
    val sort = rememberCatalogueSort("home.sort.$combo", RECENTLY_ADDED)
    val view = rememberCatalogueView("home.view.$combo")
    val result by produceState<HomeResult?>(null, home, downloaded, roomTracks, roomPlaylists, plays, picked, sort, sourceId) {
        val read = home ?: return@produceState
        value = withContext(Dispatchers.Default) {
            val data = homeData(read, downloaded, roomTracks, roomPlaylists, plays[sourceId].orEmpty())
            val list = data.matching(picked).sortedWith(sort.comparator())
            // A chip that would leave nothing is dimmed, and stays where it is.
            val dimmed = HomeChip.entries.filterTo(mutableSetOf()) { it !in picked && data.matching(picked + it).isEmpty() }
            HomeResult(list, dimmed)
        }
    }
    val coversHidden by App.hideListArtwork.collectAsState()
    val photosHidden by App.hideArtistImages.collectAsState()
    val anchor = "home-list:$combo"
    val listState = rememberListAnchor(anchor)

    Column(Modifier.fillMaxSize()) {
        ChipRow(
            chips = order.filter { it in shownChips },
            picked = picked,
            dimmed = result?.dimmed.orEmpty(),
            onChip = { chip ->
                val next = if (chip in picked) picked - chip else picked + chip
                CataloguePrefs.set(HOME_PICKED, next.joinToString(",") { it.name })
            },
            onEdit = { go { HomeFiltersScreen(it) } },
        )
        val shown = result
        when {
            shown == null && failed -> EmptyState("Qobuz didn't answer")
            shown == null -> CenteredNote("Loading…")
            else -> {
                val tracks = shown.list.mapNotNull { (it.hit as? CatalogueHit.OfTrack)?.track }
                ScrollableList(state = listState) {
                    item(key = "search") { HomeSearchRow() }
                    if (shown.list.isEmpty()) item(key = "empty") { CenteredNote("Nothing here") }
                    if (view == CatalogueView.GRID) {
                        catalogueGrid(shown.list, key = { it.hit.key }) { entry, cell ->
                            val person = entry.chip == HomeChip.ARTISTS || entry.chip == HomeChip.LABELS
                            ShelfTile(
                                artOf(entry.hit),
                                entry.title,
                                entry.subtitle,
                                cell,
                                if (entry.chip == HomeChip.ARTISTS) photosHidden else coversHidden,
                                round = person,
                            ) { openHit(entry.hit, tracks) }
                        }
                    } else {
                        items(shown.list, key = { it.hit.key }) { entry ->
                            CatalogueHitRow(
                                entry.hit,
                                kind = true,
                                onArtist = { artist -> go { CatalogueLibraryArtistScreen(it, artist.id, artist.name, artist.imageId) } },
                                onLabel = { label -> go { CatalogueLibraryArtistScreen(it, label.id, label.name, label.imageId, label = true) } },
                            ) { track -> playFromRow(tracks, tracks.indexOf(track)) }
                        }
                    }
                }
            }
        }
    }
}

internal fun artOf(hit: CatalogueHit): String? = when (hit) {
    is CatalogueHit.OfRelease -> hit.album.coverArtId
    is CatalogueHit.OfTrack -> hit.track.coverArtId
    is CatalogueHit.OfPlaylist -> hit.playlist.coverArtId
    is CatalogueHit.OfArtist -> hit.artist.imageId
    is CatalogueHit.OfLabel -> hit.label.imageId
}

/** A tile's tap: what a list row would do. */
internal fun SimpleLightScreen<*>.openHit(hit: CatalogueHit, tracks: List<Track>) {
    when (hit) {
        is CatalogueHit.OfRelease -> openAlbum(hit.album.id, Parent.Here)
        is CatalogueHit.OfTrack -> playFromRow(tracks, tracks.indexOf(hit.track))
        is CatalogueHit.OfPlaylist -> go { PlaylistDetailScreen(it, hit.playlist.id, hit.playlist.name) }
        is CatalogueHit.OfArtist -> go { CatalogueLibraryArtistScreen(it, hit.artist.id, hit.artist.name, hit.artist.imageId) }
        is CatalogueHit.OfLabel -> go { CatalogueLibraryArtistScreen(it, hit.label.id, hit.label.name, hit.label.imageId, label = true) }
    }
}

/** The filters, sliding sideways: a picked one filled, one that would leave nothing dimmed; Edit Filters last. */
@Composable
private fun ChipRow(
    chips: List<HomeChip>,
    picked: Set<HomeChip>,
    dimmed: Set<HomeChip>,
    onChip: (HomeChip) -> Unit,
    onEdit: (() -> Unit)?,
) {
    LazyRow(
        modifier = Modifier.fillMaxWidth().padding(top = px(CHIP_ROW_TOP_PX), bottom = px(CHIP_ROW_BOTTOM_PX)),
        contentPadding = PaddingValues(horizontal = px(LIST_EDGE_PX)),
        horizontalArrangement = Arrangement.spacedBy(px(CHIP_GAP_PX)),
    ) {
        items(chips, key = { it.name }) { chip ->
            Chip(chip.title, picked = chip in picked, enabled = chip in picked || chip !in dimmed) { onChip(chip) }
        }
        if (onEdit != null) item(key = "edit") { Chip("Edit Filters", picked = false, enabled = true, onClick = onEdit) }
    }
}

@Composable
internal fun Chip(text: String, picked: Boolean, enabled: Boolean = true, onClick: () -> Unit) {
    val colors = LightThemeTokens.colors
    val shape = RoundedCornerShape(px(CHIP_H_PX) / 2)
    val edge = if (enabled) colors.content else colors.contentSecondary
    Box(
        Modifier
            .height(px(CHIP_H_PX))
            .clip(shape)
            .then(if (picked) Modifier.background(colors.content) else Modifier.border(px(CHIP_EDGE_PX), edge, shape))
            .then(if (enabled) Modifier.appClickable(onClick = onClick) else Modifier)
            .padding(horizontal = px(CHIP_PAD_PX)),
        contentAlignment = Alignment.Center,
    ) {
        AppText(
            text,
            pxSp(LightType.DETAIL_PX),
            lineHeight = pxSp(LightType.DETAIL_LINE_PX),
            role = TextRole.Detail,
            color = if (picked) colors.background else edge,
            maxLines = 1,
        )
    }
}

/** The list's first row: a search of the library alone, of what the filters show. */
@Composable
private fun HomeSearchRow() {
    TextRow(
        title = "Search Library",
        leading = {
            Icon(
                painterResource(LightIcons.SEARCH.drawableResource),
                contentDescription = null,
                tint = LightThemeTokens.colors.contentSecondary,
                modifier = Modifier.size(px(SEARCH_GLYPH_PX)),
            )
        },
    ) {
        searchWholeLibrary()
    }
}

/**
 * The library's search: all of it, by title, or a song's or release's by its
 * artist, narrowed by the chips over it — any number at once, as on the home.
 * With the switch test on, Qobuz's own filter row instead, the one chosen kept
 * across the switch, so switching changes only the results.
 */
@Composable
internal fun SimpleLightScreen<*>.CatalogueHomeResults(query: String, lane: Dp) {
    val data by CatalogueHomeState.searchData.collectAsState()
    val picked by CatalogueHomeState.searchPicked.collectAsState()
    val switched = searchSwitchShown()
    val filter by CatalogueResults.filter.collectAsState()
    val prefs by CataloguePrefs.values.collectAsState()
    val chips = remember(prefs[HOME_CHIPS]) { chipLayout(prefs[HOME_CHIPS]).let { (order, shown) -> order.filter { it in shown } } }
    val wanted = query.trim().lowercase()
    val found = remember(wanted, data, picked, switched, filter) {
        if (wanted.isEmpty()) {
            emptyList()
        } else {
            val pool = if (switched) data?.matching(emptySet()).orEmpty().filter { it.fits(filter) } else data?.matching(picked).orEmpty()
            pool.filter { entry ->
                val byWho = entry.chip == HomeChip.TRACKS || entry.chip == HomeChip.RELEASES
                wanted in entry.title.lowercase() || (byWho && wanted in entry.subtitle.lowercase())
            }
        }
    }
    val tracks = found.mapNotNull { (it.hit as? CatalogueHit.OfTrack)?.track }
    Column(Modifier.fillMaxSize()) {
        if (switched) {
            FilterRow(filter) { CatalogueResults.filter.value = it }
        } else {
            ChipRow(chips, picked, dimmed = emptySet(), onChip = { chip ->
                CatalogueHomeState.searchPicked.value = if (chip in picked) picked - chip else picked + chip
            }, onEdit = null)
        }
        Box(Modifier.weight(1f)) {
            when {
                wanted.isEmpty() -> Unit
                data == null -> CenteredNote("Loading…")
                found.isEmpty() -> EmptyState("No results")
                else -> LazyColumn(Modifier.fillMaxSize(), contentPadding = listPadding(end = px(LIST_EDGE_PX))) {
                    items(found, key = { it.hit.key }) { entry ->
                        CatalogueHitRow(
                            entry.hit,
                            kind = true,
                            modifier = Modifier.padding(end = lane),
                            onArtist = { artist -> go { CatalogueLibraryArtistScreen(it, artist.id, artist.name, artist.imageId) } },
                            onLabel = { label -> go { CatalogueLibraryArtistScreen(it, label.id, label.name, label.imageId, label = true) } },
                        ) { track ->
                            // From the home a song found is a search finished, as in the library's own search;
                            // over a page, back from the player returns to what was found.
                            if (this@CatalogueHomeResults !is LibrarySearchScreen) LibraryNav.closeSearch()
                            playFromRow(tracks, tracks.indexOf(track))
                        }
                    }
                }
            }
        }
    }
}

/** Whether an entry is of [filter]'s kind: Top Results, all of them. */
private fun HomeEntry.fits(filter: CatalogueFilter): Boolean = when (filter) {
    CatalogueFilter.TOP -> true
    CatalogueFilter.ARTISTS -> chip == HomeChip.ARTISTS
    CatalogueFilter.RELEASES -> chip == HomeChip.RELEASES
    CatalogueFilter.TRACKS -> chip == HomeChip.TRACKS
    CatalogueFilter.PLAYLISTS -> chip == HomeChip.PLAYLISTS
}

/** The whole library as its search reads it, from [home] and what is on the phone now. */
internal fun librarySearchData(home: CatalogueHome): HomeData = homeData(
    home,
    App.library.downloadedTrackIds.value,
    App.library.fullTracks.value,
    App.playlists.allPlaylists.value,
    App.settings.playlistPlays.state.value[App.source.value.id].orEmpty(),
)

/** TEST: one search, from the footer, switched between Qobuz's and the library's there; no glass in headers. */
private const val SEARCH_SWITCH = "search.switch"

/** Whether the switch test is on: a catalogue's, switched on in Settings. */
@Composable
fun searchSwitchShown(): Boolean {
    val source by App.source.collectAsState()
    return source.supportsCatalogue && CataloguePrefs.values.collectAsState().value[SEARCH_SWITCH] == "on"
}

/** Its switch, for Settings > Library. */
@Composable
fun CatalogueSearchSwitchToggle() {
    val on = CataloguePrefs.values.collectAsState().value[SEARCH_SWITCH] == "on"
    ToggleRow("Search Switch Test", on, subtitle = "One search, Qobuz or Library") {
        CataloguePrefs.set(SEARCH_SWITCH, if (on) "off" else "on")
    }
}

/**
 * The search's bar with the switch test on, the keyboard's own in SEARCH's
 * place: its button says which search this is, and the switch at the right
 * changes it. Qobuz's first. Null with the test off: the bar as it was.
 */
@Composable
internal fun searchSwitchButtons(onSearch: () -> Unit): List<LightBarButton?>? {
    if (!searchSwitchShown()) return null
    val library by CatalogueHomeState.searching.collectAsState()
    val flip = { if (library) CatalogueHomeState.searching.value = false else prepareLibrarySearch() }
    return listOf(
        null,
        LightBarButton.Text(if (library) "SEARCH LIBRARY" else "SEARCH QOBUZ", onClick = onSearch),
        LightBarButton.LightIcon(
            if (library) LightIcons.TOGGLE_STATE_ON else LightIcons.TOGGLE_STATE_OFF,
            onClick = flip,
            contentDescription = if (library) "Search Qobuz instead" else "Search the library instead",
            sizeUnits = SWITCH_UNITS,
        ),
    )
}

/** The switch, as Settings draws it. */
private const val SWITCH_UNITS = 2.2f

/** Edit Filters: each chip shown or not, those shown in the order dragged. */
class HomeFiltersScreen(sealed: SealedLightActivity) : AmpScreen<Unit>(sealed) {

    @Composable
    override fun Content() {
        val raw = CataloguePrefs.values.collectAsState().value[HOME_CHIPS]
        val (order, shown) = remember(raw) { chipLayout(raw) }
        val listed = order.filter { it in shown }
        val drag = rememberDragReorderState<HomeChip>()
        val rowPx = with(LocalDensity.current) { px(SEVEN_ROW_PX).toPx() }
        val listState = rememberLazyListState()
        drag.AutoScroll(listState, rowPx)

        ListScreen(onBack = { goBack() }, title = "Edit Filters", headingRows = true, sevenRows = true) {
            Box(
                Modifier
                    .fillMaxSize()
                    .dragReorderContainer(
                        state = drag,
                        enabled = true,
                        restartKey = raw,
                        orderedKeys = listed,
                        rowPx = rowPx,
                        onDrop = { moving, insertAt ->
                            val chip = listed[moving.first()]
                            val rest = (order - chip).toMutableList().apply { add(insertAt.coerceIn(0, size), chip) }
                            CataloguePrefs.set(HOME_CHIPS, encodeChips(rest.shownFirst(shown), shown))
                        },
                    ),
            ) {
                ScrollableList(state = listState) {
                    itemsIndexed(order, key = { _, c -> c }) { index, chip ->
                        DisposableEffect(chip) { onDispose { drag.clear(chip) } }
                        val gap = drag.gapShift(index, listed.size, rowPx)
                        Box(Modifier.fillMaxWidth().graphicsLayer { translationY = gap }) {
                            FilterRow(
                                chip,
                                on = chip in shown,
                                modifier = Modifier
                                    .onGloballyPositioned { drag.rowCoords[chip] = it }
                                    .alpha(if (chip in drag.draggingKeys) 0f else 1f),
                                onHandle = { drag.iconCoords[chip] = it },
                            ) { toggle(order, shown, chip) }
                        }
                    }
                }
                drag.anchorKey?.let { held ->
                    val top = drag.dragStartTops[held]
                    if (top != null) FloatingRow(held, top + drag.fingerOffsetY)
                }
            }
        }
    }

    /** Switched, landing on the line between those shown and those not, either way. */
    private fun toggle(order: List<HomeChip>, shown: Set<HomeChip>, chip: HomeChip) {
        val next = if (chip in shown) shown - chip else shown + chip
        val rest = (order - chip).shownFirst(next)
        val line = rest.count { it in next }
        CataloguePrefs.set(HOME_CHIPS, encodeChips(rest.toMutableList().apply { add(line, chip) }, next))
    }

    @Composable
    private fun FilterRow(
        chip: HomeChip,
        on: Boolean,
        modifier: Modifier = Modifier,
        onHandle: (androidx.compose.ui.layout.LayoutCoordinates) -> Unit = {},
        onClick: () -> Unit = {},
    ) {
        val colors = LightThemeTokens.colors
        CompositionLocalProvider(LocalLightColors provides if (on) colors else colors.copy(content = colors.contentSecondary)) {
            TextRow(
                title = chip.title,
                modifier = modifier,
                leading = { ToggleMark(on) },
                trailing = if (on) ({ DragHandle(onHandle) }) else null,
                onClick = onClick,
            )
        }
    }

    @Composable
    private fun BoxScope.FloatingRow(chip: HomeChip, topPx: Float) {
        FilterRow(
            chip,
            on = true,
            modifier = Modifier
                .align(Alignment.TopStart)
                .graphicsLayer { translationY = topPx }
                .padding(start = px(LIST_EDGE_PX), end = px(SCROLLBAR_LANE_PX)),
        )
    }
}

internal const val CHIP_H_PX = 96
private const val CHIP_PAD_PX = 36
internal const val CHIP_GAP_PX = 20
internal const val CHIP_EDGE_PX = 3
private const val CHIP_ROW_TOP_PX = 8
private const val CHIP_ROW_BOTTOM_PX = 24
private const val SEARCH_GLYPH_PX = 58
