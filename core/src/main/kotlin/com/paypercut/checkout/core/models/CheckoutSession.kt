package com.paypercut.checkout.core.models

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull

@Serializable
data class CheckoutSession(
    val id: String,
    // The publishable key comes from the SDK config (PaypercutConfig.publishableKey).
    val key: String? = null,
    @SerialName("amount_total") val amountTotal: Long,
    val currency: CheckoutCurrency,
    @SerialName("payment_method_types") val paymentMethodTypes: List<String>,
    val mode: PaymentMode,
    // Button-label intent from the checkout: pay / book / donate / subscribe (auto/absent → pay).
    // Drives the Pay and wallet button labels.
    @SerialName("submit_type") val submitType: String? = null,
    val status: CheckoutStatus,
    @SerialName("expires_at") val expiresAt: String,
    val livemode: Boolean,
    val customer: CheckoutCustomer? = null,
    // Top-level email set by the merchant at session-creation time (no customer object needed).
    @SerialName("customer_email") val customerEmail: String? = null,
    @SerialName("saved_payment_method_options") val savedPaymentMethodOptions: SavedPaymentMethodOptions? = null,
    @SerialName("account_settings") val accountSettings: AccountSettings? = null,
    @SerialName("billing_address_collection") val billingAddressCollection: String? = null,
    @SerialName("next_action") val nextAction: NextAction? = null,
    // Wallet configuration — present when the session allows wallet payment methods.
    // Google Pay requires both fields: btTenantId is the gateway merchant id used in the payment
    // request; googlePayMerchantRef is the Google-issued merchant ID.
    @SerialName("bt_tenant_id") val btTenantId: String? = null,
    val domain: SessionDomain? = null,
    // The API returns `payment_intent` as either an ID string (raw) or an expanded object.
    // Typed as JsonElement so both parse; read the save-relevant field via [setupFutureUsage]
    // rather than modelling the whole intent.
    @SerialName("payment_intent") val paymentIntent: JsonElement? = null,
) {
    /**
     * `payment_intent.setup_future_usage`, or null when the intent is unexpanded (a bare
     * string) or the field is absent. When non-null the merchant already forces future
     * usage, so the "save card" checkbox is suppressed.
     */
    val setupFutureUsage: String?
        get() = (paymentIntent as? JsonObject)
            ?.get("setup_future_usage")
            ?.let { (it as? JsonPrimitive)?.contentOrNull }

    /** The payment intent id — `payment_intent` when it's a bare string, or its `.id` when expanded. */
    val paymentIntentId: String?
        get() = when (val pi = paymentIntent) {
            is JsonPrimitive -> pi.contentOrNull
            is JsonObject -> (pi["id"] as? JsonPrimitive)?.contentOrNull
            else -> null
        }

    /** The payment method id, when `payment_intent` is expanded and carries `payment_method`. */
    val paymentMethodId: String?
        get() = (paymentIntent as? JsonObject)
            ?.get("payment_method")
            ?.let { (it as? JsonPrimitive)?.contentOrNull }

    /**
     * `payment_intent.status` when expanded (e.g. `succeeded`, `requires_payment_method`,
     * `processing`). Used to detect an async payment attempt that failed while the checkout
     * itself is still `open`.
     */
    val paymentIntentStatus: String?
        get() = (paymentIntent as? JsonObject)
            ?.get("status")
            ?.let { (it as? JsonPrimitive)?.contentOrNull }

    /**
     * Whether to show the buyer's "save card" checkbox in the card form: payment mode only, the
     * checkout allows saving (`payment_method_save == "enabled"`) and the merchant hasn't already
     * forced it via `setup_future_usage`. Setup and subscription always save the card, so there is
     * nothing to ask.
     */
    val showSaveCardCheckbox: Boolean
        get() {
            if (setupFutureUsage != null || mode != PaymentMode.payment) return false
            return savedPaymentMethodOptions?.paymentMethodSave == "enabled"
        }

    companion object {
        /**
         * Builds the session the sheet renders from the headless config — no checkout fetch. The
         * integrator-supplied saved methods become the customer's payment methods so the existing
         * saved-card UI renders them unchanged.
         */
        fun headless(config: PaypercutConfig): CheckoutSession {
            val methods = config.savedPaymentMethods.map {
                SavedPaymentMethod(
                    id = it.id,
                    type = "card",
                    card = SavedCard(
                        brand = it.brand ?: "",
                        last4 = it.last4 ?: "",
                        expMonth = it.expMonth ?: 0,
                        expYear = it.expYear ?: 0,
                    ),
                )
            }
            val customer = if (methods.isEmpty() && config.customerEmail.isNullOrBlank()) {
                null
            } else {
                CheckoutCustomer(id = null, email = config.customerEmail, paymentMethods = methods)
            }
            return CheckoutSession(
                id = "headless",
                amountTotal = config.amount,
                currency = CheckoutCurrency(iso = config.currency, scale = config.currencyScale),
                paymentMethodTypes = config.paymentMethodTypes,
                mode = config.mode,
                submitType = config.submitType.name,
                status = CheckoutStatus.open,
                expiresAt = "",
                // No checkout to declare live/test; infer from the publishable key.
                livemode = config.publishableKey.startsWith("pk_live"),
                customer = customer,
                customerEmail = config.customerEmail,
                savedPaymentMethodOptions =
                    if (config.allowSaveCard) SavedPaymentMethodOptions(paymentMethodSave = "enabled") else null,
                billingAddressCollection = config.billingAddressCollection.name,
                paymentIntent = null,
            )
        }
    }
}

