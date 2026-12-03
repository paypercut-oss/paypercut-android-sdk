package com.paypercut.checkout.core.transport

import com.paypercut.checkout.core.PaypercutEnvironment
import com.paypercut.checkout.core.api.PaypercutApiClient
import com.paypercut.checkout.core.api.dto.toConfirmRequestDto
import com.paypercut.checkout.core.api.toPaypercutApiException
import com.paypercut.checkout.core.models.CheckoutSession
import retrofit2.HttpException

/**
 * A [ConfirmTransport] for checkout calls (session load, confirm, detach). Privileged credentials
 * are never held by the SDK.
 *
 * The [environment] field drives the base URL automatically — no URL strings
 * are exposed in the public API.
 */
class BffProxyTransport internal constructor(
    private val baseUrl: String,
    private val enableLogging: Boolean,
) : ConfirmTransport {

    constructor(
        environment: PaypercutEnvironment,
        enableLogging: Boolean = false,
    ) : this(environment.bffBaseUrl, enableLogging)

    private val api by lazy {
        PaypercutApiClient.create(
            baseUrl = baseUrl,
            enableLogging = enableLogging,
            // Checkout calls always act on the publishable key's own account, never a connected one.
            account = null,
        )
    }

    override suspend fun fetchSession(checkoutId: String): CheckoutSession =
        mapErrors { api.getCheckout(checkoutId) }

    override suspend fun confirm(checkoutId: String, payload: ConfirmRequest): CheckoutSession =
        mapErrors {
            api.confirmCheckout(
                checkoutId = checkoutId,
                idempotencyKey = payload.idempotencyKey,
                body = payload.toConfirmRequestDto(),
            )
        }

    override suspend fun detachPaymentMethod(paymentMethodId: String) {
        mapErrors { api.detachPaymentMethod(paymentMethodId) }
    }

    // Surface the API's error body (code + message) instead of a bare Retrofit HttpException,
    // so the sheet can show the real decline reason to the customer.
    private inline fun <T> mapErrors(block: () -> T): T =
        try {
            block()
        } catch (e: HttpException) {
            throw e.toPaypercutApiException()
        }
}
