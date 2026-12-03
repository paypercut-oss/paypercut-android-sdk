package com.paypercut.checkout.core.api

import com.paypercut.checkout.core.BuildConfig
import okhttp3.Request

/** Names of every request header the SDK sets. */
object PaypercutHeaders {
    const val ACCOUNT = "Paypercut-Account"
    const val PUBLISHABLE_KEY = "x-paypercut-key"
    const val THREE_DS_CONTEXT = "x-paypercut-3ds-context"
    const val SDK_VERSION = "X-Paypercut-SDK-Version"
    const val SDK_PLATFORM = "X-Paypercut-SDK-Platform"
}

/** How the SDK identifies itself to Paypercut: in headers, the elements session and request metadata. */
object PaypercutSdkInfo {
    const val PLATFORM: String = "android"
    val VERSION: String = BuildConfig.SDK_VERSION

    /** `paypercut-android/<version>`, sent as the elements session's `_sdk_version`. */
    val CLIENT_VERSION: String = "paypercut-$PLATFORM/$VERSION"

    /** Attached as `metadata` to the requests that accept it. */
    val METADATA: Map<String, String> = mapOf("sdk_platform" to PLATFORM, "sdk_version" to VERSION)
}

/**
 * Adds the headers every Paypercut API request carries: the SDK version and platform, plus the
 * connected [account] when one is set (sent exactly as configured, including an empty value).
 */
fun Request.Builder.addPaypercutApiHeaders(account: String?): Request.Builder = apply {
    header(PaypercutHeaders.SDK_VERSION, PaypercutSdkInfo.VERSION)
    header(PaypercutHeaders.SDK_PLATFORM, PaypercutSdkInfo.PLATFORM)
    if (account != null) header(PaypercutHeaders.ACCOUNT, account)
}
