package com.paypercut.checkout.core.threeds

import android.app.Activity

/**
 * The 3-D Secure authentication proof (from the challenge-result), attached to the payment-method
 * create as `payment_method_options[card][three_d_secure]` so the liability shift is applied.
 */
data class ThreeDSProof(
    val cryptogram: String,
    val electronicCommerceIndicator: String,
    val transactionId: String,
    val version: String,
)

/** The outcome of the 3-D Secure step. */
sealed interface ThreeDSOutcome {
    /** Frictionless, attempted, or a challenge the buyer completed — proceed to create the payment
     * method, attaching [proof] when the challenge-result yielded one. */
    data class Authenticated(val proof: ThreeDSProof?) : ThreeDSOutcome

    /** The issuer rejected authentication, or the buyer failed/cancelled the challenge. */
    data class Failed(val reason: String) : ThreeDSOutcome
}

/**
 * The native 3-D Secure session could not be started, for example because the device's 3-D Secure
 * engine doesn't support the protocol version the card negotiated. [detail] is the engine's error
 * text, reported to Paypercut and never shown to the buyer.
 */
class ThreeDSSessionStartFailure(detail: String) : Exception(detail.take(MAX_DETAIL_LENGTH)) {
    val detail: String = detail.take(MAX_DETAIL_LENGTH)

    companion object {
        /** The reason recorded on the 3-D Secure session; the web checkout records the same one. */
        const val REASON = "elements_three_ds_provider_session_failed"
        const val MAX_DETAIL_LENGTH = 200

        /** The error code the SDK surfaces when 3-D Secure can't be started. */
        const val ERROR_CODE = "threeds_unavailable"
    }
}

/**
 * The result of an authenticate call: the outcome plus the 3-D Secure provider's session id.
 */
data class ThreeDSAuthentication(
    val outcome: ThreeDSOutcome,
    /** The provider 3DS session id (`createSession` id), when one was created. */
    val providerSessionId: String? = null,
    /** The network-selected brand from the provider session, when available. */
    val cardBrand: String? = null,
)

/**
 * Abstracts 3-D Secure so the underlying provider can be swapped without touching the card-payment
 * flow.
 *
 * Runs *after* the card is tokenized and *before* the payment method is created: it takes the token
 * or token-intent id, runs the 3DS session + authentication, and presents the ACS challenge if the
 * issuer mandates one. The challenge needs an [Activity], so the caller passes one in.
 */
interface ThreeDSProvider {
    /**
     * Authenticate the tokenized card. Exactly one of [tokenId] / [tokenIntentId] is used — payment
     * mode yields a token **intent**, setup yields a **token**; the 3DS session must be created with the
     * matching field (a token-intent id cannot be used as a token id). [btPublicKey] +
     * [liveMode] come from the wallet config / session. Returns the outcome; throws only on
     * unexpected/transport failures (a declined/failed auth is [ThreeDSOutcome.Failed], not a throw).
     */
    suspend fun authenticate(
        activity: Activity,
        tokenId: String?,
        tokenIntentId: String?,
        cardBrand: String?,
        btPublicKey: String,
        liveMode: Boolean,
        cardholderName: String?,
        cardholderEmail: String?,
        // The 3DS session id, sent to the authentication endpoint so it can settle that session.
        threeDSSessionId: String?,
        // Force a challenge preference on the first attempt — set on a server-driven step-up retrigger
        // so the authorization carries a challenge-requested indicator.
        requestChallenge: Boolean,
    ): ThreeDSAuthentication
}
