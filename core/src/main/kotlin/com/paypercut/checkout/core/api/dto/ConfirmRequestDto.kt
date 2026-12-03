package com.paypercut.checkout.core.api.dto

import com.paypercut.checkout.core.transport.ConfirmRequest
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
internal data class ConfirmRequestDto(
    // Saved-card path: only this field is set.
    @SerialName("payment_method") val paymentMethod: String? = null,
    // New-card path.
    @SerialName("payment_method_data") val paymentMethodData: PaymentMethodDataDto? = null,
    @SerialName("payment_method_options") val paymentMethodOptions: PaymentMethodOptionsDto? = null,
    @SerialName("save_payment_method") val savePaymentMethod: Boolean? = null,
)

@Serializable
internal data class PaymentMethodDataDto(
    val type: String,
    val card: CardDataDto? = null,
    @SerialName("billing_details") val billingDetails: BillingDetailsDto? = null,
)

@Serializable
internal data class BillingDetailsDto(
    val email: String? = null,
    val name: String? = null,
    val phone: String? = null,
    val address: AddressDto? = null,
)

@Serializable
internal data class AddressDto(
    val line1: String? = null,
    val line2: String? = null,
    val city: String? = null,
    val state: String? = null,
    @SerialName("postal_code") val postalCode: String? = null,
    val country: String? = null,
)

@Serializable
internal data class CardDataDto(
    @SerialName("token_id") val tokenId: String? = null,
    @SerialName("token_intent_id") val tokenIntentId: String? = null,
    val iin: String? = null,
    val last4: String? = null,
    val fingerprint: String? = null,
    val brand: String? = null,
    @SerialName("display_brand") val displayBrand: String? = null,
    val network: String? = null,
    val funding: String? = null,
    val issuer: String? = null,
    val country: String? = null,              // card issuer country
    val segment: String? = null,
    @SerialName("exp_month") val expMonth: Int? = null,
    @SerialName("exp_year") val expYear: Int? = null,
    @SerialName("cardholder_name") val cardholderName: String? = null,
    val wallet: WalletDto? = null,
)

@Serializable
internal data class WalletDto(
    val type: String,
    @SerialName("auth_method") val authMethod: String? = null,
    @SerialName("token_source") val tokenSource: TokenSourceDto? = null,
)

@Serializable
internal data class TokenSourceDto(
    val type: String,
)

@Serializable
internal data class PaymentMethodOptionsDto(
    val type: String,
    val card: CardOptionsDto? = null,
    val blik: BlikOptionsDto? = null,
)

@Serializable
internal data class BlikOptionsDto(
    val code: String,
)

@Serializable
internal data class CardOptionsDto(
    @SerialName("request_three_d_secure") val requestThreeDSecure: String? = null,
    // Set on re-confirm once a 3DS authentication result is available.
    @SerialName("three_d_secure") val threeDSecure: ThreeDSecureOptionsDto? = null,
)

// Carries either the `session_id` (confirm) or the externally-provided proof (payment-method create
// — cryptogram/ECI from a native challenge). Fields are optional; kotlinx omits the unset ones, so
// each caller sends only what it has.
@Serializable
internal data class ThreeDSecureOptionsDto(
    @SerialName("session_id") val sessionId: String? = null,
    val cryptogram: String? = null,
    @SerialName("electronic_commerce_indicator") val electronicCommerceIndicator: String? = null,
    @SerialName("transaction_id") val transactionId: String? = null,
    val version: String? = null,
)

internal fun ConfirmRequest.toConfirmRequestDto(): ConfirmRequestDto = when (this) {
    is ConfirmRequest.Blik -> toBlikDto()
    is ConfirmRequest.Card -> toCardDto()
}

// BLIK — the 6-digit code, plus optional billing details. No tokenization / card data.
private fun ConfirmRequest.Blik.toBlikDto(): ConfirmRequestDto {
    val billingDetails = if (email != null || name != null) {
        BillingDetailsDto(email = email, name = name)
    } else {
        null
    }
    return ConfirmRequestDto(
        paymentMethodData = PaymentMethodDataDto(type = "blik", billingDetails = billingDetails),
        paymentMethodOptions = PaymentMethodOptionsDto(type = "blik", blik = BlikOptionsDto(code = code)),
    )
}

private fun ConfirmRequest.Card.toCardDto(): ConfirmRequestDto {
    // Every card confirm carries request_three_d_secure ("any"), plus the full three_d_secure block
    // once a 3DS authentication result is available (re-confirm).
    val cardOptions = CardOptionsDto(
        requestThreeDSecure = "any",
        threeDSecure = threeDSResult?.let { ThreeDSecureOptionsDto(sessionId = it.sessionId) },
    )

    // Saved-card path: the API needs the payment method ID, plus the 3DS options and the save flag.
    if (savedPaymentMethodId != null) {
        return ConfirmRequestDto(
            paymentMethod = savedPaymentMethodId,
            paymentMethodOptions = PaymentMethodOptionsDto(type = "card", card = cardOptions),
            savePaymentMethod = saveCard,
        )
    }

    // New-card path: build nested payment_method_data / payment_method_options.
    val card = tokenizedCard
    val wallet = card.walletType?.let { type ->
        WalletDto(
            type = type,
            authMethod = card.tokenAuthMethod?.lowercase(),
            tokenSource = card.tokenResourceType?.let { TokenSourceDto(type = it) },
        )
    }

    val cardData = CardDataDto(
        tokenId = if (card.tokenIntentId == null) card.tokenId else null,
        tokenIntentId = card.tokenIntentId,
        iin = card.bin,
        last4 = card.last4,
        fingerprint = card.fingerprint,
        brand = card.brand,
        displayBrand = card.displayBrand,
        network = card.network,
        funding = card.funding,
        issuer = card.issuer,
        country = card.issuerCountry,
        segment = card.segment,
        expMonth = card.expMonth,
        expYear = card.expYear,
        cardholderName = card.cardholderName,
        wallet = wallet,
    )

    // billing_details.name falls back to the cardholder name.
    val name = card.cardholderName
    val billingDetails = if (email != null || name != null) {
        BillingDetailsDto(email = email, name = name)
    } else {
        null
    }

    return ConfirmRequestDto(
        paymentMethodData = PaymentMethodDataDto(type = "card", card = cardData, billingDetails = billingDetails),
        paymentMethodOptions = PaymentMethodOptionsDto(type = "card", card = cardOptions),
        savePaymentMethod = saveCard,
    )
}
