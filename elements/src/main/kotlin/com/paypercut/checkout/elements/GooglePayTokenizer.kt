package com.paypercut.checkout.elements

import com.paypercut.checkout.core.models.TokenizedCard
import okhttp3.MediaType.Companion.toMediaType
import com.paypercut.checkout.core.api.PaypercutHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONException
import org.json.JSONObject
import java.time.Duration
import java.time.Instant
import java.time.format.DateTimeFormatter
import java.util.UUID

/**
 * Tokenizes a Google Pay encrypted payment token on-device.
 *
 * Sends the Google Pay encrypted token (ENVIRONMENT_TEST in sandbox, ENVIRONMENT_PRODUCTION in
 * live) and returns a token resource. In sandbox mode the `PaymentsClient` must use
 * ENVIRONMENT_TEST, and the payment request must use the `gatewayMerchantId` the SDK resolves.
 *
 * The response shape follows the card's authorization method:
 * - `CRYPTOGRAM_3DS` (device token) → `{ "google_pay": { … } }`, already network-authenticated.
 * - `PAN_ONLY` (card stored in the Google account) → `{ "token_intent": { … } }`, which needs 3-D Secure.
 */
object GooglePayTokenizer {

    internal const val LIVE_BASE_URL = "https://api.basistheory.com"

    /** Basis Theory requires test-tenant traffic to use its dedicated test endpoint. */
    internal const val TEST_BASE_URL = "https://api.test.basistheory.com"

    internal fun baseUrl(livemode: Boolean): String = if (livemode) LIVE_BASE_URL else TEST_BASE_URL

    /**
     * Lifetime requested for the Google Pay resource the vault creates. Without `expires_at` the
     * vault keeps the resource indefinitely. Paypercut reads the resource only during the
     * authorization attempt; later operations use processor references. 48 hours covers the
     * confirmation window with margin and matches the vault's longest token-intent lifetime.
     * `expires_at` cannot be changed after creation.
     */
    internal val WALLET_RESOURCE_TTL: Duration = Duration.ofHours(48)

    internal const val AUTH_METHOD_CRYPTOGRAM_3DS = "CRYPTOGRAM_3DS"
    internal const val AUTH_METHOD_PAN_ONLY = "PAN_ONLY"

    private const val RESOURCE_GOOGLE_PAY = "google_pay"
    private const val RESOURCE_TOKEN_INTENT = "token_intent"

    private val client = PaypercutHttpClient.builder().build()
    private val json = "application/json; charset=utf-8".toMediaType()

    /**
     * @param encryptedPaymentToken The `paymentData.paymentMethodData.tokenizationData.token`
     *   string returned by the Android Google Pay API.
     * @param publishableKey The tokenization publishable key from the elements session.
     * @param livemode Whether this is a live or sandbox transaction.
     */
    suspend fun tokenize(
        encryptedPaymentToken: String,
        publishableKey: String,
        livemode: Boolean,
    ): TokenizedCard = tokenize(encryptedPaymentToken, publishableKey, baseUrl(livemode))

    internal suspend fun tokenize(
        encryptedPaymentToken: String,
        publishableKey: String,
        baseUrl: String,
        now: () -> Instant = Instant::now,
    ): TokenizedCard {
        val paymentData = try {
            JSONObject(encryptedPaymentToken)
        } catch (e: JSONException) {
            throw IllegalArgumentException("Google Pay payment token is not valid JSON", e)
        }
        val payload = JSONObject()
            .put("google_payment_data", paymentData)
            .put("expires_at", expiresAt(now()))

        val request = Request.Builder()
            .url("${baseUrl.trimEnd('/')}/google-pay")
            .post(payload.toString().toRequestBody(json))
            .header("Content-Type", "application/json")
            .header("BT-API-KEY", publishableKey)
            .header("Idempotency-Key", UUID.randomUUID().toString())
            .build()

        val (code, responseBody) = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            client.newCall(request).execute().use { it.code to it.body?.string() }
        }

        if (code !in 200..299) {
            throw IllegalStateException("Google Pay tokenization failed ($code): ${responseBody.orEmpty()}")
        }
        if (responseBody.isNullOrBlank()) {
            throw IllegalStateException("Google Pay tokenization returned an empty response")
        }

        return parseResponse(responseBody)
    }

    /** ISO 8601 `expires_at` for a resource created at [now]. */
    internal fun expiresAt(now: Instant): String =
        DateTimeFormatter.ISO_INSTANT.format(now.plus(WALLET_RESOURCE_TTL))

    internal fun parseResponse(body: String): TokenizedCard {
        val root = JSONObject(body)
        root.optJSONObject(RESOURCE_GOOGLE_PAY)?.let { return toTokenizedCard(it, isTokenIntent = false) }
        root.optJSONObject(RESOURCE_TOKEN_INTENT)?.let { return toTokenizedCard(it, isTokenIntent = true) }
        throw IllegalStateException(
            "Google Pay tokenization response has neither `$RESOURCE_GOOGLE_PAY` nor `$RESOURCE_TOKEN_INTENT`",
        )
    }

    private fun toTokenizedCard(obj: JSONObject, isTokenIntent: Boolean): TokenizedCard {
        val id = obj.optString("id").takeIf { it.isNotBlank() }
            ?: throw IllegalStateException("Google Pay tokenization response is missing the token id")

        val card = obj.optJSONObject("card") ?: JSONObject()
        val issuer = card.optJSONObject("issuer")
        val issuerCountry = card.optJSONObject("issuer_country")

        val authMethod = if (isTokenIntent) {
            AUTH_METHOD_PAN_ONLY
        } else {
            obj.optJSONObject("details")?.optString("auth_method")?.takeIf { it.isNotBlank() }
                ?: AUTH_METHOD_CRYPTOGRAM_3DS
        }

        return TokenizedCard(
            tokenId = id,
            // A token intent is confirmed as `token_intent_id`, like a manually entered card.
            tokenIntentId = if (isTokenIntent) id else null,
            brand = card.optString("brand").takeIf { it.isNotBlank() },
            last4 = card.optString("last4").takeIf { it.isNotBlank() },
            expMonth = card.optInt("expiration_month").takeIf { it > 0 }
                ?: card.optInt("expirationMonth").takeIf { it > 0 },
            expYear = card.optInt("expiration_year").takeIf { it > 0 }
                ?: card.optInt("expirationYear").takeIf { it > 0 },
            bin = card.optString("bin").takeIf { it.isNotBlank() },
            funding = card.optString("funding").takeIf { it.isNotBlank() },
            walletType = "google_pay",
            tokenAuthMethod = authMethod,
            tokenResourceType = if (isTokenIntent) RESOURCE_TOKEN_INTENT else RESOURCE_GOOGLE_PAY,
            fingerprint = obj.optString("fingerprint").takeIf { it.isNotBlank() },
            issuer = issuer?.optString("name")?.takeIf { it.isNotBlank() },
            issuerCountry = issuerCountry?.optString("alpha2")?.takeIf { it.isNotBlank() },
            segment = card.optString("segment").takeIf { it.isNotBlank() },
        )
    }
}
