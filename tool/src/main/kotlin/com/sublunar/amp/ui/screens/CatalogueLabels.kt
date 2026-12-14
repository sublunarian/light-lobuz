package com.sublunar.amp.ui.screens

import com.sublunar.amp.ui.components.ROW_TITLE_LINE_PX
import com.sublunar.amp.ui.components.ROW_TITLE_PX
import com.sublunar.amp.ui.components.ROW_SUB_LINE_PX
import com.sublunar.amp.ui.components.ROW_SUB_PX
import com.sublunar.amp.ui.components.BLEED_SPARE_PX
import com.sublunar.amp.ui.components.HEADER_BAR_PX
import com.sublunar.amp.ui.components.HeaderOverPage
import com.sublunar.amp.ui.components.headerTakesOverPx
import com.sublunar.amp.data.titleKey
import com.sublunar.amp.ui.components.indexLetterOf
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.boundsInParent
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextAlign
import com.sublunar.amp.App
import com.sublunar.amp.art.ArtworkNeed
import com.sublunar.amp.data.Catalogue
import com.sublunar.amp.data.CatalogueHit
import com.sublunar.amp.data.CatalogueLabel
import com.sublunar.amp.data.CatalogueLibrary
import com.sublunar.amp.data.CatalogueProfile
import com.sublunar.amp.data.CatalogueServer
import com.sublunar.amp.data.Track
import com.sublunar.amp.log.Log
import com.sublunar.amp.log.logName
import com.sublunar.amp.ui.CANVAS_W_PX
import com.sublunar.amp.ui.LightType
import com.sublunar.amp.ui.components.AppHeader
import com.sublunar.amp.ui.components.AppIcon
import com.sublunar.amp.ui.components.AppIcons
import com.sublunar.amp.ui.components.AppText
import com.sublunar.amp.ui.components.ArtistRow
import com.sublunar.amp.ui.components.ArtworkTile
import com.sublunar.amp.ui.components.CenteredNote
import com.sublunar.amp.ui.components.EmptyState
import com.sublunar.amp.ui.components.GLYPH_PLAY_ROW_PX
import com.sublunar.amp.ui.components.HeaderAction
import com.sublunar.amp.ui.components.HowToRegSymbol
import com.sublunar.amp.ui.components.LIST_EDGE_PX
import com.sublunar.amp.ui.components.LabelSymbol
import com.sublunar.amp.ui.components.LocalHeadedLists
import com.sublunar.amp.ui.components.PersonAddSymbol
import com.sublunar.amp.ui.components.ROW_ACTION_ICON_PX
import com.sublunar.amp.ui.components.SCROLLBAR_LANE_PX
import com.sublunar.amp.ui.components.ScrollableList
import com.sublunar.amp.ui.components.TextRole
import com.sublunar.amp.ui.components.TrackRow
import com.sublunar.amp.ui.components.appClickable
import com.sublunar.amp.ui.components.rememberArtworkLoad
import com.sublunar.amp.ui.components.rememberListAnchor
import com.sublunar.amp.ui.px
import com.sublunar.amp.ui.pxSp
import com.thelightphone.sdk.SealedLightActivity
import com.thelightphone.sdk.SimpleLightScreen
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

/** A label's page from the catalogue, by id. */
fun SimpleLightScreen<*>.openCatalogueLabel(id: String, name: String) =
    go { CatalogueLabelScreen(it, id, name) }

/**
 * The library's labels: those followed and those of what was added, round,
 * as Qobuz's app lists them. Most present first, or as More chooses; a list
 * or two across. A label opens on what of it is in the library.
 */
class CatalogueLabelsScreen(sealed: SealedLightActivity) : AmpScreen<Unit>(sealed) {

    private val library = mutableStateOf<CatalogueLibrary?>(null)
    private val failed = mutableStateOf(false)

