package com.paypercut.checkout.core

import java.net.URI
import java.net.URISyntaxException

/**
 * Selects which Paypercut hosts the SDK talks to. Integrations use [PROD], the default.
 *
 * The SDK only ever targets Paypercut hosts: [custom] rejects any base URL outside
 * `paypercut.io` and `paypercut.net`, so an app cannot point the SDK at another host.
 */
class PaypercutEnvironment private constructor(
    val bffBaseUrl: String,
    val apiBaseUrl: String,
) {
    /** The 3-D Secure authentication endpoint. */
    val threeDSAuthenticationUrl: String get() = "$bffBaseUrl/api/3ds/authenticate/mobile"

    /** The 3-D Secure challenge-result endpoint — after the native challenge, the SDK fetches the
     * authentication proof (CAVV/ECI) here to attach to the payment-method create. */
    val threeDSChallengeResultUrl: String get() = "$bffBaseUrl/api/3ds/challenge-result/mobile"

    override fun equals(other: Any?): Boolean =
        other is PaypercutEnvironment && bffBaseUrl == other.bffBaseUrl && apiBaseUrl == other.apiBaseUrl

    override fun hashCode(): Int = 31 * bffBaseUrl.hashCode() + apiBaseUrl.hashCode()

    override fun toString(): String = "PaypercutEnvironment(bffBaseUrl=$bffBaseUrl, apiBaseUrl=$apiBaseUrl)"

    companion object {
        private val ALLOWED_DOMAINS = listOf("paypercut.io", "paypercut.net")

        /** Paypercut production. */
        @JvmField
        val PROD = PaypercutEnvironment("https://buy.paypercut.io", "https://api.paypercut.io")

        /**
         * Targets non-production Paypercut hosts, for Paypercut's own development builds.
         *
         * Each URL must be an `https` origin (no path, query, fragment or credentials) whose host is
         * `paypercut.io`, `paypercut.net` or one of their subdomains; anything else throws
         * [IllegalArgumentException].
         */
        @InternalPaypercutApi
        fun custom(bffBaseUrl: String, apiBaseUrl: String): PaypercutEnvironment =
            PaypercutEnvironment(
                bffBaseUrl = requirePaypercutOrigin("bffBaseUrl", bffBaseUrl),
                apiBaseUrl = requirePaypercutOrigin("apiBaseUrl", apiBaseUrl),
            )

        private fun requirePaypercutOrigin(name: String, value: String): String {
            val uri = try {
                URI(value)
            } catch (e: URISyntaxException) {
                throw IllegalArgumentException("$name is not a valid URL", e)
            }
            require(uri.scheme.equals("https", ignoreCase = true)) { "$name must use https" }
            require(uri.rawUserInfo == null) { "$name must not contain credentials" }
            require(uri.port == -1) { "$name must not set a port" }
            require(uri.rawPath.isNullOrEmpty() || uri.rawPath == "/") { "$name must not have a path" }
            require(uri.rawQuery == null && uri.rawFragment == null) { "$name must not have a query or fragment" }
            val host = uri.host?.lowercase()
            require(host != null && ALLOWED_DOMAINS.any { host == it || host.endsWith(".$it") }) {
                "$name must be a paypercut.io or paypercut.net host"
            }
            return "https://$host"
        }
    }
}
