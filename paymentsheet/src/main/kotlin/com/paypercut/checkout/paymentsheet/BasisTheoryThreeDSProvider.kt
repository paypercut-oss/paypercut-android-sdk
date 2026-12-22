package com.paypercut.checkout.paymentsheet

import android.app.Activity
import android.content.Context
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Headers
import com.paypercut.checkout.core.api.PaypercutHttpClient
import okhttp3.Request
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import org.json.JSONObject
import java.util.Base64
import com.basistheory.threeds.service.ThreeDSService
import com.basistheory.threeds.service.ThreeDSServiceBuilder
import com.paypercut.checkout.core.api.PaypercutHeaders
import com.paypercut.checkout.core.threeds.ThreeDSAuthentication
import com.paypercut.checkout.core.threeds.ThreeDSOutcome
import com.paypercut.checkout.core.threeds.ThreeDSProof
import com.paypercut.checkout.core.threeds.ThreeDSProvider
import com.paypercut.checkout.core.threeds.ThreeDSSessionStartFailure

/**
 * 3-D Secure provider backed by the native 3DS SDK. Runs `createSession` → `startChallenge`; a
 * mandated ACS challenge is presented natively over the caller's [Activity]. Authentication is
 * performed against [authenticationEndpoint].
 */
internal class BasisTheoryThreeDSProvider(
    private val authenticationEndpoint: String,
    private val applicationContext: Context,
    // Publishable key + purchase context, sent as request headers.
    private val merchantKey: String,
    private val account: String?,
    private val amount: Long,
    private val currency: String,
    private val currencyScale: Int,
    private val challengeResultEndpoint: String,
    // When 3DS is `unavailable`, proceed without proof instead of failing.
    private val proceedOnUnavailable: Boolean = false,
) : ThreeDSProvider {

    private val httpClient = PaypercutHttpClient.builder().build()

    override suspend fun authenticate(
        activity: Activity,
        tokenId: String?,
        tokenIntentId: String?,
        cardBrand: String?,
        btPublicKey: String,
        liveMode: Boolean,
        cardholderName: String?,
        cardholderEmail: String?,
        threeDSSessionId: String?,
        requestChallenge: Boolean,
    ): ThreeDSAuthentication {
        val first = attempt(requestChallenge, activity, tokenId, tokenIntentId, cardBrand, btPublicKey, liveMode, cardholderName, cardholderEmail, threeDSSessionId)
        // A frictionless rejection can still authenticate interactively — step it up once with a
        // mandated challenge, unless the first attempt already forced one.
        if (first.second == "rejected" && !requestChallenge) {
            return attempt(true, activity, tokenId, tokenIntentId, cardBrand, btPublicKey, liveMode, cardholderName, cardholderEmail, threeDSSessionId).first
        }
        return first.first
    }

    /** Runs one authentication attempt. `forceChallenge` sends the `challenge-requested` preference
     * so the ACS mandates a step-up. Returns the outcome + the raw provider status. */
    private suspend fun attempt(
        forceChallenge: Boolean,
        activity: Activity,
        tokenId: String?,
        tokenIntentId: String?,
        cardBrand: String?,
        btPublicKey: String,
        liveMode: Boolean,
        cardholderName: String?,
        cardholderEmail: String?,
        threeDSSessionId: String?,
    ): Pair<ThreeDSAuthentication, String?> {
        val headers = threeDSAuthenticateHeaders(
            merchantKey = merchantKey,
            account = account,
            context = threeDSContext(
                cardBrand = cardBrand,
                amount = amount,
                currency = currency,
                currencyScale = currencyScale,
                cardholderName = cardholderName,
                cardholderEmail = cardholderEmail,
                threeDSSessionId = threeDSSessionId,
                forceChallenge = forceChallenge,
            ),
        )
        val service: ThreeDSService = ThreeDSServiceBuilder()
            .withApiKey(btPublicKey)
            .withApplicationContext(applicationContext)
            .withAuthenticationEndpoint(authenticationEndpoint, headers)
            .apply { if (!liveMode) withSandbox() }
            .build()

        service.initialize()

        // Payment mode → token intent → `token_intent_id`; setup → token → `token_id`. Passing an
        // intent id as `token_id` is rejected ("must reference a token of a supported type").
        val session = runCatching {
            if (tokenIntentId != null) {
                service.createSession(tokenId = null, tokenIntentId = tokenIntentId)
            } else {
                service.createSession(tokenId = tokenId, tokenIntentId = null)
            }
        }.getOrElse {
            throw ThreeDSSessionStartFailure(it.toString(), ThreeDSSessionStartFailure.unsupportedVersionOf(it))
        }
            ?: throw ThreeDSSessionStartFailure("the 3-D Secure session could not be created")

        // startChallenge returns immediately; its callbacks deliver the status — bridge them to await.
        val deferred = CompletableDeferred<String>()
        service.startChallenge(
            session.id,
            activity,
            { result -> deferred.complete(result.status ?: "") },
            { result -> deferred.complete(result.status ?: "threeds_failed") },
        )
        val status = deferred.await()
        val outcome = mapStatus(status)
        if (outcome !is ThreeDSOutcome.Authenticated) {
            return ThreeDSAuthentication(outcome, providerSessionId = session.id, cardBrand = cardBrand) to status
        }
        // A missing proof doesn't fail the payment — proceed authenticated.
        val proof = runCatching { fetchProof(session.id, threeDSChallengeResultHeaders(merchantKey, account)) }.getOrNull()
        return ThreeDSAuthentication(ThreeDSOutcome.Authenticated(proof), providerSessionId = session.id, cardBrand = cardBrand) to status
    }

    /** `successful` / `attempted` → authenticated; `unavailable` → authenticated only when
     * [proceedOnUnavailable]; everything else (`failed`, `rejected`, …) → failed. */
    private fun mapStatus(status: String?): ThreeDSOutcome =
        when (status?.lowercase()) {
            "successful", "attempted" -> ThreeDSOutcome.Authenticated(null)
            "unavailable" -> if (proceedOnUnavailable) ThreeDSOutcome.Authenticated(null) else ThreeDSOutcome.Failed("threeds_unavailable")
            else -> ThreeDSOutcome.Failed(status ?: "threeds_failed")
        }

    /** GETs the challenge-result and maps it to [ThreeDSProof]; null if incomplete. */
    private suspend fun fetchProof(sessionId: String, headers: Headers): ThreeDSProof? =
        withContext(Dispatchers.IO) {
            val url = "$challengeResultEndpoint?sessionId=${java.net.URLEncoder.encode(sessionId, "UTF-8")}"
            val request = Request.Builder().url(url).headers(headers).get().build()
            httpClient.newCall(request).execute().use { response ->
                if (!response.isSuccessful) return@withContext null
                val body = response.body?.string()?.takeIf { it.isNotBlank() } ?: return@withContext null
                val json = JSONObject(body)
                val cryptogram = json.optString("cryptogram")
                if (cryptogram.isBlank()) return@withContext null
                ThreeDSProof(
                    cryptogram = cryptogram,
                    electronicCommerceIndicator = json.optString("eci"),
                    transactionId = json.optString("transactionId"),
                    version = json.optString("version"),
                )
            }
        }
}

