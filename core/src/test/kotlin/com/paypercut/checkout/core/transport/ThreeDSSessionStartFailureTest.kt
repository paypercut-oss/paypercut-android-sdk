package com.paypercut.checkout.core.transport

import com.paypercut.checkout.core.threeds.ThreeDSSessionStartFailure
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import java.util.concurrent.TimeUnit

class ThreeDSSessionStartFailureTest {

    private lateinit var server: MockWebServer

    @Before fun setUp() {
        server = MockWebServer().apply { start() }
    }

    @After fun tearDown() {
        server.shutdown()
    }

    @Test fun `detail is bounded`() {
        val failure = ThreeDSSessionStartFailure("x".repeat(500))
        assertEquals(ThreeDSSessionStartFailure.MAX_DETAIL_LENGTH, failure.detail.length)
    }

    @Test fun `the failure is recorded on the 3-D Secure session`() {
        server.enqueue(MockResponse().setBody("{}"))
        val failure = ThreeDSSessionStartFailure("invalidInput(Unsupported message version: 2.1.0)")

        runBlocking {
            ConfirmationSessionApi(server.url("/").toString(), publishableKey = "pk_test_1")
                .reportThreeDSSessionStartFailure("tds_1", failure)
        }

        val request = server.takeRequest(5, TimeUnit.SECONDS)!!
        assertEquals("/v1/three_d_secure_sessions/tds_1/events", request.path)
        val body = Json.parseToJsonElement(request.body.readUtf8()).jsonObject
        assertEquals("three_d_secure_session.failed", body.getValue("type").jsonPrimitive.content)
        assertEquals("pk_test_1", body.getValue("key").jsonPrimitive.content)
        val data = body.getValue("data").jsonObject
        assertEquals("elements_three_ds_provider_session_failed", data.getValue("reason").jsonPrimitive.content)
        assertEquals("invalidInput(Unsupported message version: 2.1.0)", data.getValue("provider_error_code").jsonPrimitive.content)
        assertEquals(true, data.getValue("message").jsonPrimitive.content.isNotBlank())
    }

    @Test fun `nothing is sent without a 3-D Secure session and a server error is swallowed`() {
        val api = ConfirmationSessionApi(server.url("/").toString(), publishableKey = "pk_test_1")
        val failure = ThreeDSSessionStartFailure("boom")

        runBlocking { api.reportThreeDSSessionStartFailure(null, failure) }
        assertEquals(0, server.requestCount)

        server.enqueue(MockResponse().setResponseCode(500))
        runBlocking { api.reportThreeDSSessionStartFailure("tds_1", failure) }
        assertEquals(1, server.requestCount)
    }
}
