package com.paypercut.checkout.core.transport

import com.paypercut.checkout.core.api.PaypercutApiClient
import com.paypercut.checkout.core.api.PaypercutSdkInfo
import com.paypercut.checkout.core.api.apiCall
import com.paypercut.checkout.core.api.dto.ConfirmationSessionCreateDto
import com.paypercut.checkout.core.api.dto.ThreeDSSessionCreateDto
import com.paypercut.checkout.core.api.dto.ThreeDSSessionStatusDto
import com.paypercut.checkout.core.api.dto.threeDSSessionStartFailedEvent
import com.paypercut.checkout.core.api.dto.tokenizationFailedEvent
import com.paypercut.checkout.core.api.dto.tokenizationSucceededEvent
import com.paypercut.checkout.core.models.TokenizedCard
import com.paypercut.checkout.core.threeds.ThreeDSSessionStartFailure
import kotlinx.coroutines.delay

/** A provider-neutral 3DS session status projection returned by refresh/status. */
data class ThreeDSSessionStatus(
    val status: String,
    val terminal: Boolean,
    val retryable: Boolean,
    val pollingRecommended: Boolean,
    val recommendedAfterMs: Int,
)

/**
 * Creates the confirmation and 3-D Secure sessions for a payment.
 * Publishable-key authed against the Paypercut API.
 */
class ConfirmationSessionApi(
    apiBaseUrl: String,
    private val publishableKey: String,
    enableLogging: Boolean = false,
    account: String? = null,
) {
    private val client = PaypercutApiClient.create(apiBaseUrl, enableLogging, account)

    suspend fun createConfirmationSession(amount: Long, currency: String, customer: String?, wallet: String?): String =
        apiCall {
            client.createConfirmationSession(
                ConfirmationSessionCreateDto(
                    key = publishableKey, amount = amount, currency = currency,
                    customer = customer.nonBlankOrNull(), wallet = wallet,
                    metadata = PaypercutSdkInfo.METADATA,
                )
            ).id
        }

    suspend fun sendTokenizationSucceeded(confirmationSessionId: String, card: TokenizedCard) {
        apiCall { client.sendConfirmationSessionEvent(confirmationSessionId, tokenizationSucceededEvent(publishableKey, card)).close() }
    }

    suspend fun sendTokenizationFailed(confirmationSessionId: String, wallet: String?, errorMessage: String) {
        apiCall { client.sendConfirmationSessionEvent(confirmationSessionId, tokenizationFailedEvent(publishableKey, wallet, errorMessage)).close() }
    }

    /**
     * Records `three_d_secure_session.failed` on [threeDSSessionId] when the native 3-D Secure session
     * could not be started. Best-effort: does nothing without a session id and never throws.
     */
    suspend fun reportThreeDSSessionStartFailure(threeDSSessionId: String?, failure: ThreeDSSessionStartFailure) {
        if (threeDSSessionId == null) return
        runCatching {
            apiCall {
                client.sendThreeDSSessionEvent(
                    threeDSSessionId,
                    threeDSSessionStartFailedEvent(publishableKey, ThreeDSSessionStartFailure.REASON, failure.detail),
                ).close()
            }
        }
    }

    suspend fun createThreeDSSession(confirmationSessionId: String, customer: String?): String =
        apiCall {
            client.createThreeDSSession(
                ThreeDSSessionCreateDto(key = publishableKey, confirmationSession = confirmationSessionId, customer = customer.nonBlankOrNull()),
            ).id
        }

    /** Creates the 3DS session from the payment intent, for use in a re-confirm. */
    suspend fun createThreeDSSessionForPaymentIntent(paymentIntentId: String, customer: String?): String =
        apiCall {
            client.createThreeDSSession(
                ThreeDSSessionCreateDto(key = publishableKey, paymentIntent = paymentIntentId, customer = customer.nonBlankOrNull()),
            ).id
        }

    suspend fun refreshThreeDSSession(threeDSSessionId: String, idempotencyKey: String): ThreeDSSessionStatus =
        apiCall { client.refreshThreeDSSession(threeDSSessionId, publishableKey, idempotencyKey).toStatus() }

    suspend fun getThreeDSSessionStatus(threeDSSessionId: String): ThreeDSSessionStatus =
        apiCall { client.getThreeDSSessionStatus(threeDSSessionId, publishableKey).toStatus() }

    /**
     * Polls `refresh` (with `status` as a fallback) until the 3DS session is terminal, bounded by a 60s
     * deadline. Best-effort; returns the last observed status, or null if none.
     */
    suspend fun pollThreeDSSessionUntilTerminal(threeDSSessionId: String): ThreeDSSessionStatus? {
        val deadline = System.currentTimeMillis() + 60_000
        var attempt = 0
        var last: ThreeDSSessionStatus? = null
        while (System.currentTimeMillis() < deadline) {
            attempt++
            val status = runCatching {
                refreshThreeDSSession(threeDSSessionId, "$threeDSSessionId:refresh:$attempt")
            }.getOrElse {
                // Uncertain refresh → fall back to the read-only status projection.
                runCatching { getThreeDSSessionStatus(threeDSSessionId) }.getOrNull()
            }
            if (status == null) {
                delay(2_000)
                continue
            }
            last = status
            if (status.terminal) return status
            if (!(status.retryable && status.pollingRecommended)) {
                return status
            }
            delay(status.recommendedAfterMs.coerceIn(250, 30_000).toLong())
        }
        return last
    }

    private fun ThreeDSSessionStatusDto.toStatus() = ThreeDSSessionStatus(
        status = status ?: "unknown",
        terminal = terminal ?: false,
        retryable = retryable ?: false,
        pollingRecommended = polling?.recommended ?: false,
        recommendedAfterMs = recommendedAfterMsOrDefault(),
    )

    private fun ThreeDSSessionStatusDto.recommendedAfterMsOrDefault(): Int = polling?.recommendedAfterMs ?: 2000
}
