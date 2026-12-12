package com.sublunar.lobuz.source.qobuz

import com.sublunar.lobuz.data.Connectivity
import com.sublunar.lobuz.data.NetworkGate
import com.sublunar.lobuz.log.Log
import com.sublunar.lobuz.log.logName
import com.sublunar.lobuz.source.serverJson
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.statement.bodyAsText
import io.ktor.http.isSuccess
import java.io.File
import java.util.Base64
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.Serializable

/**
 * What the Qobuz web player identifies itself with: its app id, the private key
 * its OAuth sign-in exchanges a code with, and the secrets it signs requests
 * with. Qobuz gives none of these to anyone else, so they are read out of the
 * web player's own script, the way streamrip and qobuz-dl do, and never kept in
 * the source code.
 *
 * [secrets] are candidates, the one the web player uses in production first;
 * which one Qobuz accepts is only known by trying, with an account signed in.
 */
@Serializable
data class QobuzKeys(
    val appId: String,
    val privateKey: String,
    val secrets: List<String>,
    /** The web player's script these came from: a new one may carry new keys, the same one never does. */
    val bundle: String = "",
    /** When the web player was last looked at for a new script. */
    val checkedAtMs: Long = 0,
) {
    override fun toString(): String = "QobuzKeys(${secrets.size} secrets)"
}

/**
 * The keys, read once and kept in the app's files; read again from the web
 * player when Qobuz turns down the ones kept — it changes them now and then —
 * and looked for once a day as the library syncs. The web player's small login
 * page names its script, so the script itself, near 10 MB, is only read again
 * when that name has changed. Keys that can't be read anew are kept.
 */
object QobuzKeyStore {
    private var file: File? = null
    private val lock = Mutex()

    @Volatile
    private var keys: QobuzKeys? = null

    fun attach(filesDir: File) {
        file = File(filesDir, "qobuz-keys.json")
    }

    /** The keys kept, or freshly read ones when there are none. Throws when the web player can't be read. */
    suspend fun current(): QobuzKeys = keys ?: lock.withLock {
        keys ?: (load() ?: fetch()).also { keys = it }
    }

    /**
     * Read the keys again, unless someone already did since [stale] was handed
     * out: a run of calls all failing on the same old keys reads the web
     * player once, not once each.
     */
    suspend fun refresh(stale: QobuzKeys): QobuzKeys = lock.withLock {
        val now = keys
        if (now != null && now != stale) return now
        fetch(known = stale).also { keys = it }
    }

    /**
     * Look for a new web player once a day: Qobuz retires keys, and a stream
     * shouldn't be the first to find out. Its new script is read only on an
     * unmetered link; on another the look waits for the next sync.
     */
    suspend fun recheck() {
        val known = keys ?: load() ?: return
        if (System.currentTimeMillis() - known.checkedAtMs < RECHECK_MS) return
        lock.withLock { fetch(known, scriptAllowed = Connectivity.isUnmeteredNow()).also { keys = it } }
    }

    /** [secret] signed a request Qobuz took: it goes first from now on. */
    fun worked(secret: String) {
        val now = keys ?: return
        if (now.secrets.firstOrNull() == secret) return
        val reordered = now.copy(secrets = listOf(secret) + (now.secrets - secret))
        keys = reordered
        save(reordered)
    }

    private fun load(): QobuzKeys? = runCatching {
        file?.takeIf { it.exists() }?.readText()?.let { serverJson.decodeFromString<QobuzKeys>(it) }
    }.getOrNull()?.takeIf { it.appId.isNotBlank() && it.secrets.isNotEmpty() }

    private fun save(keys: QobuzKeys) {
        runCatching { file?.writeText(serverJson.encodeToString(QobuzKeys.serializer(), keys)) }
            .onFailure { Log.w(TAG, "keys not kept: ${it.logName()}") }
    }

