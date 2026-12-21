package com.paypercut.checkout.paymentsheet

import com.paypercut.checkout.core.models.CheckoutSession
import com.paypercut.checkout.elements.WalletConfig

/** The account-level values a Google Pay payment request needs. */
internal data class GooglePayParams(
    /** Basis Theory tenant id, sent as the request's `gatewayMerchantId`. */
    val gatewayMerchantId: String,
    /** Google merchant id returned by Paypercut, sent as `merchantInfo.merchantId`. */
    val merchantId: String,
)

internal const val GOOGLE_PAY_ACTIVE = "active"

/**
 * Returns the Google Pay request values when the server has enabled Google Pay for this account,
 * or null to hide the button. Device readiness (`isReadyToPay`) is checked separately.
 *
 * Requires the wallet config (it carries the tokenization key), an `active` Google Pay wallet, a
 * tenant id and a merchant ref. Session values are used only when the wallet config lacks them.
 */
internal fun resolveGooglePayParams(walletConfig: WalletConfig?, session: CheckoutSession): GooglePayParams? {
    if (walletConfig == null || walletConfig.btPublicKey.isBlank()) return null
    val sessionWallet = session.domain?.wallets?.googlePay

    val status = walletConfig.googlePayStatus.nonBlank() ?: sessionWallet?.status.nonBlank()
    if (status != GOOGLE_PAY_ACTIVE) return null

    val tenantId = walletConfig.btTenantId.nonBlank() ?: session.btTenantId.nonBlank() ?: return null
    val merchantRef = walletConfig.googlePayMerchantRef.nonBlank() ?: sessionWallet?.merchantRef.nonBlank() ?: return null
    return GooglePayParams(gatewayMerchantId = tenantId, merchantId = merchantRef)
}

private fun String?.nonBlank(): String? = this?.trim()?.takeIf { it.isNotEmpty() }
