package com.paypercut.checkout.elements

import com.paypercut.checkout.core.models.TokenizedCard
import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.time.Duration
import java.time.Instant
import java.util.concurrent.TimeUnit

class GooglePayTokenizerTest {

    private lateinit var server: MockWebServer

    @Before fun setUp() {
        server = MockWebServer().apply { start() }
    }

    @After fun tearDown() {
        server.shutdown()
    }

    private val googlePaymentData =
        """{"protocolVersion":"ECv2","signature":"sig","intermediateSigningKey":{"signedKey":"key","signatures":["s1"]},"signedMessage":"msg"}"""

    private val cardJson =
        """{"bin":"411111","last4":"1111","expiration_month":12,"expiration_year":2030,"brand":"visa","funding":"credit",""" +
            """"issuer":{"name":"Test Bank"},"issuer_country":{"alpha2":"BG"},"segment":"consumer"}"""

    private fun googlePayResponse(details: String? = """{"auth_method":"CRYPTOGRAM_3DS"}"""): String {
        val detailsField = details?.let { ""","details":$it""" } ?: ""
        return """{"google_pay":{"id":"gp_123","type":"dpan","card":$cardJson$detailsField,"fingerprint":"fp_1"}}"""
    }

    private val tokenIntentResponse =
        """{"token_intent":{"id":"ti_456","type":"card","card":$cardJson,"fingerprint":"fp_2"}}"""

    private fun tokenize(response: MockResponse, token: String = googlePaymentData): TokenizedCard {
        server.enqueue(response)
        return runBlocking {
            GooglePayTokenizer.tokenize(
                encryptedPaymentToken = token,
                publishableKey = "key_wallet",
                baseUrl = server.url("/").toString(),
            )
        }
    }

    private fun assertCardDetails(card: TokenizedCard) {
        assertEquals("visa", card.brand)
        assertEquals("1111", card.last4)
        assertEquals(12, card.expMonth)
        assertEquals(2030, card.expYear)
        assertEquals("411111", card.bin)
        assertEquals("credit", card.funding)
        assertEquals("Test Bank", card.issuer)
        assertEquals("BG", card.issuerCountry)
        assertEquals("consumer", card.segment)
        assertEquals("google_pay", card.walletType)
    }

    @Test fun `posts the Google Pay payment data as an object with the wallet key`() {
        tokenize(MockResponse().setBody(googlePayResponse()))

        val request = server.takeRequest(5, TimeUnit.SECONDS)!!
        assertEquals("POST", request.method)
        assertEquals("/google-pay", request.path)
        assertEquals("key_wallet", request.getHeader("BT-API-KEY"))
        assertTrue(request.getHeader("Content-Type")!!.startsWith("application/json"))
        assertNotNull(request.getHeader("Idempotency-Key"))

        val body = JSONObject(request.body.readUtf8())
        assertEquals(setOf("google_payment_data", "expires_at"), body.keySet())
        assertEquals(JSONObject(googlePaymentData).toString(), body.getJSONObject("google_payment_data").toString())

        val ahead = Duration.between(Instant.now(), Instant.parse(body.getString("expires_at")))
        assertTrue("expires_at is $ahead ahead", ahead > GooglePayTokenizer.WALLET_RESOURCE_TTL.minusMinutes(1))
        assertTrue("expires_at is $ahead ahead", ahead <= GooglePayTokenizer.WALLET_RESOURCE_TTL)
    }

    @Test fun `expires_at is 48 hours after creation`() {
        assertEquals(Duration.ofHours(48), GooglePayTokenizer.WALLET_RESOURCE_TTL)
        server.enqueue(MockResponse().setBody(googlePayResponse()))
        runBlocking {
            GooglePayTokenizer.tokenize(
                encryptedPaymentToken = googlePaymentData,
                publishableKey = "key_wallet",
                baseUrl = server.url("/").toString(),
                now = { Instant.parse("2026-11-07T21:00:00Z") },
            )
        }

        val body = JSONObject(server.takeRequest(5, TimeUnit.SECONDS)!!.body.readUtf8())
        assertEquals("2026-11-09T21:00:00Z", body.getString("expires_at"))
    }

    @Test fun `a device token (CRYPTOGRAM_3DS) maps to a google_pay token`() {
        val card = tokenize(MockResponse().setBody(googlePayResponse()))

        assertEquals("gp_123", card.tokenId)
        assertNull(card.tokenIntentId)
        assertEquals("google_pay", card.tokenResourceType)
        assertEquals("CRYPTOGRAM_3DS", card.tokenAuthMethod)
        assertEquals("fp_1", card.fingerprint)
        assertCardDetails(card)
    }

    @Test fun `a device token without details defaults to CRYPTOGRAM_3DS`() {
        val card = tokenize(MockResponse().setBody(googlePayResponse(details = null)))

        assertEquals("CRYPTOGRAM_3DS", card.tokenAuthMethod)
        assertEquals("google_pay", card.tokenResourceType)
    }

    @Test fun `a card stored in the Google account (PAN_ONLY) maps to a token intent`() {
        val card = tokenize(MockResponse().setBody(tokenIntentResponse))

        assertEquals("ti_456", card.tokenId)
        assertEquals("ti_456", card.tokenIntentId)
        assertEquals("ti_456", card.threeDSTokenId)
        assertEquals("token_intent", card.tokenResourceType)
        assertEquals("PAN_ONLY", card.tokenAuthMethod)
        assertEquals("fp_2", card.fingerprint)
        assertCardDetails(card)
    }

    @Test fun `a payment token that is not JSON fails before any request`() {
        assertThrows(IllegalArgumentException::class.java) {
            runBlocking {
                GooglePayTokenizer.tokenize("not-json", "key_wallet", server.url("/").toString())
            }
        }
        assertEquals(0, server.requestCount)
    }

    @Test fun `an error response fails once without retrying`() {
        val error = assertThrows(IllegalStateException::class.java) {
            tokenize(MockResponse().setResponseCode(400).setBody("""{"title":"request is required"}"""))
        }
        assertTrue(error.message!!.contains("400"))
        assertEquals(1, server.requestCount)
    }

    @Test fun `an empty success response fails`() {
        assertThrows(IllegalStateException::class.java) {
            tokenize(MockResponse().setBody(""))
        }
    }

    @Test fun `a response with neither a google_pay token nor a token intent fails`() {
        assertThrows(IllegalStateException::class.java) {
            tokenize(MockResponse().setBody("""{"id":"tok_root","card":$cardJson}"""))
        }
    }

    @Test fun `a token without an id fails instead of returning an empty token`() {
        assertThrows(IllegalStateException::class.java) {
            tokenize(MockResponse().setBody("""{"token_intent":{"card":$cardJson}}"""))
        }
        assertThrows(IllegalStateException::class.java) {
            tokenize(MockResponse().setBody("""{"google_pay":{"id":" ","card":$cardJson}}"""))
        }
    }

    @Test fun `live mode uses the production endpoint`() {
        assertEquals("https://api.basistheory.com", GooglePayTokenizer.baseUrl(livemode = true))
    }

    @Test fun `test mode uses the test-tenant endpoint`() {
        assertEquals("https://api.test.basistheory.com", GooglePayTokenizer.baseUrl(livemode = false))
    }
}