    @Composable
    override fun Content() {
        val changes by Catalogue.libraryChanges.collectAsState()
        LaunchedEffect(changes) {
            val catalogue = App.serverClient.value as? CatalogueServer ?: return@LaunchedEffect
            try {
                library.value = catalogue.catalogueLibrary()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w("AmpSync", "library labels failed: ${e.logName()}")
                failed.value = true
            }
        }
        val sort = rememberCatalogueSort(LABELS_SORT, MOST_PRESENT)
        val view = rememberCatalogueView(LABELS_VIEW)
        val shown = library.value
        val labels = remember(shown, sort) { shown?.let { sortedLabels(it, sort) } }
        val photosHidden by App.hideArtistImages.collectAsState()
        LibrarySubPage {
            AppHeader(
                onBack = { goBack() },
                titleContent = { LibrarySearchTitle("Labels") { searchLibrary() } },
                rightAction = HeaderAction(AppIcons.Sort) {
                    go { CatalogueMoreScreen(it, "Labels", LABELS_SORT, LABEL_SORTS, default = MOST_PRESENT, viewKey = LABELS_VIEW, anchor = LABELS_ANCHOR) }
                },
            )
            when {
                labels == null && failed.value -> EmptyState("Qobuz didn't answer")
                labels == null -> CenteredNote("Loading…")
                labels.isEmpty() -> EmptyState("No labels in your library")
                else -> {
                    val grid = view == CatalogueView.GRID
                    // By name, the A–Z strip, a letter for each row.
                    val letters = if (sort.id != ALPHABETICAL.id) emptyList() else {
                        (if (grid) labels.chunked(GRID_ACROSS).map { it.first() } else labels).map { indexLetterOf(titleKey(it.name)) }
                    }
                    IndexedList(anchor = LABELS_ANCHOR, letters = letters, headerCount = 0, reversed = sort.reversed) {
                        if (grid) {
                            catalogueGrid(labels, key = { it.id }) { label, cell ->
                                ShelfTile(label.imageId, label.name, "", cell, photosHidden, round = true) { open(label) }
                            }
                        } else {
                            items(labels, key = { it.id }) { label ->
                                ArtistRow(name = label.name, imageId = label.imageId, onClick = { open(label) })
                            }
                        }
                    }
                }
            }
        }
    }

    private fun open(label: CatalogueLabel) {
        go { CatalogueLibraryArtistScreen(it, label.id, label.name, label.imageId, label = true) }
    }
}

/** [library]'s labels in [sort]'s order: each order's natural way, or against it. */
private fun sortedLabels(library: CatalogueLibrary, sort: CatalogueSort): List<CatalogueLabel> {
    val byName = compareBy<CatalogueLabel> { titleKey(it.name) }
    val natural = when (sort.id) {
        RECENTLY_ADDED.id -> compareByDescending<CatalogueLabel> { library.addedAt["lb-${it.id}"] ?: 0L }.then(byName)
        RECENTLY_PLAYED.id -> compareByDescending<CatalogueLabel> { library.playedAt["lb-${it.id}"] ?: 0L }.then(byName)
        ALPHABETICAL.id -> byName
        else -> compareByDescending<CatalogueLabel> { library.labelCounts[it.id] ?: 0 }.then(byName)
    }
    return library.labels.sortedWith(if (sort.reversed) natural.reversed() else natural)
}

private val RECENTLY_ADDED = CatalogueSortOption("added", "Recently Added", descendingByNature = true)
private val RECENTLY_PLAYED = CatalogueSortOption("played", "Recently Played", descendingByNature = true)
private val ALPHABETICAL = CatalogueSortOption("name", "Alphabetical", descendingByNature = false)
private val MOST_PRESENT = CatalogueSortOption("present", "Most Present in Library", descendingByNature = true)
private val LABEL_SORTS = listOf(RECENTLY_ADDED, RECENTLY_PLAYED, ALPHABETICAL, MOST_PRESENT)
private const val LABELS_SORT = "labels.sort"
private const val LABELS_VIEW = "labels.view"
private const val LABELS_ANCHOR = "catalogue-labels"

/**
 * A label as Qobuz's app shows it: its picture, name and Label under it;
 * Play between an empty place (Share, one day) and Follow; then its popular
 * tracks, its releases two rows deep, critics' picks, what it says of
 * itself, its artists and its playlists. What Qobuz doesn't give is left out.
 */
