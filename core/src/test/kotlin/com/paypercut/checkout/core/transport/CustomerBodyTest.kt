package com.paypercut.checkout.core.transport

import com.paypercut.checkout.core.api.PaypercutHeaders
import com.paypercut.checkout.core.models.TokenizedCard
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import java.util.concurrent.TimeUnit

class CustomerBodyTest {

    private lateinit var server: MockWebServer

    private val card = TokenizedCard(tokenId = "tok_1", brand = "visa", last4 = "4242", expMonth = 12, expYear = 2030)
    private val googlePayCard = card.copy(walletType = "google_pay", tokenAuthMethod = "PAN_ONLY")

    @Before fun setUp() {
        server = MockWebServer().apply { start() }
    }

    @After fun tearDown() {
        server.shutdown()
    }

    private val baseUrl get() = server.url("/").toString()

    private fun record(body: String, call: suspend () -> Unit): RecordedRequest {
        server.enqueue(MockResponse().setBody(body).setHeader("Content-Type", "application/json"))
        runBlocking { call() }
        return server.takeRequest(5, TimeUnit.SECONDS)!!
    }

    private fun RecordedRequest.json(): JsonObject = Json.parseToJsonElement(body.readUtf8()).jsonObject

    private fun createPaymentMethod(tokenized: TokenizedCard, customer: String?, account: String?) =
        record("""{"id":"pm_1"}""") {
            PaymentMethodApi(baseUrl, account = account).create(key = "pk_test_1", card = tokenized, email = null, customerId = customer)
        }

    private fun createThreeDSSession(forPaymentIntent: Boolean, customer: String?, account: String?) =
        record("""{"id":"tds_1"}""") {
            val sessions = ConfirmationSessionApi(baseUrl, publishableKey = "pk_test_1", account = account)
            if (forPaymentIntent) sessions.createThreeDSSessionForPaymentIntent("pi_1", customer)
            else sessions.createThreeDSSession("cs_1", customer)
        }

    @Test fun `payment method create sends the customer with the account for card and Google Pay`() {
        listOf(card, googlePayCard).forEach { tokenized ->
            val request = createPaymentMethod(tokenized, customer = "cus_1", account = "acc_merchant_A")
            assertEquals("/v1/payment_methods?key=pk_test_1", request.path)
            assertEquals("cus_1", request.json().getValue("customer").jsonPrimitive.content)
            assertEquals("acc_merchant_A", request.getHeader(PaypercutHeaders.ACCOUNT))
        }
    }

    @Test fun `payment method create omits the customer when none or blank`() {
        listOf(card, googlePayCard).forEach { tokenized ->
            listOf(null, "", "  ").forEach { customer ->
                val request = createPaymentMethod(tokenized, customer = customer, account = null)
                assertFalse(request.json().containsKey("customer"))
                assertNull(request.getHeader(PaypercutHeaders.ACCOUNT))
            }
        }
    }

    @Test fun `3DS session create sends the customer with the account for both variants`() {
        listOf(false to "confirmation_session", true to "payment_intent").forEach { (forPaymentIntent, origin) ->
            val request = createThreeDSSession(forPaymentIntent, customer = "cus_1", account = "acc_merchant_A")
            val body = request.json()
            assertEquals("/v1/three_d_secure_sessions", request.path)
            assertEquals("cus_1", body.getValue("customer").jsonPrimitive.content)
            assertEquals(true, body.containsKey(origin))
            assertEquals("acc_merchant_A", request.getHeader(PaypercutHeaders.ACCOUNT))
        }
    }

    @Test fun `the customer is sent trimmed`() {
        assertEquals("cus_1", createPaymentMethod(card, customer = " cus_1 ", account = null).json().getValue("customer").jsonPrimitive.content)
        listOf(false, true).forEach { forPaymentIntent ->
            val body = createThreeDSSession(forPaymentIntent, customer = "\tcus_1\n", account = null).json()
            assertEquals("cus_1", body.getValue("customer").jsonPrimitive.content)
        }
    }

    @Test fun `confirmation session create sends the customer trimmed and omits a blank one`() {
        fun create(customer: String?) = record("""{"id":"cs_1"}""") {
            ConfirmationSessionApi(baseUrl, publishableKey = "pk_test_1", account = "acc_merchant_A")
                .createConfirmationSession(amount = 1000, currency = "EUR", customer = customer, wallet = null)
        }
        val trimmed = create(" cus_1\t")
        assertEquals("cus_1", trimmed.json().getValue("customer").jsonPrimitive.content)
        assertEquals("acc_merchant_A", trimmed.getHeader(PaypercutHeaders.ACCOUNT))
        listOf(null, "", "  ").forEach { assertFalse(create(it).json().containsKey("customer")) }
    }

    @Test fun `3DS session create omits the customer when none or blank`() {
        listOf(false, true).forEach { forPaymentIntent ->
            listOf(null, "", "  ").forEach { customer ->
                val request = createThreeDSSession(forPaymentIntent, customer = customer, account = null)
                assertFalse(request.json().containsKey("customer"))
                assertNull(request.getHeader(PaypercutHeaders.ACCOUNT))
            }
        }
    }
}
