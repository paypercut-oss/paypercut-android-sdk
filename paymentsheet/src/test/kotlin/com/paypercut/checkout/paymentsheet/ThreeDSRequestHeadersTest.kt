package com.paypercut.checkout.paymentsheet

import com.paypercut.checkout.core.api.PaypercutHeaders
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.long
import okhttp3.Headers
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Base64

class ThreeDSRequestHeadersTest {

    private fun context(
        cardBrand: String? = "visa",
        amount: Long = 1000,
        currency: String = "EUR",
        currencyScale: Int = 2,
        cardholderName: String? = "Jane Doe",
        cardholderEmail: String? = "jane@example.com",
        threeDSSessionId: String? = "tds_1",
        forceChallenge: Boolean = false,
    ): String = threeDSContext(
        cardBrand = cardBrand,
        amount = amount,
        currency = currency,
        currencyScale = currencyScale,
        cardholderName = cardholderName,
        cardholderEmail = cardholderEmail,
        threeDSSessionId = threeDSSessionId,
        forceChallenge = forceChallenge,
    )

    private fun decodeJson(encoded: String): String = String(Base64.getUrlDecoder().decode(encoded), Charsets.UTF_8)

    private fun decode(encoded: String): JsonObject = Json.parseToJsonElement(decodeJson(encoded)).jsonObject

    @Test fun `encodes the fixed reference input byte for byte`() {
        val encoded = context(
            cardholderName = "José Müller",
            cardholderEmail = "j/x@example.com",
            forceChallenge = true,
        )
        assertEquals(
            """{"amount":1000,"card_brand":"visa","cardholder_email":"j/x@example.com","cardholder_name":"José Müller","challenge_preference":"challenge-requested","currency":"EUR","currency_scale":2,"three_ds_session_id":"tds_1","v":1}""",
            decodeJson(encoded),
        )
        assertEquals(
            "eyJhbW91bnQiOjEwMDAsImNhcmRfYnJhbmQiOiJ2aXNhIiwiY2FyZGhvbGRlcl9lbWFpbCI6ImoveEBleGFtcGxlLmNvbSIsImNhcmRob2xkZXJfbmFtZSI6Ikpvc8OpIE3DvGxsZXIiLCJjaGFsbGVuZ2VfcHJlZmVyZW5jZSI6ImNoYWxsZW5nZS1yZXF1ZXN0ZWQiLCJjdXJyZW5jeSI6IkVVUiIsImN1cnJlbmN5X3NjYWxlIjoyLCJ0aHJlZV9kc19zZXNzaW9uX2lkIjoidGRzXzEiLCJ2IjoxfQ",
            encoded,
        )
    }

    @Test fun `round-trips every field with the expected types`() {
        val json = decode(context(forceChallenge = true))
        assertEquals(1, json.getValue("v").jsonPrimitive.int)
        assertEquals("visa", json.getValue("card_brand").jsonPrimitive.content)
        assertEquals(1000L, json.getValue("amount").jsonPrimitive.long)
        assertFalse(json.getValue("amount").jsonPrimitive.isString)
        assertEquals("EUR", json.getValue("currency").jsonPrimitive.content)
        assertEquals(2, json.getValue("currency_scale").jsonPrimitive.int)
        assertEquals("Jane Doe", json.getValue("cardholder_name").jsonPrimitive.content)
        assertEquals("jane@example.com", json.getValue("cardholder_email").jsonPrimitive.content)
        assertEquals("tds_1", json.getValue("three_ds_session_id").jsonPrimitive.content)
        assertEquals("challenge-requested", json.getValue("challenge_preference").jsonPrimitive.content)
    }

    @Test fun `keeps accented and emoji cardholder names unmodified`() {
        assertEquals("José Müller", decode(context(cardholderName = "José Müller")).getValue("cardholder_name").jsonPrimitive.content)
        val emoji = "Zoë 😀 Ång"
        assertEquals(emoji, decode(context(cardholderName = emoji)).getValue("cardholder_name").jsonPrimitive.content)
    }

