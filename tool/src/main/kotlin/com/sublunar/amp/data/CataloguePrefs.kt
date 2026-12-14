package com.sublunar.amp.data

import com.sublunar.amp.App
import com.sublunar.amp.log.Log
import com.sublunar.amp.log.logName
import com.sublunar.amp.source.serverJson
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.serializer
import java.io.File

/**
 * Lobuz's own choices, kept in a file of their own rather than among Amp's
 * settings: how each catalogue list is sorted and shown. Remembered for good,
 * each by its key.
 */
object CataloguePrefs {
    private var file: File? = null
    private val writing = Mutex()
    private val state = MutableStateFlow<Map<String, String>>(emptyMap())

    val values: StateFlow<Map<String, String>> = state

    /** Read once at start: a few lines, so the first page shows its choices. */
    fun attach(filesDir: File) {
        file = File(filesDir, "lobuz-choices.json")
        state.value = runCatching {
            file?.takeIf { it.exists() }?.readText()?.let { serverJson.decodeFromString(SERIALIZER, it) }
        }.onFailure { Log.w("AmpLife", "Lobuz choices unread: ${it.logName()}") }.getOrNull().orEmpty()
        // ONE-SHOT, out again once installed: the dropped home and search tests' choices.
        val retired = state.value.keys.filter { it in RETIRED || it.startsWith("home.sort.") || it.startsWith("home.view.") }
        if (retired.isNotEmpty()) {
            state.value = state.value - retired.toSet()
            runCatching { file?.writeText(serverJson.encodeToString(SERIALIZER, state.value)) }
            Log.i("AmpLife", "Lobuz choices: ${retired.size} retired")
        }
    }

    private val RETIRED = setOf("home.test", "home.chips", "home.picked", "search.switch")

    fun set(key: String, value: String) {
        state.update { it + (key to value) }
        App.scope.launch(Dispatchers.IO) {
            writing.withLock {
                runCatching { file?.writeText(serverJson.encodeToString(SERIALIZER, state.value)) }
                    .onFailure { Log.w("AmpLife", "Lobuz choices not kept: ${it.logName()}") }
            }
        }
    }

    private val SERIALIZER = MapSerializer(String.serializer(), String.serializer())
}
