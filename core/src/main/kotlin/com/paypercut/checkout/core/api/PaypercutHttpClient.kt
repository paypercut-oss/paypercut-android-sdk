package com.paypercut.checkout.core.api

import okhttp3.OkHttpClient

/**
 * The starting point for every HTTP client the SDK creates. The SDK only calls `https` endpoints, and
 * refusing redirects that switch between `https` and `http` keeps a response from moving a request
 * onto cleartext.
 */
object PaypercutHttpClient {
    fun builder(): OkHttpClient.Builder = OkHttpClient.Builder().followSslRedirects(false)
}
