package com.paypercut.checkout.core.models

import com.paypercut.checkout.core.PaypercutEnvironment

/**
 * A saved payment method the integrator supplies at init (fetched server-to-server). When one or
 * more are passed, the sheet offers them for one-tap selection; selecting one returns its `pm_…`
 * as-is (no tokenization).
 */
data class SavedPaymentMethodInput(
    val id: String,
    val brand: String? = null,
    val last4: String? = null,
    val expMonth: Int? = null,
    val expYear: Int? = null,
)

/**
 * Immutable configuration for a payment sheet. The integrator supplies the transaction context
 * directly — [publishableKey] (which resolves the account) plus [amount]/[currency]. The sheet
 * tokenizes on-device and returns a payment method for the backend to charge. No checkout session
 * is created or required.
 */
data class PaypercutConfig(
    val publishableKey: String,
    /** The connected account to act for, when a platform key collects on behalf of a merchant. Fixed
     * for this configuration; omit to use the publishable key's own account. Must already be
     * normalized with [normalizeAccount]. */
    val account: String? = null,
    val amount: Long,
    val currency: String,
    val currencyScale: Int = 2,
    val mode: PaymentMode = PaymentMode.payment,
    /** The submit-type intent driving the pay / wallet button verb (`auto`/`pay` → "Pay <amount>";
     * `book`/`donate`/`subscribe` → the bare verb). Ignored in setup mode, where the button always
     * reads "Save card". */
    val submitType: SubmitType = SubmitType.auto,
    val paymentMethodTypes: List<String> = listOf("card"),
    /** Saved methods to offer, supplied by the integrator. Rendered only when non-empty. */
    val savedPaymentMethods: List<SavedPaymentMethodInput> = emptyList(),
    /** Offer the "save card" checkbox (payment mode). In setup mode saving is required consent. */
    val allowSaveCard: Boolean = true,
    /** Whether the card form collects a billing address. `auto` (default) collects it only when a
     * [billingAddress] prefill is supplied; `required` always collects it. */
    val billingAddressCollection: BillingAddressCollection = BillingAddressCollection.auto,
    /** Pre-fill the billing address; when set, the billing section renders collapsed. */
    val billingAddress: BillingAddress? = null,
    /** A known customer email — hides the email field and feeds billing + 3-D Secure. */
    val customerEmail: String? = null,
    /** A known customer id (`01…`), when the integrator has selected one. Attributes the payment
     * method to that customer. */
    val customer: String? = null,
    val environment: PaypercutEnvironment = PaypercutEnvironment.PROD,
    val locale: String? = null,
    val appearance: Appearance = Appearance(),
    val enableLogging: Boolean = false,
    /** When 3-D Secure comes back `unavailable`, proceed with the payment (no liability shift)
     * instead of treating it as a failure. Defaults to `false` (fail-closed). */
    val proceedOnThreeDSUnavailable: Boolean = false,
) {
    init {
        require(publishableKey.isNotBlank()) { "publishableKey must not be blank" }
        require(currency.isNotBlank()) { "currency must not be blank" }
        require(account == normalizeAccount(account)) { "account must not have surrounding whitespace" }
        if (enableLogging && environment == PaypercutEnvironment.PROD) {
            android.util.Log.w("PaypercutSDK", "enableLogging=true in PROD environment. Disable before releasing.")
        }
    }

    companion object {
        private val ASCII_WHITESPACE = setOf(' ', '\t', '\n', '\r', '\u000B', '\u000C')

        /**
         * Trims surrounding ASCII whitespace from a connected account id and requires the rest to be
         * printable ASCII (it travels in a request header), so other Unicode spaces are rejected. An
         * empty result is kept: Paypercut rejects it rather than the SDK silently dropping it.
         */
        fun normalizeAccount(account: String?): String? {
            val trimmed = account?.trim { it in ASCII_WHITESPACE } ?: return null
            require(trimmed.all { it in ' '..'~' }) { "account must contain only printable ASCII characters" }
            return trimmed
        }
    }
}
