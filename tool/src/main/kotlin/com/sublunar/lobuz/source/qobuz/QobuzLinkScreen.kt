package com.sublunar.lobuz.source.qobuz

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.sublunar.lobuz.App
import com.sublunar.lobuz.data.MusicSource
import com.sublunar.lobuz.source.PendingServer
import com.sublunar.lobuz.ui.components.ListScreen
import com.sublunar.lobuz.ui.components.ScrollableList
import com.sublunar.lobuz.ui.components.SectionLabel
import com.sublunar.lobuz.ui.components.TextRow
import com.sublunar.lobuz.ui.screens.LobuzScreen
import com.sublunar.lobuz.ui.screens.QrScreen
import com.sublunar.lobuz.ui.screens.adoptServer
import com.sublunar.lobuz.ui.screens.go
import com.thelightphone.sdk.SealedLightActivity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Signing in to Qobuz from another device: this page shows an address on the
 * phone's Wi-Fi, as text and as a QR code, and the phone serves the sign-in
 * there for as long as this page is open — see [QobuzSignInServer].
 *
 * With [again], it signs an existing source in again, keeping its library.
 */
class QobuzLinkScreen(
    sealed: SealedLightActivity,
    private val again: MusicSource? = null,
) : LobuzScreen<Unit>(sealed) {

    // On the screen rather than in the composition: the QR page composes over
    // this one and tears its composition down — same note as JellyfinLinkScreen.
    private var address by mutableStateOf<String?>(null)
    private var status by mutableStateOf("")
    private var gone = false

    private val server = QobuzSignInServer { credential -> signIn(credential) }

    init {
        serve()
    }

    override fun onScreenDestroy() {
        gone = true
        server.stop()
    }

    private fun serve() {
        // The keys come from the web player's large script: fetched now, the page is ready when it's opened.
        App.scope.launch { runCatching { QobuzKeyStore.current() } }
        address = server.start()
        status = if (address == null) {
            "Connect this phone to Wi-Fi: the sign-in opens on a computer or phone on the same network."
        } else {
            "On a computer or phone on this Wi-Fi, open the address below or scan its code, then sign in to Qobuz there."
        }
    }

    @Composable
    override fun Content() {
        ListScreen(onBack = { goBack() }, title = again?.name ?: "Qobuz") {
            ScrollableList {
                item { SectionLabel(status) }
                val at = address
                if (at == null) {
                    item { TextRow(title = "Try Again") { serve() } }
                } else {
                    item { TextRow(title = "Address", value = at.removePrefix("http://")) }
                    item { TextRow(title = "Show as QR Code") { go { QrScreen(it, "Sign In", at) } } }
                }
            }
        }
    }

    /** Called from the sign-in page, off the main thread: what to show there. */
    private suspend fun signIn(credential: QobuzCredential): QobuzSignIn.Outcome {
        withContext(Dispatchers.Main.immediate) { status = "Signing in…" }
        val outcome = when (credential) {
            is QobuzCredential.Code -> QobuzSignIn.withCode(credential.code)
            is QobuzCredential.CodeOrToken -> QobuzSignIn.withCode(credential.text).let {
                if (it is QobuzSignIn.Outcome.Failed) QobuzSignIn.withToken(credential.text) else it
            }
        }
        withContext(Dispatchers.Main.immediate) {
            when (outcome) {
                is QobuzSignIn.Outcome.Failed -> status = outcome.reason
                is QobuzSignIn.Outcome.SignedIn -> if (!gone) signedIn(outcome)
            }
        }
        return outcome
    }

    private fun signedIn(outcome: QobuzSignIn.Outcome.SignedIn) {
        val old = again
        if (old == null) {
            status = "Signed in."
            adoptServer(PendingServer(outcome.source, emptyList())) { gone }
            return
        }
        if (old.userId != outcome.source.userId) {
            status = "That's a different Qobuz account. Log out of this one first."
            return
        }
        status = "Signed in again."
        App.scope.launch {
            App.settings.saveSource(old.copy(token = outcome.source.token, username = outcome.source.username))
            withContext(Dispatchers.Main.immediate) {
                if (App.source.value.id == old.id) App.librarySync.syncInBackground(force = true)
            }
        }
    }
}
