package com.sublunar.amp.ui.screens

import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Constraints
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.fromHtml
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withStyle
import com.sublunar.amp.ui.LightType
import com.sublunar.amp.ui.components.AppHeader
import com.sublunar.amp.ui.components.LIST_EDGE_PX
import com.sublunar.amp.ui.components.SCROLLBAR_LANE_PX
import com.sublunar.amp.ui.components.ScrollableList
import com.sublunar.amp.ui.components.TextRole
import com.sublunar.amp.ui.components.TitleCard
import com.sublunar.amp.ui.components.appClickable
import com.sublunar.amp.ui.components.appTextStyle
import com.sublunar.amp.ui.px
import com.sublunar.amp.ui.pxSp
import com.thelightphone.sdk.SealedLightActivity
import com.thelightphone.sdk.ui.LightThemeTokens

/**
 * An artist's biography as Qobuz's web player cleans it: bold, italics and
 * line breaks kept, and the links (which it drops) kept as links; a line's
 * end a break; Last.fm's credit a paragraph of its own, or nothing where it
 * is all there is. Paragraphs come apart at blank lines.
 */
internal fun bioParagraphs(raw: String?): List<String> {
    if (raw.isNullOrBlank()) return emptyList()
    val kept = TAG.replace(raw) { tag ->
        val name = tag.groupValues[2].lowercase()
        when {
            name in KEPT_TAGS -> tag.value
            name == "a" && tag.groupValues[1].isEmpty() ->
                HREF.find(tag.value)?.groupValues?.get(1)?.takeIf { it.startsWith("http") }?.let { "<a href=\"$it\">" } ?: ""
            name == "a" -> "</a>"
            name == "p" -> "\n\n"
            else -> ""
        }
    }
    // Last.fm's credit alone is no biography; after one, a paragraph of its own.
    if (TAG.replace(kept, "").trim().startsWith(LAST_FM_START)) return emptyList()
    return LAST_FM_CREDIT.replace(kept) { "\n\n${it.value}" }
        .replace(Regex("<br\\s*/?>", RegexOption.IGNORE_CASE), "\n")
        .split(Regex("\n\\s*\n"))
        .map { it.trim('\n', ' ') }
        .filter { it.isNotBlank() }
        .map { paragraph -> linkBareAddresses(paragraph).replace("\n", "<br>") }
}

/** Addresses written out in the text, outside any link, made links. */
private fun linkBareAddresses(html: String): String {
    var inLink = false
    return Regex("(<[^>]+>)|([^<]+)").findAll(html).joinToString("") { part ->
        val tag = part.groupValues[1]
        if (tag.isNotEmpty()) {
            if (tag.startsWith("<a ", ignoreCase = true)) inLink = true
            if (tag.equals("</a>", ignoreCase = true)) inLink = false
            tag
        } else if (inLink) {
            part.value
        } else {
            BARE_ADDRESS.replace(part.value) { "<a href=\"${it.value}\">${it.value}</a>" }
        }
    }
}

/** The bio's first words to fill one line, as plain text. */
private fun bioPlain(paragraphs: List<String>): String =
    paragraphs.joinToString(" ") { AnnotatedString.fromHtml(it).text }.replace(Regex("\\s+"), " ").trim()

/**
 * The bio in two lines at the foot of an artist's or label's page, its words
 * cut to leave room at the second line's end for "… READ MORE", which opens
 * it whole: Qobuz's app's way. Nothing where there is no bio.
 */
