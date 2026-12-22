package com.paypercut.checkout.core.models

import org.junit.Assert.assertEquals
import org.junit.Test

class PaypercutErrorStageTest {

    @Test fun `stage values are snake_case like error codes`() {
        assertEquals(
            listOf("session_load", "confirmation_session", "tokenization", "wallet", "three_ds", "payment_method_create"),
            PaypercutErrorStage.entries.map { it.value },
        )
    }

    @Test fun `a stage prints as its value`() {
        assertEquals("three_ds", PaypercutErrorStage.threeDS.toString())
    }
}