/** Headers for the challenge-result request: the publishable key and, when set, the account. */
internal fun threeDSChallengeResultHeaders(merchantKey: String, account: String?): Headers =
    Headers.Builder()
        .add(PaypercutHeaders.PUBLISHABLE_KEY, merchantKey)
        .apply { if (account != null) add(PaypercutHeaders.ACCOUNT, account) }
        .build()

/** Headers for the authenticate request: the challenge-result headers plus the encoded [context]. */
internal fun threeDSAuthenticateHeaders(merchantKey: String, account: String?, context: String): Headers =
    threeDSChallengeResultHeaders(merchantKey, account).newBuilder()
        .add(PaypercutHeaders.THREE_DS_CONTEXT, context)
        .build()

/**
 * The purchase and cardholder context for 3-D Secure authentication, as a compact JSON object with
 * sorted keys, base64url-encoded without padding. Carrying it encoded keeps any cardholder name
 * (accents, emoji) intact, since raw header values must be ASCII. Null or empty fields are omitted.
 */
internal fun threeDSContext(
    cardBrand: String?,
    amount: Long,
    currency: String,
    currencyScale: Int,
    cardholderName: String?,
    cardholderEmail: String?,
    threeDSSessionId: String?,
    forceChallenge: Boolean,
): String {
    val fields = sortedMapOf<String, JsonPrimitive>("v" to JsonPrimitive(1))
    fun putText(key: String, value: String?) {
        if (!value.isNullOrEmpty()) fields[key] = JsonPrimitive(value)
    }
    putText("card_brand", cardBrand)
    fields["amount"] = JsonPrimitive(amount)
    putText("currency", currency)
    fields["currency_scale"] = JsonPrimitive(currencyScale)
    putText("cardholder_name", cardholderName)
    putText("cardholder_email", cardholderEmail)
    putText("three_ds_session_id", threeDSSessionId)
    if (forceChallenge) fields["challenge_preference"] = JsonPrimitive("challenge-requested")
    val json = JsonObject(fields).toString()
    return Base64.getUrlEncoder().withoutPadding().encodeToString(json.toByteArray(Charsets.UTF_8))
}
