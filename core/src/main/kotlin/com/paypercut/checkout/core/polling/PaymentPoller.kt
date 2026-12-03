package com.paypercut.checkout.core.polling

import com.paypercut.checkout.core.models.CheckoutSession
import com.paypercut.checkout.core.models.CheckoutStatus
import com.paypercut.checkout.core.transport.ConfirmTransport
import kotlinx.coroutines.delay

/**
 * Polls the session until status transitions from [CheckoutStatus.open] to
 * [CheckoutStatus.complete] or [CheckoutStatus.expired], or until [maxAttempts]
 * is exhausted.
 */
class PaymentPoller(
    private val transport: ConfirmTransport,
    private val intervalMs: Long = 1_500,
    private val maxAttempts: Int = 20,
) {
    suspend fun pollUntilTerminal(checkoutId: String): CheckoutSession {
        repeat(maxAttempts) { attempt ->
            val session = transport.fetchSession(checkoutId)
            if (isTerminal(session)) return session
            if (attempt < maxAttempts - 1) delay(intervalMs)
        }
        // Return whatever we have — the paymentsheet layer decides how to surface a timeout.
        return transport.fetchSession(checkoutId)
    }

    // A failed async authorization (e.g. a declined BLIK) can leave the checkout `open` while the
    // payment intent flips to requires_payment_method/canceled — that is terminal for this attempt.
    private fun isTerminal(session: CheckoutSession): Boolean =
        session.status != CheckoutStatus.open ||
            session.paymentIntentStatus == "requires_payment_method" ||
            session.paymentIntentStatus == "canceled"
}