class CatalogueLabelScreen(
    sealed: SealedLightActivity,
    private val id: String,
    private val name: String,
) : AmpScreen<Unit>(sealed), LinkedPage {

    override val place: String get() = cataloguePlace("label:$id")

    private val page = mutableStateOf<CatalogueProfile?>(null)
    private val failed = mutableStateOf(false)
    private val library = mutableStateOf<CatalogueLibrary?>(null)

    @Composable
    override fun Content() {
        LaunchedEffect(id) {
            if (page.value != null) return@LaunchedEffect
            val catalogue = App.serverClient.value as? CatalogueServer
            try {
                page.value = catalogue?.catalogueLabel(id)
                failed.value = page.value == null
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w("AmpSync", "catalogue label page failed: ${e.logName()}")
                failed.value = true
            }
        }
        val changes by Catalogue.libraryChanges.collectAsState()
        LaunchedEffect(changes) {
            val catalogue = App.serverClient.value as? CatalogueServer ?: return@LaunchedEffect
            library.value = runCatching { catalogue.catalogueLibrary() }.getOrNull() ?: library.value
        }
        val shown = page.value
        val title = shown?.name?.ifBlank { null } ?: name
        val followed = library.value?.following?.any { it.key == "lb-$id" } == true
        val listState = rememberListAnchor(place)
        var nameBottomPx by remember(id) { mutableStateOf(Int.MAX_VALUE) }
        val photo = rememberCataloguePhoto(title, shown?.imageId)
        val bleeds = photo != null
        val takesOverPx = headerTakesOverPx(nameBottomPx, bleeds)
        val nameScrolledAway by remember(takesOverPx) {
            derivedStateOf { listState.firstVisibleItemIndex > 0 || listState.firstVisibleItemScrollOffset >= takesOverPx }
        }
        val coversHidden by App.hideListArtwork.collectAsState()
        val photosHidden by App.hideArtistImages.collectAsState()
        val songLiked = rememberSongLiked()

        LibrarySubPage {
          HeaderOverPage(
            bleeds = bleeds,
            solid = nameScrolledAway,
            header = { AppHeader(onBack = { goBack() }, title = title, titleShown = shown == null || nameScrolledAway) },
          ) {
            when {
                shown == null && failed.value -> EmptyState("Qobuz didn't answer")
                shown == null -> CenteredNote("Loading…")
                else -> CompositionLocalProvider(LocalHeadedLists provides true) {
                    ScrollableList(state = listState, fadingBar = true, barTopPx = if (bleeds) HEADER_BAR_PX else 0) {
                        item(key = "name") {
                            Column {
                                ArtistNameCard(title, photo, inList = true, onNameClick = rememberBioOpener(shown.bio, title, "Label")) { nameBottomPx = it }
                                KindLine("Label")
                            }
                        }
                        item(key = "play") {
                            Column {
                                LabelPlayRow(
                                    followed = followed,
                                    onPlay = { play(shown.topTracks, title) },
                                    onFollow = { follow(!followed) },
                                    heightPx = GLYPH_PLAY_ROW_PX + if (bleeds) BLEED_SPARE_PX else 0,
                                )
                                Spacer(Modifier.height(px(PLAY_ROW_GAP_PX)))
                            }
                        }
                        if (shown.topTracks.isNotEmpty()) {
                            item(key = "top") {
                                ShelfHeading("Popular Tracks", first = true) {
                                    go { CatalogueTracksScreen(it, "Popular Tracks", shown.topTracks) }
                                }
                            }
                            itemsIndexed(shown.topTracks.take(TOP_SHOWN), key = { _, track -> "top-${track.id}" }) { index, track ->
                                TrackRow(
                                    title = track.title,
                                    subtitle = track.artist,
                                    coverArtId = track.coverArtId,
                                    heart = songLiked(track),
                                    onClick = { playFromRow(shown.topTracks, index) },
                                    onLongClick = { go { TrackActionsScreen(it, track.id, known = track) } },
                                )
                            }
                        }
                        shown.sections.firstOrNull()?.let { releases ->
                            item(key = "releases") {
                                Column {
                                    ShelfHeading("Releases", first = shown.topTracks.isEmpty()) {
                                        go { CatalogueReleasesScreen(it, artistId = "", title = "Releases", key = releases.key.orEmpty(), labelId = id) }
                                    }
                                    // Two rows deep, sliding together, as Qobuz's app shows a label's releases.
                                    Shelf(releases.albums.chunked(2), key = { it.first().id }, artless = coversHidden) { pair, cell ->
                                        pair.forEachIndexed { i, album ->
                                            if (i > 0) Spacer(Modifier.height(px(SHELF_GAP_PX)))
                                            ShelfTile(album.coverArtId, album.title, album.artist, cell, coversHidden, onLongClick = { holdRelease(album) }) {
                                                openAlbum(album.id, Parent.Here)
                                            }
                                        }
                                    }
                                }
                            }
                        }
                        shown.awarded?.let { awarded ->
                            item(key = "awarded") {
                                Column {
                                    ShelfHeading(awarded.title) {
                                        go { CatalogueReleasesScreen(it, artistId = "", title = awarded.title, key = awarded.key.orEmpty(), labelId = id) }
                                    }
                                    Shelf(awarded.albums, key = { it.id }, across = AWARDED_ACROSS, artless = coversHidden) { album, cell ->
                                        ShelfTile(album.coverArtId, album.title, album.artist, cell, coversHidden, onLongClick = { holdRelease(album) }) {
                                            openAlbum(album.id, Parent.Here)
                                        }
                                    }
                                }
                            }
                        }
                        if (shown.facts.isNotEmpty()) {
                            item(key = "about") {
                                Column {
                                    ShelfHeading("About", onSeeAll = null)
                                    CatalogueFacts(shown.facts)
                                }
                            }
                        }
                        if (shown.similar.isNotEmpty()) {
                            item(key = "artists") {
                                Column {
                                    ShelfHeading("Artists", onSeeAll = null)
                                    Shelf(shown.similar, key = { it.id }, artless = photosHidden) { artist, cell ->
                                        ShelfTile(artist.imageId, artist.name, "", cell, photosHidden, round = true) {
                                            openCatalogueArtist(artist.id, artist.name)
                                        }
                                    }
                                }
                            }
                        }
                        if (shown.playlists.isNotEmpty()) {
                            item(key = "playlists") {
                                Column {
                                    ShelfHeading("Playlists") {
                                        go {
                                            CatalogueListScreen(it, "label-playlists:$id", "Playlists", emptyNote = "No playlists", load = {
                                                catalogueLabelPlaylists(id).map { list -> CatalogueHit.OfPlaylist(list, owner = "") }
                                            })
                                        }
                                    }
                                    Shelf(shown.playlists, key = { it.id }, artless = coversHidden) { playlist, cell ->
                                        ShelfTile(playlist.coverArtId, playlist.name, "", cell, coversHidden, onLongClick = { holdPlaylist(playlist) }) {
                                            go { PlaylistDetailScreen(it, playlist.id, playlist.name) }
                                        }
                                    }
                                }
                            }
                        }
                        item(key = "end") { Spacer(Modifier.height(px(SHELF_GAP_ABOVE_PX))) }
                    }
                }
            }
          }
        }
    }

    private fun play(tracks: List<Track>, title: String) {
        if (tracks.isEmpty()) return App.tell("Nothing to play")
        App.playback.playQueue(tracks, 0, name = title)
        go { NowPlayingScreen(it) }
    }

    private fun follow(follow: Boolean) {
        App.scope.launch {
            val catalogue = App.serverClient.value as? CatalogueServer ?: return@launch
            try {
                catalogue.followLabel(id, follow)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w("AmpSync", "label follow failed: ${e.logName()}")
                App.tell("Qobuz didn't answer")
            }
        }
    }
}

