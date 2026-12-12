package com.sublunar.lobuz.source.local

import androidx.compose.runtime.Composable
import com.sublunar.lobuz.App
import com.sublunar.lobuz.source.AccessAnswer
import com.sublunar.lobuz.ui.components.ListScreen
import com.sublunar.lobuz.ui.components.ScrollableList
import com.sublunar.lobuz.ui.components.SectionLabel
import com.sublunar.lobuz.ui.components.TextRow
import com.sublunar.lobuz.ui.screens.LobuzScreen
import com.sublunar.lobuz.ui.screens.LibraryNav
import com.sublunar.lobuz.ui.screens.backToRoot
import com.sublunar.lobuz.ui.screens.go
import com.sublunar.lobuz.ui.screens.rememberAccessAsk
import com.thelightphone.sdk.SealedLightActivity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Adding Local Music: which of the phone's music it plays. Lobuz's own folder,
 * Light's Music tool, or both, as two libraries; changed later on the
 * source's own page. Music access is asked for only with Light Music.
 */
class LocalMusicChoiceScreen(sealed: SealedLightActivity) : LobuzScreen<Unit>(sealed) {

    private enum class Choice(val title: String, val subtitle: String?, val hidden: Set<String>) {
        LOBUZ(
            "Lobuz (Recommended)",
            "Upload to Lobuz in the Dashboard. Original quality and artwork, faster uploads, more space.",
            setOf(LightMusicFolder.LIGHT_MUSIC.id),
        ),
        LIGHT(
            "Light Music",
            "Songs in Light's Music tool. MP3 only, no artwork, up to 20 GB. Experimental.",
            setOf(LightMusicFolder.LOBUZ.id),
        ),
        BOTH("Both", null, emptySet()),
    }

    /** What was picked, for when LightOS's prompt hands back. */
    private var chosen: Choice? = null

    @Composable
    override fun Content() {
        val ask = rememberAccessAsk(LightMusicFolder.offer) { answer -> chosen?.let { answered(it, answer) } }
        ListScreen(onBack = { goBack() }, title = "Local Music") {
            // Three rows that always fit: no bar, and so no lane kept for one.
            ScrollableList(scrollBar = false) {
                item { SectionLabel("Where is your music?") }
                Choice.entries.forEach { choice ->
                    item(key = choice.name) {
                        TextRow(title = choice.title, subtitle = choice.subtitle, subtitleLines = 3) {
                            chosen = choice
                            add(choice, ask)
                        }
                    }
                }
            }
        }
    }

    /** Saves the source and switches to it, then asks for music access if Light Music is in it and can't be read yet. */
    private fun add(choice: Choice, ask: () -> Unit) {
        App.scope.launch {
            val source = LocalProvider.newSource(choice.hidden)
            App.settings.saveSource(source)
            App.settings.setActiveSource(source.id)
            val asking = choice != Choice.LOBUZ && withContext(Dispatchers.IO) { LightMusicFolder.offer.wanted() }
            withContext(Dispatchers.Main) {
                // Read at once, whatever was browsed before: Local Music always has the
                // same id, so re-added in the same session it isn't a switch, and no
                // switch would start the scan that refills what removing it emptied.
                App.librarySync.syncInBackground(force = true)
                if (asking) ask() else next(choice)
            }
        }
    }

    /**
     * Back from LightOS. Refused, the choice wasn't what it said: the source
     * goes again, and the choice stays open for Lobuz or another try.
     */
    private fun answered(choice: Choice, answer: AccessAnswer) {
        if (answer != AccessAnswer.DENIED) return next(choice)
        App.settings.sources.state.value.firstOrNull { it.id == LocalProvider.SOURCE_ID }?.let(App::removeSource)
    }

    /**
     * On to the library's home; by way of how to upload to Lobuz, when Lobuz's
     * folder is in it, laid over the home so back of any kind lands there.
     */
    private fun next(choice: Choice) {
        LibraryNav.openLibraryIndex()
        backToRoot()
        if (choice != Choice.LIGHT) go { LocalMusicIntroScreen(it) }
    }
}
