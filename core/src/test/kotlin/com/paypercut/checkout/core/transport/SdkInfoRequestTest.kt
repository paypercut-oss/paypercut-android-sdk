package com.paypercut.checkout.core.transport

import com.paypercut.checkout.core.BuildConfig
import com.paypercut.checkout.core.api.PaypercutSdkInfo
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.util.concurrent.TimeUnit

class SdkInfoRequestTest {

    private lateinit var server: MockWebServer

    @Before fun setUp() {
        server = MockWebServer().apply { start() }
    }

    @After fun tearDown() {
        server.shutdown()
    }

    @Test fun `confirmation session create carries the SDK platform and version as metadata`() {
        server.enqueue(MockResponse().setBody("""{"id":"cs_1"}""").setHeader("Content-Type", "application/json"))
        runBlocking {
            ConfirmationSessionApi(server.url("/").toString(), publishableKey = "pk_test_1")
                .createConfirmationSession(amount = 1000, currency = "EUR", customer = null, wallet = null)
        }
        val body = Json.parseToJsonElement(server.takeRequest(5, TimeUnit.SECONDS)!!.body.readUtf8()).jsonObject
        val metadata = body.getValue("metadata").jsonObject

        assertEquals(setOf("sdk_platform", "sdk_version"), metadata.keys)
        assertEquals("android", metadata.getValue("sdk_platform").jsonPrimitive.content)
        assertEquals(BuildConfig.SDK_VERSION, metadata.getValue("sdk_version").jsonPrimitive.content)
    }

    @Test fun `client version is the platform-qualified SDK version`() {
        assertEquals("paypercut-android/${BuildConfig.SDK_VERSION}", PaypercutSdkInfo.CLIENT_VERSION)
    }

    @Test fun `identity fits the server's limits`() {
        assertTrue(PaypercutSdkInfo.CLIENT_VERSION.length <= 64)
        PaypercutSdkInfo.METADATA.forEach { (key, value) ->
            assertTrue(key, key.matches(Regex("^[a-zA-Z0-9_-]{1,40}$")))
            assertTrue(key, value.length <= 500)
        }
    }
}
