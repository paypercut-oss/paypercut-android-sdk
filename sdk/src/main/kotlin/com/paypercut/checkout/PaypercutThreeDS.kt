package com.paypercut.checkout

import android.app.Activity
import com.paypercut.checkout.core.api.PaypercutApiException
import com.paypercut.checkout.core.threeds.ThreeDSSessionStartFailure
import com.paypercut.checkout.core.transport.ConfirmationSessionApi
import com.paypercut.checkout.paymentsheet.R
import com.paypercut.checkout.paymentsheet.ThreeDSRetrigger

/**
 * A 3-D Secure action your server asks the app to complete. When your server-to-server confirm
 * returns a `use_sdk` next action (`use_sdk.sdk == "three_d_secure"`), forward its `metadata` to the
 * app and build this with [fromMetadata] (or construct it directly). Exactly one of [vaultTokenId] /
 * [vaultTokenIntentId] identifies the card to re-authenticate.
 */
data class PaypercutThreeDSAction(
    val vaultTokenId: String? = null,
    val vaultTokenIntentId: String? = null,
    /** The payment intent whose current attempt needs 3DS, from `metadata.payment_intent`. When present
     * the SDK binds the 3DS session to it so the re-confirm accepts the resulting `session_id`. */
    val paymentIntent: String? = null,
) {
    companion object {
        /** Builds the action from the `use_sdk` next action's `metadata` (`vault_token_ref` / `vault_token_intent_ref` / `payment_intent`). */
        fun fromMetadata(metadata: Map<String, String>): PaypercutThreeDSAction = PaypercutThreeDSAction(
            vaultTokenId = metadata["vault_token_ref"],
            vaultTokenIntentId = metadata["vault_token_intent_ref"],
            paymentIntent = metadata["payment_intent"],
        )
    }
}

/**
 * Re-runs 3-D Secure for a card when your server's confirm returns a `use_sdk` next action
 * (`use_sdk.sdk == "three_d_secure"`), and returns the authentication proof.
 *
 * The flow is server-driven: your server confirms the payment (server-to-server, with your secret
 * key), receives the `use_sdk` next action, and forwards its `metadata` to the app. The app calls
 * this, which runs the 3DS challenge over [activity] and returns a [ThreeDSProof]. Send that proof
 * back to your server, which re-confirms with it (`payment_method_options.card.three_d_secure`). The
 * amount, currency, and account context come from the values this [Paypercut] instance was created
 * with.
 *
 * Throws if the payment session can't be loaded (including `account_mismatch` when it belongs to a
 * different account), or if authentication fails, is cancelled, or yields no proof.
 */
suspend fun Paypercut.handleNextAction(
    activity: Activity,
    action: PaypercutThreeDSAction,
    cardholderName: String? = null,
    cardholderEmail: String? = null,
): ThreeDSProof {
    val confirmationSessions = ConfirmationSessionApi(
        apiBaseUrl = config.environment.apiBaseUrl,
        publishableKey = config.publishableKey,
        enableLogging = config.enableLogging,
        account = config.account,
    )

    // Create the 3DS session the re-confirm's `session_id` points at. Prefer the payment_intent variant
    // (binds to the current attempt); fall back to the confirmation session. Best-effort.
    val paymentIntentId = action.paymentIntent
    val confirmationSessionId = lastConfirmationSessionId
    if (!paymentIntentId.isNullOrEmpty()) {
        runCatching { confirmationSessions.createThreeDSSessionForPaymentIntent(paymentIntentId, config.customer) }
            .onSuccess { sessionId ->
                lastThreeDSSessionId = sessionId
            }
    } else if (confirmationSessionId != null) {
        runCatching { confirmationSessions.createThreeDSSession(confirmationSessionId, config.customer) }
            .onSuccess { sessionId ->
                lastThreeDSSessionId = sessionId
            }
    }

    val result = try {
        ThreeDSRetrigger.authenticate(
            config = config,
            applicationContext = activity.applicationContext,
            activity = activity,
            vaultTokenId = action.vaultTokenId,
            vaultTokenIntentId = action.vaultTokenIntentId,
            cardBrand = null,
            cardholderName = cardholderName,
            cardholderEmail = cardholderEmail,
            threeDSSessionId = lastThreeDSSessionId,
        )
    } catch (failure: ThreeDSSessionStartFailure) {
        confirmationSessions.reportThreeDSSessionStartFailure(lastThreeDSSessionId, failure)
        val message = activity.getString(
            if (failure.unsupportedVersion != null) R.string.ppc_error_threeds_version_unsupported else R.string.ppc_error_threeds,
        )
        throw PaypercutApiException(
            code = ThreeDSSessionStartFailure.ERROR_CODE,
            serverMessage = message,
            message = message,
            httpStatus = 0,
        )
    }

    // Poll until the 3DS session settles so the re-confirm sees the server-verified outcome.
    pollThreeDSSession(confirmationSessions)
    return result.proof
}

/** Polls the current 3DS session's `refresh` until it settles. Best-effort. */
private suspend fun Paypercut.pollThreeDSSession(confirmationSessions: ConfirmationSessionApi) {
    val sessionId = lastThreeDSSessionId ?: return
    runCatching { confirmationSessions.pollThreeDSSessionUntilTerminal(sessionId) }
}
