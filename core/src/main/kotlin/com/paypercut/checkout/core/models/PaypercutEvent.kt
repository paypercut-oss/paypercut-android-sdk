package com.paypercut.checkout.core.models

/**
 * Observational lifecycle events emitted by the PaymentSheet **alongside** its own in-sheet UI.
 *
 * These exist for integrator side-effects — analytics, logging, navigation — and never require
 * the host app to render anything: the sheet already shows its own banners/spinners. The single
 * terminal outcome still arrives via `onResult(PaymentMethodResult)`; this stream is additive and
 * non-terminal (e.g. an [Error] fires while the sheet stays open for retry).
 */
sealed interface PaypercutEvent {
    /** The checkout session loaded and the form is now shown. */
    object Loaded : PaypercutEvent

    /** A tokenization / create-payment-method round-trip started. */
    object Processing : PaypercutEvent

    /**
     * A payment method was produced — hand [paymentMethodId] to your backend to confirm.
     *
     * @param type             always `"card"` (Google Pay produces a card-backed method).
     * @param wallet           `"google_pay"` when created from a wallet; `null` for a manual or saved card.
     * @param saveForFutureUse whether the card is to be saved: always `true` in setup and subscription
     *   mode; in payment mode, the buyer's save-card opt-in. When `true`, create or confirm the
     *   payment intent on your server with `setup_future_usage` (`on_session` or `off_session`) and
     *   the `customer`.
     */
    data class PaymentMethodCreated(
        val paymentMethodId: String,
        val type: String,
        val wallet: String?,
        val saveForFutureUse: Boolean = false,
    ) : PaypercutEvent

    /**
     * A BLIK code was entered — your backend confirms the checkout with it and polls. BLIK is not a
     * reusable payment method, so there is no `paymentMethodId`.
     */
    data class BlikCodeEntered(val code: String) : PaypercutEvent

    /** A recoverable error was shown in the sheet. [code] is the Paypercut error code when available. */
    data class Error(val code: String?, val message: String) : PaypercutEvent

    /** The checkout session has expired. */
    object Expired : PaypercutEvent
}
