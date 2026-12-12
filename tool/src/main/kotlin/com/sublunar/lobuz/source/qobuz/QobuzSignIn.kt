package com.sublunar.lobuz.source.qobuz

import com.sublunar.lobuz.data.MusicSource
import com.sublunar.lobuz.data.SourceKind
import com.sublunar.lobuz.data.newSourceId
import com.sublunar.lobuz.log.Log
import com.sublunar.lobuz.log.logName
import com.sublunar.lobuz.source.ServerHttp
import com.sublunar.lobuz.source.serverJson
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
import java.net.Inet4Address
import java.net.InetAddress
import java.net.NetworkInterface
import java.net.ServerSocket
import java.net.Socket
import java.net.URLDecoder
import java.net.URLEncoder
import java.security.SecureRandom
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking

/**
 * Signing in to Qobuz, which only its own web page does now: Qobuz retired the
 * password login in April 2026. Its page sends the browser back with a code,
 * and the code, with the web player's private key, buys the account's token.
 */
object QobuzSignIn {

    /** What a sign-in came to: the account as a source, or why not. */
    sealed interface Outcome {
        data class SignedIn(val source: MusicSource, val previewsOnly: Boolean) : Outcome
        data class Failed(val reason: String) : Outcome
    }

    /** Where to send someone to sign in, to come back to [returnTo] with a code. */
    suspend fun signInPage(returnTo: String): String {
        val keys = QobuzKeyStore.current()
        return "https://www.qobuz.com/signin/oauth?ext_app_id=${keys.appId}&redirect_url=${URLEncoder.encode(returnTo, "UTF-8")}"
    }

    /** The account a code from Qobuz's sign-in page stands for. */
    suspend fun withCode(code: String): Outcome {
        val http = ServerHttp()
        try {
            val keys = QobuzKeyStore.current()
            val answer = serverJson.decodeFromString<QobuzOAuthToken>(
                QobuzApi(http, null).get("oauth/callback", listOf("code" to code, "private_key" to keys.privateKey)),
            )
            val token = answer.token ?: answer.userAuthToken
                ?: return Outcome.Failed("Qobuz didn't hand over a sign-in for that code.")
            return withToken(token)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.i(TAG, "Qobuz sign-in code not taken: ${e.logName()}")
            return Outcome.Failed(reasonFor(e, "That code wasn't taken. Codes work once and soon expire: sign in again."))
        } finally {
            http.close()
        }
    }

    /** The account [token] signs in as. */
    suspend fun withToken(token: String): Outcome {
        val http = ServerHttp()
        try {
            val login = serverJson.decodeFromString<QobuzLogin>(
                QobuzApi(http, token).postForm("user/login", query = listOf("extra" to "partner")),
            )
            val user = login.user?.takeIf { it.id != 0L }
                ?: return Outcome.Failed("Qobuz didn't say whose account that is.")
            val source = MusicSource(
                id = newSourceId(),
                kind = SourceKind.QOBUZ,
                name = "Qobuz",
                baseUrl = QOBUZ_SITE,
                username = user.displayName ?: user.login.orEmpty(),
                token = login.userAuthToken ?: token,
                userId = user.id.toString(),
            )
            val streams = user.credential?.parameters != null
            Log.i(TAG, "Qobuz signed in${if (streams) "" else ", previews only"}")
            return Outcome.SignedIn(source, previewsOnly = !streams)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.i(TAG, "Qobuz token not taken: ${e.logName()}")
            return Outcome.Failed(reasonFor(e, "Qobuz didn't take that sign-in."))
        } finally {
            http.close()
        }
    }

    private fun reasonFor(e: Exception, refused: String): String = when {
        e is QobuzException && e.refusedLogin -> refused
        e is QobuzException -> e.message ?: refused
        e is IOException -> "Couldn't reach Qobuz. Check this phone's connection."
        else -> refused
    }

    private const val TAG = "LobuzSync"
    internal const val QOBUZ_SITE = "https://www.qobuz.com"
}

/**
 * A page this phone serves on its Wi-Fi address while the sign-in screen is up,
 * for a computer or another phone on the same network to sign in from: the
 * Light Phone has no browser, and nothing can be pasted into a tool.
 *
 * Its button opens Qobuz's sign-in, which comes back here with a code. Should
 * Qobuz refuse to send anyone to an address like this one, the page takes the
 * address its sign-in landed on instead, pasted — or the code, or a token.
 *
 * The address carries a random key, so only whoever was shown it can use it.
 */
