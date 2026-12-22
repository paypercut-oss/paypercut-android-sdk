package com.paypercut.checkout.paymentsheet

import com.paypercut.checkout.core.api.PaypercutApiException

/** Maximum length of an error detail reported to the integrator. */
internal const val ERROR_DETAIL_MAX_LENGTH = 1024

/** The reference line shown under a generic error: the error code (or `network`) and the request id. */
internal fun errorReference(code: String?, requestId: String?): String =
    "Ref: " + listOfNotNull(code ?: "network", requestId).joinToString(" · ")

/**
 * The message the buyer sees: the code's preset when there is one, otherwise the generic message
 * with a reference line. Raw API or provider text is never shown.
 */
internal fun buyerErrorMessage(preset: String?, generic: String, code: String?, requestId: String?): String =
    preset ?: "$generic\n${errorReference(code, requestId)}"

/** The technical reason of [e], for the integrator only. */
internal fun errorDetail(e: Throwable): String? {
    val raw = (e as? PaypercutApiException)?.serverMessage ?: e.message ?: e::class.simpleName
    return raw?.take(ERROR_DETAIL_MAX_LENGTH)
}

/** API error code → preset string resource. */
internal fun presetFor(code: String?): Int? = when (code) {
    "card_declined" -> R.string.ppc_error_card_declined
    "authentication_failed", "threeds_authentication_failed" -> R.string.ppc_error_authentication_failed
    "threeds_error", "threeds_canceled", "threeds_unavailable" -> R.string.ppc_error_threeds
    "session_expired" -> R.string.ppc_error_session_expired
    "payment_unavailable", "payment_method_unavailable",
    "payment_method_temporarily_unavailable" -> R.string.ppc_error_payment_unavailable
    "wallet_not_available", "wallet_authentication_canceled" -> R.string.ppc_error_wallet_unavailable
    else -> null
}
