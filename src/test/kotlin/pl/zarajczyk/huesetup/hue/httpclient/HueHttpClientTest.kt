package pl.zarajczyk.huesetup.hue.httpclient

import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import java.net.HttpURLConnection
import java.net.SocketTimeoutException
import java.net.URL
import java.net.URLStreamHandler

class HueHttpClientTest {
    private val token = "test-bridge-secret"

    @Test
    fun `configures both timeouts before sending the request and disconnects on failure`() {
        var disconnected = false
        val url = URL("http", "bridge.test", -1, "/", object : URLStreamHandler() {
            override fun openConnection(url: URL) = object : HttpURLConnection(url) {
                override fun connect() = Unit
                override fun usingProxy() = false
                override fun disconnect() {
                    disconnected = true
                }

                override fun getResponseCode(): Int {
                    connectTimeout shouldBe 5_000
                    readTimeout shouldBe 10_000
                    throw SocketTimeoutException()
                }
            }
        })

        assertThrows<SocketTimeoutException> { Http.request(url, null, "GET") }
        disconnected shouldBe true
    }

    @Test
    fun `reports a timeout without exposing the URL or body from the cause`() {
        val client = HueHttpClient("bridge.test", token) { url, body, _, _ ->
            url.path shouldBe "/api/$token/schedules"
            body?.contains(token) shouldBe true
            throw SocketTimeoutException("Timed out calling $url with $body")
        }

        val error = assertThrows<HueRequestException> {
            client.v1(Method.POST, "/schedules", Any::class, mapOf("address" to "/api/$token/sensors/1/state"))
        }

        error.message shouldBe "POST V1 /schedules failed (timed out)"
        error.stackTraceToString().contains(token) shouldBe false
    }

    @Test
    fun `redacts the token from structured bridge errors`() {
        val client = HueHttpClient("bridge.test", token) { _, _, _, _ ->
            """[{"error":{"type":5,"address":"/api/$token/schedules","description":"Invalid address /api/$token"}}]"""
        }

        val error = assertThrows<HueErrorResponse> {
            client.v1(Method.GET, "/schedules", Any::class)
        }

        error.details shouldBe listOf(HueError(5, "/api/[redacted]/schedules", "Invalid address /api/[redacted]"))
        error.stackTraceToString().contains(token) shouldBe false
    }

    @Test
    fun `omits malformed response contents from diagnostics`() {
        val client = HueHttpClient("bridge.test", token) { _, _, _, headers ->
            headers["hue-application-key"] shouldBe token
            """{"token":"$token", malformed}"""
        }

        val error = assertThrows<HueRequestException> {
            client.v2(Method.GET, "/resource/device", Any::class)
        }

        error.message?.startsWith("GET V2 /resource/device failed") shouldBe true
        error.stackTraceToString().contains(token) shouldBe false
    }
}
