package com.sublunar.amp.ui.components

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.sublunar.amp.App
import com.sublunar.amp.art.ArtworkNeed
import com.sublunar.amp.ui.CANVAS_W_PX
import com.sublunar.amp.ui.LightType
import com.sublunar.amp.ui.px
import com.sublunar.amp.ui.pxSp
import com.thelightphone.sdk.ui.LightThemeTokens

@Composable
fun AppArtwork(
    coverArtId: String?,
    size: Dp,
    modifier: Modifier = Modifier,
    corner: Dp = px(COVER_CORNER_PX),
    fallback: ImageVector = AppIcons.MusicNote,
    need: ArtworkNeed = ArtworkNeed.BROWSING,
    fromSource: String? = null,
) {
    // Hidden artwork draws nothing, not even the placeholder tile.
    if (App.hideArtwork.collectAsState().value) return
    val sizePx = with(LocalDensity.current) { size.roundToPx() }
    ArtworkTile(rememberArtwork(coverArtId, sizePx, need, fromSource), size, modifier, corner, fallback)
}

private const val COVER_CORNER_PX = 10

/** [AppArtwork] for a cover its caller has already loaded: the tile, with [fallback] while there is none. */
@Composable
fun ArtworkTile(
    image: ImageBitmap?,
    size: Dp,
    modifier: Modifier = Modifier,
    corner: Dp = px(COVER_CORNER_PX),
    fallback: ImageVector = AppIcons.MusicNote,
) {
    Box(
        modifier = modifier
            .size(size)
            .clip(RoundedCornerShape(corner))
            .background(LightThemeTokens.colors.contentSecondary.copy(alpha = 0.15f)),
        contentAlignment = Alignment.Center,
    ) {
        if (image != null) {
            Image(
                bitmap = image,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.matchParentSize(),
            )
        } else {
            AppIcon(fallback, size = size * 0.42f, tint = LightThemeTokens.colors.contentSecondary)
        }
    }
}

// Faint enough for the check bubble to read clearly, still recognizable as the cover.
private const val EDIT_ARTWORK_ALPHA = 0.55f

/** The artwork every select-mode row wears: a dimmed cover with the check bubble centred on it. */
@Composable
fun SelectionArtwork(coverArtId: String?, selected: Boolean) {
    val covers = !App.hideListArtwork.collectAsState().value
    Box(Modifier.size(px(ROW_ART_PX)), contentAlignment = Alignment.Center) {
        if (covers) AppArtwork(coverArtId, size = px(ROW_ART_PX), modifier = Modifier.alpha(EDIT_ARTWORK_ALPHA))
        AppIcon(
            if (selected) AppIcons.Selected else AppIcons.Unselected,
            size = px(66),
            tint = if (selected) {
                LightThemeTokens.colors.content
            } else {
                LightThemeTokens.colors.contentSecondary
            },
        )
    }
}

/**
 * A list row in the Light music app's proportions: title at [ROW_TITLE_PX], a dimmer
 * subtitle at [ROW_SUB_PX] under it, on the [ROW_H_PX] pitch, from the list's edge
 * (set in under a heading where it has no cover — see [rowLeadPx]).
 */
