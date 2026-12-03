package com.paypercut.checkout.core.api

import okhttp3.Request
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PaypercutHttpClientTest {

    @Test fun `refuses redirects that switch between https and http`() {
        assertFalse(PaypercutHttpClient.builder().build().followSslRedirects)
    }

    @Test fun `still follows same-scheme redirects`() {
        val client = PaypercutHttpClient.builder().build()
        assertTrue(client.followRedirects)
        MockWebServer().use { server ->
            server.enqueue(MockResponse().setResponseCode(302).setHeader("Location", server.url("/next").toString()))
            server.enqueue(MockResponse().setBody("ok"))
            val response = client.newCall(Request.Builder().url(server.url("/start")).build()).execute()
            assertEquals("ok", response.body!!.string())
            assertEquals(2, server.requestCount)
        }
    }

    @Test fun `each call returns an independent builder`() {
        val first = PaypercutHttpClient.builder().followRedirects(false).build()
        assertFalse(first.followRedirects)
        assertTrue(PaypercutHttpClient.builder().build().followRedirects)
    }
}
