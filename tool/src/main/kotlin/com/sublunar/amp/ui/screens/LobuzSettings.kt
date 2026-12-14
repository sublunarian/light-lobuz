package com.sublunar.amp.ui.screens

import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import com.sublunar.amp.App
import com.sublunar.amp.ui.components.TextRow
import com.thelightphone.sdk.SimpleLightScreen

/**
 * Lobuz has one source, so Settings has no Sources page and no Sync (the
 * library reads itself again as it opens, and syncs on launch and every half
 * hour): only Log Out, last, asked first as Sources asked.
 */
@Composable
internal fun SimpleLightScreen<*>.LogOutRow() {
    val active by App.settings.activeSource.state.collectAsState()
    val source = active?.takeIf { it.hasServer } ?: return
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
