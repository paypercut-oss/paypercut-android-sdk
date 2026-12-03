package com.paypercut.checkout.core.transport

import com.paypercut.checkout.core.models.TokenizedCard
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Before
import org.junit.Test
import java.util.concurrent.TimeUnit

class CardDetailsBodyTest {

    private lateinit var server: MockWebServer

    @Before fun setUp() {
        server = MockWebServer().apply { start() }
    }

    @After fun tearDown() {
        server.shutdown()
    }

    private val known = TokenizedCard(tokenId = "tok_1", brand = "visa", last4 = "4242", expMonth = 12, expYear = 2030, saveCard = true)
    private val unknown = TokenizedCard(tokenId = "tok_1", saveCard = true)

    private fun eventDetails(card: TokenizedCard): JsonObject {
        server.enqueue(MockResponse().setBody("{}"))
        runBlocking {
            ConfirmationSessionApi(server.url("/").toString(), publishableKey = "pk_test_1").sendTokenizationSucceeded("cs_1", card)
        }
        val body = Json.parseToJsonElement(server.takeRequest(5, TimeUnit.SECONDS)!!.body.readUtf8()).jsonObject
        return body.getValue("data").jsonObject.getValue("payment_method").jsonObject
            .getValue("card").jsonObject.getValue("details").jsonObject
    }

    private fun paymentMethodCard(card: TokenizedCard): JsonObject {
        server.enqueue(MockResponse().setBody("""{"id":"pm_1"}"""))
        runBlocking { PaymentMethodApi(server.url("/").toString()).create(key = "pk_test_1", card = card, email = null) }
        val body = Json.parseToJsonElement(server.takeRequest(5, TimeUnit.SECONDS)!!.body.readUtf8()).jsonObject
        return body.getValue("card").jsonObject
    }

    @Test fun `tokenization event carries the real card details`() {
        val details = eventDetails(known)
        assertEquals("visa", details.getValue("brand").jsonPrimitive.content)
        assertEquals("4242", details.getValue("last4").jsonPrimitive.content)
        assertEquals(12, details.getValue("expMonth").jsonPrimitive.int)
        assertEquals(2030, details.getValue("expYear").jsonPrimitive.int)
    }

    @Test fun `tokenization event omits unknown card details`() {
        val details = eventDetails(unknown)
        listOf("brand", "last4", "expMonth", "expYear").forEach { assertFalse(it, details.containsKey(it)) }
        val raw = details.toString()
        listOf("unknown", "****", ":0").forEach { assertFalse(it, raw.contains(it)) }
    }

    @Test fun `payment method create omits unknown card details`() {
        val card = paymentMethodCard(unknown)
        listOf("brand", "last4", "exp_month", "exp_year").forEach { assertFalse(it, card.containsKey(it)) }
    }
}