    @Test fun `a non-ASCII cardholder name no longer breaks the request headers`() {
        val headers = threeDSAuthenticateHeaders("pk_test_1", "acc_merchant_A", context(cardholderName = "José Müller"))
        assertTrue(headers[PaypercutHeaders.THREE_DS_CONTEXT]!!.all { it.code in 0x21..0x7E })
    }

    @Test fun `omits null and empty fields but always sends v`() {
        val json = decode(
            context(cardBrand = null, currency = "", cardholderName = "", cardholderEmail = null, threeDSSessionId = ""),
        )
        assertEquals(setOf("v", "amount", "currency_scale"), json.keys)
        assertEquals(1, json.getValue("v").jsonPrimitive.int)
    }

    @Test fun `sends challenge_preference only when forcing a challenge`() {
        assertFalse(decode(context(forceChallenge = false)).containsKey("challenge_preference"))
        assertTrue(decode(context(forceChallenge = true)).containsKey("challenge_preference"))
    }

    @Test fun `encodes base64url without padding`() {
        listOf("A", "AB", "ABC", "José Müller", "Zoë 😀").forEach { name ->
            val encoded = context(cardholderName = name)
            assertFalse(encoded, encoded.contains('='))
            assertFalse(encoded, encoded.contains('+') || encoded.contains('/'))
        }
    }

    @Test fun `authenticate headers are exactly key, account and context`() {
        val headers = threeDSAuthenticateHeaders("pk_test_1", "acc_merchant_A", "ctx")
        assertEquals(
            setOf(PaypercutHeaders.PUBLISHABLE_KEY, PaypercutHeaders.ACCOUNT, PaypercutHeaders.THREE_DS_CONTEXT).map(String::lowercase).toSet(),
            namesOf(headers),
        )
        assertEquals(3, headers.size)
        assertEquals("pk_test_1", headers[PaypercutHeaders.PUBLISHABLE_KEY])
        assertEquals("acc_merchant_A", headers[PaypercutHeaders.ACCOUNT])
        assertEquals("ctx", headers[PaypercutHeaders.THREE_DS_CONTEXT])
    }

    @Test fun `authenticate headers without an account are key and context only`() {
        val headers = threeDSAuthenticateHeaders("pk_test_1", null, "ctx")
        assertEquals(setOf(PaypercutHeaders.PUBLISHABLE_KEY, PaypercutHeaders.THREE_DS_CONTEXT).map(String::lowercase).toSet(), namesOf(headers))
    }

    @Test fun `challenge-result headers are exactly key and account`() {
        assertEquals(
            setOf(PaypercutHeaders.PUBLISHABLE_KEY, PaypercutHeaders.ACCOUNT).map(String::lowercase).toSet(),
            namesOf(threeDSChallengeResultHeaders("pk_test_1", "acc_merchant_A")),
        )
        assertEquals(
            setOf(PaypercutHeaders.PUBLISHABLE_KEY.lowercase()),
            namesOf(threeDSChallengeResultHeaders("pk_test_1", null)),
        )
    }

    @Test fun `no legacy x-paypercut context headers are sent`() {
        val legacy = listOf(
            "x-paypercut-card-brand", "x-paypercut-amount", "x-paypercut-currency", "x-paypercut-currency-scale",
            "x-paypercut-cardholder-name", "x-paypercut-cardholder-email", "x-paypercut-three-ds-session-id",
            "x-paypercut-challenge-preference",
        )
        val names = namesOf(threeDSAuthenticateHeaders("pk_test_1", "acc_merchant_A", context(forceChallenge = true))) +
            namesOf(threeDSChallengeResultHeaders("pk_test_1", "acc_merchant_A"))
        legacy.forEach { assertFalse(it, it in names) }
    }

    @Test fun `sends an empty account as an empty header value`() {
        assertEquals("", threeDSChallengeResultHeaders("pk_test_1", "")[PaypercutHeaders.ACCOUNT])
    }

    private fun namesOf(headers: Headers): Set<String> = headers.names().map(String::lowercase).toSet()
}
