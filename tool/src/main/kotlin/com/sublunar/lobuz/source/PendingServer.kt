package com.sublunar.lobuz.source

import com.sublunar.lobuz.data.MusicFolder
import com.sublunar.lobuz.data.MusicSource

/** A server we can reach, and the music libraries on it. */
data class PendingServer(val source: MusicSource, val sections: List<MusicFolder>)
