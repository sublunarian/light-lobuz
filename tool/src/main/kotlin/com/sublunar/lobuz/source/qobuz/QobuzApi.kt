package com.sublunar.lobuz.source.qobuz

import com.sublunar.lobuz.data.md5Hex
import com.sublunar.lobuz.source.ServerHttp
import com.sublunar.lobuz.source.serverJson
import com.sublunar.lobuz.source.serverUrl
import io.ktor.client.HttpClient
import io.ktor.client.request.HttpRequestBuilder
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.contentType
import io.ktor.http.isSuccess
import kotlinx.coroutines.CancellationException

/**
 * Requests to Qobuz's API as its web player makes them: its app id on every
 * one, the account's token once there is one, and a signature where Qobuz asks
 * for one. Keys Qobuz no longer takes are read again from the web player and
 * the request tried once more — see [QobuzKeyStore].
 *
 * Nothing here logs a URL: the query carries the request's signature, and a
 * stream's address is a key to the music.
 */
internal class QobuzApi(private val http: ServerHttp, private val token: String?) {

    suspend fun get(path: String, params: List<Pair<String, String>> = emptyList(), quick: Boolean = false): String =
        withKeys { keys -> send(path) { client(quick).get(serverUrl(BASE, "/$path", params)) { headers(keys) } } }

    suspend fun postForm(path: String, query: List<Pair<String, String>> = emptyList(), form: List<Pair<String, String>> = emptyList()): String =
        withKeys { keys ->
            send(path) {
                client(false).post(serverUrl(BASE, "/$path", query)) {
                    headers(keys)
                    contentType(ContentType.Application.FormUrlEncoded)
                    setBody(com.sublunar.lobuz.source.queryOf(form))
                }
            }
        }

    suspend fun postJson(path: String, json: String): String =
        withKeys { keys ->
            send(path) {
                client(false).post(serverUrl(BASE, "/$path")) {
                    headers(keys)
                    contentType(ContentType.Application.Json)
                    setBody(json)
                }
            }
        }

    /**
     * A signed GET of [obj]/[method] — Qobuz's file URLs, chiefly. The
     * signature is the MD5 of the object, the method, the parameters sorted by
     * name, the time and the secret. Each of the web player's secrets is tried
     * until Qobuz takes one, which goes first from then on.
     */
    suspend fun signedGet(obj: String, method: String, params: List<Pair<String, String>>): String {
        var keys = QobuzKeyStore.current()
        repeat(2) {
            for (secret in keys.secrets) {
                val at = (System.currentTimeMillis() / 1000).toString()
                val signed = params.sortedBy { it.first }.joinToString("") { (k, v) -> k + v }
                val signature = md5Hex(obj + method + signed + at + secret)
                val query = params + listOf("request_ts" to at, "request_sig" to signature)
                val path = "$obj/$method"
                try {
                    val body = send(path) { client(false).get(serverUrl(BASE, "/$path", query)) { headers(keys) } }
                    QobuzKeyStore.worked(secret)
                    return body
                } catch (e: QobuzException) {
                    if (e.badAppId) break
                    if (!e.badSignature) throw e
                }
            }
            keys = QobuzKeyStore.refresh(keys)
        }
        throw QobuzException("Qobuz turned down every signature the web player's keys make", 400)
    }

    private fun client(quick: Boolean): HttpClient = if (quick) http.quick else http.bulk

    private fun HttpRequestBuilder.headers(keys: QobuzKeys) {
        header("X-App-Id", keys.appId)
        if (!token.isNullOrBlank()) header("X-User-Auth-Token", token)
        header("Accept", "application/json")
    }

    /** [block] with the keys kept, and once more with keys read anew when Qobuz no longer knows the app id. */
    private suspend fun withKeys(block: suspend (QobuzKeys) -> String): String {
        val keys = QobuzKeyStore.current()
        return try {
            block(keys)
        } catch (e: QobuzException) {
            if (!e.badAppId) throw e
            block(QobuzKeyStore.refresh(keys))
        }
    }

    private suspend fun send(path: String, request: suspend () -> HttpResponse): String {
        val response = request()
        val body = response.bodyAsText()
        if (response.status.isSuccess()) return body
        throw failure(path, response.status.value, body)
    }

    companion object {
        const val BASE = "https://www.qobuz.com/api.json/0.2"

        /** Qobuz's "no" for [path], with its own words where it gave them — they carry no account details. */
        fun failure(path: String, status: Int, body: String): QobuzException {
            val error = try {
                serverJson.decodeFromString<QobuzError>(body)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                null
            }
            val words = error?.message?.substringBefore(" (Root=")?.take(MESSAGE_MAX)
            return QobuzException(
                "Qobuz said $status for ${path.substringBefore('?')}${words?.let { ": $it" }.orEmpty()}",
                status,
                error?.code,
            )
        }

        private const val MESSAGE_MAX = 120
    }
}

/** Qobuz turned the request's signature down: another of the web player's secrets may be the one. */
internal val QobuzException.badSignature: Boolean
    get() = status == 400 && message.orEmpty().let { it.contains("signature", ignoreCase = true) || it.contains("secret", ignoreCase = true) }

/** Qobuz doesn't know the app id any more: the web player has a new one. */
internal val QobuzException.badAppId: Boolean
    get() = (status == 400 || status == 401) && message.orEmpty().contains("app_id", ignoreCase = true)