@Composable
fun TrackRow(
    title: String,
    subtitle: String,
    coverArtId: String?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    fallback: ImageVector = AppIcons.MusicNote,
    onLongClick: (() -> Unit)? = null,
    /** Selection state, or null when the list isn't in multi-select mode. */
    selected: Boolean? = null,
    /** At the row's end, such as a drag handle. */
    trailing: (@Composable () -> Unit)? = null,
    /** The source the cover belongs to, where it isn't the browsed one — see ArtworkLoader.load. */
    coverSource: String? = null,
    /** An album list's row: five to the page rather than six, the cover grown with the row. */
    tall: Boolean = false,
    /** A rank (an artist's popular songs) before the title, the row set in after it — Popular's preview on an artist's page. */
    number: Int? = null,
    /** A one-line row's height where the list sets its own, else the lists' usual. */
    oneLinePx: Int? = null,
    /** Room for a line under the title though [subtitle] is blank, so the row keeps a two-line row's height and the title its place. */
    keepSubtitleLine: Boolean = false,
    /** Off whatever the switch says, where a list never shows covers: an artist's Popular preview. */
    artworkHidden: Boolean = App.hideListArtwork.collectAsState().value,
    /** A liked song: a filled heart at the start of its second line, as Qobuz's app marks one. */
    heart: Boolean = false,
    /** Lobuz: a label's picture, round as an artist's. */
    round: Boolean = false,
) {
    val oneLine = subtitle.isBlank() && !heart && !keepSubtitleLine && artworkHidden && selected == null
    val underTitle = subtitle.isNotBlank() || keepSubtitleLine
    val type = ROW_TYPE
    val big = tall && !artworkHidden
    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(px(if (big) TALL_ROW_H_PX else if (oneLine) oneLinePx ?: type.oneLinePx else type.rowPx))
            .rowClickable(onClick = onClick, onLongClick = onLongClick),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (number != null && selected == null) {
            NumberOnLine(number, type, besideSubtitle = underTitle)
        } else {
            Spacer(Modifier.width(px(rowLeadPx(pictured = !artworkHidden || selected != null))))
        }
        if (selected != null) {
            SelectionArtwork(coverArtId, selected)
            Spacer(Modifier.width(px(ROW_GAP_PX)))
        } else if (!artworkHidden) {
            AppArtwork(
                coverArtId = coverArtId,
                size = px(if (big) TALL_ROW_ART_PX else ROW_ART_PX),
                fallback = fallback,
                fromSource = coverSource,
                corner = if (round) px(ROW_ART_PX) / 2 else px(COVER_CORNER_PX),
            )
            // Only beside artwork: with none, the title belongs against the mark.
            Spacer(Modifier.width(px(ROW_GAP_PX)))
        }
        Column(modifier = Modifier.weight(1f)) {
            RowTitle(title, type = type)
            if (heart) HeartedSubtitle(subtitle, type)
            else if (subtitle.isNotBlank()) RowSubtitle(subtitle, type)
            else if (keepSubtitleLine) Spacer(Modifier.height(px(type.subLinePx)))
        }
        trailing?.invoke()
    }
}

@Composable
private fun RowTitle(
    text: String,
    maxLines: Int = 1,
    modifier: Modifier = Modifier,
    type: RowType = ROW_TYPE,
    onLines: (Int) -> Unit = {},
) {
    AppText(
        text,
        pxSp(type.titlePx),
        lineHeight = pxSp(type.titleLinePx),
        role = type.titleRole,
        maxLines = maxLines,
        modifier = modifier,
        onTextLayout = { onLines(it.lineCount) },
    )
}

/** [text] after a filled heart. */
@Composable
private fun HeartedSubtitle(text: String, type: RowType) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.height(px(type.subLinePx)),
    ) {
        LikedHeart(type.subPx)
        if (text.isNotBlank()) {
            Spacer(Modifier.width(px(type.subPx / 4)))
            RowSubtitle(text, type)
        }
    }
}

/** A liked song's filled heart, beside a line of [textPx] type: full white, brighter than its words. */
@Composable
private fun LikedHeart(textPx: Int) {
    AppIcon(HeartFilledSymbol, size = px(textPx * 4 / 5), tint = LightThemeTokens.colors.content)
}

@Composable
fun RowSubtitle(text: String, type: RowType = ROW_TYPE) {
    AppText(
        text,
        pxSp(type.subPx),
        lineHeight = pxSp(type.subLinePx),
        role = type.subRole,
        dim = true,
        maxLines = 1,
    )
}

/** A list row's two lines: each one's size, line and SDK role. */
class RowType(
    val titlePx: Int,
    val titleLinePx: Int,
    val titleRole: TextRole,
    val subPx: Int,
    val subLinePx: Int,
    val subRole: TextRole,
    /** The pitch of a row with a second line (songs, albums). */
    val rowPx: Int,
    /** The pitch of a one-line row (artists, playlists). */
    val oneLinePx: Int,
)

/** Every list's type and pitch, with covers or without. */
val ROW_TYPE = RowType(
    ROW_TITLE_PX, ROW_TITLE_LINE_PX, TextRole.Fine,
    ROW_SUB_PX, ROW_SUB_LINE_PX, TextRole.Detail,
    ROW_H_PX, ROW_TEXT_H_PX,
)

