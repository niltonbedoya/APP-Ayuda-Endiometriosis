package com.ayudaendo.app.data

import com.ayudaendo.app.data.network.OversizedResponseException
import com.ayudaendo.app.data.network.UrlConnectionTransport
import com.sun.net.httpserver.HttpExchange
import com.sun.net.httpserver.HttpServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Test
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.SocketTimeoutException
import kotlin.test.assertFailsWith

/** The real HttpURLConnection transport against a loopback server in the JVM: no network is used. */
class UrlConnectionTransportTest {
    private val server: HttpServer = HttpServer.create(InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0)
    private var seen: Seen? = null

    private data class Seen(val method: String, val auth: String?, val type: String?, val origin: String?, val body: String)

    private fun respond(status: Int, body: String, delayMs: Long = 0) {
        server.createContext("/") { exchange: HttpExchange ->
            seen = Seen(
                method = exchange.requestMethod,
                auth = exchange.requestHeaders.getFirst("Authorization"),
                type = exchange.requestHeaders.getFirst("Content-Type"),
                origin = exchange.requestHeaders.getFirst("Origin"),
                body = exchange.requestBody.readBytes().decodeToString(),
            )
            Thread.sleep(delayMs)
            val bytes = body.encodeToByteArray()
            exchange.sendResponseHeaders(status, bytes.size.toLong())
            exchange.responseBody.use { it.write(bytes) }
        }
        server.start()
    }

    private val url get() = "http://127.0.0.1:${server.address.port}/v1/agent"

    @After
    fun stop() = server.stop(0)

    @Test
    fun postsHeadersAndBodyAndReturnsStatusAndBody() {
        respond(200, """{"ok":true}""")

        val reply = UrlConnectionTransport().post(
            url,
            mapOf("Authorization" to "Bearer t", "Content-Type" to "application/json; charset=utf-8"),
            """{"a":"ñ"}""".encodeToByteArray(),
            readTimeoutMs = 5_000,
        )

        assertEquals(200, reply.status)
        assertEquals("""{"ok":true}""", reply.body)
        assertEquals(Seen("POST", "Bearer t", "application/json; charset=utf-8", null, """{"a":"ñ"}"""), seen)
    }

    @Test
    fun errorStatusesStillReturnTheirBody() {
        respond(429, """{"error":"rate_limited"}""")

        val reply = UrlConnectionTransport().post(url, emptyMap(), null, readTimeoutMs = 5_000)

        assertEquals(429, reply.status)
        assertEquals("""{"error":"rate_limited"}""", reply.body)
    }

    @Test
    fun aSlowServerTimesOut() {
        respond(200, "{}", delayMs = 1_500)

        assertFailsWith<SocketTimeoutException> { UrlConnectionTransport().post(url, emptyMap(), null, readTimeoutMs = 200) }
    }

    @Test
    fun anOversizedBodyIsRefused() {
        respond(200, "x".repeat(2_048))

        assertFailsWith<OversizedResponseException> { UrlConnectionTransport(maxBodyBytes = 1_024).post(url, emptyMap(), null, readTimeoutMs = 5_000) }
    }
}
