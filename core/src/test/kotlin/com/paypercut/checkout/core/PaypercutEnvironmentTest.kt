package com.paypercut.checkout.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertThrows
import org.junit.Test

@OptIn(InternalPaypercutApi::class)
class PaypercutEnvironmentTest {

    private fun custom(bff: String = "https://buy.custom.paypercut.io", api: String = "https://api.custom.paypercut.io") =
        PaypercutEnvironment.custom(bffBaseUrl = bff, apiBaseUrl = api)

    private fun assertRejected(url: String, message: String) {
        val bffError = assertThrows(IllegalArgumentException::class.java) { custom(bff = url) }
        assertEquals("bffBaseUrl $message", bffError.message)
        val apiError = assertThrows(IllegalArgumentException::class.java) { custom(api = url) }
        assertEquals("apiBaseUrl $message", apiError.message)
    }

    @Test fun `prod targets the production hosts`() {
        assertEquals("https://buy.paypercut.io", PaypercutEnvironment.PROD.bffBaseUrl)
        assertEquals("https://api.paypercut.io", PaypercutEnvironment.PROD.apiBaseUrl)
        assertEquals(
            "https://buy.paypercut.io/api/3ds/authenticate/mobile",
            PaypercutEnvironment.PROD.threeDSAuthenticationUrl,
        )
        assertEquals(
            "https://buy.paypercut.io/api/3ds/challenge-result/mobile",
            PaypercutEnvironment.PROD.threeDSChallengeResultUrl,
        )
    }

    @Test fun `custom accepts paypercut hosts and derives the 3DS endpoints`() {
        val env = custom()
        assertEquals("https://buy.custom.paypercut.io", env.bffBaseUrl)
        assertEquals("https://api.custom.paypercut.io", env.apiBaseUrl)
        assertEquals("https://buy.custom.paypercut.io/api/3ds/authenticate/mobile", env.threeDSAuthenticationUrl)
        assertEquals("https://buy.custom.paypercut.io/api/3ds/challenge-result/mobile", env.threeDSChallengeResultUrl)
    }

    @Test fun `custom accepts the apex domains`() {
        val env = custom(bff = "https://paypercut.io", api = "https://paypercut.net")
        assertEquals("https://paypercut.io", env.bffBaseUrl)
        assertEquals("https://paypercut.net", env.apiBaseUrl)
    }

    @Test fun `custom normalises case and a trailing slash`() {
        val env = custom(bff = "HTTPS://Buy.Custom.Paypercut.IO/", api = "https://api.custom.paypercut.io/")
        assertEquals("https://buy.custom.paypercut.io", env.bffBaseUrl)
        assertEquals("https://api.custom.paypercut.io", env.apiBaseUrl)
    }

    @Test fun `custom rejects hosts outside paypercut domains`() {
        val message = "must be a paypercut.io or paypercut.net host"
        assertRejected("https://evilpaypercut.net", message)
        assertRejected("https://paypercut.net.evil.com", message)
        assertRejected("https://paypercut.com", message)
        assertRejected("https://example.com", message)
        assertRejected("https://10.0.2.2", message)
    }

    @Test fun `custom rejects non-https schemes`() {
        assertRejected("http://api.custom.paypercut.io", "must use https")
        assertRejected("ftp://api.custom.paypercut.io", "must use https")
        assertRejected("api.custom.paypercut.io", "must use https")
    }

    @Test fun `custom rejects credentials, ports, paths, queries and fragments`() {
        assertRejected("https://user:pass@api.custom.paypercut.io", "must not contain credentials")
        assertRejected("https://evil.com@api.custom.paypercut.io", "must not contain credentials")
        assertRejected("https://api.custom.paypercut.io:8443", "must not set a port")
        assertRejected("https://api.custom.paypercut.io/v1", "must not have a path")
        assertRejected("https://api.custom.paypercut.io?x=1", "must not have a query or fragment")
        assertRejected("https://api.custom.paypercut.io#x", "must not have a query or fragment")
    }

    @Test fun `custom rejects malformed URLs`() {
        assertRejected("https://api custom.paypercut.io", "is not a valid URL")
        assertRejected("", "must use https")
    }

    @Test fun `environments compare by their URLs`() {
        assertEquals(custom(), custom())
        assertEquals(custom().hashCode(), custom().hashCode())
        assertNotEquals(PaypercutEnvironment.PROD, custom())
        assertEquals(
            PaypercutEnvironment.PROD,
            custom(bff = "https://buy.paypercut.io", api = "https://api.paypercut.io"),
        )
    }
}