/**
 * The list's type and pitch, in canvas pixels: a notch under Light's own Music list
 * (whose sizes crowd the screen), sharing its 72px title axis. Shared with the queue
 * and the artist list so every row in the app is the same typography. Six rows fill
 * the space between the header and the bottom bar, the cover 12px from either edge.
 */
const val ROW_H_PX = 152

/** How many lines an artist's name wraps to before it's cut off. */
private const val ARTIST_NAME_LINES = 2

/** A one-line row with no picture (artists, playlists without artwork): eight fill the screen. */
private const val ROW_TEXT_H_PX = 115

/**
 * A row's title and subtitle in the SDK's fine and detail styles: fine carries 3%
 * tracking (see [TextRole.Fine]), and both styles' lines come to about 60px.
 */
const val ROW_TITLE_PX = LightType.FINE_PX
const val ROW_TITLE_LINE_PX = 60
const val ROW_SUB_PX = LightType.DETAIL_PX
const val ROW_SUB_LINE_PX = 60


/** Cover size, and the gap beside it (the same gap that separates two covers). */
const val ROW_ART_PX = 128

/**
 * An album list's row: six in the 920px between the header and the bar, as
 * every other list, the cover keeping its 12px from the row's edges.
 */
internal const val TALL_ROW_H_PX = ROW_H_PX
private const val TALL_ROW_ART_PX = TALL_ROW_H_PX - (ROW_H_PX - ROW_ART_PX)
const val ROW_GAP_PX = 32

/** An action row's icon, centred in the cover's box where a list has covers. */
const val ROW_ACTION_ICON_PX = 57

const val ROW_ACTION_H_PX = 102

/** List padding, so a row's own left edge lines up with Light's music list. */
const val LIST_EDGE_PX = 21

/** Where an album's covers start while its songs are being selected: with [LIST_EDGE_PX], 40px from the screen's edge. */
const val ROW_LEAD_PX = 40 - LIST_EDGE_PX

/** How far rows without covers are set in under a heading, 72px from the screen's edge — see [rowLeadPx]. */
const val LIST_LEAD_PX = 72 - LIST_EDGE_PX

/**
 * Provided by a page with more than one list under headings of its own (an
 * artist's kinds of record, search's kinds of hit, an album's discs): there,
 * rows without covers are set in from the headings so each list reads as its own.
 */
val LocalHeadedLists = staticCompositionLocalOf { false }

/**
 * Where a row's content starts, from the list's edge: at the edge itself, as the
 * headings, unless the row has no picture ([pictured]) and stands under one of
 * [LocalHeadedLists]'s headings.
 */
@Composable
fun rowLeadPx(pictured: Boolean): Int = if (!pictured && LocalHeadedLists.current) LIST_LEAD_PX else 0

/**
 * A rank where the row starts, in a [RANK_SLOT_PX] slot the rest of the row
 * starts after, on the title's line: half a subtitle line up from the row's
 * middle where one sits under the title ([besideSubtitle]).
 */
@Composable
private fun NumberOnLine(number: Int, type: RowType, besideSubtitle: Boolean) {
    Spacer(Modifier.width(px(rowLeadPx(pictured = false))))
    Box(
        Modifier
            .width(px(RANK_SLOT_PX))
            .offset(y = -px(if (besideSubtitle) type.subLinePx / 2 else 0)),
        contentAlignment = Alignment.CenterStart,
    ) {
        AppText(
            number.toString(),
            pxSp(type.titlePx),
            lineHeight = pxSp(type.titleLinePx),
            role = type.titleRole,
            exact = true,
            dim = true,
            maxLines = 1,
        )
    }
}

/** [NumberOnLine]'s slot: the rank, and the air before the row it ranks. */
private const val RANK_SLOT_PX = 56

