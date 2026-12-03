package com.paypercut.checkout.core.api.dto

import com.paypercut.checkout.core.models.TokenizedCard
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * DTOs for the confirmation session + 3DS session used by a native 3-D Secure retrigger.
 * All are publishable-key authed against the Paypercut API. `@SerialName` pins each field's wire
 * name.
 */

// ── Confirmation session ───────────────────────────────────────────────────

@Serializable
internal data class ConfirmationSessionCreateDto(
    val key: String,
    val amount: Long,
    val currency: String,
    val customer: String? = null,
    val wallet: String? = null,
    val metadata: Map<String, String>? = null,
)

@Serializable
internal data class ConfirmationSessionResponseDto(val id: String)

@Serializable
internal data class ConfirmationSessionEventDto(
    val key: String,
    val type: String,
    @SerialName("idempotency_key") val idempotencyKey: String,
    @SerialName("occurred_at") val occurredAt: String,
    val provider: String? = null,
    @SerialName("provider_request_id") val providerRequestId: String? = null,
    val data: TokenizationEventDataDto? = null,
)

@Serializable
internal data class TokenizationEventDataDto(
    val vault: String? = null,
    @SerialName("vault_token_ref") val vaultTokenRef: String? = null,
    @SerialName("vault_token_intent_ref") val vaultTokenIntentRef: String? = null,
    val authentication: String? = null,
    @SerialName("payment_method") val paymentMethod: TokenizationPaymentMethodDto? = null,
    // For tokenization_failed
    val error: String? = null,
)

@Serializable
internal data class TokenizationPaymentMethodDto(
    val kind: String = "card",
    val card: TokenizationCardDto,
)

@Serializable
internal data class TokenizationCardDto(
    // camelCase on the wire — do not convert.
    val networkToken: String? = null,
    val details: TokenizationCardDetailsDto,
)

@Serializable
internal data class TokenizationCardDetailsDto(
    val brand: String? = null,
    val funding: String? = null,
    val country: String? = null,
    val last4: String? = null,
    val bin: String? = null,
    // camelCase on the wire.
    val expMonth: Int? = null,
    val expYear: Int? = null,
    val issuer: String? = null,
    val segment: String? = null,
    val fingerprint: String? = null,
)

// ── 3DS session ────────────────────────────────────────────────────────────

@Serializable
internal data class ThreeDSSessionCreateDto(
    val key: String,
    // Exactly one of these identifies the session's origin: the payment_intent variant is used by a
    // re-confirm, the confirmation_session variant by the in-sheet flow.
    @SerialName("confirmation_session") val confirmationSession: String? = null,
    @SerialName("payment_intent") val paymentIntent: String? = null,
    // The customer the card belongs to, when the integrator supplied one.
    val customer: String? = null,
)

@Serializable
internal data class ThreeDSSessionResponseDto(val id: String)

@Serializable
internal data class ThreeDSSessionStatusDto(
    val status: String? = null,
    val terminal: Boolean? = null,
    val retryable: Boolean? = null,
    val polling: ThreeDSSessionPollingDto? = null,
)

@Serializable
internal data class ThreeDSSessionPollingDto(
    val recommended: Boolean? = null,
    @SerialName("recommended_after_ms") val recommendedAfterMs: Int? = null,
)

// ── Builders ───────────────────────────────────────────────────────────────

/** Builds the `confirmation_session.tokenization_succeeded` event from an on-device tokenization. */
internal fun tokenizationSucceededEvent(publishableKey: String, card: TokenizedCard): ConfirmationSessionEventDto {
    val intentRef = card.tokenIntentId
    return ConfirmationSessionEventDto(
        key = publishableKey,
        type = "confirmation_session.tokenization_succeeded",
        idempotencyKey = java.util.UUID.randomUUID().toString(),
        occurredAt = nowIso(),
        provider = card.walletType ?: "bt",
        providerRequestId = intentRef ?: card.tokenId,
        data = TokenizationEventDataDto(
            vault = "bt",
            vaultTokenRef = if (intentRef == null) card.tokenId else "",
            vaultTokenIntentRef = intentRef ?: "",
            authentication = "",
            paymentMethod = TokenizationPaymentMethodDto(
                kind = "card",
                card = TokenizationCardDto(
                    networkToken = null,
                    details = TokenizationCardDetailsDto(
                        brand = card.brand,
                        funding = card.funding,
                        country = card.issuerCountry,
                        last4 = card.last4,
                        bin = card.bin,
                        expMonth = card.expMonth,
                        expYear = card.expYear,
                        issuer = card.issuer,
                        segment = card.segment,
                        fingerprint = card.fingerprint,
                    ),
                ),
            ),
        ),
    )
}

/** Builds the `confirmation_session.tokenization_failed` event. */
internal fun tokenizationFailedEvent(publishableKey: String, wallet: String?, errorMessage: String): ConfirmationSessionEventDto =
    ConfirmationSessionEventDto(
        key = publishableKey,
        type = "confirmation_session.tokenization_failed",
        idempotencyKey = java.util.UUID.randomUUID().toString(),
        occurredAt = nowIso(),
        provider = wallet ?: "bt",
        data = TokenizationEventDataDto(error = errorMessage),
    )

@Serializable
internal data class ThreeDSSessionFailedEventDto(
    val key: String,
    val type: String = "three_d_secure_session.failed",
    @SerialName("idempotency_key") val idempotencyKey: String,
    @SerialName("occurred_at") val occurredAt: String,
    val data: ThreeDSSessionFailedDataDto,
)

@Serializable
internal data class ThreeDSSessionFailedDataDto(
    val message: String,
    val reason: String,
    @SerialName("provider_error_code") val providerErrorCode: String,
)

internal fun threeDSSessionStartFailedEvent(publishableKey: String, reason: String, detail: String): ThreeDSSessionFailedEventDto =
    ThreeDSSessionFailedEventDto(
        key = publishableKey,
        idempotencyKey = java.util.UUID.randomUUID().toString(),
        occurredAt = nowIso(),
        data = ThreeDSSessionFailedDataDto(message = "3-D Secure could not be started", reason = reason, providerErrorCode = detail),
    )

private fun nowIso(): String =
    java.time.format.DateTimeFormatter.ISO_INSTANT.format(java.time.Instant.now())
