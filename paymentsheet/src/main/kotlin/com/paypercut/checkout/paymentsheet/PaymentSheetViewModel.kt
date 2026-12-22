package com.paypercut.checkout.paymentsheet

import android.app.Activity
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.paypercut.checkout.core.api.PaypercutApiException
import com.paypercut.checkout.core.models.BillingAddress
import com.paypercut.checkout.core.models.BillingDetails
import com.paypercut.checkout.core.models.CheckoutSession
import com.paypercut.checkout.core.models.PaypercutConfig
import com.paypercut.checkout.core.models.CheckoutStatus
import com.paypercut.checkout.core.models.PaymentMethodCreated
import com.paypercut.checkout.core.models.PaymentMethodResult
import com.paypercut.checkout.core.models.PaymentMode
import com.paypercut.checkout.core.models.PaypercutErrorDetails
import com.paypercut.checkout.core.models.PaypercutErrorStage
import com.paypercut.checkout.core.models.PaypercutEvent
import com.paypercut.checkout.core.models.TokenizedCard
import com.paypercut.checkout.core.threeds.ThreeDSAuthentication
import com.paypercut.checkout.core.threeds.ThreeDSOutcome
import com.paypercut.checkout.core.threeds.ThreeDSProvider
import com.paypercut.checkout.core.threeds.ThreeDSSessionStartFailure
import com.paypercut.checkout.core.transport.ConfirmTransport
import com.paypercut.checkout.core.transport.ConfirmationSessionApi
import com.paypercut.checkout.core.transport.PaymentMethodApi
import com.paypercut.checkout.elements.WalletConfig
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * The sheet renders the session (card fields, Google Pay, saved cards) and, on the
 * CTA, **creates a reusable payment method** and hands it back — it does not confirm the payment.
 * The integrator confirms server-side with the returned `pm_…` id.
 */
