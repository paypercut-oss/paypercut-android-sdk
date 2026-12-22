package com.paypercut.checkout

import android.content.Context
import com.paypercut.checkout.core.PaypercutEnvironment
import com.paypercut.checkout.core.models.Appearance
import com.paypercut.checkout.core.models.PaypercutConfig
import com.paypercut.checkout.core.models.PaypercutErrorDetails
import com.paypercut.checkout.core.transport.BffProxyTransport
import com.paypercut.checkout.core.transport.ConfirmTransport
import com.paypercut.checkout.elements.PaypercutElements

/**
 * Main entry point of the Paypercut Android SDK.
 *
 * The SDK is checkout-less — supply the transaction context directly and present the drop-in sheet:
 * ```kotlin
 * val paypercut = Paypercut(
 *     publishableKey = "pk_test_…",
 *     amount         = 2500,   // minor units
 *     currency       = "EUR",
 * )
 *
 * setContent {
 *     paypercut.PaymentSheet { result ->
 *         when (result) {
 *             is PaymentMethodResult.Created   -> confirmOnBackend(result.paymentMethod.paymentMethodId)
 *             is PaymentMethodResult.Cancelled -> finish()
 *             is PaymentMethodResult.Failed    -> showError(result.message)
 *         }
 *     }
 * }
 * ```
 *
 * The sheet tokenizes the card on-device and returns a payment method id (`pm_…`) for your backend to
 * charge. If a server confirm returns a `use_sdk` next action (`use_sdk.sdk == "three_d_secure"`),
 * call [handleNextAction] and hand the returned proof back to your server to re-confirm.
 *
 * Platforms collecting for a connected merchant pass that merchant's [account]; it applies to every
 * request this instance makes. Create a new instance to act for a different account.
 */
class Paypercut(
    val publishableKey: String,
    account: String? = null,
    val amount: Long,
    val currency: String,
    val currencyScale: Int = 2,
    val mode: PaymentMode = PaymentMode.payment,
    val submitType: SubmitType = SubmitType.auto,
    val paymentMethodTypes: List<String> = listOf("card"),
    val savedPaymentMethods: List<SavedPaymentMethodInput> = emptyList(),
    val allowSaveCard: Boolean = true,
    val billingAddressCollection: BillingAddressCollection = BillingAddressCollection.auto,
    val billingAddress: BillingAddress? = null,
    val customerEmail: String? = null,
    val customer: String? = null,
    val environment: PaypercutEnvironment = PaypercutEnvironment.PROD,
    val locale: String? = null,
    val appearance: Appearance = Appearance(),
    val enableLogging: Boolean = false,
    val proceedOnThreeDSUnavailable: Boolean = false,
) {
    /** The connected account, with surrounding whitespace trimmed. */
    val account: String? = PaypercutConfig.normalizeAccount(account)

    /** The confirmation session created during the most recent card tokenization. Retained so the
     * 3-D Secure retrigger can create a 3DS session from it. */
    var lastConfirmationSessionId: String? = null
        internal set

    /** The 3DS session created by the most recent [handleNextAction] retrigger. */
    var lastThreeDSSessionId: String? = null
        internal set

    /**
     * Details of the most recent error the payment sheet showed: its code, the message the buyer saw,
     * the technical reason, the request id and the step that failed. For logging and support only.
     */
    @Volatile
    var lastError: PaypercutErrorDetails? = null
        internal set

    val config: PaypercutConfig = PaypercutConfig(
        publishableKey = publishableKey,
        account = this.account,
        amount = amount,
        currency = currency,
        currencyScale = currencyScale,
        mode = mode,
        submitType = submitType,
        paymentMethodTypes = paymentMethodTypes,
        savedPaymentMethods = savedPaymentMethods,
        allowSaveCard = allowSaveCard,
        billingAddressCollection = billingAddressCollection,
        billingAddress = billingAddress,
        customerEmail = customerEmail,
        customer = customer,
        environment = environment,
        locale = locale,
        appearance = appearance,
        enableLogging = enableLogging,
        proceedOnThreeDSUnavailable = proceedOnThreeDSUnavailable,
    )

    /**
     * Loads the paypercut session and detaches saved cards. The sheet renders from the session, then
     * creates a payment method against the Paypercut API (see [PaymentMethodApi]).
     */
    val transport: ConfirmTransport = BffProxyTransport(
        environment = environment,
        enableLogging = enableLogging,
    )

    /**
     * Returns a [PaypercutElements] instance for building a custom card UI.
     *
     * [sessionKey] is the tokenization key used by the card fields.
     */
    fun elements(context: Context, sessionKey: String): PaypercutElements =
        PaypercutElements(context, sessionKey, appearance)
}

// Re-export types merchants interact with so a single import covers the whole API.
typealias PaymentMethodResult = com.paypercut.checkout.core.models.PaymentMethodResult
typealias PaymentMethodCreated = com.paypercut.checkout.core.models.PaymentMethodCreated
typealias PaypercutError = com.paypercut.checkout.core.models.PaypercutError
typealias PaymentMethodConfig = com.paypercut.checkout.core.models.PaymentMethodConfig
typealias PaymentMode = com.paypercut.checkout.core.models.PaymentMode
typealias SubmitType = com.paypercut.checkout.core.models.SubmitType
typealias BillingAddressCollection = com.paypercut.checkout.core.models.BillingAddressCollection
typealias SavedPaymentMethodInput = com.paypercut.checkout.core.models.SavedPaymentMethodInput
typealias BillingAddress = com.paypercut.checkout.core.models.BillingAddress
typealias BillingDetails = com.paypercut.checkout.core.models.BillingDetails
typealias ThreeDSProof = com.paypercut.checkout.core.threeds.ThreeDSProof
