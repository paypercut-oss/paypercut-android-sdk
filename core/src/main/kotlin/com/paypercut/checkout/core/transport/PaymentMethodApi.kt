package com.paypercut.checkout.core.transport

import com.paypercut.checkout.core.api.PaypercutApiClient
import com.paypercut.checkout.core.api.apiCall
import com.paypercut.checkout.core.api.dto.toCreatePaymentMethodDto
import com.paypercut.checkout.core.models.BillingAddress
import com.paypercut.checkout.core.models.TokenizedCard
import com.paypercut.checkout.core.threeds.ThreeDSProof

/**
 * Creates a reusable payment method directly against the Paypercut API, authenticated with the
 * publishable key. The base URL is `env.apiBaseUrl`. Returns the `pm_…` id, which the integrator
 * confirms server-side. See [PaypercutApiClient.createPaymentMethod].
 */
class PaymentMethodApi(
    apiBaseUrl: String,
    enableLogging: Boolean = false,
    account: String? = null,
) {
    private val client = PaypercutApiClient.create(apiBaseUrl, enableLogging, account)

    /**
     * @param key       the merchant Paypercut publishable key (`pk_…`, i.e. `session.key`).
     * @param card      the on-device tokenization result (manual card or Google Pay).
     * @param email     buyer email for `billing_details`, when known.
     * @param customerId optional customer to attach the method to.
     * @param billing   billing address collected on the sheet (or from a wallet), for `billing_details`.
     * @return the created payment method id (`pm_…`).
     */
    suspend fun create(
        key: String,
        card: TokenizedCard,
        email: String?,
        customerId: String? = null,
        threeDSProof: ThreeDSProof? = null,
        confirmationSessionId: String? = null,
        billing: BillingAddress? = null,
    ): String = apiCall {
        client.createPaymentMethod(
            key = key,
            // This endpoint reads the publishable key from the body (not ?key=) — set it on the body.
            body = card.toCreatePaymentMethodDto(
                email = email, customerId = customerId.nonBlankOrNull(), threeDSProof = threeDSProof,
                confirmationSessionId = confirmationSessionId, billing = billing,
            ).copy(key = key),
        ).id
    }
}
