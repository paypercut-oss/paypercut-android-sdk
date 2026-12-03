package com.paypercut.checkout.paymentsheet

import com.paypercut.checkout.core.models.PaymentMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SaveForFutureUseTest {

    @Test fun `setup mode always saves, even when the checkbox is hidden or unticked`() {
        assertTrue(resolveSaveForFutureUse(PaymentMode.setup, buyerOptedToSave = false))
        assertTrue(resolveSaveForFutureUse(PaymentMode.setup, buyerOptedToSave = true))
    }

    @Test fun `subscription mode always saves, even when the checkbox is hidden or unticked`() {
        assertTrue(resolveSaveForFutureUse(PaymentMode.subscription, buyerOptedToSave = false))
        assertTrue(resolveSaveForFutureUse(PaymentMode.subscription, buyerOptedToSave = true))
    }

    @Test fun `payment mode mirrors the save-card checkbox`() {
        assertFalse(resolveSaveForFutureUse(PaymentMode.payment, buyerOptedToSave = false))
        assertTrue(resolveSaveForFutureUse(PaymentMode.payment, buyerOptedToSave = true))
    }

    @Test fun `covers every mode`() {
        PaymentMode.values().forEach { mode ->
            assertEquals(mode.name, mode != PaymentMode.payment, resolveSaveForFutureUse(mode, buyerOptedToSave = false))
        }
    }
}
