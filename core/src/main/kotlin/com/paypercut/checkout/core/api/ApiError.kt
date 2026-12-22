package com.paypercut.checkout.core.api

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import retrofit2.HttpException

/** API error body, e.g. `{ "code": "card_declined", "message": "Your card was declined" }`. */
@Serializable
internal data class ApiErrorDto(
    val code: String? = null,
    val message: String? = null,
    val type: String? = null,
)

/** A non-2xx API response with its error code, message and request id parsed out. */
class PaypercutApiException @JvmOverloads constructor(
    val code: String?,
    // The API's own message, when it sent one (null if the body had no message). Reported to the
    // integrator as the error detail; the sheet shows the buyer a code-keyed preset instead.
    val serverMessage: String?,
    override val message: String,
    val httpStatus: Int,
    /** The Paypercut request id of the failed call, when the response carried one. */
    val requestId: String? = null,
) : Exception(message) {
    companion object {
        /** Builds the exception from a non-2xx response's raw error body (`code` / `message`). */
        @JvmOverloads
        fun fromErrorBody(httpStatus: Int, body: String?, requestId: String? = null): PaypercutApiException {
            val dto = body?.takeIf { it.isNotBlank() }
                ?.let { runCatching { errorJson.decodeFromString<ApiErrorDto>(it) }.getOrNull() }
            val serverMessage = dto?.message?.takeIf { it.isNotBlank() }
            return PaypercutApiException(
                code = dto?.code,
                serverMessage = serverMessage,
                message = serverMessage ?: "Payment failed (HTTP $httpStatus)",
                httpStatus = httpStatus,
                requestId = requestId?.takeIf { it.isNotBlank() },
            )
        }

        /** Response headers that carry the Paypercut request id, in order of preference. */
        val REQUEST_ID_HEADERS: List<String> = listOf("x-request-id", "request-id")
    }
}

private val errorJson = Json { ignoreUnknownKeys = true; isLenient = true }

/**
 * Converts a Retrofit [HttpException] into a [PaypercutApiException], reading the error body's
 * `message`/`code`. Falls back to an HTTP-status message when the body is absent or unparseable.
 */
internal fun HttpException.toPaypercutApiException(): PaypercutApiException {
    val headers = response()?.headers()
    return PaypercutApiException.fromErrorBody(
        httpStatus = code(),
        body = runCatching { response()?.errorBody()?.string() }.getOrNull(),
        requestId = PaypercutApiException.REQUEST_ID_HEADERS.firstNotNullOfOrNull { headers?.get(it) },
    )
}

/**
 * Runs a direct Retrofit call and converts a non-2xx [HttpException] into a [PaypercutApiException] so
 * callers get the API's `code`, `message` and request id instead of a bare HTTP failure.
 */
internal suspend fun <T> apiCall(block: suspend () -> T): T = try {
    block()
} catch (e: HttpException) {
    throw e.toPaypercutApiException()
}
