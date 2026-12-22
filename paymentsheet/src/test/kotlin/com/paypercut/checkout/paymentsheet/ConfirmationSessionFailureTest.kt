package com.paypercut.checkout.paymentsheet

import com.paypercut.checkout.core.models.CheckoutSession
import com.paypercut.checkout.core.models.PaypercutConfig
import com.paypercut.checkout.core.models.PaypercutErrorDetails
import com.paypercut.checkout.core.models.PaypercutErrorStage
import com.paypercut.checkout.core.models.PaypercutEvent
import com.paypercut.checkout.core.models.TokenizedCard
import com.paypercut.checkout.core.transport.ConfirmRequest
import com.paypercut.checkout.core.transport.ConfirmTransport
import com.paypercut.checkout.core.transport.ConfirmationSessionApi
import com.paypercut.checkout.core.transport.PaymentMethodApi
import com.paypercut.checkout.elements.WalletConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class ConfirmationSessionFailureTest {

    private val dispatcher = StandardTestDispatcher()
    private val reported = mutableListOf<PaypercutErrorDetails>()
    private lateinit var server: MockWebServer
    private val config = PaypercutConfig(publishableKey = "pk_test_1", amount = 1000, currency = "EUR", customer = "cus_live_1")
    private val card = TokenizedCard(tokenId = "tok_1", brand = "visa", last4 = "4242", expMonth = 12, expYear = 2030)
    private val wallet = WalletConfig(
        btPublicKey = "key_1",
        btTenantId = "tenant_1",
        googlePayMerchantRef = null,
        googlePayStatus = null,
        orderedPaymentMethodTypesAndWallets = listOf("card"),
    )

    private val unusedTransport = object : ConfirmTransport {
        override suspend fun fetchSession(checkoutId: String): CheckoutSession = error("unused")
        override suspend fun confirm(checkoutId: String, payload: ConfirmRequest): CheckoutSession = error("unused")
        override suspend fun detachPaymentMethod(paymentMethodId: String) = error("unused")
    }

    @Before fun setUp() {
        Dispatchers.setMain(dispatcher)
        server = MockWebServer().apply { start() }
    }

    @After fun tearDown() {
        Dispatchers.resetMain()
        server.shutdown()
    }

    @Test fun `a failed confirmation session stops the payment with a reference, not the API's text`() = runTest(dispatcher) {
        val baseUrl = server.url("/").toString()
        val vm = PaymentSheetViewModel(
            transport = unusedTransport,
            paymentMethods = PaymentMethodApi(baseUrl),
            publishableKey = config.publishableKey,
            loadWalletConfig = { wallet },
            strings = { "string:$it" },
            config = config,
            confirmationSessions = ConfirmationSessionApi(baseUrl, publishableKey = config.publishableKey),
            onError = { reported += it },
        )
        val events = mutableListOf<PaypercutEvent>()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { vm.events.toList(events) }
        advanceUntilIdle()
        server.enqueue(
            MockResponse().setResponseCode(404).setHeader("x-request-id", "req_404")
                .setBody("""{"code":"resource_missing","message":"No such customer: 'cus_live_1'"}"""),
        )

        val id = vm.startConfirmationSession(card)

        assertNull(id)
        val state = vm.uiState.value as PaymentSheetState.Ready
        val shown = "string:${R.string.ppc_generic_error}\nRef: resource_missing · req_404"
        assertEquals(shown, state.errorMessage)
        assertEquals(false, state.isProcessing)
        assertEquals(PaypercutEvent.Error("resource_missing", shown), events.last())
        assertEquals(
            PaypercutErrorDetails("resource_missing", shown, "No such customer: 'cus_live_1'", "req_404", PaypercutErrorStage.paymentMethodCreate),
            reported.single(),
        )
        assertEquals("only the confirmation session was requested", 1, server.requestCount)
    }
}
