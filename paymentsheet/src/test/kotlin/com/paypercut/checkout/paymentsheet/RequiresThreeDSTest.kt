package com.paypercut.checkout.paymentsheet

import com.paypercut.checkout.core.models.TokenizedCard
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RequiresThreeDSTest {

    private val manualCard = TokenizedCard(tokenId = "ti_1", tokenIntentId = "ti_1")

    private fun googlePay(authMethod: String?, resourceType: String) = TokenizedCard(
        tokenId = "id_1",
        tokenIntentId = if (resourceType == "token_intent") "id_1" else null,
        walletType = "google_pay",
        tokenAuthMethod = authMethod,
        tokenResourceType = resourceType,
    )

    @Test fun `a manually entered card goes through 3-D Secure`() {
        assertTrue(requiresThreeDS(manualCard))
    }

    @Test fun `a Google Pay device token (CRYPTOGRAM_3DS) skips 3-D Secure`() {
        assertFalse(requiresThreeDS(googlePay("CRYPTOGRAM_3DS", "google_pay")))
    }

    @Test fun `a Google Pay PAN_ONLY card goes through 3-D Secure`() {
        assertTrue(requiresThreeDS(googlePay("PAN_ONLY", "token_intent")))
    }

    @Test fun `the PAN_ONLY check ignores case`() {
        assertTrue(requiresThreeDS(googlePay("pan_only", "token_intent")))
    }

    @Test fun `a Google Pay token without an auth method is treated as a device token`() {
        assertFalse(requiresThreeDS(googlePay(null, "google_pay")))
    }
}
