package com.paypercut.checkout.elements

import com.paypercut.checkout.core.api.PaypercutApiException
import com.paypercut.checkout.core.api.PaypercutSdkInfo
import com.paypercut.checkout.core.api.addPaypercutApiHeaders
import com.paypercut.checkout.core.api.PaypercutHttpClient
import okhttp3.Request
import org.json.JSONObject

/**
 * The wallet tokenization credentials for a merchant, resolved from the publishable key.
 *
 * The publishable key (`pk_...`) is not a tokenization key. Google Pay tokenization needs the
 * tokenization public key ([btPublicKey]) and the Google Pay gateway merchant id ([btTenantId]),
 * which the SDK resolves for you.
 */
data class WalletConfig(
    val btPublicKey: String,
    val btTenantId: String,
    val googlePayMerchantRef: String?,
    val googlePayStatus: String?,
    /**
     * Server-ordered payment methods + wallets (e.g. `["card", "blik", "google_pay"]`). Drives the
     * card / BLIK order in the sheet; wallet buttons stay gated by their own availability.
     */
    val orderedPaymentMethodTypesAndWallets: List<String>,
    /** The account the session belongs to. */
    val accountId: String? = null,
    /** The merchant's name, shown in the Google Pay sheet. */
    val merchantName: String? = null,
)

object WalletConfigFetcher {

    const val ACCOUNT_MISMATCH_CODE: String = "account_mismatch"
    const val ACCOUNT_MISMATCH_MESSAGE: String = "The payment session belongs to a different account."

    private val client = PaypercutHttpClient.builder().build()

    /**
     * Resolves the wallet tokenization credentials for the given publishable key.
     *
     * @param publishableKey the merchant's `pk_...`.
     * @param account the connected account to resolve credentials for; null uses the key's own account.
     * @throws PaypercutApiException on an error response, or with code [ACCOUNT_MISMATCH_CODE] when
     *   [account] is set and the session belongs to a different account.
     */
    suspend fun fetch(
        apiBaseUrl: String,
        publishableKey: String,
        account: String?,
        currency: String,
        amountMinor: Long,
        referrerHost: String,
        paymentMethodTypes: List<String> = emptyList(),
    ): WalletConfig {
        val url = apiBaseUrl.trimEnd('/') +
            "/v1/elements/sessions" +
            "?type=deferred_intent" +
            "&key=" + enc(publishableKey) +
            "&currency=" + enc(currency) +
            "&deferred_intent[mode]=payment" +
            "&deferred_intent[currency]=" + enc(currency) +
            "&deferred_intent[amount]=" + amountMinor +
            // Requested methods: card and wallets only; other methods' availability comes back in
            // the response.
            paymentMethodTypes.filter { it in setOf("card", "apple_pay", "google_pay") }
                .joinToString("") { "&deferred_intent[payment_method_types]=" + enc(it) } +
            "&referrer_host=" + enc(referrerHost) +
            "&_sdk_version=" + enc(PaypercutSdkInfo.CLIENT_VERSION)

        val request = Request.Builder().url(url).get()
            .addPaypercutApiHeaders(account)
            .build()
        val response = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            client.newCall(request).execute()
        }
        val body = response.body?.string().orEmpty()
        if (!response.isSuccessful) {
            throw PaypercutApiException.fromErrorBody(
                httpStatus = response.code,
                body = body,
                requestId = PaypercutApiException.REQUEST_ID_HEADERS.firstNotNullOfOrNull { response.header(it) },
            )
        }

        val json = JSONObject(body)
        val paymentDomain = json.optJSONObject("payment_domain")
        val walletProvider = paymentDomain?.optJSONObject("wallet_provider")
        val googlePay = paymentDomain?.optJSONObject("wallets")?.optJSONObject("google_pay")

        val orderedArray = json.optJSONArray("ordered_payment_method_types_and_wallets")
        val ordered = buildList {
            if (orderedArray != null) {
                for (i in 0 until orderedArray.length()) {
                    (orderedArray.opt(i) as? String)?.let { add(it) }
                }
            }
        }

        val accountId = if (json.isNull("account_id")) null else json.optString("account_id").takeIf { it.isNotEmpty() }
        if (account != null && accountId != account) {
            throw PaypercutApiException(
                code = ACCOUNT_MISMATCH_CODE,
                serverMessage = ACCOUNT_MISMATCH_MESSAGE,
                message = ACCOUNT_MISMATCH_MESSAGE,
                httpStatus = response.code,
            )
        }
        val publicKey = walletProvider?.optString("public_key").orEmpty()
        check(publicKey.isNotBlank()) { "elements/sessions returned no tokenization key" }

        return WalletConfig(
            btPublicKey = publicKey,
            btTenantId = walletProvider?.optString("tenant_id").orEmpty(),
            googlePayMerchantRef = googlePay?.optString("merchant_ref")?.takeIf { it.isNotBlank() },
            googlePayStatus = googlePay?.optString("status")?.takeIf { it.isNotBlank() },
            orderedPaymentMethodTypesAndWallets = ordered,
            accountId = accountId,
            merchantName = json.optJSONObject("merchant")?.optString("name")?.takeIf { it.isNotBlank() },
        )
    }

    private fun enc(s: String): String = java.net.URLEncoder.encode(s, "UTF-8")
}