@Serializable
data class CheckoutCurrency(
    val iso: String,
    val scale: Int,
)

@Serializable
enum class PaymentMode { payment, setup, subscription }

/**
 * The submit-type intent that drives the pay / wallet button verb. `auto` and `pay` render
 * "Pay <amount>"; `book` / `donate` / `subscribe` render the bare verb. Ignored in `setup` mode,
 * where the button always reads "Save card". Mirrors the iOS SDK's `SubmitType`.
 */
@Serializable
enum class SubmitType { auto, pay, book, donate, subscribe }

/**
 * Whether the sheet collects the buyer's billing address. `auto` (default) collects it only when the
 * integrator supplies a [PaypercutConfig.billingAddress] prefill; `required` always collects it.
 */
enum class BillingAddressCollection { auto, required }

@Serializable
enum class CheckoutStatus { open, complete, expired }

@Serializable
data class CheckoutCustomer(
    val id: String? = null,
    val email: String? = null,
    @SerialName("payment_methods") val paymentMethods: List<SavedPaymentMethod> = emptyList(),
)

@Serializable
data class SavedPaymentMethod(
    val id: String,
    val type: String = "card",
    val card: SavedCard,
)

@Serializable
data class SavedCard(
    val brand: String,
    @SerialName("last4") val last4: String,
    @SerialName("exp_month") val expMonth: Int,
    @SerialName("exp_year") val expYear: Int,
    @SerialName("cardholder_name") val cardholderName: String? = null,
    @SerialName("display_brand") val displayBrand: String? = null,
    val funding: String? = null,
)

@Serializable
data class SavedPaymentMethodOptions(
    @SerialName("payment_method_save") val paymentMethodSave: String? = null,
    @SerialName("payment_method_remove") val paymentMethodRemove: String? = null,
)

@Serializable
data class AccountSettings(
    @SerialName("display_name") val displayName: String? = null,
    @SerialName("logo_url") val logoUrl: String? = null,
    @SerialName("country") val country: String? = null,
)

/**
 * The confirm response's `next_action`. The `type` is `use_sdk` (with
 * `use_sdk.sdk == "three_d_secure"`), `redirect_to_url`, or `blik_authorize`.
 */
@Serializable
data class NextAction(
    val type: String,                         // "use_sdk" | "redirect_to_url" | "blik_authorize"
    @SerialName("use_sdk") val useSdk: NextActionUseSdk? = null,
    @SerialName("redirect_to_url") val redirectToUrl: NextActionRedirect? = null,
) {
    /** True when the backend is asking the client to run the native 3DS SDK. */
    val isThreeDSSdk: Boolean
        get() = type == "use_sdk" && useSdk?.sdk == "three_d_secure"

    /** True when the backend is waiting for the buyer to authorize BLIK in their banking app. */
    val isBlikAuthorize: Boolean
        get() = type == "blik_authorize"
}

@Serializable
data class NextActionUseSdk(
    val sdk: String,                          // "three_d_secure"
    // Opaque metadata (payment_intent, payment_method, attempt, …). Typed as JsonElement so
    // mixed value types never break parsing; not read by the SDK.
    val metadata: JsonElement? = null,
)

@Serializable
data class NextActionRedirect(
    val url: String,
)

@Serializable
data class SessionDomain(
    @SerialName("domain_name") val domainName: String? = null,
    val wallets: DomainWallets? = null,
)

@Serializable
data class DomainWallets(
    @SerialName("google_pay") val googlePay: GooglePayDomain? = null,
)

@Serializable
data class GooglePayDomain(
    // Google Pay console merchant ID (from merchant onboarding).
    @SerialName("merchant_ref") val merchantRef: String? = null,
    // "active" when the merchant is verified in the Google Pay console.
    val status: String? = null,
)