    /**
     * The keys in the web player's current script: [known]'s when it is the
     * script they came from, or when the web player can't be read.
     */
    private suspend fun fetch(known: QobuzKeys? = null, scriptAllowed: Boolean = true): QobuzKeys {
        val http = NetworkGate.httpClient { expectSuccess = false }
        try {
            val page = http.get(LOGIN_PAGE) { header("User-Agent", BROWSER) }
            if (!page.status.isSuccess()) throw QobuzException("The Qobuz web player answered ${page.status.value}", page.status.value)
            val bundlePath = BUNDLE.find(page.bodyAsText())?.groupValues?.get(1)
                ?: throw QobuzException("The Qobuz web player has changed: its script wasn't found", null)
            if (known != null && (bundlePath == known.bundle || !scriptAllowed)) {
                if (bundlePath != known.bundle) return known
                return known.copy(checkedAtMs = System.currentTimeMillis()).also { save(it) }
            }
            val bundle = http.get(PLAYER_HOST + bundlePath) { header("User-Agent", BROWSER) }
            if (!bundle.status.isSuccess()) throw QobuzException("The Qobuz web player answered ${bundle.status.value}", bundle.status.value)
            val keys = parse(bundle.bodyAsText()).copy(bundle = bundlePath, checkedAtMs = System.currentTimeMillis())
            Log.i(TAG, "keys read from the web player: ${keys.secrets.size} secrets${if (keys.sameKeys(known)) ", unchanged" else ""}")
            save(keys)
            return keys
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (known == null) throw e
            Log.w(TAG, "web player not read, keys kept: ${e.logName()}")
            return known
        } finally {
            http.close()
        }
    }

    private fun QobuzKeys.sameKeys(other: QobuzKeys?) =
        other != null && appId == other.appId && privateKey == other.privateKey && secrets.toSet() == other.secrets.toSet()

    /** The keys in the web player's script [js] — see [QobuzKeys]. Throws when the script no longer has them where expected. */
    internal fun parse(js: String): QobuzKeys {
        val appId = APP_ID.find(js)?.groupValues?.get(1)
            ?: throw QobuzException("The Qobuz web player has changed: no app id found", null)
        val privateKey = PRIVATE_KEY.find(js)?.groupValues?.get(1).orEmpty()
        val seeds = LinkedHashMap<String, String>()
        for (match in SEED.findAll(js)) seeds[match.groupValues[2]] = match.groupValues[1]
        if (seeds.isEmpty()) throw QobuzException("The Qobuz web player has changed: no secrets found", null)
        val zones = seeds.keys.joinToString("|") { zone -> zone.replaceFirstChar { it.uppercase() } }
        val parts = seeds.mapValues { (_, seed) -> StringBuilder(seed) }
        Regex("""name:"\w+/($zones)",info:"([\w=]+)",extras:"([\w=]+)"""").findAll(js).forEach { match ->
            parts[match.groupValues[1].lowercase()]?.append(match.groupValues[2])?.append(match.groupValues[3])
        }
        val secrets = productionFirst(js, seeds.keys).mapNotNull { zone ->
            val joined = parts.getValue(zone).toString()
            if (joined.length <= SECRET_TAIL) return@mapNotNull null
            runCatching { String(Base64.getDecoder().decode(joined.dropLast(SECRET_TAIL)), Charsets.UTF_8) }
                .getOrNull()?.takeIf { SECRET_SHAPE.matches(it) }
        }.distinct()
        if (secrets.isEmpty()) throw QobuzException("The Qobuz web player has changed: its secrets don't read", null)
        return QobuzKeys(appId, privateKey, secrets)
    }

    /**
     * The zones in the order to try their secrets: the one the web player's
     * production build uses first. Its choice is the last seed named where it
     * picks one by environment; the rest follow as found.
     */
    private fun productionFirst(js: String, zones: Collection<String>): List<String> {
        val at = js.indexOf("initialization=function(){")
        val production = if (at < 0) null else {
            ZONE_USE.findAll(js.substring(at, minOf(js.length, at + CHOOSER_SPAN))).lastOrNull()?.groupValues?.get(1)
        }
        return listOfNotNull(production?.takeIf { it in zones }) + zones.filter { it != production }
    }

    private const val TAG = "LobuzSync"
    private const val PLAYER_HOST = "https://play.qobuz.com"
    private const val LOGIN_PAGE = "$PLAYER_HOST/login"
    private const val BROWSER = "Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0 Safari/537.36"

    /** Each secret is base64 with this many characters of padding after it. */
    private const val SECRET_TAIL = 44
    private const val CHOOSER_SPAN = 800
    private const val RECHECK_MS = 24 * 60 * 60_000L

    private val BUNDLE = Regex("""<script src="(/resources/[\w.\-]+/bundle\.js)"""")
    private val APP_ID = Regex("""production:\{api:\{appId:"(\d{9})"""")
    private val PRIVATE_KEY = Regex("""privateKey:\s*"([A-Za-z0-9]{6,30})"""")
    private val SEED = Regex("""[a-z]\.initialSeed\("([\w=]+)",window\.utimezone\.([a-z]+)\)""")
    private val ZONE_USE = Regex("""utimezone\.([a-z]+)""")
    private val SECRET_SHAPE = Regex("[0-9a-f]{32}")
}
