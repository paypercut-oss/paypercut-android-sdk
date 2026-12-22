package com.paypercut.checkout

import androidx.compose.runtime.Composable
import com.paypercut.checkout.core.models.PaymentMethodConfig
import com.paypercut.checkout.core.models.PaymentMethodResult
import com.paypercut.checkout.core.models.PaypercutEvent
import com.paypercut.checkout.paymentsheet.PaymentSheet as InternalPaymentSheet

/**
 * Drop-in Composable surfaced directly on [Paypercut].
 *
 * @param onEvent Optional observational lifecycle stream (loaded / processing / error / …).
 *   Fires alongside the sheet's own UI — use it for analytics, logging, or navigation. The
 *   terminal outcome still arrives via [onResult].
 * @param onResult The terminal outcome: [PaymentMethodResult.Created] (with the payment method id
 *   to confirm on your backend), [PaymentMethodResult.Cancelled], or [PaymentMethodResult.Failed].
 */
@Composable
fun Paypercut.PaymentSheet(
    paymentMethods: PaymentMethodConfig = PaymentMethodConfig(),
    onEvent: (PaypercutEvent) -> Unit = {},
    onResult: (PaymentMethodResult) -> Unit,
) {
    InternalPaymentSheet(
        config = config,
        transport = transport,
        paymentMethods = paymentMethods,
        onEvent = onEvent,
        // Retain the confirmation session id on the instance so a later 3-D Secure retrigger can
        // create its 3DS session from it.
        onConfirmationSession = { lastConfirmationSessionId = it },
        onError = { lastError = it },
        onResult = onResult,
    )
}
