package com.paypercut.checkout.core.models

/**
 * Merchant-level overrides for the payment sheet UI.
 *
 * Which payment methods appear and their order is driven by
 * CheckoutSession.paymentMethodTypes (set server-side). These fields are
 * UI-preference overrides only — they cannot add methods the session does not already allow.
 */
data class PaymentMethodConfig(
    val savedPaymentMethods: SavedPmMode = SavedPmMode.ENABLED,
)

enum class SavedPmMode {
    DISABLED,
    ENABLED,
    REMOVE_ALLOWED,
}
