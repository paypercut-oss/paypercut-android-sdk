package com.paypercut.checkout.core.models

sealed class ConfirmResult {
    data class Success(val session: CheckoutSession) : ConfirmResult()
    data class RequiresAction(val nextAction: NextAction, val session: CheckoutSession) : ConfirmResult()
    data class Failure(val error: PaypercutError) : ConfirmResult()
}

sealed class PaypercutError(open val message: String) {
    data class NetworkError(override val message: String, val cause: Throwable? = null) : PaypercutError(message)
    data class ApiError(override val message: String, val code: String?, val httpStatus: Int) : PaypercutError(message)
    data class TokenizationError(override val message: String, val cause: Throwable? = null) : PaypercutError(message)
    data class ThreeDSError(override val message: String, val cause: Throwable? = null) : PaypercutError(message)
    data class SessionExpired(override val message: String = "Checkout session has expired") : PaypercutError(message)
    data class ValidationError(override val message: String) : PaypercutError(message)
}
