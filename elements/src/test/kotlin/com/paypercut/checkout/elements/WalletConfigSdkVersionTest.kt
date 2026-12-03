package com.paypercut.checkout.elements

import com.paypercut.checkout.core.BuildConfig
import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import java.util.concurrent.TimeUnit

class WalletConfigSdkVersionTest {

    private lateinit var server: MockWebServer

    @Before fun setUp() {
        server = MockWebServer().apply { start() }
    }

    @After fun tearDown() {
        server.shutdown()
    }

    @Test fun `elements session request identifies the SDK`() {
        server.enqueue(
            MockResponse().setBody("""{"payment_domain":{"wallet_provider":{"public_key":"key_1","tenant_id":"tenant_1"}}}"""),
        )
        runBlocking {
            WalletConfigFetcher.fetch(
                apiBaseUrl = server.url("/").toString(),
                publishableKey = "pk_test_1",
                account = null,
                currency = "EUR",
                amountMinor = 1000,
                referrerHost = "example.test",
            )
        }
        val url = server.takeRequest(5, TimeUnit.SECONDS)!!.requestUrl!!

        assertEquals("paypercut-android/${BuildConfig.SDK_VERSION}", url.queryParameter("_sdk_version"))
    }
}
