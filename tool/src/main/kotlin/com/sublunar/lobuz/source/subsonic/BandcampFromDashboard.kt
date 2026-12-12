package com.sublunar.lobuz.source.subsonic

import com.sublunar.lobuz.App
import com.sublunar.lobuz.data.SentLogin
import com.sublunar.lobuz.data.ToolManagerFolders
import com.sublunar.lobuz.log.Log
import com.sublunar.lobuz.source.SignInOutcome

/**
 * A login sent from the Dashboard's Add Bandcamp form becomes a Bandcamp
 * source, with nothing to fill in on the phone: checked, then saved and
 * switched to, which starts its first sync. Each login sent is a source of its
 * own; it can be renamed or removed in Sources.
 *
 * A login that doesn't sign in, or can't be checked just now, waits in Add
 * Bandcamp, where Save says why.
 */
internal suspend fun addBandcampFromDashboard(login: SentLogin) {
    val outcome = inspectSubsonicServer(BANDCAMP_ADDRESS, login.username, login.password, "Bandcamp")
    val checked = (outcome as? SignInOutcome.Found)?.server?.source
    if (checked == null) {
        Log.w(TAG, "the Bandcamp login from the Dashboard didn't sign in; it waits in Add Bandcamp")
        ToolManagerFolders.sentLogin.value = login
        return
    }
    App.settings.setActiveSource(App.settings.saveSource(checked))
    Log.i(TAG, "the Bandcamp login from the Dashboard added Bandcamp")
}

private const val TAG = "LobuzSync"
