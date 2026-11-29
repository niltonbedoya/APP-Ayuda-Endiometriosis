package com.ayudaendo.app.data

import com.ayudaendo.app.data.network.HttpAgentGateway
import com.ayudaendo.app.data.network.HttpReply
import com.ayudaendo.app.data.network.HttpTransport
import com.ayudaendo.app.data.network.InstallTokenStore
import com.ayudaendo.app.data.network.OversizedResponseException
import com.ayudaendo.app.domain.consent.ConsentPolicy
import com.ayudaendo.app.domain.model.ConsentRecord
import com.ayudaendo.app.domain.port.GatewayFailure
import com.ayudaendo.app.domain.port.GatewayResult
import com.ayudaendo.app.fakes.FakeConsentRepository
import com.ayudaendo.app.fakes.completed
import com.ayudaendo.app.fakes.samplePlan
import com.ayudaendo.shared.model.AgentJson
import com.ayudaendo.shared.model.AgentRequest
import com.ayudaendo.shared.model.AgentRequestType
import com.ayudaendo.shared.model.AgentResponse
import com.ayudaendo.shared.model.FlowLevel
import com.ayudaendo.shared.model.CheckIn
import com.ayudaendo.shared.model.nutritionPlanRequest
import com.ayudaendo.shared.model.nutritionReplaceRequest
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException
import java.net.ConnectException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.time.Instant

class FakeTokenStore(var token: String? = null) : InstallTokenStore {
    var saves = 0

    override suspend fun get(): String? = token

    override suspend fun save(token: String) {
        saves++
        this.token = token
    }

    override suspend fun clear() {
        token = null
    }
}

/** One recorded exchange. */
data class Exchange(val url: String, val headers: Map<String, String>, val body: String?, val readTimeoutMs: Int)

/** Scripted transport: each call pops the next reply (or throws it). Never touches the network. */
class ScriptedTransport(vararg replies: Any) : HttpTransport {
    private val script = ArrayDeque(replies.toList())
    val exchanges = mutableListOf<Exchange>()

    override fun post(url: String, headers: Map<String, String>, body: ByteArray?, readTimeoutMs: Int): HttpReply {
        exchanges += Exchange(url, headers, body?.decodeToString(), readTimeoutMs)
        return when (val next = script.removeFirst()) {
            is HttpReply -> next
            is IOException -> throw next
            else -> error("bad script entry $next")
        }
    }
}

private const val BASE = "http://10.0.2.2:8787"
private val INSTALLED = HttpReply(201, """{"install_token":"tok-1"}""")
private val CHECK_IN = CheckIn(3, 4, 1, FlowLevel.LIGHT)

private fun okBody(type: AgentRequestType = AgentRequestType.NUTRITION_PLAN): String =
    AgentJson.json.encodeToString(AgentResponse.serializer(), completed(type, samplePlan()))

class HttpAgentGatewayTest {
    private val tokens = FakeTokenStore()
    private val consents = FakeConsentRepository(ConsentRecord(ConsentPolicy.CURRENT_VERSION, Instant.EPOCH))
    private val planRequest: AgentRequest = nutritionPlanRequest(CHECK_IN, batchCooking = true)

    private fun gateway(transport: HttpTransport, base: String = BASE, dispatcher: kotlinx.coroutines.CoroutineDispatcher) =
        HttpAgentGateway(base, tokens, consents, transport, dispatcher)

    /** M6: with a stored v4 consent (or none, or an unreadable one) nothing reaches the edge, not even `/v1/install`. */
    @Test
    fun withAVersion4ConsentNothingIsSentUntilVersion5IsAccepted() = runTest {
        val transport = ScriptedTransport(INSTALLED, HttpReply(200, okBody()))
        val gateway = gateway(transport, dispatcher = StandardTestDispatcher(testScheduler))

        consents.record.value = ConsentRecord(4, Instant.EPOCH)
        assertEquals(GatewayResult.Failure(GatewayFailure.UNAVAILABLE), gateway.send(planRequest))
        consents.record.value = null
        assertEquals(GatewayResult.Failure(GatewayFailure.UNAVAILABLE), gateway.send(planRequest))
        consents.record.value = ConsentRecord(5, Instant.EPOCH)
        consents.failOnRead = true
        assertEquals(GatewayResult.Failure(GatewayFailure.UNAVAILABLE), gateway.send(planRequest))
        assertEquals("nothing reached the edge", emptyList<Exchange>(), transport.exchanges)
        assertEquals(0, tokens.saves)

        consents.failOnRead = false
        assertTrue(gateway.send(planRequest) is GatewayResult.Success)
        assertEquals(listOf("$BASE/v1/install", "$BASE/v1/agent"), transport.exchanges.map { it.url })
    }