/** An artist row: a track row's metrics, with the artist's picture where a server has one. */
@Composable
fun ArtistRow(
    name: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    onLongClick: (() -> Unit)? = null,
    /** The server's picture of them, where it has one (Artist.imageId). */
    imageId: String? = null,
    /** Lobuz: the height without a picture, where the list's other rows are taller. */
    oneLinePx: Int? = null,
) {
    // Both read before branching. Without pictures the row keeps
    // its pitch, so every list steps alike. The phone's own library has no artist
    // pictures, so it would be a column of empty circles.
    val wantsCovers = !App.hideArtistImages.collectAsState().value
    val local = !App.source.collectAsState().value.hasServer
    val covers = wantsCovers && !local
    val type = ROW_TYPE
    var nameLines by remember(name) { mutableIntStateOf(1) }
    // With pictures the pitch holds and a second line fits inside it. Without,
    // the one-line pitch, exactly, so eight fill the screen as playlists do, and
    // a line more for a name that takes two.
    val heightPx = if (covers) ROW_H_PX else maxOf(oneLinePx ?: 0, type.oneLinePx + (nameLines - 1) * type.titleLinePx)
    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(px(heightPx))
            .rowClickable(onClick = onClick, onLongClick = onLongClick),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Spacer(Modifier.width(px(rowLeadPx(pictured = covers))))
        if (covers) {
            // Round where an album is square, so the shape says what this is and a
            // face doesn't read as a sleeve that failed to load.
            AppArtwork(
                imageId,
                size = px(ROW_ART_PX),
                corner = px(ROW_ART_PX) / 2,
                fallback = TabGlyphs.Microphone,
            )
            Spacer(Modifier.width(px(ROW_GAP_PX)))
        }
        // A long name takes a second line rather than being cut off.
        Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
            RowTitle(name, maxLines = ARTIST_NAME_LINES, type = type) { nameLines = it }
        }
    }
}

/** An icon and label action row heading a list (Shuffle, New Playlist, Edit…). */
@Composable
fun PlayAllRow(
    icon: ImageVector,
    label: String,
    /**
     * Heads a list of covers, so it takes a song row's height and, while covers
     * show, its icon centres where a cover sits. Otherwise it is shorter: a stack
     * of these at full pitch pushed the list itself off the screen.
     */
    headsList: Boolean = false,
    /** The list it heads is one line a row, so without artwork it takes that list's pitch. */
    oneLineList: Boolean = false,
    /** The list it heads has album rows, so it takes their pitch and cover box. */
    tallList: Boolean = false,
    /** See [TrackRow]. */
    artworkHidden: Boolean = App.hideListArtwork.collectAsState().value,
    /** A message rather than a verb: a long one wraps onto more lines, the row growing, rather than being cut off. */
    wraps: Boolean = false,
    /** Null for a row that only says something. */
    onClick: (() -> Unit)?,
) {
    val type = ROW_TYPE
    val tall = tallList && headsList && !artworkHidden
    val heightPx = when {
        !headsList -> ROW_ACTION_H_PX
        tall -> TALL_ROW_H_PX
        oneLineList && artworkHidden -> type.oneLinePx
        else -> type.rowPx
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .then(if (wraps) Modifier.heightIn(min = px(heightPx)).padding(vertical = px(WRAPPED_ROW_PAD_PX)) else Modifier.height(px(heightPx)))
            .then(if (onClick != null) Modifier.appClickable(onClick = onClick) else Modifier),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // Starts where the covers start: a line of the list, not a row with an
        // empty sleeve.
        Spacer(Modifier.width(px(rowLeadPx(pictured = headsList && !artworkHidden))))
        ActionButton(icon, label, inCoverBox = headsList && !artworkHidden, tall = tall, maxLines = if (wraps) MAX_WRAPPED_LINES else 1)
    }
}

/** Air above and below a wrapped [PlayAllRow]'s lines; one line still sits in the row's usual height. */
private const val WRAPPED_ROW_PAD_PX = 21

/** As many lines as the longest notice needs. */
private const val MAX_WRAPPED_LINES = 3

/** The Shuffle row heading a list of covers. */
@Composable
fun ShuffleRow(
    label: String = "Shuffle",
    /** See [PlayAllRow]. */
    tallList: Boolean = false,
    onClick: () -> Unit,
) {
    PlayAllRow(AppIcons.Shuffle, label, headsList = true, tallList = tallList, onClick = onClick)
}