/** Share's place (empty for now), Play, and Follow: a person ticked while followed, with a plus while not. */
@Composable
private fun LabelPlayRow(followed: Boolean, onPlay: () -> Unit, onFollow: () -> Unit, heightPx: Int = GLYPH_PLAY_ROW_PX) {
    Row(
        modifier = Modifier
            .height(px(heightPx))
            .wrapContentWidth(Alignment.Start, unbounded = true)
            .offset(x = -px(LIST_EDGE_PX))
            .width(px(CANVAS_W_PX)),
        horizontalArrangement = Arrangement.Center,
    ) {
        Box(Modifier.width(px(LABEL_GLYPH_COLUMN_PX)))
        Box(
            Modifier.width(px(LABEL_GLYPH_COLUMN_PX)).fillMaxHeight().appClickable(onClick = onPlay),
            contentAlignment = Alignment.Center,
        ) { AppIcon(AppIcons.PlayArrow, modifier = Modifier.offset(x = px(8)), size = px(80)) }
        Box(
            Modifier.width(px(LABEL_GLYPH_COLUMN_PX)).fillMaxHeight().appClickable(onClick = onFollow),
            contentAlignment = Alignment.Center,
        ) { AppIcon(if (followed) HowToRegSymbol else PersonAddSymbol, size = px(ROW_ACTION_ICON_PX)) }
    }
}

/** A label's picture: an artist's photo's size. */
private const val LABEL_ART_PX = ARTIST_PHOTO_PX
private const val LABEL_ART_GAP_PX = 50

/** The gap an artist's name card leaves under the name. */
private const val NAME_CARD_GAP_PX = 16

/** Each glyph's touch area, as the artist page's play row has them. */
private const val LABEL_GLYPH_COLUMN_PX = 200

/** Popular Tracks shows this many; See All has them all. */
private const val TOP_SHOWN = 5

/** Facts, a label's under About or a release's on its info page: each one's name, dim, over what it is. */
@Composable
internal fun CatalogueFacts(facts: List<Pair<String, String>>) {
    Column {
        facts.forEachIndexed { at, (name, value) ->
            if (at > 0) Spacer(Modifier.height(px(FACT_GAP_PX)))
            AppText(name, pxSp(ROW_SUB_PX), lineHeight = pxSp(ROW_SUB_LINE_PX), role = TextRole.Detail, dim = true, maxLines = 1)
            AppText(value, pxSp(ROW_TITLE_PX), lineHeight = pxSp(ROW_TITLE_LINE_PX), role = TextRole.Fine)
        }
    }
}

/** Between one fact and the next. */
private const val FACT_GAP_PX = 24
