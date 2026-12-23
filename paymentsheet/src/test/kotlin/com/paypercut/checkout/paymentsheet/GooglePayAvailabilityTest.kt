package com.paypercut.checkout.paymentsheet

import com.paypercut.checkout.core.models.CheckoutCurrency
import com.paypercut.checkout.core.models.CheckoutSession
import com.paypercut.checkout.core.models.CheckoutStatus
import com.paypercut.checkout.core.models.DomainWallets
import com.paypercut.checkout.core.models.GooglePayDomain
import com.paypercut.checkout.core.models.PaymentMode
import com.paypercut.checkout.core.models.SessionDomain
import com.paypercut.checkout.elements.WalletConfig
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class GooglePayAvailabilityTest {

    private fun walletConfig(
        btPublicKey: String = "key_wallet",
        btTenantId: String = "tenant_1",
        googlePayMerchantRef: String? = "BCR_MERCHANT",
        googlePayStatus: String? = "active",
    ) = WalletConfig(
        btPublicKey = btPublicKey,
        btTenantId = btTenantId,
        googlePayMerchantRef = googlePayMerchantRef,
        googlePayStatus = googlePayStatus,
        orderedPaymentMethodTypesAndWallets = emptyList(),
    )

    private fun session(
        btTenantId: String? = null,
        googlePay: GooglePayDomain? = null,
    ) = CheckoutSession(
        id = "cs_1",
        amountTotal = 2500,
        currency = CheckoutCurrency(iso = "EUR", scale = 2),
        paymentMethodTypes = listOf("card"),
        mode = PaymentMode.payment,
        status = CheckoutStatus.open,
        expiresAt = "2030-01-01T00:00:00Z",
        livemode = false,
        btTenantId = btTenantId,
        domain = googlePay?.let { SessionDomain(wallets = DomainWallets(googlePay = it)) },
    )

    @Test fun `active wallet with tenant and merchant ref is available`() {
        assertEquals(
            GooglePayParams(gatewayMerchantId = "tenant_1", merchantId = "BCR_MERCHANT"),
            resolveGooglePayParams(walletConfig(), session()),
        )
    }

    @Test fun `missing wallet config hides the button`() {
        assertNull(resolveGooglePayParams(null, session(btTenantId = "t", googlePay = GooglePayDomain("m", "active"))))
    }

    @Test fun `blank tokenization key hides the button`() {
        assertNull(resolveGooglePayParams(walletConfig(btPublicKey = " "), session()))
    }

    @Test fun `inactive status hides the button`() {
        assertNull(resolveGooglePayParams(walletConfig(googlePayStatus = "inactive"), session()))
    }

    @Test fun `missing status hides the button`() {
        assertNull(resolveGooglePayParams(walletConfig(googlePayStatus = null), session()))
    }

    @Test fun `missing merchant ref hides the button instead of using a fallback`() {
        assertNull(resolveGooglePayParams(walletConfig(googlePayMerchantRef = null), session()))
        assertNull(resolveGooglePayParams(walletConfig(googlePayMerchantRef = "  "), session()))
    }

    @Test fun `blank tenant id hides the button instead of using a fallback`() {
        assertNull(resolveGooglePayParams(walletConfig(btTenantId = ""), session()))
    }

    @Test fun `session values fill gaps in the wallet config`() {
        val params = resolveGooglePayParams(
            walletConfig(btTenantId = "", googlePayMerchantRef = null, googlePayStatus = null),
            session(btTenantId = "tenant_s", googlePay = GooglePayDomain(merchantRef = "BCR_S", status = "active")),
        )
        assertEquals(GooglePayParams(gatewayMerchantId = "tenant_s", merchantId = "BCR_S"), params)
    }

    @Test fun `wallet config status wins over the session`() {
        assertNull(
            resolveGooglePayParams(
                walletConfig(googlePayStatus = "inactive"),
                session(googlePay = GooglePayDomain(merchantRef = "BCR_S", status = "active")),
            ),
        )
    }

    @Test fun `google pay sheet shows the session's merchant name`() {
        assertEquals("Grocera", googlePayMerchantName(walletConfig().copy(merchantName = "Grocera"), session()))
    }

    @Test fun `google pay sheet omits the merchant name when none is known`() {
        assertNull(googlePayMerchantName(walletConfig(), session()))
        assertNull(googlePayMerchantName(null, session()))
    }
}
