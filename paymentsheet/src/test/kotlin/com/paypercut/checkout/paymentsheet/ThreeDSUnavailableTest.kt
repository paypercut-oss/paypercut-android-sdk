package com.paypercut.checkout.paymentsheet

import com.paypercut.checkout.core.models.CheckoutSession
import com.paypercut.checkout.core.models.PaypercutConfig
import com.paypercut.checkout.core.models.PaypercutEvent
import com.paypercut.checkout.core.threeds.ThreeDSSessionStartFailure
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
import com.paypercut.checkout.core.models.PaypercutErrorStage
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import java.util.concurrent.TimeUnit

@OptIn(ExperimentalCoroutinesApi::class)
class ThreeDSUnavailableTest {

    private val dispatcher = StandardTestDispatcher()
    private lateinit var server: MockWebServer
    private val config = PaypercutConfig(publishableKey = "pk_test_1", amount = 1000, currency = "EUR")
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

    private val reported = mutableListOf<com.paypercut.checkout.core.models.PaypercutErrorDetails>()

    @Before fun setUp() {
        Dispatchers.setMain(dispatcher)
        server = MockWebServer().apply { start() }
    }

    @After fun tearDown() {
        Dispatchers.resetMain()
        server.shutdown()
    }

    @Test fun `3-D Secure that can't start is reported and stops the payment`() = runTest(dispatcher) {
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
        server.enqueue(MockResponse().setBody("{}"))

        vm.stopThreeDSUnavailable("tds_1", ThreeDSSessionStartFailure("the 3-D Secure session could not be created"))

        assertEquals("/v1/three_d_secure_sessions/tds_1/events", server.takeRequest(5, TimeUnit.SECONDS)!!.path)
        val expected = "string:${R.string.ppc_error_threeds}"
        val state = vm.uiState.value as PaymentSheetState.Ready
        assertEquals(expected, state.errorMessage)
        assertEquals(false, state.isProcessing)
        assertEquals(PaypercutEvent.Error("threeds_unavailable", expected), events.last())
        assertEquals(PaypercutErrorStage.threeDS, reported.single().stage)
        assertEquals("the 3-D Secure session could not be created", reported.single().detail)
    }

    private fun viewModel(baseUrl: String, proceed: Boolean) = PaymentSheetViewModel(
        transport = unusedTransport,
        paymentMethods = PaymentMethodApi(baseUrl),
        publishableKey = config.publishableKey,
        loadWalletConfig = { wallet },
        strings = { "string:$it" },
        config = config.copy(proceedOnThreeDSUnavailable = proceed),
        confirmationSessions = ConfirmationSessionApi(baseUrl, publishableKey = config.publishableKey),
        onError = { reported += it },
    )

    @Test fun `a card whose 3-D Secure version is too old stops with its own message`() = runTest(dispatcher) {
        val vm = viewModel(server.url("/").toString(), proceed = false)
        val events = mutableListOf<PaypercutEvent>()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { vm.events.toList(events) }
        advanceUntilIdle()
        server.enqueue(MockResponse().setBody("{}"))
        val failure = ThreeDSSessionStartFailure("Unsupported message version: 2.1.0", unsupportedVersion = "2.1.0")

        assertEquals(false, vm.proceedsWithoutThreeDS("tds_1", failure))
        vm.stopThreeDSUnavailable("tds_1", failure)

        val expected = "string:${R.string.ppc_error_threeds_version_unsupported}"
        assertEquals(expected, (vm.uiState.value as PaymentSheetState.Ready).errorMessage)
        assertEquals(PaypercutEvent.Error("threeds_unavailable", expected), events.last())
        val details = reported.single()
        assertEquals(PaypercutErrorStage.threeDS, details.stage)
        assertEquals("threeds_unavailable", details.code)
        assertEquals(expected, details.message)
        assertEquals("3-D Secure version 2.1.0 is not supported in-app: Unsupported message version: 2.1.0", details.detail)
    }

    @Test fun `with proceedOnThreeDSUnavailable a too-old version is reported and the payment continues`() = runTest(dispatcher) {
        val vm = viewModel(server.url("/").toString(), proceed = true)
        advanceUntilIdle()
        server.enqueue(MockResponse().setBody("{}"))
        val failure = ThreeDSSessionStartFailure("Unsupported message version: 2.1.0", unsupportedVersion = "2.1.0")

        assertEquals(true, vm.proceedsWithoutThreeDS("tds_1", failure))
        assertEquals("/v1/three_d_secure_sessions/tds_1/events", server.takeRequest(5, TimeUnit.SECONDS)!!.path)
    }

    @Test fun `proceedOnThreeDSUnavailable does not skip other start failures`() = runTest(dispatcher) {
        val vm = viewModel(server.url("/").toString(), proceed = true)
        advanceUntilIdle()

        assertEquals(false, vm.proceedsWithoutThreeDS("tds_1", ThreeDSSessionStartFailure("engine not initialized")))
        assertEquals(0, server.requestCount)
    }
}