internal class PaymentSheetViewModel(
    // Loads the session and detaches a saved card. No confirm.
    private val transport: ConfirmTransport,
    // Creates a payment method directly against the Paypercut API (publishable-key authed).
    private val paymentMethods: PaymentMethodApi,
    // Merchant Paypercut publishable key (`pk_…`) — from the SDK config, not the session response.
    private val publishableKey: String,
    // Resolves the tokenization key + wallet availability for the session. The sheet can't render
    // without it, so a failure fails the load.
    private val loadWalletConfig: suspend (CheckoutSession) -> WalletConfig,
    // Localized string lookup by resource id.
    private val strings: (Int) -> String,
    private val config: PaypercutConfig,
    // Records the tokenization on a confirmation session.
    private val confirmationSessions: ConfirmationSessionApi,
    // Called with the confirmation session id so the SDK can retain it for a later 3DS retrigger.
    private val onConfirmationSession: (String) -> Unit = {},
    // Optional 3-D Secure provider. When set, a manual-card payment runs 3DS before the payment
    // method is created; null skips 3DS.
    private val threeDSProvider: ThreeDSProvider? = null,
    // Receives the details of every error shown to the buyer (exposed as `Paypercut.lastError`).
    private val onError: (PaypercutErrorDetails) -> Unit = {},
    // Development log line, used only when the integrator enables logging.
    private val log: (String) -> Unit = {},
) : ViewModel() {

    private val _uiState = MutableStateFlow<PaymentSheetState>(PaymentSheetState.Loading)
    val uiState: StateFlow<PaymentSheetState> = _uiState.asStateFlow()

    // Observational events for the integrator, alongside the in-sheet UI. Non-terminal; the terminal
    // outcome flows via onResult.
    private val _events = MutableSharedFlow<PaypercutEvent>(extraBufferCapacity = 16)
    val events: SharedFlow<PaypercutEvent> = _events.asSharedFlow()

    @Volatile private var currentSession: CheckoutSession? = null
    @Volatile private var currentWalletConfig: WalletConfig? = null

    init { loadSession() }

    fun loadSession() {
        viewModelScope.launch {
            _uiState.value = PaymentSheetState.Loading
            // Checkout-less: synthesize the session from config (no fetch), then load the wallet config
            // (tokenization public key + Google Pay availability).
            val session = CheckoutSession.headless(config)
            currentSession = session
            runCatching { loadWalletConfig(session) }
                .onSuccess { walletConfig ->
                    currentWalletConfig = walletConfig
                    showForm()
                    emit(PaypercutEvent.Loaded)
                }
                .onFailure { e ->
                    // The sheet cannot continue: report the error, then end with a Failed result.
                    var message = ""
                    reportError(PaypercutErrorStage.sessionLoad, (e as? PaypercutApiException)?.code, e) { message = it }
                    _uiState.value = PaymentSheetState.Result(PaymentMethodResult.Failed(message))
                }
        }
    }

    /**
     * New card / Google Pay: run 3-D Secure (if a provider is wired and this is a manual card), then
     * create a reusable payment method from the tokenization and emit it. On failure the error is
     * shown inline and the form stays mounted so the customer can retry. [activity] is needed only to
     * present a mandated 3DS challenge.
     */
    fun createPaymentMethod(
        activity: Activity,
        tokenizedCard: TokenizedCard,
        email: String?,
        billing: BillingAddress? = null,
    ) {
        val session = currentSession ?: return
        val walletConfig = currentWalletConfig ?: return
        viewModelScope.launch {
            showForm(isProcessing = true)
            val confirmationSessionId = startConfirmationSession(tokenizedCard) ?: return@launch

            // Authenticated on a 3DS session created from the confirmation session.
            val provider = threeDSProvider
            if (provider != null && requiresThreeDS(tokenizedCard)) {
                val threeDSSessionId = runCatching { confirmationSessions.createThreeDSSession(confirmationSessionId, config.customer) }
                    .getOrNull()
                val auth = runCatching {
                    provider.authenticate(
                        activity = activity,
                        tokenId = tokenizedCard.tokenId,
                        tokenIntentId = tokenizedCard.tokenIntentId,
                        cardBrand = tokenizedCard.brand,
                        btPublicKey = walletConfig.btPublicKey,
                        liveMode = session.livemode,
                        cardholderName = tokenizedCard.cardholderName,
                        cardholderEmail = email,
                        threeDSSessionId = threeDSSessionId,
                        requestChallenge = false,
                    )
                }.getOrElse { e ->
                    if (e is ThreeDSSessionStartFailure) {
                        if (!proceedsWithoutThreeDS(threeDSSessionId, e)) {
                            stopThreeDSUnavailable(threeDSSessionId, e)
                            return@launch
                        }
                        ThreeDSAuthentication(ThreeDSOutcome.Authenticated(null))
                    } else {
                        ThreeDSAuthentication(ThreeDSOutcome.Failed(e.message ?: "threeds_error"))
                    }
                }
                when (val outcome = auth.outcome) {
                    is ThreeDSOutcome.Failed -> {
                        reportError(
                            PaypercutErrorStage.threeDS,
                            "threeds_authentication_failed",
                            detail = outcome.reason,
                        ) { message -> showForm(errorMessage = message) }
                        return@launch
                    }
                    is ThreeDSOutcome.Authenticated ->
                        // Poll until the 3DS session settles before creating the payment method.
                        if (threeDSSessionId != null) {
                            runCatching { confirmationSessions.pollThreeDSSessionUntilTerminal(threeDSSessionId) }
                        }
                }
            }
            runCatching {
                paymentMethods.create(
                    key = publishableKey, card = tokenizedCard, email = email, customerId = config.customer,
                    confirmationSessionId = confirmationSessionId, billing = billing,
                )
            }.onSuccess { pmId ->
                emitCreated(pmId, tokenizedCard.walletType, email, tokenizedCard.cardholderName, tokenizedCard.saveCard, billing)
            }.onFailure { showFailure(it, PaypercutErrorStage.paymentMethodCreate) }
        }
    }

    /**
     * Creates the confirmation session and records the tokenization on it; the payment method is
     * created from this session. Returns its id, or null after showing the failure in the sheet and emitting it as an
     * [PaypercutEvent.Error] with the API's code — continuing without it would only fail later with
     * an unrelated error.
     */
    internal suspend fun startConfirmationSession(tokenizedCard: TokenizedCard): String? =
        runCatching {
            val id = confirmationSessions.createConfirmationSession(
                amount = config.amount,
                currency = config.currency,
                customer = config.customer,
                wallet = tokenizedCard.walletType,
            )
            onConfirmationSession(id)
            confirmationSessions.sendTokenizationSucceeded(id, tokenizedCard)
            id
        }.getOrElse { e ->
            showFailure(e, PaypercutErrorStage.confirmationSession)
            null
        }

    /**
     * The card's 3-D Secure version is too old for the in-app engine and the integrator set
     * `proceedOnThreeDSUnavailable`: records the failure on the 3-D Secure session and returns true so
     * the payment continues without 3-D Secure. Returns false otherwise.
     */
    internal suspend fun proceedsWithoutThreeDS(threeDSSessionId: String?, failure: ThreeDSSessionStartFailure): Boolean {
        if (failure.unsupportedVersion == null || !config.proceedOnThreeDSUnavailable) return false
        confirmationSessions.reportThreeDSSessionStartFailure(threeDSSessionId, failure)
        return true
    }

    /**
     * 3-D Secure could not be started for this card on this device. Records the failure on the 3-D
     * Secure session, then stops with `threeds_unavailable`; the payment method is not created. A card
     * whose 3-D Secure version is too old for the app gets its own message.
     */
    internal suspend fun stopThreeDSUnavailable(threeDSSessionId: String?, failure: ThreeDSSessionStartFailure) {
        confirmationSessions.reportThreeDSSessionStartFailure(threeDSSessionId, failure)
        val versionMessage = failure.unsupportedVersion?.let { strings(R.string.ppc_error_threeds_version_unsupported) }
        reportError(
            PaypercutErrorStage.threeDS,
            ThreeDSSessionStartFailure.ERROR_CODE,
            failure,
            detail = failure.unsupportedVersion?.let { "3-D Secure version $it is not supported in-app: ${failure.detail}" }
                ?: failure.detail,
            preset = versionMessage,
        ) { message ->
            showForm(errorMessage = message)
        }
    }

    private fun showFailure(e: Throwable, stage: PaypercutErrorStage) {
        reportError(stage, (e as? PaypercutApiException)?.code, e) { message -> showForm(errorMessage = message) }
    }

    /**
     * Shows [code]'s preset (or the generic message with a reference line), then reports the error to
     * the integrator: [onError] with the technical [detail], the development log, and the
     * [PaypercutEvent.Error] event.
     */
    private fun reportError(
        stage: PaypercutErrorStage,
        code: String?,
        error: Throwable? = null,
        detail: String? = error?.let(::errorDetail),
        // Overrides the code's preset when the failure has a more specific buyer message.
        preset: String? = null,
        show: (String) -> Unit,
    ) {
        val requestId = (error as? PaypercutApiException)?.requestId
        val message = buyerErrorMessage(
            preset = preset ?: presetFor(code)?.let(strings),
            generic = strings(R.string.ppc_generic_error),
            code = code,
            requestId = requestId,
        )
        show(message)
        onError(PaypercutErrorDetails(code, message, detail?.take(ERROR_DETAIL_MAX_LENGTH), requestId, stage))
        log("Error at $stage (${code ?: "network"}${requestId?.let { ", $it" } ?: ""}): ${detail ?: "-"}")
        emit(PaypercutEvent.Error(code, message))
    }

    /**
     * Card / wallet tokenization failed on-device, before a payment method could be created. Surfaces a
     * stage-tagged [PaypercutEvent.Error] (code `tokenization_failed`) so the integrator knows which
     * step failed, and reports the failure details to Paypercut for diagnostics — they are never
     * shown to the buyer. [wallet] is `"google_pay"` for a wallet
     * tokenization, `null` for a manual card.
     */
    fun onTokenizationFailed(wallet: String?, error: Throwable) {
        reportError(PaypercutErrorStage.tokenization, "tokenization_failed", error) { message ->
            showForm(errorMessage = message)
        }
        viewModelScope.launch {
            runCatching {
                val id = confirmationSessions.createConfirmationSession(
                    amount = config.amount,
                    currency = config.currency,
                    customer = config.customer,
                    wallet = wallet,
                )
                confirmationSessions.sendTokenizationFailed(id, wallet, error.message ?: "tokenization_failed")
            }
        }
    }

    /**
     * The wallet sheet (Google Pay) failed before returning a payment, other than the buyer cancelling.
     * Shown as wallet unavailable; the technical reason goes to the integrator only.
     */
    fun onWalletFailed(error: Throwable) {
        reportError(PaypercutErrorStage.wallet, "wallet_not_available", error) { message ->
            showForm(errorMessage = message)
        }
    }

    /**
     * Emitted at the start of a pay action (card tokenization or the Google Pay create call) so
     * integrators can mask their UI for the full tokenize→create window — the terminal
     * [PaypercutEvent.PaymentMethodCreated] / [PaypercutEvent.Error] ends it. The
     * sheet's own busy-state (input scrim) already covers this window; this is the observational
     * signal for the host app. Not fired for saved cards or BLIK (those resolve synchronously).
     */
    fun signalProcessing() {
        emit(PaypercutEvent.Processing)
    }

    /** Saved card: no create call — emit the already-existing payment method id. */
    fun useSavedPaymentMethod(paymentMethodId: String, email: String? = null) {
        emitCreated(paymentMethodId, wallet = null, email = email)
    }

    /**
     * BLIK: BLIK is not a reusable payment method, so the SDK just emits the entered code. The
     * integrator's backend confirms the checkout with it (`payment_method_options.blik.code`) and
     * polls the status. The SDK does not confirm or poll BLIK.
     */
    fun submitBlik(code: String) {
        emit(PaypercutEvent.BlikCodeEntered(code))
        _uiState.value = PaymentSheetState.Result(PaymentMethodResult.Blik(code))
    }

    fun removeSavedCard(paymentMethodId: String) {
        viewModelScope.launch {
            runCatching { transport.detachPaymentMethod(paymentMethodId) }
                .onSuccess { loadSession() }
        }
    }

    private fun emitCreated(
        paymentMethodId: String,
        wallet: String?,
        email: String?,
        name: String? = null,
        buyerOptedToSave: Boolean = false,
        billing: BillingAddress? = null,
    ) {
        val saveForFutureUse = resolveSaveForFutureUse(config.mode, buyerOptedToSave)
        val address = billing?.takeUnless { it.isEmpty }
        val billingDetails = if (email != null || name != null || address != null) {
            BillingDetails(name = name, email = email, phone = null, address = address)
        } else {
            null
        }
        val created = PaymentMethodCreated(
            paymentMethodId = paymentMethodId,
            wallet = wallet,
            billingEmail = email,
            saveForFutureUse = saveForFutureUse,
            billingDetails = billingDetails,
        )
        // Observational event so integrators can react in onEvent; the terminal Result carries it too.
        emit(PaypercutEvent.PaymentMethodCreated(paymentMethodId, created.type, wallet, saveForFutureUse))
        _uiState.value = PaymentSheetState.Result(PaymentMethodResult.Created(created))
    }

    private fun showForm(isProcessing: Boolean = false, errorMessage: String? = null) {
        val session = currentSession ?: return
        val walletConfig = currentWalletConfig ?: return
        _uiState.value = PaymentSheetState.Ready(session, walletConfig, isProcessing, errorMessage)
    }

    private fun emit(event: PaypercutEvent) {
        _events.tryEmit(event)
    }
}

internal sealed class PaymentSheetState {
    object Loading : PaymentSheetState()
    data class Ready(
        val session: CheckoutSession,
        val walletConfig: WalletConfig,
        val isProcessing: Boolean = false,
        val errorMessage: String? = null,
    ) : PaymentSheetState()
    data class Result(val result: PaymentMethodResult) : PaymentSheetState()
}

/**
 * Setup and subscription modes save the card for reuse, so it's always reported as saved; in payment
 * mode it reflects the buyer's save-card opt-in.
 */
internal fun resolveSaveForFutureUse(mode: PaymentMode, buyerOptedToSave: Boolean): Boolean = when (mode) {
    PaymentMode.setup, PaymentMode.subscription -> true
    PaymentMode.payment -> buyerOptedToSave
}

/**
 * Whether the card is authenticated with 3-D Secure before its payment method is created
 */
internal fun requiresThreeDS(card: TokenizedCard): Boolean =
    card.walletType == null || card.tokenAuthMethod.equals("PAN_ONLY", ignoreCase = true)
