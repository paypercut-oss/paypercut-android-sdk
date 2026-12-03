package com.paypercut.checkout.paymentsheet

import android.app.Activity
import android.content.Context
import com.paypercut.checkout.core.models.PaypercutConfig
import com.paypercut.checkout.core.threeds.ThreeDSOutcome
import com.paypercut.checkout.core.threeds.ThreeDSProof
import com.paypercut.checkout.elements.WalletConfigFetcher

/**
 * The result of a 3-D Secure retrigger: the proof to re-confirm with, plus the provider (Basis
 * Theory) session id and network-selected brand.
 */
data class ThreeDSRetriggerResult(
    val proof: ThreeDSProof,
    val providerSessionId: String?,
    val cardBrand: String?,
)

/**
 * Re-runs 3-D Secure for a card referenced by a server next action and returns the proof.
 *
 * Prefer `Paypercut.handleNextAction`, which delegates here.
 */
object ThreeDSRetrigger {
    suspend fun authenticate(
        config: PaypercutConfig,
        applicationContext: Context,
        activity: Activity,
        vaultTokenId: String?,
        vaultTokenIntentId: String?,
        cardBrand: String?,
        cardholderName: String?,
        cardholderEmail: String?,
        threeDSSessionId: String? = null,
    ): ThreeDSRetriggerResult {
        require(vaultTokenId != null || vaultTokenIntentId != null) {
            "The 3-D Secure action is missing a card reference (vault_token_ref / vault_token_intent_ref)."
        }
        // The tokenization / 3DS public key is resolved from the account, keyed by the publishable key.
        // Fails (including on an account mismatch) rather than authenticating with the wrong key.
        val btKey = WalletConfigFetcher.fetch(
            apiBaseUrl = config.environment.apiBaseUrl,
            publishableKey = config.publishableKey,
            account = config.account,
            currency = config.currency,
            amountMinor = config.amount,
            referrerHost = config.environment.apiBaseUrl.substringAfter("://"),
        ).btPublicKey

        val provider = makeThreeDSProvider(config, applicationContext)
        val auth = provider.authenticate(
            activity = activity,
            tokenId = vaultTokenId,
            tokenIntentId = vaultTokenIntentId,
            cardBrand = cardBrand,
            btPublicKey = btKey,
            liveMode = config.publishableKey.startsWith("pk_live"),
            cardholderName = cardholderName,
            cardholderEmail = cardholderEmail ?: config.customerEmail,
            threeDSSessionId = threeDSSessionId,
            // A server-driven step-up forces a challenge so the re-confirm carries a challenge indicator.
            requestChallenge = true,
        )
        val proof = when (val outcome = auth.outcome) {
            is ThreeDSOutcome.Authenticated ->
                outcome.proof ?: error("3-D Secure completed but returned no proof.")
            is ThreeDSOutcome.Failed -> error(outcome.reason)
        }
        return ThreeDSRetriggerResult(
            proof = proof,
            providerSessionId = auth.providerSessionId,
            cardBrand = auth.cardBrand,
        )
    }
}