/**
 * An artist's or an album's Add, Play and Shuffle as glyphs alone, side by side in
 * the middle of the screen. Add is ringed once it is [liked], as the player's is.
 */
@Composable
fun GlyphPlayRow(
    liked: Boolean,
    onAdd: () -> Unit,
    onPlay: () -> Unit,
    onShuffle: (() -> Unit)? = null,
    /** In Shuffle's place, where the source makes radios. */
    onRadio: (() -> Unit)? = null,
    heightPx: Int = GLYPH_PLAY_ROW_PX,
) {
    Row(
        modifier = Modifier
            .height(px(heightPx))
            // The list insets its rows unevenly: this is centred on the screen, edge to edge.
            .wrapContentWidth(Alignment.Start, unbounded = true)
            .offset(x = -px(LIST_EDGE_PX))
            .width(px(CANVAS_W_PX)),
        horizontalArrangement = Arrangement.Center,
    ) {
        GlyphAction(onAdd) {
            AppIcon(
                if (liked) AppIcons.AddCircle else AppIcons.Add,
                size = px(if (liked) ROW_ACTION_ICON_PX else GLYPH_ADD_BOX_PX),
            )
        }
        GlyphAction(onPlay) {
            // Nudged so the triangle looks centred, as on the player.
            AppIcon(
                AppIcons.PlayArrow,
                modifier = Modifier.offset(x = px(GLYPH_PLAY_NUDGE_PX)),
                size = px(GLYPH_PLAY_PX),
            )
        }
        if (onRadio != null) {
            GlyphAction(onRadio) { AppIcon(AppIcons.Radio, size = px(ROW_ACTION_ICON_PX)) }
        } else if (onShuffle != null) {
            GlyphAction(onShuffle) { AppIcon(AppIcons.Shuffle, size = px(ROW_ACTION_ICON_PX)) }
        } else {
            // Lobuz: a label has neither; the place stays, so Play stays in the middle.
            Box(Modifier.width(px(GLYPH_COLUMN_PX)))
        }
    }
}

@Composable
private fun GlyphAction(onClick: () -> Unit, glyph: @Composable () -> Unit) {
    Box(
        modifier = Modifier.width(px(GLYPH_COLUMN_PX)).fillMaxHeight().appClickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) { glyph() }
}

/** Each glyph's touch area, so their centres are this far apart: closer than the player's 260. */
private const val GLYPH_COLUMN_PX = 200

/** Play as tall as the player's, and its nudge. */
private const val GLYPH_PLAY_PX = 80
private const val GLYPH_PLAY_NUDGE_PX = 8

/** The plus fills three fifths of its box: 44px here, beside Shuffle's 47. */
private const val GLYPH_ADD_BOX_PX = 74

/** On an artist's page, with a one-line name above and the gap below, leaves a list exactly four records' rows. */
const val GLYPH_PLAY_ROW_PX = 198

@Composable
private fun ActionButton(
    icon: ImageVector,
    label: String,
    inCoverBox: Boolean,
    tall: Boolean = false,
    /** The glyph within its box, which stays the same so the labels keep their line. */
    iconPx: Int = ROW_ACTION_ICON_PX,
    maxLines: Int = 1,
) {
    val boxPx = if (!inCoverBox) ROW_ACTION_ICON_PX else if (tall) TALL_ROW_ART_PX else ROW_ART_PX
    Box(Modifier.size(px(boxPx)), contentAlignment = Alignment.Center) {
        AppIcon(icon, size = px(iconPx))
    }
    Spacer(Modifier.width(px(ROW_GAP_PX)))
    // Not TextRole.Button: Bold at 0.15em shouts on a full-width row label.
    RowTitle(label, maxLines = maxLines, type = ROW_TYPE)
}

/**
 * An album's own tracks at a library list's size: its type and lines, and its
 * 152px row with one line under the title. The number is the title's size too.
 */
private const val NUMBERED_TITLE_PX = ROW_TITLE_PX
private const val NUMBERED_TITLE_LINE_PX = ROW_TITLE_LINE_PX
private const val NUMBERED_SUB_PX = ROW_SUB_PX
private const val NUMBERED_SUB_LINE_PX = ROW_SUB_LINE_PX

