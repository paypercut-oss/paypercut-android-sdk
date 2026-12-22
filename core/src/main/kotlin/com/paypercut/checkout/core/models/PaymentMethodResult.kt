package com.paypercut.checkout.core.models

/** A billing address collected on the sheet (or from a wallet). Mirrors `billing_details.address`. */
data class BillingAddress(
    val line1: String? = null,
    val line2: String? = null,
    val city: String? = null,
    val state: String? = null,
    val postalCode: String? = null,
    val country: String? = null,
) {
    /** `true` when no field is set. */
    val isEmpty: Boolean
        get() = listOf(line1, line2, city, state, postalCode, country).all { it.isNullOrEmpty() }
}

/**
 * Billing details produced with the payment method. Pass these to your backend as `billing_details`
 * when you confirm the payment.
 */
data class BillingDetails(
    val name: String? = null,
    val email: String? = null,
    val phone: String? = null,
    val address: BillingAddress? = null,
)

/**
 * A payment method produced by the SDK for the integrator to confirm server-side.
 *
 * The SDK does **not** run the payment — it tokenizes on-device and creates a
 * reusable payment method (or selects a saved one), then hands this back. The integrator's server
 * confirms the payment using [paymentMethodId] with its own credentials.
 */
data class PaymentMethodCreated(
    val paymentMethodId: String,
    val type: String = "card",
    // "google_pay" when created from a wallet; null for a manually-entered or saved card.
    val wallet: String? = null,
    val billingEmail: String? = null,
    // Whether the card is to be saved for future payments: always `true` in setup and subscription
    // mode; in payment mode, the buyer's save-card opt-in. When `true`, create or confirm the payment
    // intent on your server with `setup_future_usage` (`on_session` or `off_session`) and the
    // `customer` to save it to.
    val saveForFutureUse: Boolean = false,
    // Billing details collected on the sheet — pass as `billing_details` when you confirm.
    val billingDetails: BillingDetails? = null,
)

/** The single terminal outcome the host acts on. */
sealed interface PaymentMethodResult {
    /** A payment method is ready (card / Google Pay / saved) — hand [paymentMethod] to your backend. */
    data class Created(val paymentMethod: PaymentMethodCreated) : PaymentMethodResult

    /**
     * A BLIK code was entered. BLIK is **not** a reusable payment method: your backend confirms the
     * checkout with this [code] (`payment_method_options.blik.code`) and then polls the checkout
     * status until it resolves. Time-sensitive — the code is single-use and expires (~2 min).
     */
    data class Blik(val code: String) : PaymentMethodResult

    /** The customer dismissed the sheet without producing a payment method. */
    data object Cancelled : PaymentMethodResult

    /**
     * The sheet could not load, so no payment method can be produced. [message] is safe to show the
     * buyer. Errors during a payment attempt keep the sheet open for a retry and arrive only as
     * [PaypercutEvent.Error].
     */
    data class Failed(val message: String) : PaymentMethodResult
}
