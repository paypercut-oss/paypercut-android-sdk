package com.paypercut.checkout.paymentsheet

import com.paypercut.checkout.core.api.PaypercutApiException
import com.paypercut.checkout.core.models.CheckoutSession
import com.paypercut.checkout.core.models.PaypercutConfig
import com.paypercut.checkout.core.models.PaymentMethodResult
import com.paypercut.checkout.core.models.PaypercutErrorDetails
import com.paypercut.checkout.core.models.PaypercutErrorStage
import com.paypercut.checkout.core.models.PaypercutEvent
import com.paypercut.checkout.core.transport.ConfirmRequest
import com.paypercut.checkout.core.transport.ConfirmTransport
import com.paypercut.checkout.core.transport.ConfirmationSessionApi
import com.paypercut.checkout.core.transport.PaymentMethodApi
import com.paypercut.checkout.elements.WalletConfig
import com.paypercut.checkout.elements.WalletConfigFetcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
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
class PaymentSheetViewModelLoadTest {

    private val dispatcher = StandardTestDispatcher()
    private val config = PaypercutConfig(publishableKey = "pk_test_1", account = "acc_merchant_A", amount = 1000, currency = "EUR")

    private val unusedTransport = object : ConfirmTransport {
        override suspend fun fetchSession(checkoutId: String): CheckoutSession = error("unused")
        override suspend fun confirm(checkoutId: String, payload: ConfirmRequest): CheckoutSession = error("unused")
        override suspend fun detachPaymentMethod(paymentMethodId: String) = error("unused")
    }

    @Before fun setUp() {
        Dispatchers.setMain(dispatcher)
    }

    @After fun tearDown() {
        Dispatchers.resetMain()
    }

    private val reported = mutableListOf<PaypercutErrorDetails>()
    private val generic = "string:${R.string.ppc_generic_error}"

    private fun viewModel(load: suspend (CheckoutSession) -> WalletConfig) = PaymentSheetViewModel(
        transport = unusedTransport,
        paymentMethods = PaymentMethodApi("http://localhost/"),
        publishableKey = config.publishableKey,
        loadWalletConfig = load,
        strings = { "string:$it" },
        config = config,
        confirmationSessions = ConfirmationSessionApi("http://localhost/", publishableKey = config.publishableKey),
        onError = { reported += it },
    )

    /** Creates the view model, lets the load finish, and returns its final state plus emitted events. */
    private fun TestScope.load(loader: suspend (CheckoutSession) -> WalletConfig): Pair<PaymentSheetState, List<PaypercutEvent>> {
        val vm = viewModel(loader)
        val events = mutableListOf<PaypercutEvent>()
        // Subscribes before the view model's queued load runs, so no event is missed.
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { vm.events.toList(events) }
        advanceUntilIdle()
        return vm.uiState.value to events
    }

    @Test fun `account mismatch fails the load with its code and message`() = runTest(dispatcher) {
        val (state, events) = load {
            throw PaypercutApiException(
                code = WalletConfigFetcher.ACCOUNT_MISMATCH_CODE,
                serverMessage = WalletConfigFetcher.ACCOUNT_MISMATCH_MESSAGE,
                message = WalletConfigFetcher.ACCOUNT_MISMATCH_MESSAGE,
                httpStatus = 200,
            )
        }
        val shown = "$generic\nRef: account_mismatch"
        assertEquals(PaymentSheetState.Result(PaymentMethodResult.Failed(shown)), state)
        assertEquals(listOf(PaypercutEvent.Error("account_mismatch", shown)), events)
        assertEquals(
            PaypercutErrorDetails(
                code = "account_mismatch",
                message = shown,
                detail = "The payment session belongs to a different account.",
                requestId = null,
                stage = PaypercutErrorStage.sessionLoad,
            ),
            reported.single(),
        )
    }

    @Test fun `an API error fails the load with the API code`() = runTest(dispatcher) {
        val (state, events) = load {
            throw PaypercutApiException(
                code = "account_invalid", serverMessage = "No access.", message = "No access.", httpStatus = 403,
                requestId = "req_1",
            )
        }
        val shown = "$generic\nRef: account_invalid · req_1"
        assertEquals("the API's own text is never shown", PaymentSheetState.Result(PaymentMethodResult.Failed(shown)), state)
        assertEquals(listOf(PaypercutEvent.Error("account_invalid", shown)), events)
        assertEquals("No access.", reported.single().detail)
        assertEquals("req_1", reported.single().requestId)
    }

    @Test fun `a network failure fails the load with a generic message and no code`() = runTest(dispatcher) {
        val (state, events) = load { throw java.io.IOException("unreachable") }
        val shown = "$generic\nRef: network"
        assertEquals(PaymentSheetState.Result(PaymentMethodResult.Failed(shown)), state)
        assertEquals(listOf(PaypercutEvent.Error(null, shown)), events)
        assertEquals(PaypercutErrorStage.sessionLoad, reported.single().stage)
        assertEquals("unreachable", reported.single().detail)
    }

    @Test fun `a failed load emits the Error event before the Failed result`() = runTest(dispatcher) {
        val vm = viewModel { throw java.io.IOException("unreachable") }
        val timeline = mutableListOf<String>()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            vm.events.collect { timeline += "event:${it::class.simpleName}" }
        }
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            vm.uiState.collect { if (it is PaymentSheetState.Result) timeline += "result:${it.result::class.simpleName}" }
        }
        advanceUntilIdle()
        assertEquals(listOf("event:Error", "result:Failed"), timeline)
    }

    @Test fun `a successful load renders the form with the loaded wallet config`() = runTest(dispatcher) {
        val wallet = WalletConfig(
            btPublicKey = "key_acct",
            btTenantId = "tenant_acct",
            googlePayMerchantRef = null,
            googlePayStatus = null,
            orderedPaymentMethodTypesAndWallets = listOf("card"),
            accountId = "acc_merchant_A",
        )
        val (state, events) = load { wallet }
        assertTrue(state is PaymentSheetState.Ready)
        assertEquals(wallet, (state as PaymentSheetState.Ready).walletConfig)
        assertEquals(listOf(PaypercutEvent.Loaded), events)
    }
}