@Composable
internal fun BioLine(paragraphs: List<String>, onOpen: () -> Unit) {
    if (paragraphs.isEmpty()) return
    val plain = remember(paragraphs) { bioPlain(paragraphs) }
    val style = appTextStyle(pxSp(LightType.DETAIL_PX), pxSp(LightType.DETAIL_LINE_PX), TextRole.Detail)
    val measurer = rememberTextMeasurer()
    val dim = LightThemeTokens.colors.contentSecondary
    // Centred on the screen, as the name above is: the list's lane is on the right.
    BoxWithConstraints(
        Modifier
            .fillMaxWidth()
            .appClickable(onClick = onOpen)
            .padding(start = px(SCROLLBAR_LANE_PX - LIST_EDGE_PX))
            .padding(vertical = px(BIO_LINE_PAD_PX)),
        contentAlignment = Alignment.Center,
    ) {
        val widthPx = with(LocalDensity.current) { maxWidth.roundToPx() }
        val line = remember(plain, widthPx, style) {
            fun fits(text: String) = !measurer.measure(
                text,
                style,
                maxLines = BIO_LINES,
                constraints = Constraints(maxWidth = widthPx),
            ).hasVisualOverflow
            if (fits(plain)) {
                buildAnnotatedString { withStyle(SpanStyle(color = dim)) { append(plain) } }
            } else {
                // The longest start that leaves room for the ending, cut back to a word.
                var low = 0
                var high = plain.length
                while (low < high) {
                    val mid = (low + high + 1) / 2
                    if (fits(plain.take(mid).trimEnd() + ELLIPSIS + READ_MORE)) low = mid else high = mid - 1
                }
                val cut = plain.take(low).let { start -> start.substringBeforeLast(' ', start) }.trimEnd()
                buildAnnotatedString {
                    withStyle(SpanStyle(color = dim)) { append(cut + ELLIPSIS) }
                    append(READ_MORE)
                }
            }
        }
        Text(
            line,
            style = style.copy(color = LightThemeTokens.colors.content, textAlign = TextAlign.Center),
            maxLines = BIO_LINES,
        )
    }
}

/** [html]'s two lines at a page's foot, as far below the last list as the lists are apart; nothing without one. */
@Composable
internal fun BioFoot(html: String?, onOpen: (List<String>) -> Unit) {
    val bio = remember(html) { bioParagraphs(html) }
    if (bio.isEmpty()) return
    Column {
        Spacer(Modifier.height(px(SHELF_GAP_ABOVE_PX)))
        BioLine(bio) { onOpen(bio) }
    }
}

/**
 * The whole biography, under the artist's name, as Qobuz shows it: its
 * paragraphs at the screen's left, its italics and bold kept. A link opens
 * as a QR code, for another phone to follow: a tool can't open one itself.
 */
class ArtistBioScreen(
    sealed: SealedLightActivity,
    private val name: String,
    private val paragraphs: List<String>,
    /** What they are, under the name: an artist, or a label. */
    private val kind: String = "Artist",
) : AmpScreen<Unit>(sealed) {

    @Composable
    override fun Content() {
        // A size under the lists' own: a page of reading.
        val style = appTextStyle(pxSp(LightType.DETAIL_PX), pxSp(LightType.DETAIL_LINE_PX), TextRole.Detail)
            .copy(color = LightThemeTokens.colors.content)
        val links = TextLinkStyles(SpanStyle(textDecoration = TextDecoration.Underline))
        LibrarySubPage {
            AppHeader(onBack = { goBack() }, title = name, titleContent = { TitleCard(name, kind) })
            ScrollableList {
                items(paragraphs) { paragraph ->
                    val text = remember(paragraph) {
                        AnnotatedString.fromHtml(paragraph, linkStyles = links) { link ->
                            val address = (link as? LinkAnnotation.Url)?.url ?: return@fromHtml
                            go { QrScreen(it, title = hostOf(address), address = address) }
                        }
                    }
                    Column {
                        Text(text, style = style)
                        Spacer(Modifier.height(px(BIO_PARAGRAPH_GAP_PX)))
                    }
                }
            }
        }
    }
}

/** "https://www.last.fm/music/…" as "last.fm": the QR page's title. */
private fun hostOf(address: String): String =
    address.substringAfter("://").substringBefore('/').removePrefix("www.").ifBlank { "Link" }

private val TAG = Regex("<(/?)\\s*([a-zA-Z0-9]+)[^>]*>")
private val HREF = Regex("href\\s*=\\s*[\"']([^\"']+)[\"']", RegexOption.IGNORE_CASE)
private val BARE_ADDRESS = Regex("https?://[^\\s<>\"]+[^\\s<>\".,;:!?)]")
private val KEPT_TAGS = setOf("b", "i", "em", "strong", "br")
private const val LAST_FM_START = "Read more on Last.fm"
private val LAST_FM_CREDIT = Regex("(<a [^>]*>)?Read more on Last\\.fm")
private const val ELLIPSIS = "… "
private const val READ_MORE = "READ MORE"

/** Above and below the lines, a finger's worth to tap. */
private const val BIO_LINE_PAD_PX = 20

/** The bio's lines at a page's foot. */
private const val BIO_LINES = 2

/** Between one paragraph and the next. */
private const val BIO_PARAGRAPH_GAP_PX = 40