/**
 * The row's height with one line under the title, and with two: the second line
 * takes 21px of the air between rows, so two-line tracks don't drift apart.
 */
private const val NUMBERED_ROW_H_PX = ROW_H_PX
private const val NUMBERED_ROW_TALL_PX = ROW_H_PX + ROW_SUB_LINE_PX - 21

/** Air between a number's right edge and the title axis: a cover's gap less 8px, as a number is narrower than a cover. */
private const val NUMBER_GAP_PX = ROW_GAP_PX - 8

/**
 * The number gutter: the album's widest number, from the list's own edge, then
 * the gap; one width down the whole album, like a printed tracklist's margin,
 * the titles' left edges lined up. Measured
 * once for the album, not per row: the font's digits differ in width, so each
 * number is measured. Each number is centred in it.
 */
@Composable
fun rememberNumberColumn(numbers: List<Int>): Dp {
    val style = appTextStyle(
        pxSp(NUMBERED_TITLE_PX),
        lineHeight = pxSp(NUMBERED_TITLE_LINE_PX),
        role = TextRole.Fine,
        exact = true,
    )
    val measurer = rememberTextMeasurer()
    val widestPx = remember(numbers, style) {
        numbers.map { it.toString() }.distinct()
            .maxOfOrNull { measurer.measure(it, style, softWrap = false).size.width } ?: 0
    }
    val widest = with(LocalDensity.current) { widestPx.toDp() }
    return widest
}

/** Track number (or the waveform while it plays), title, and the lines under it. */
@Composable
fun NumberedRow(
    number: Int,
    title: String,
    /**
     * Who plays on the song. Blank drops the line and the row closes up: the
     * caller sends a credit only when it says something the page hasn't.
     */
    subtitle: String,
    /** The last line, the track's length. */
    detail: String,
    onClick: () -> Unit,
    current: Boolean = false,
    onLongClick: (() -> Unit)? = null,
    /** Selection state, or null when the list isn't in multi-select mode. */
    selected: Boolean? = null,
    /** The row's cover, needed only while selecting. */
    coverArtId: String? = null,
    /** The album's widest number: see [rememberNumberColumn]. */
    numberColumn: Dp,
    /** Set in under a heading, the number column starting [LIST_LEAD_PX] in: an album's discs, each headed. */
    indented: Boolean = false,
    /** A liked song: a filled heart before its length, as Qobuz's app marks one. */
    heart: Boolean = false,
) {
    // A long title wraps, the row growing a title line for each line past the
    // first, the air above and below its lines as a one-line title's.
    val rowPx = if (subtitle.isNotBlank()) NUMBERED_ROW_TALL_PX else NUMBERED_ROW_H_PX
    val linesPx = NUMBERED_TITLE_LINE_PX + NUMBERED_SUB_LINE_PX * (if (subtitle.isNotBlank()) 2 else 1)
    val numberLead = numberColumn + px(NUMBER_GAP_PX) + if (indented) px(LIST_LEAD_PX) else 0.dp
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = px(rowPx))
            .rowClickable(onClick = onClick, onLongClick = onLongClick)
            // Inside the tap area, so the air still takes a tap.
            .padding(vertical = (px(rowPx) - px(linesPx)) / 2),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (selected != null) {
            // Select mode swaps the number gutter for the cover and check bubble,
            // on the lists' margin as before: only the numbers go out to the edge.
            Spacer(Modifier.width(px(ROW_LEAD_PX)))
            SelectionArtwork(coverArtId, selected)
            Spacer(Modifier.width(px(ROW_GAP_PX)))
        }
        val lead = if (selected != null) 0.dp else numberLead
        // Lines under the title rather than across the row, so long titles get the
        // whole width. The number reads as the title's, on its baseline, not as
        // the whole block's.
        Column(modifier = Modifier.weight(1f)) {
            Row {
                if (selected == null && indented) Spacer(Modifier.width(px(LIST_LEAD_PX)))
                if (selected == null) {
                    Box(
                        modifier = Modifier
                            .width(lead - if (indented) px(LIST_LEAD_PX) else 0.dp)
                            .padding(end = px(NUMBER_GAP_PX))
                            .then(
                                // The waveform on the first of a wrapped title's lines, not the middle of them all.
                                if (current) Modifier.align(Alignment.Top).height(px(NUMBERED_TITLE_LINE_PX))
                                else Modifier.alignByBaseline(),
                            ),
                        // Centred in the column, from the list's own edge (set in,
                        // from the heading's indent), whose width the widest
                        // number sets.
                        contentAlignment = Alignment.Center,
                    ) {
                        if (current) {
                            AppIcon(AppIcons.Waveform, size = px(41))
                        } else {
                            AppText(
                                number.toString(),
                                pxSp(NUMBERED_TITLE_PX),
                                lineHeight = pxSp(NUMBERED_TITLE_LINE_PX),
                                role = TextRole.Fine,
                                exact = true,
                                dim = true,
                                maxLines = 1,
                                align = TextAlign.Center,
                            )
                        }
                    }
                }
                AppText(
                    title,
                    pxSp(NUMBERED_TITLE_PX),
                    lineHeight = pxSp(NUMBERED_TITLE_LINE_PX),
                    exact = true,
                    modifier = Modifier.weight(1f).alignByBaseline(),
                )
            }
            if (subtitle.isNotBlank()) {
                AppText(
                    subtitle,
                    pxSp(NUMBERED_SUB_PX),
                    lineHeight = pxSp(NUMBERED_SUB_LINE_PX),
                    dim = true,
                    maxLines = 1,
                    exact = true,
                    modifier = Modifier.padding(start = lead),
                )
            }
            Row(Modifier.padding(start = lead), verticalAlignment = Alignment.CenterVertically) {
                if (heart) {
                    LikedHeart(NUMBERED_SUB_PX)
                    Spacer(Modifier.width(px(NUMBERED_SUB_PX / 4)))
                }
                AppText(
                    detail,
                    pxSp(NUMBERED_SUB_PX),
                    lineHeight = pxSp(NUMBERED_SUB_LINE_PX),
                    dim = true,
                    maxLines = 1,
                    exact = true,
                )
            }
        }
    }
}

