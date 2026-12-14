package com.sublunar.amp.ui.screens

import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import com.sublunar.amp.App
import com.sublunar.amp.ui.components.ListScreen
import com.sublunar.amp.ui.components.ScrollableList
import com.sublunar.amp.ui.components.TextRow
import com.thelightphone.sdk.SealedLightActivity

/**
 * Lobuz has one source, so Settings has no Sources page and no Sync (the
 * library reads itself again as it opens, and syncs on launch and every half
 * hour): Account instead, in Sources' place, with who is signed in and Log
 * Out, a page away so it isn't touched by chance, and asked first.
 */
class AccountScreen(sealed: SealedLightActivity) : AmpScreen<Unit>(sealed) {

    @Composable
    override fun Content() {
        val active by App.settings.activeSource.state.collectAsState()
        val source = active?.takeIf { it.hasServer }
        ListScreen(onBack = { goBack() }, title = "Account", headingRows = true) {
            ScrollableList {
                if (source == null) return@ScrollableList
                item { TextRow(title = source.name, value = source.username.ifBlank { null }) }
                item {
                    TextRow(
                        title = "Log Out",
                        subtitle = "Forgets its library and its downloads",
                        onClick = {
                            confirm(
                                "Are you sure you want to log out of ${source.name}?",
                                detail = "This removes it from Lobuz and deletes all of its downloads from this phone.",
                            ) {
                                App.removeSource(source)
                                goBack()
                            }
                        },
                    )
                }
            }
        }
    }
}
