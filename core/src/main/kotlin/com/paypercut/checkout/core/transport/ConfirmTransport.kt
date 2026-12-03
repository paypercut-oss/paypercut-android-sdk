package com.paypercut.checkout.core.transport

import com.paypercut.checkout.core.models.CheckoutSession
import com.paypercut.checkout.core.models.TokenizedCard

/**
 * Abstracts how confirms are sent, so the transport implementation can change without touching the
 * UI, tokenization, 3DS, saved-methods, or polling.
 */
interface ConfirmTransport {
    suspend fun fetchSession(checkoutId: String): CheckoutSession
    suspend fun confirm(checkoutId: String, payload: ConfirmRequest): CheckoutSession
    suspend fun detachPaymentMethod(paymentMethodId: String)
}

/** A confirm payload. One variant per payment method. */
sealed interface ConfirmRequest {
    val idempotencyKey: String                // caller generates per-attempt UUID
    val email: String?                        // sent in payment_method_data.billing_details.email

    /** Card / saved-card / Google Pay confirm. */
    data class Card(
        val tokenizedCard: TokenizedCard,
        override val idempotencyKey: String,
        val threeDSResult: ThreeDSResult? = null,
        val saveCard: Boolean = false,
        val savedPaymentMethodId: String? = null, // set when paying with a saved card
        override val email: String? = null,
    ) : ConfirmRequest

    /** BLIK confirm — the 6-digit code goes in `payment_method_options.blik.code`. No tokenization. */
    data class Blik(
        val code: String,
        override val idempotencyKey: String,
        override val email: String? = null,
        val name: String? = null,
    ) : ConfirmRequest
}

/**
 * The on-device outcome of the native 3DS flow. Deliberately just the [sessionId] (plus the
 * challenge transaction id): the native 3DS SDK runs authentication internally and its completion
 * callback exposes only a status — never the cryptogram/ECI. The session id identifies the
 * authentication.
 */
data class ThreeDSResult(
    val sessionId: String,
    val transactionId: String? = null,
)