/** Padding shared by every list in the app (see [LIST_EDGE_PX] and [ROW_LEAD_PX]). */
@Composable
fun listPadding(
    end: Dp = px(LIST_EDGE_PX),
): PaddingValues =
    PaddingValues(
        start = px(LIST_EDGE_PX),
        end = end,
    )

/**
 * A list filling its parent, with a scroll bar down its right edge and its
 * content inset by the bar's lane. The tab lists have the A–Z strip instead.
 */
@Composable
fun ScrollableList(
    /** For a caller driving the scroll itself (drag auto-scroll), or [LibraryList]'s remembered one. */
    state: LazyListState = rememberLazyListState(),
    /** False for the few lists without the bar and its lane. */
    scrollBar: Boolean = true,
    /** The bar only while the list moves, fading after, as the album grid's, with dots for more below while it is away: the lane stays, so nothing shifts. */
    fadingBar: Boolean = false,
    /** Where the fading bar starts: below a header the list runs behind. */
    barTopPx: Int = 0,
    content: LazyListScope.() -> Unit,
) {
    Box(modifier = Modifier.fillMaxSize()) {
        LazyColumn(
            state = state,
            modifier = Modifier.fillMaxSize(),
            contentPadding = listPadding(
                end = if (scrollBar) px(SCROLLBAR_LANE_PX) else px(LIST_EDGE_PX),
            ),
            content = content,
        )
        if (scrollBar && fadingBar) {
            OverlayScrollBar(
                rememberScrollTarget(state),
                scrolling = state.isScrollInProgress,
                moreBelow = state.canScrollForward,
                topPx = barTopPx,
            )
        } else if (scrollBar) {
            ListScrollBar(state)
        }
    }
}

/** A library list that remembers where it was (see [rememberListAnchor]). */
@Composable
fun LibraryList(
    anchor: String,
    headerCount: Int = 0,
    content: LazyListScope.() -> Unit,
) {
    ScrollableList(rememberListAnchor(anchor, headerCount), content = content)
}