internal class QobuzSignInServer(private val signIn: suspend (QobuzCredential) -> QobuzSignIn.Outcome) {
    private var socket: ServerSocket? = null
    private val key = ByteArray(5).also(SecureRandom()::nextBytes).joinToString("") { "%02x".format(it) }
    private var root = ""

    /** The page's address, or null when this phone has no Wi-Fi address to serve it from. */
    fun start(): String? {
        stop()
        val ip = wifiAddress() ?: return null
        val server = try {
            // Every address, not the Wi-Fi one alone, so a port forwarded to
            // this phone's loopback (adb, the emulator) reaches it too. The key
            // in the path keeps it to whoever was shown the address.
            ServerSocket(0, BACKLOG)
        } catch (e: IOException) {
            Log.w(TAG, "sign-in page not served: ${e.logName()}")
            return null
        }
        socket = server
        root = "http://${ip.hostAddress}:${server.localPort}/$key"
        Thread({ accept(server) }, "qobuz-sign-in").apply { isDaemon = true }.start()
        return root
    }

    fun stop() {
        runCatching { socket?.close() }
        socket = null
    }

    private fun accept(server: ServerSocket) {
        while (!server.isClosed) {
            val client = try {
                server.accept()
            } catch (_: IOException) {
                return
            }
            Thread({ client.use { serve(it) } }, "qobuz-sign-in-page").apply { isDaemon = true }.start()
        }
    }

    private fun serve(client: Socket) {
        runCatching {
            client.soTimeout = READ_TIMEOUT_MS
            val head = readHead(client.getInputStream()) ?: return
            val target = head.substringBefore("\r\n").split(' ').getOrNull(1) ?: return
            // The address the browser reached this page at, which is where Qobuz
            // sends it back to: the phone's Wi-Fi address, or a forwarded port.
            val host = head.split("\r\n").firstOrNull { it.startsWith("Host:", ignoreCase = true) }
                ?.substringAfter(':')?.trim()?.takeIf { HOST.matches(it) }
            val path = target.substringBefore('?')
            val query = parseQuery(target.substringAfter('?', ""))
            val page = when (path) {
                "/$key", "/$key/" -> startPage(host?.let { "http://$it/$key" } ?: root)
                "/$key/callback" -> {
                    val code = query["code_autorisation"] ?: query["code"]
                    if (code.isNullOrBlank()) resultPage(QobuzSignIn.Outcome.Failed("Qobuz came back without a code. Try again.")) else finish(QobuzCredential.Code(code))
                }
                "/$key/paste" -> finish(credentialIn(query["value"].orEmpty()))
                else -> null
            }
            respond(client, page)
        }.onFailure { Log.w(TAG, "sign-in page failed: ${it.logName()}") }
    }

    private fun finish(credential: QobuzCredential?): String {
        credential ?: return resultPage(QobuzSignIn.Outcome.Failed("Paste the whole address the sign-in landed on, or the code in it."))
        return resultPage(runBlocking { signIn(credential) })
    }

    /** Whatever was pasted: an address with the code in it, the code alone, or a token. */
    private fun credentialIn(pasted: String): QobuzCredential? {
        val text = pasted.trim()
        if (text.isEmpty()) return null
        val query = parseQuery(text.substringAfter('?', ""))
        (query["code_autorisation"] ?: query["code"])?.takeIf { it.isNotBlank() }?.let { return QobuzCredential.Code(it) }
        if (text.contains("://")) return null
        return QobuzCredential.CodeOrToken(text)
    }

    private fun startPage(here: String): String {
        val signIn = runCatching { runBlocking { QobuzSignIn.signInPage("$here/callback") } }.getOrNull()
            ?: return page(
                "Couldn't reach Qobuz",
                "<p>The phone couldn't read what Qobuz's sign-in needs. Check its connection, then reload this page.</p>",
            )
        return page(
            "Sign in to Qobuz",
            """
            <p>Sign in with your Qobuz account to listen on your Light Phone.</p>
            <p><a class="button" href="${html(signIn)}">Sign in with Qobuz</a></p>
            <p class="small">After signing in you come back here. If you land on a page that doesn't load instead,
            copy that page's whole address from the address bar and paste it here:</p>
            <form action="/$key/paste" method="get">
              <input name="value" autocomplete="off" placeholder="Address, code or token">
              <button>Continue</button>
            </form>
            """.trimIndent(),
        )
    }

