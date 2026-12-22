package com.paypercut.checkout.core.models

/** The step of the sheet where an error happened. [value] is its snake_case name, like error codes. */
enum class PaypercutErrorStage(val value: String) {
    sessionLoad("session_load"),
    confirmationSession("confirmation_session"),
    tokenization("tokenization"),
    wallet("wallet"),
    threeDS("three_ds"),
    paymentMethodCreate("payment_method_create");

    override fun toString(): String = value
}

/**
 * Details of the most recent error the sheet showed, for logging and support. Never shown to the buyer.
 *
 * @param code the error code also sent in [PaypercutEvent.Error], or `null` for a network failure.
 * @param message the message the buyer saw.
 * @param detail the technical reason (an API message or a provider error), truncated to 1,024 characters.
 * @param requestId the Paypercut request id of the failed call, when the API returned one.
 * @param stage the step that failed.
 */
data class PaypercutErrorDetails(
    val code: String?,
    val message: String,
    val detail: String?,
    val requestId: String?,
    val stage: PaypercutErrorStage,
)
