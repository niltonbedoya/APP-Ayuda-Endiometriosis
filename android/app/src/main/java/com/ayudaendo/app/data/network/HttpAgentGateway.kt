package com.ayudaendo.app.data.network

import com.ayudaendo.app.domain.consent.ConsentPolicy
import com.ayudaendo.app.domain.port.AgentGateway
import com.ayudaendo.app.domain.port.ConsentRepository
import com.ayudaendo.app.domain.port.GatewayFailure
import com.ayudaendo.app.domain.port.GatewayResult
import com.ayudaendo.shared.model.AgentJson
import com.ayudaendo.shared.model.AgentRequest
import com.ayudaendo.shared.model.AgentRequestType
import com.ayudaendo.shared.model.AgentResponse
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.SocketTimeoutException
import java.net.URL

/** Where the anonymous install token from `/v1/install` is kept (the encrypted database in production). */
interface InstallTokenStore {
    suspend fun get(): String?

    suspend fun save(token: String)

    suspend fun clear()
}

data class HttpReply(val status: Int, val body: String)

/** One blocking HTTP POST. Transport problems are thrown as [IOException]; any HTTP status is a reply. */
fun interface HttpTransport {
    fun post(url: String, headers: Map<String, String>, body: ByteArray?, readTimeoutMs: Int): HttpReply
}

/** The reply was larger than the client accepts. */
class OversizedResponseException : IOException("response body too large")

/** [HttpTransport] on the platform's `HttpURLConnection`: no extra dependency. Bodies are read as UTF-8, capped. */
class UrlConnectionTransport(
    private val connectTimeoutMs: Int = 15_000,
    private val maxBodyBytes: Int = 512 * 1024,
) : HttpTransport {
    override fun post(url: String, headers: Map<String, String>, body: ByteArray?, readTimeoutMs: Int): HttpReply {
        val connection = URL(url).openConnection() as HttpURLConnection
        try {
            connection.requestMethod = "POST"
            connection.connectTimeout = connectTimeoutMs
            connection.readTimeout = readTimeoutMs
            connection.useCaches = false
            connection.instanceFollowRedirects = false
            headers.forEach { (name, value) -> connection.setRequestProperty(name, value) }
            val payload = body ?: ByteArray(0)
            connection.doOutput = true
            connection.setFixedLengthStreamingMode(payload.size)
            connection.outputStream.use { it.write(payload) }
            val status = connection.responseCode
            val stream = if (status >= HttpURLConnection.HTTP_BAD_REQUEST) connection.errorStream else connection.inputStream
            return HttpReply(status, stream?.use { it.readCapped() }.orEmpty())
        } finally {
            connection.disconnect()
        }
    }

    private fun InputStream.readCapped(): String {
        val out = ByteArrayOutputStream()
        val buffer = ByteArray(8 * 1024)
        while (true) {
            val read = read(buffer)
            if (read < 0) break
            if (out.size() + read > maxBodyBytes) throw OversizedResponseException()
            out.write(buffer, 0, read)
        }
        return out.toByteArray().decodeToString()
    }
}

/**
 * Client of the edge gateway (`edge/README.md`). It calls `/v1/install` once, keeps the token in [tokens] and
 * sends it as a bearer token; a rejected token is replaced once. Every failure becomes a typed
 * [GatewayResult.Failure]: nothing from the server or a model reaches the screen as text.
 *
 * [consents] is read before every exchange, the install included: without the current consent (v5), or when it
 * cannot be read, nothing is sent and the result is [GatewayFailure.UNAVAILABLE]. The use cases check it too; this is
 * the network layer's own guard.
 */
