package com.paypercut.checkout.paymentsheet

import com.paypercut.checkout.core.models.CheckoutSession
import com.paypercut.checkout.elements.WalletConfig

/** The account-level values a Google Pay payment request needs. */
internal data class GooglePayParams(
    /** Sent as the request's `gatewayMerchantId`. */
    val gatewayMerchantId: String,
    /** Sent as `merchantInfo.merchantId`. */
    val merchantId: String,
)

internal const val GOOGLE_PAY_ACTIVE = "active"

/**
 * Returns the Google Pay request values when Google Pay is enabled for this account, or null to
 * hide the button. Device readiness (`isReadyToPay`) is checked separately.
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

/** The merchant name for the Google Pay sheet: the session's merchant name, else the account's display name. */
internal fun googlePayMerchantName(walletConfig: WalletConfig?, session: CheckoutSession): String? =
    walletConfig?.merchantName ?: session.accountSettings?.displayName?.takeIf { it.isNotBlank() }
