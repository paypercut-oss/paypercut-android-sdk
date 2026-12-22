package com.paypercut.checkout.paymentsheet

import com.paypercut.checkout.core.api.PaypercutApiException
import org.junit.Assert.assertEquals
import org.junit.Test

class ErrorMessagesTest {

    @Test fun `a preset is shown as is`() {
        assertEquals("Declined", buyerErrorMessage("Declined", "Generic", "card_declined", "req_1"))
    }

    @Test fun `without a preset the generic message carries the code and request id`() {
        assertEquals("Generic\nRef: invalid_request · req_1", buyerErrorMessage(null, "Generic", "invalid_request", "req_1"))
    }

    @Test fun `a network failure is referenced as network`() {
        assertEquals("Generic\nRef: network", buyerErrorMessage(null, "Generic", null, null))
    }

    @Test fun `codes with a buyer message map to presets`() {
        assertEquals(R.string.ppc_error_card_declined, presetFor("card_declined"))
        assertEquals(R.string.ppc_error_threeds, presetFor("threeds_unavailable"))
        assertEquals(R.string.ppc_error_wallet_unavailable, presetFor("wallet_not_available"))
        assertEquals(null, presetFor("invalid_request"))
        assertEquals(null, presetFor("tokenization_failed"))
    }

    @Test fun `the detail prefers the API message and is truncated`() {
        val api = PaypercutApiException(code = "x", serverMessage = "Invalid card[token]: not authenticated", message = "m", httpStatus = 400)
        assertEquals("Invalid card[token]: not authenticated", errorDetail(api))
        assertEquals(ERROR_DETAIL_MAX_LENGTH, errorDetail(IllegalStateException("a".repeat(5_000)))!!.length)
    }
}