    @Test
    fun installsOnceThenSendsTheRequestWithTheBearerTokenAsJson() = runTest {
        val transport = ScriptedTransport(INSTALLED, HttpReply(200, okBody()), HttpReply(200, okBody()))
        val gateway = gateway(transport, dispatcher = StandardTestDispatcher(testScheduler))

        val first = gateway.send(planRequest)
        gateway.send(planRequest)

        assertTrue(first is GatewayResult.Success)
        assertEquals(listOf("$BASE/v1/install", "$BASE/v1/agent", "$BASE/v1/agent"), transport.exchanges.map { it.url })
        assertEquals("tok-1", tokens.token)
        assertEquals(1, tokens.saves)
        val agent = transport.exchanges[1]
        assertEquals("Bearer tok-1", agent.headers["Authorization"])
        assertEquals("application/json; charset=utf-8", agent.headers["Content-Type"])
        assertEquals(AgentJson.json.encodeToString(AgentRequest.serializer(), planRequest), agent.body)
        assertFalse("the check-in carries no onset nor checklist (WEL-1)", agent.body!!.contains("pain_onset") || agent.body!!.contains("symptoms"))
        assertNull("no Origin: the edge refuses browser requests", agent.headers.keys.firstOrNull { it.equals("origin", ignoreCase = true) })
        assertNull("install sends no body", transport.exchanges[0].body)
    }

    @Test
    fun plannerRequestsWaitAtLeast130Seconds() = runTest {
        val replace = nutritionReplaceRequest(samplePlan(), 1, 0, "sin lácteos", CHECK_IN)
        val transport = ScriptedTransport(INSTALLED, HttpReply(200, okBody()), HttpReply(200, okBody(AgentRequestType.NUTRITION_REPLACE)))
        val gateway = gateway(transport, dispatcher = StandardTestDispatcher(testScheduler))

        gateway.send(planRequest)
        gateway.send(replace)

        assertTrue(transport.exchanges.drop(1).all { it.readTimeoutMs >= 130_000 })
    }

    @Test
    fun anExpiredTokenIsReplacedOnceAndTheRequestRetried() = runTest {
        tokens.token = "stale"
        val transport = ScriptedTransport(HttpReply(401, """{"error":"unauthorized"}"""), INSTALLED, HttpReply(200, okBody()))

        val result = gateway(transport, dispatcher = StandardTestDispatcher(testScheduler)).send(planRequest)

        assertTrue(result is GatewayResult.Success)
        assertEquals("Bearer tok-1", transport.exchanges.last().headers["Authorization"])
        assertEquals("tok-1", tokens.token)
    }

    @Test
    fun aLate401KeepsATokenAnotherRequestAlreadyReplaced() = runTest {
        tokens.token = "stale"
        val scripted = ScriptedTransport(HttpReply(401, """{"error":"unauthorized"}"""), HttpReply(200, okBody()))
        // While the stale token is being rejected, a concurrent request has already installed a fresh one.
        val transport = HttpTransport { url, headers, body, timeout ->
            scripted.post(url, headers, body, timeout).also { if (it.status == 401) tokens.token = "tok-fresh" }
        }

        val result = gateway(transport, dispatcher = StandardTestDispatcher(testScheduler)).send(planRequest)

        assertTrue(result is GatewayResult.Success)
        assertEquals("no second install", listOf("$BASE/v1/agent", "$BASE/v1/agent"), scripted.exchanges.map { it.url })
        assertEquals("Bearer tok-fresh", scripted.exchanges.last().headers["Authorization"])
        assertEquals("tok-fresh", tokens.token)
    }