    private fun resultPage(outcome: QobuzSignIn.Outcome): String = when (outcome) {
        is QobuzSignIn.Outcome.SignedIn -> page(
            "Signed in",
            "<p>Lobuz has your Qobuz library now: look at your phone. You can close this page.</p>" +
                if (outcome.previewsOnly) "<p class=\"small\">This account has no streaming subscription, so only 30-second previews will play.</p>" else "",
        )
        is QobuzSignIn.Outcome.Failed -> page(
            "Not signed in",
            "<p>${html(outcome.reason)}</p><p><a class=\"button\" href=\"/$key/\">Start again</a></p>",
        )
    }

    private fun page(title: String, body: String): String = """
        <!doctype html><html><head><meta charset="utf-8">
        <meta name="viewport" content="width=device-width, initial-scale=1">
        <title>Lobuz · ${html(title)}</title>
        <style>
          body { font: 18px/1.5 system-ui, sans-serif; max-width: 34em; margin: 3em auto; padding: 0 1em; background: #000; color: #fff; }
          h1 { font-weight: 500; }
          a.button, button { display: inline-block; background: #fff; color: #000; padding: .6em 1.2em; border: 0; border-radius: .4em; text-decoration: none; font: inherit; cursor: pointer; }
          input { font: inherit; width: 100%; box-sizing: border-box; padding: .5em; margin: .5em 0; }
          .small { color: #aaa; font-size: 15px; }
        </style></head>
        <body><h1>${html(title)}</h1>$body</body></html>
    """.trimIndent()

    private fun respond(client: Socket, content: String?) {
        val (status, body) = if (content == null) "404 Not Found" to page("Not here", "<p>This sign-in page has moved: use the address on your phone.</p>") else "200 OK" to content
        val bytes = body.toByteArray(Charsets.UTF_8)
        val out = client.getOutputStream()
        out.write(
            ("HTTP/1.1 $status\r\nContent-Type: text/html; charset=utf-8\r\nContent-Length: ${bytes.size}\r\n" +
                "Cache-Control: no-store\r\nReferrer-Policy: no-referrer\r\nConnection: close\r\n\r\n").toByteArray(Charsets.ISO_8859_1),
        )
        out.write(bytes)
        out.flush()
    }

    private fun readHead(input: InputStream): String? {
        val head = ByteArrayOutputStream()
        var matched = 0
        while (head.size() < MAX_HEAD_BYTES) {
            val b = input.read()
            if (b < 0) return null
            head.write(b)
            matched = if (b == END_OF_HEAD[matched].code) matched + 1 else if (b == '\r'.code) 1 else 0
            if (matched == END_OF_HEAD.length) return head.toString(Charsets.ISO_8859_1.name())
        }
        return null
    }

    private fun parseQuery(query: String): Map<String, String> =
        query.split('&').filter { it.isNotEmpty() }.associate { part ->
            val name = part.substringBefore('=')
            val value = part.substringAfter('=', "")
            decode(name) to decode(value)
        }

    private fun decode(text: String): String = runCatching { URLDecoder.decode(text, "UTF-8") }.getOrDefault(text)

    private fun html(text: String): String =
        text.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;")

    private companion object {
        const val TAG = "LobuzSync"
        const val BACKLOG = 8
        const val READ_TIMEOUT_MS = 15_000
        const val MAX_HEAD_BYTES = 16 * 1024
        const val END_OF_HEAD = "\r\n\r\n"
        val HOST = Regex("""[A-Za-z0-9.\-]+(:\d{1,5})?""")
    }
}

/** What the sign-in page was given. */
internal sealed interface QobuzCredential {
    data class Code(val code: String) : QobuzCredential

    /** Pasted on its own, which could be either: tried as a code first. */
    data class CodeOrToken(val text: String) : QobuzCredential
}

/** This phone's address on its Wi-Fi network, where a computer beside it can reach it. */
internal fun wifiAddress(): InetAddress? {
    val interfaces = runCatching { NetworkInterface.getNetworkInterfaces()?.toList() }.getOrNull().orEmpty()
        .filter { runCatching { it.isUp && !it.isLoopback }.getOrDefault(false) }
    val ranked = interfaces.sortedBy { if (it.name.startsWith("wlan")) 0 else 1 }
    return ranked.firstNotNullOfOrNull { iface ->
        iface.inetAddresses.toList().firstOrNull { it is Inet4Address && it.isSiteLocalAddress }
    }
}
