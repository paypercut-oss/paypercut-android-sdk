package com.paypercut.checkout.paymentsheet

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import com.paypercut.checkout.core.PaypercutEnvironment
import com.paypercut.checkout.core.models.PaypercutConfig
import com.paypercut.checkout.core.models.PaypercutErrorDetails
import com.paypercut.checkout.core.threeds.ThreeDSProvider
import com.paypercut.checkout.core.transport.ConfirmTransport
import com.paypercut.checkout.core.transport.ConfirmationSessionApi
import com.paypercut.checkout.core.transport.PaymentMethodApi
import com.paypercut.checkout.elements.WalletConfigFetcher

internal class PaymentSheetViewModelFactory(
    private val transport: ConfirmTransport,
    private val paymentMethods: PaymentMethodApi,
    private val publishableKey: String,
    private val environment: PaypercutEnvironment,
    private val applicationContext: Context,
    private val config: PaypercutConfig,
    private val confirmationSessions: ConfirmationSessionApi,
    private val onConfirmationSession: (String) -> Unit = {},
    private val threeDSProvider: ThreeDSProvider? = null,
    private val onError: (PaypercutErrorDetails) -> Unit = {},
) : ViewModelProvider.Factory {
    @Suppress("UNCHECKED_CAST")
    override fun <T : ViewModel> create(modelClass: Class<T>): T =
        PaymentSheetViewModel(
            transport = transport,
            paymentMethods = paymentMethods,
            publishableKey = publishableKey,
            loadWalletConfig = { session ->
                WalletConfigFetcher.fetch(
                    apiBaseUrl = environment.apiBaseUrl,
                    publishableKey = publishableKey,
                    account = config.account,
                    currency = session.currency.iso,
                    amountMinor = session.amountTotal,
                    referrerHost = environment.apiBaseUrl.substringAfter("://"),
                    // The methods the integrator passed at SDK init.
                    paymentMethodTypes = config.paymentMethodTypes,
                )
            },
            strings = applicationContext::getString,
            config = config,
            confirmationSessions = confirmationSessions,
            onConfirmationSession = onConfirmationSession,
            threeDSProvider = threeDSProvider,
            onError = onError,
            log = { if (config.enableLogging) android.util.Log.d("Paypercut", it) },
        ) as T
}