    @Test
    fun aSecondUnauthorizedIsRejectedWithoutLooping() = runTest {
        tokens.token = "stale"
        val unauthorized = HttpReply(401, """{"error":"unauthorized"}""")
        val transport = ScriptedTransport(unauthorized, INSTALLED, unauthorized)

        assertEquals(GatewayResult.Failure(GatewayFailure.REJECTED), gateway(transport, dispatcher = StandardTestDispatcher(testScheduler)).send(planRequest))
        assertEquals(3, transport.exchanges.size)
    }

    @Test
    fun everyHttpFailureMapsToATypedResult() = runTest {
        val cases = listOf(
            HttpReply(400, """{"error":"invalid_request","issues":["checkin:custom"]}""") to GatewayFailure.REJECTED,
            HttpReply(413, """{"error":"payload_too_large"}""") to GatewayFailure.REJECTED,
            HttpReply(429, """{"error":"rate_limited"}""") to GatewayFailure.UNAVAILABLE,
            HttpReply(500, """{"error":"internal_error"}""") to GatewayFailure.UNAVAILABLE,
            HttpReply(503, "<html>bad gateway</html>") to GatewayFailure.UNAVAILABLE,
            HttpReply(200, "not json") to GatewayFailure.MALFORMED,
            HttpReply(200, """{"outcome":"COMPLETED"}""") to GatewayFailure.MALFORMED,
            // Valid JSON that breaks the contract: COMPLETED without provider and model.
            HttpReply(200, okBody().replace("\"provider\":\"gemini\",", "")) to GatewayFailure.MALFORMED,
            // An envelope answering a different request type.
            HttpReply(200, okBody(AgentRequestType.NUTRITION_REPLACE)) to GatewayFailure.MALFORMED,
        )
        cases.forEach { (reply, expected) ->
            tokens.token = "tok-1"
            val result = gateway(ScriptedTransport(reply), dispatcher = StandardTestDispatcher(testScheduler)).send(planRequest)
            assertEquals("status ${reply.status} ${reply.body}", GatewayResult.Failure(expected), result)
        }
    }

    @Test
    fun transportExceptionsMapToOfflineTimeoutOrMalformed() = runTest {
        val cases = listOf(
            SocketTimeoutException("read timed out") to GatewayFailure.TIMEOUT,
            ConnectException("refused") to GatewayFailure.OFFLINE,
            UnknownHostException("no dns") to GatewayFailure.OFFLINE,
            IOException("reset") to GatewayFailure.OFFLINE,
            OversizedResponseException() to GatewayFailure.MALFORMED,
        )
        cases.forEach { (error, expected) ->
            tokens.token = "tok-1"
            assertEquals(error.toString(), GatewayResult.Failure(expected), gateway(ScriptedTransport(error), dispatcher = StandardTestDispatcher(testScheduler)).send(planRequest))
        }
    }

    @Test
    fun aFailedInstallIsTypedAndStoresNoToken() = runTest {
        val down = gateway(ScriptedTransport(HttpReply(503, """{"error":"service_unavailable"}""")), dispatcher = StandardTestDispatcher(testScheduler))
        assertEquals(GatewayResult.Failure(GatewayFailure.UNAVAILABLE), down.send(planRequest))

        val garbled = gateway(ScriptedTransport(HttpReply(201, """{"token":"x"}""")), dispatcher = StandardTestDispatcher(testScheduler))
        assertEquals(GatewayResult.Failure(GatewayFailure.MALFORMED), garbled.send(planRequest))
        assertNull(tokens.token)
    }

    @Test
    fun withoutAConfiguredGatewayNothingIsSent() = runTest {
        val transport = ScriptedTransport()

        assertEquals(GatewayResult.Failure(GatewayFailure.UNAVAILABLE), gateway(transport, base = " ", dispatcher = StandardTestDispatcher(testScheduler)).send(planRequest))
        assertTrue(transport.exchanges.isEmpty())
    }
}
