package com.paypercut.checkout.paymentsheet

import com.paypercut.checkout.core.models.CheckoutSession
import com.paypercut.checkout.core.models.PaypercutConfig
import com.paypercut.checkout.core.models.PaypercutErrorDetails
import com.paypercut.checkout.core.models.PaypercutErrorStage
import com.paypercut.checkout.core.models.PaypercutEvent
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
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class ErrorReportingTest {

    private val dispatcher = StandardTestDispatcher()
    private val config = PaypercutConfig(publishableKey = "pk_test_1", amount = 1000, currency = "EUR")
    private val wallet = WalletConfig(
        btPublicKey = "key_1",
        btTenantId = "tenant_1",
        googlePayMerchantRef = null,
        googlePayStatus = null,
        orderedPaymentMethodTypesAndWallets = listOf("card"),
    )
    private val generic = "string:${R.string.ppc_generic_error}"
    private val reported = mutableListOf<PaypercutErrorDetails>()
    private val logged = mutableListOf<String>()

    private val unusedTransport = object : ConfirmTransport {
        override suspend fun fetchSession(checkoutId: String): CheckoutSession = error("unused")
        override suspend fun confirm(checkoutId: String, payload: ConfirmRequest): CheckoutSession = error("unused")
        override suspend fun detachPaymentMethod(paymentMethodId: String) = error("unused")
    }

    @Before fun setUp() = Dispatchers.setMain(dispatcher)
    @After fun tearDown() = Dispatchers.resetMain()

    private fun viewModel() = PaymentSheetViewModel(
        transport = unusedTransport,
        // Unreachable: the background failure report is best-effort and its failure is ignored.
        paymentMethods = PaymentMethodApi("http://localhost:1/"),
        publishableKey = config.publishableKey,
        loadWalletConfig = { wallet },
        strings = { "string:$it" },
        config = config,
        confirmationSessions = ConfirmationSessionApi("http://localhost:1/", publishableKey = config.publishableKey),
        onError = { reported += it },
        log = { logged += it },
    )

    @Test fun `a tokenization failure shows a reference and reports the provider reason`() = runTest(dispatcher) {
        val vm = viewModel()
        val events = mutableListOf<PaypercutEvent>()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { vm.events.toList(events) }
        advanceUntilIdle()

        vm.onTokenizationFailed("google_pay", IllegalStateException("Google Pay tokenization failed (422): decrypt"))

        val shown = "$generic\nRef: tokenization_failed"
        assertEquals(shown, (vm.uiState.value as PaymentSheetState.Ready).errorMessage)
        assertEquals(PaypercutEvent.Error("tokenization_failed", shown), events.last())
        assertEquals(
            PaypercutErrorDetails("tokenization_failed", shown, "Google Pay tokenization failed (422): decrypt", null, PaypercutErrorStage.tokenization),
            reported.single(),
        )
        assertTrue(logged.single().contains("Google Pay tokenization failed (422): decrypt"))
    }

    @Test fun `a Google Pay failure shows wallet unavailable and reports its reason`() = runTest(dispatcher) {
        val vm = viewModel()
        val events = mutableListOf<PaypercutEvent>()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { vm.events.toList(events) }
        advanceUntilIdle()

        vm.onWalletFailed(IllegalStateException("10: Developer error"))

        val shown = "string:${R.string.ppc_error_wallet_unavailable}"
        assertEquals(shown, (vm.uiState.value as PaymentSheetState.Ready).errorMessage)
        assertEquals(PaypercutEvent.Error("wallet_not_available", shown), events.last())
        assertEquals(PaypercutErrorStage.wallet, reported.single().stage)
        assertEquals("10: Developer error", reported.single().detail)
    }
}
