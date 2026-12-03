package com.paypercut.checkout.core.transport

import com.paypercut.checkout.core.BuildConfig
import com.paypercut.checkout.core.api.PaypercutHeaders
import com.paypercut.checkout.core.models.TokenizedCard
import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import java.util.concurrent.TimeUnit

class ApiHeadersTest {

    private lateinit var server: MockWebServer

    private val card = TokenizedCard(tokenId = "tok_1", brand = "visa", last4 = "4242", expMonth = 12, expYear = 2030)

    @Before fun setUp() {
        server = MockWebServer().apply { start() }
    }

    @After fun tearDown() {
        server.shutdown()
    }

    private val baseUrl get() = server.url("/").toString()

    /** Runs [call] against a canned response and returns the request the server saw. */
    private fun record(body: String, call: suspend () -> Unit): RecordedRequest {
        server.enqueue(MockResponse().setBody(body).setHeader("Content-Type", "application/json"))
        runBlocking { call() }
        val request = server.takeRequest(5, TimeUnit.SECONDS)
        assertNotNull("no request reached the server", request)
        return request!!
    }

    private fun paypercutApiEndpoints(account: String?): List<Pair<String, suspend () -> Unit>> {
        val paymentMethods = PaymentMethodApi(baseUrl, account = account)
        val sessions = ConfirmationSessionApi(baseUrl, publishableKey = "pk_test_1", account = account)
        return listOf(
            """{"id":"pm_1"}""" to suspend { paymentMethods.create(key = "pk_test_1", card = card, email = null); Unit },
            """{"id":"cs_1"}""" to suspend { sessions.createConfirmationSession(1000, "EUR", null, null); Unit },
            "{}" to suspend { sessions.sendTokenizationSucceeded("cs_1", card) },
            "{}" to suspend { sessions.sendTokenizationFailed("cs_1", null, "declined") },
            """{"id":"tds_1"}""" to suspend { sessions.createThreeDSSession("cs_1", null); Unit },
            """{"id":"tds_1"}""" to suspend { sessions.createThreeDSSessionForPaymentIntent("pi_1", null); Unit },
            "{}" to suspend { sessions.refreshThreeDSSession("tds_1", "idem-1"); Unit },
            "{}" to suspend { sessions.getThreeDSSessionStatus("tds_1"); Unit },
        )
    }

    private fun checkoutEndpoints(): List<Pair<String, suspend () -> Unit>> {
        val checkout = BffProxyTransport(baseUrl, enableLogging = false)
        return listOf(
            "{}" to suspend { runCatching { checkout.fetchSession("ch_1") }; Unit },
            "{}" to suspend { runCatching { checkout.confirm("ch_1", ConfirmRequest.Blik(code = "123456", idempotencyKey = "idem-2")) }; Unit },
            "{}" to suspend { checkout.detachPaymentMethod("pm_1") },
        )
    }

    private fun assertSdkHeaders(request: RecordedRequest) {
        assertEquals(request.path, BuildConfig.SDK_VERSION, request.getHeader(PaypercutHeaders.SDK_VERSION))
        assertEquals(request.path, "android", request.getHeader(PaypercutHeaders.SDK_PLATFORM))
    }

    private fun accountHeaderOf(account: String): String? =
        record("""{"id":"cs_1"}""") {
            ConfirmationSessionApi(baseUrl, publishableKey = "pk_test_1", account = account)
                .createConfirmationSession(1000, "EUR", null, null)
        }.getHeader(PaypercutHeaders.ACCOUNT)

    @Test fun `API requests carry the account and SDK headers when an account is set`() {
        paypercutApiEndpoints(account = "acc_merchant_A").forEach { (body, call) ->
            val request = record(body, call)
            assertEquals(request.path, "acc_merchant_A", request.getHeader(PaypercutHeaders.ACCOUNT))
            assertSdkHeaders(request)
        }
    }

    @Test fun `API requests omit the account header but keep SDK headers without an account`() {
        paypercutApiEndpoints(account = null).forEach { (body, call) ->
            val request = record(body, call)
            assertNull(request.path, request.getHeader(PaypercutHeaders.ACCOUNT))
            assertSdkHeaders(request)
        }
    }

    @Test fun `checkout requests never carry an account header but keep SDK headers`() {
        checkoutEndpoints().forEach { (body, call) ->
            val request = record(body, call)
            assertNull(request.path, request.getHeader(PaypercutHeaders.ACCOUNT))
            assertSdkHeaders(request)
        }
    }

    @Test fun `API requests carry no legacy x-paypercut headers`() {
        paypercutApiEndpoints(account = "acc_merchant_A").forEach { (body, call) ->
            val request = record(body, call)
            val legacy = request.headers.names().filter { it.lowercase().startsWith("x-paypercut-") && !it.lowercase().startsWith("x-paypercut-sdk-") }
            assertEquals(request.path, emptyList<String>(), legacy)
        }
    }

    @Test fun `sends punctuation and long account values verbatim`() {
        assertEquals("acct_Platform-Merchant.01/x+y=z", accountHeaderOf("acct_Platform-Merchant.01/x+y=z"))
        val long = "a".repeat(1000)
        assertEquals(long, accountHeaderOf(long))
    }

    @Test fun `sends an empty account as an empty header value`() {
        assertEquals("", accountHeaderOf(""))
    }
}
