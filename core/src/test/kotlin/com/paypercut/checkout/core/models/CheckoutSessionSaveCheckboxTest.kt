package com.paypercut.checkout.core.models

import kotlinx.serialization.json.Json
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CheckoutSessionSaveCheckboxTest {
    private val json = Json { ignoreUnknownKeys = true }

    private fun session(
        mode: String = "payment",
        paymentMethodSave: String? = null,
        setupFutureUsage: String? = null,
    ): CheckoutSession {
        val savedOptions = paymentMethodSave?.let {
            ""","saved_payment_method_options":{"payment_method_save":"$it"}"""
        } ?: ""
        val paymentIntent = setupFutureUsage?.let {
            ""","payment_intent":{"id":"pi_1","setup_future_usage":"$it"}"""
        } ?: ""
        return json.decodeFromString(
            """{"id":"cs_1","amount_total":4200,"currency":{"iso":"PLN","scale":2},""" +
                """"payment_method_types":["card"],"mode":"$mode","status":"open",""" +
                """"expires_at":"2099-01-01T00:00:00Z","livemode":false$savedOptions$paymentIntent}"""
        )
    }

    @Test
    fun shownInPaymentModeWhenSaveEnabled() {
        assertTrue(session(paymentMethodSave = "enabled").showSaveCardCheckbox)
    }

    @Test
    fun hiddenWhenSaveDisabled() {
        assertFalse(session(paymentMethodSave = "disabled").showSaveCardCheckbox)
    }

    @Test
    fun hiddenWhenPolicyAbsent() {
        assertFalse(session().showSaveCardCheckbox)
    }

    @Test
    fun hiddenWhenFutureUsageForced() {
        assertFalse(
            session(paymentMethodSave = "enabled", setupFutureUsage = "off_session").showSaveCardCheckbox
        )
    }

    @Test
    fun hiddenInSetupMode() {
        assertFalse(session(mode = "setup").showSaveCardCheckbox)
        assertFalse(session(mode = "setup", paymentMethodSave = "enabled").showSaveCardCheckbox)
    }

    @Test
    fun hiddenInSubscriptionMode() {
        assertFalse(session(mode = "subscription", paymentMethodSave = "enabled").showSaveCardCheckbox)
    }
}
