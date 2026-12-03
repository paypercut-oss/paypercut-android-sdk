package com.paypercut.checkout.core.api

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import retrofit2.HttpException

/**
 * API error body, e.g. `{ "code": "card_declined", "message": "Your card was declined" }`.
 * The `message` is customer-facing.
 */
@Serializable
internal data class ApiErrorDto(
    val code: String? = null,
    val message: String? = null,
    val type: String? = null,
)

/**
 * A non-2xx API response with the error body parsed out, so the sheet can show the real reason
 * ("Your card was declined") instead of a generic HTTP failure.
 */
class PaypercutApiException(
    val code: String?,
    // The API's own customer-facing message, when it sent one (null if the body had no message).
    // The UI prefers this; when it's null it falls back to a code-keyed preset (see the ViewModel).
    val serverMessage: String?,
    override val message: String,
    val httpStatus: Int,
) : Exception(message) {
    companion object {
        /** Builds the exception from a non-2xx response's raw error body (`code` / `message`). */
        fun fromErrorBody(httpStatus: Int, body: String?): PaypercutApiException {
            val dto = body?.takeIf { it.isNotBlank() }
                ?.let { runCatching { errorJson.decodeFromString<ApiErrorDto>(it) }.getOrNull() }
            val serverMessage = dto?.message?.takeIf { it.isNotBlank() }
            return PaypercutApiException(
                code = dto?.code,
                serverMessage = serverMessage,
                message = serverMessage ?: "Payment failed (HTTP $httpStatus)",
                httpStatus = httpStatus,
            )
        }
    }
}

private val errorJson = Json { ignoreUnknownKeys = true; isLenient = true }

/**
 * Converts a Retrofit [HttpException] into a [PaypercutApiException], reading the error body's
 * `message`/`code`. Falls back to an HTTP-status message when the body is absent or unparseable.
 */
internal fun HttpException.toPaypercutApiException(): PaypercutApiException =
    PaypercutApiException.fromErrorBody(code(), runCatching { response()?.errorBody()?.string() }.getOrNull())

/**
 * Runs a direct Retrofit call and converts a non-2xx [HttpException] into a [PaypercutApiException] so
 * callers see the API's `code`/`message` (e.g. "Invalid card[token]: not authenticated") instead of a
 * bare HTTP failure that the UI can only render as a generic error.
 */
internal suspend fun <T> apiCall(block: suspend () -> T): T = try {
    block()
} catch (e: HttpException) {
    throw e.toPaypercutApiException()
}
