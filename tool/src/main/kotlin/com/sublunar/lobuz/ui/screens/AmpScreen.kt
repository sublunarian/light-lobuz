package com.sublunar.lobuz.ui.screens

import com.thelightphone.sdk.SealedLightActivity
import com.thelightphone.sdk.SimpleLightScreen

/**
 * Every page Lobuz pushes. The volume rocker is LightOS's on every one of them,
 * casting or not: it turns the phone's media volume and shows its panel, and
 * while casting the output follows that level (see
 * PlaybackController's deviceVolume collector).
 */
abstract class LobuzScreen<R>(sealed: SealedLightActivity) : SimpleLightScreen<R>(sealed) {
    /** An override calls this one, which keeps [BackTrail] in step. */
    override fun willShow() {
        BackTrail.shown(this)
    }
}