class HttpAgentGateway(
    baseUrl: String,
    private val tokens: InstallTokenStore,
    private val consents: ConsentRepository,
    private val transport: HttpTransport = UrlConnectionTransport(),
    private val io: CoroutineDispatcher = Dispatchers.IO,
) : AgentGateway {
    private val base = baseUrl.trim().trimEnd('/')
    private val installLock = Mutex()

    override suspend fun send(request: AgentRequest): GatewayResult {
        if (!hasCurrentConsent()) return GatewayResult.Failure(GatewayFailure.UNAVAILABLE)
        if (base.isEmpty()) return GatewayResult.Failure(GatewayFailure.UNAVAILABLE)
        return try {
            exchange(request)
        } catch (e: CancellationException) {
            throw e
        } catch (_: SocketTimeoutException) {
            GatewayResult.Failure(GatewayFailure.TIMEOUT)
        } catch (_: OversizedResponseException) {
            GatewayResult.Failure(GatewayFailure.MALFORMED)
        } catch (_: IOException) {
            GatewayResult.Failure(GatewayFailure.OFFLINE)
        } catch (_: Exception) {
            // E.g. the encrypted token store cannot be opened right now. Not logged: messages may name local files.
            GatewayResult.Failure(GatewayFailure.UNAVAILABLE)
        }
    }

    /** A failed read counts as no consent: nothing is sent. */
    private suspend fun hasCurrentConsent(): Boolean = try {
        ConsentPolicy.isCurrent(consents.observe().first())
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        false
    }

    private suspend fun exchange(request: AgentRequest): GatewayResult {
        val body = AgentJson.json.encodeToString(AgentRequest.serializer(), request).encodeToByteArray()
        val timeout = if (request.type in PLANNER_TYPES) PLANNER_READ_TIMEOUT_MS else DEFAULT_READ_TIMEOUT_MS
        var token = when (val installed = currentToken()) {
            is Token.Ready -> installed.value
            is Token.Missing -> return GatewayResult.Failure(installed.reason)
        }
        var reply = post("/v1/agent", body, timeout, token)
        if (reply.status == HttpURLConnection.HTTP_UNAUTHORIZED) {
            // The signing secret was rotated or the token is stale: forget it and install again, once.
            forget(token)
            token = when (val installed = currentToken()) {
                is Token.Ready -> installed.value
                is Token.Missing -> return GatewayResult.Failure(installed.reason)
            }
            reply = post("/v1/agent", body, timeout, token)
        }
        return if (reply.status == HttpURLConnection.HTTP_OK) decode(reply.body, request.type) else GatewayResult.Failure(statusFailure(reply.status))
    }

    private sealed interface Token {
        data class Ready(val value: String) : Token

        data class Missing(val reason: GatewayFailure) : Token
    }

    /** Clears [rejected] only if it is still stored: a concurrent request may already have replaced it. */
    private suspend fun forget(rejected: String) = installLock.withLock {
        if (tokens.get() == rejected) tokens.clear()
    }

    /** The stored token, or a fresh one from `/v1/install` (one install at a time). */
    private suspend fun currentToken(): Token = installLock.withLock {
        tokens.get()?.let { return@withLock Token.Ready(it) }
        val reply = withContext(io) { transport.post("$base/v1/install", emptyMap(), null, DEFAULT_READ_TIMEOUT_MS) }
        if (reply.status != HttpURLConnection.HTTP_CREATED && reply.status != HttpURLConnection.HTTP_OK) {
            return@withLock Token.Missing(statusFailure(reply.status))
        }
        val token = try {
            (AgentJson.json.parseToJsonElement(reply.body) as? JsonObject)?.get("install_token")?.let { it as? JsonPrimitive }
                ?.takeIf { it.isString }?.content
        } catch (_: IllegalArgumentException) {
            null
        }
        if (token.isNullOrBlank() || token.any { it.isWhitespace() }) return@withLock Token.Missing(GatewayFailure.MALFORMED)
        tokens.save(token)
        Token.Ready(token)
    }

    private suspend fun post(path: String, body: ByteArray, timeoutMs: Int, token: String): HttpReply = withContext(io) {
        transport.post(
            "$base$path",
            mapOf("Authorization" to "Bearer $token", "Content-Type" to JSON_UTF8, "Accept" to "application/json"),
            body,
            timeoutMs,
        )
    }

    private fun decode(body: String, type: AgentRequestType): GatewayResult = try {
        val response = AgentJson.json.decodeFromString(AgentResponse.serializer(), body)
        if (response.requestType == type) GatewayResult.Success(response) else GatewayResult.Failure(GatewayFailure.MALFORMED)
    } catch (_: IllegalArgumentException) {
        // Broken JSON (SerializationException) or an envelope that breaks the shared contract rules.
        GatewayResult.Failure(GatewayFailure.MALFORMED)
    } catch (_: IllegalStateException) {
        GatewayResult.Failure(GatewayFailure.MALFORMED)
    }

    private fun statusFailure(status: Int): GatewayFailure = when {
        status == TOO_MANY_REQUESTS || status >= HttpURLConnection.HTTP_INTERNAL_ERROR -> GatewayFailure.UNAVAILABLE
        status >= HttpURLConnection.HTTP_BAD_REQUEST -> GatewayFailure.REJECTED
        else -> GatewayFailure.MALFORMED
    }

    companion object {
        /** The edge allows planner requests up to 120 s; the app waits a little longer so it gets the fallback envelope. */
        const val PLANNER_READ_TIMEOUT_MS: Int = 130_000

        /** Other routes answer within 30 s. */
        const val DEFAULT_READ_TIMEOUT_MS: Int = 40_000

        private const val TOO_MANY_REQUESTS = 429
        private const val JSON_UTF8 = "application/json; charset=utf-8"
        private val PLANNER_TYPES = setOf(AgentRequestType.NUTRITION_PLAN, AgentRequestType.NUTRITION_REPLACE)
    }
}
