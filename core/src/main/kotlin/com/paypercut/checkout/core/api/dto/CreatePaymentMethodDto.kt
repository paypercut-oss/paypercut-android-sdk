package com.paypercut.checkout.core.api.dto

import com.paypercut.checkout.core.models.TokenizedCard
import com.paypercut.checkout.core.threeds.ThreeDSProof
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * `POST /v1/payment_methods` — the core call. The SDK tokenizes on-device and creates a reusable
 * payment method against the Paypercut API (publishable-key auth); the returned `pm_…` id is handed
 * to the integrator, who confirms the payment server-side.
 */
@Serializable
internal data class CreatePaymentMethodDto(
    // The API authenticates `POST /v1/payment_methods` from the **body** `key` (not `?key=`).
    val key: String? = null,
    // No default: kotlinx omits default-valued properties (encodeDefaults=off), and `type` is
    // required. Always pass it explicitly.
    val type: String,
    val card: PmCardDto,
    @SerialName("billing_details") val billingDetails: BillingDetailsDto? = null,
    // The token — either a token or a token intent.
    @SerialName("confirmation_token") val confirmationToken: ConfirmationTokenDto,
    // Optional — attach the method to a customer when the integrator supplies one.
    val customer: String? = null,
    // Externally-provided 3DS proof (CAVV/ECI) from a native challenge, for the liability shift.
    // Reuses the confirm DTOs (see ConfirmRequestDto.kt); the proof lives in three_d_secure.
    @SerialName("payment_method_options") val paymentMethodOptions: PaymentMethodOptionsDto? = null,
)

@Serializable
internal data class ConfirmationTokenDto(
    @SerialName("token_id") val tokenId: String? = null,
    @SerialName("token_intent_id") val tokenIntentId: String? = null,
)

@Serializable
internal data class PmCardDto(
    // The originating confirmation-session id (the API accepts it as `card[token]`).
    val token: String? = null,
    val brand: String? = null,
    val last4: String? = null,
    val iin: String? = null,
    val fingerprint: String? = null,
    val network: String? = null,
    val funding: String? = null,
    val issuer: String? = null,
    val country: String? = null,
    val segment: String? = null,
    @SerialName("exp_month") val expMonth: Int? = null,
    @SerialName("exp_year") val expYear: Int? = null,
    @SerialName("cardholder_name") val cardholderName: String? = null,
    val wallet: WalletDto? = null,
)

@Serializable
internal data class PaymentMethodResponseDto(
    val id: String,
    val type: String? = null,
)

// Maps a tokenized card (manual card or Google Pay) to the create-payment-method body.
// Token → confirmation_token (token_intent_id in payment mode, token_id otherwise); card metadata
// → card; email + cardholder name → billing_details.
internal fun TokenizedCard.toCreatePaymentMethodDto(
    email: String?,
    customerId: String? = null,
    threeDSProof: ThreeDSProof? = null,
    confirmationSessionId: String? = null,
    billing: com.paypercut.checkout.core.models.BillingAddress? = null,
): CreatePaymentMethodDto {
    val wallet = walletType?.let { type ->
        WalletDto(
            type = type,
            authMethod = tokenAuthMethod?.lowercase(),
            tokenSource = tokenResourceType?.let { TokenSourceDto(type = it) },
        )
    }
    val name = cardholderName
    return CreatePaymentMethodDto(
        type = "card",
        card = PmCardDto(
            token = confirmationSessionId,
            brand = brand,
            last4 = last4,
            iin = bin,
            fingerprint = fingerprint,
            network = network,
            funding = funding,
            issuer = issuer,
            country = issuerCountry,
            segment = segment,
            expMonth = expMonth,
            expYear = expYear,
            cardholderName = name,
            wallet = wallet,
        ),
        billingDetails = run {
            val addressDto = billing?.takeUnless { it.isEmpty }?.let {
                AddressDto(
                    line1 = it.line1, line2 = it.line2, city = it.city,
                    state = it.state, postalCode = it.postalCode, country = it.country,
                )
            }
            if (email != null || name != null || addressDto != null) {
                BillingDetailsDto(email = email, name = name, address = addressDto)
            } else {
                null
            }
        },
        confirmationToken = ConfirmationTokenDto(
            tokenId = if (tokenIntentId == null) tokenId else null,
            tokenIntentId = tokenIntentId,
        ),
        customer = customerId,
        paymentMethodOptions = threeDSProof?.let {
            PaymentMethodOptionsDto(
                type = "card",
                card = CardOptionsDto(
                    threeDSecure = ThreeDSecureOptionsDto(
                        cryptogram = it.cryptogram,
                        electronicCommerceIndicator = it.electronicCommerceIndicator,
                        transactionId = it.transactionId,
                        version = it.version,
                    ),
                ),
            )
        },
    )
}
