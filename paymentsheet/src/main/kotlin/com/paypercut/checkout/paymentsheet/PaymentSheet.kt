package com.paypercut.checkout.paymentsheet

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.res.Configuration
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.paypercut.checkout.core.PaypercutEnvironment
import com.paypercut.checkout.core.threeds.ThreeDSProvider
import com.paypercut.checkout.core.models.PaymentMethodConfig
import com.paypercut.checkout.core.models.PaymentMethodResult
import com.paypercut.checkout.core.models.PaypercutErrorDetails
import com.paypercut.checkout.core.models.PaypercutEvent
import com.paypercut.checkout.core.models.PaypercutConfig
import com.paypercut.checkout.core.transport.ConfirmTransport
import com.paypercut.checkout.core.transport.ConfirmationSessionApi
import com.paypercut.checkout.core.transport.PaymentMethodApi
import com.paypercut.checkout.elements.PaypercutElements
import com.paypercut.checkout.ui.PaypercutTheme
import java.util.Locale

@Composable
fun PaymentSheet(
    config: PaypercutConfig,
    transport: ConfirmTransport,
    paymentMethods: PaymentMethodConfig = PaymentMethodConfig(),
    onEvent: (PaypercutEvent) -> Unit = {},
    onConfirmationSession: (String) -> Unit = {},
    onError: (PaypercutErrorDetails) -> Unit = {},
    onResult: (PaymentMethodResult) -> Unit,
) {
    val context = LocalContext.current

    // Wrap resources in a locale-specific configuration so that stringResource() calls
    // inside the sheet resolve to the merchant-specified locale instead of the device locale.
    val localizedContext = remember(config.locale) {
        val tag = config.locale
        if (tag != null) {
            val locale = Locale.forLanguageTag(tag)
            val cfg = Configuration(context.resources.configuration)
            cfg.setLocale(locale)
            context.createConfigurationContext(cfg)
        } else {
            context
        }
    }

    val vm: PaymentSheetViewModel = viewModel(
        factory = PaymentSheetViewModelFactory(
            transport = transport,
            paymentMethods = PaymentMethodApi(
                apiBaseUrl = config.environment.apiBaseUrl,
                enableLogging = config.enableLogging,
                account = config.account,
            ),
            publishableKey = config.publishableKey,
            environment = config.environment,
            applicationContext = context.applicationContext,
            config = config,
            confirmationSessions = ConfirmationSessionApi(
                apiBaseUrl = config.environment.apiBaseUrl,
                publishableKey = config.publishableKey,
                enableLogging = config.enableLogging,
                account = config.account,
            ),
            onConfirmationSession = onConfirmationSession,
            threeDSProvider = makeThreeDSProvider(config, context.applicationContext),
            onError = onError,
        )
    )

    val state by vm.uiState.collectAsState()

    // Forward the ViewModel's observational events to the integrator. rememberUpdatedState keeps
    // the latest callback without restarting collection on recomposition.
    val currentOnEvent by rememberUpdatedState(onEvent)
    LaunchedEffect(vm) {
        vm.events.collect { currentOnEvent(it) }
    }

    PaypercutTheme(appearance = config.appearance) {
        // Keep the sheet transparent so it sits on the HOST app's background (matching the iOS SDK).
        // The integrator passes the light/dark `theme` in Appearance, so the SDK's resolved text
        // colours already match the host's luminance without the SDK painting its own surface.
        Surface(color = config.appearance.surfaceColor?.let { Color(it) } ?: Color.Transparent, contentColor = MaterialTheme.colorScheme.onSurface) {
        CompositionLocalProvider(LocalContext provides localizedContext) {
            when (val s = state) {
                is PaymentSheetState.Loading -> {
                    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator()
                    }
                }

                is PaymentSheetState.Ready -> {
                    // Read context here so it resolves to the localized one from the provider above.
                    val localCtx = LocalContext.current
                    val btKey = s.walletConfig.btPublicKey
                    val elements = remember(btKey) {
                        PaypercutElements(
                            context = localCtx,
                            publishableKey = btKey,
                            appearance = config.appearance,
                        )
                    }
                    PaymentSheetContent(
                        session = s.session,
                        environment = config.environment,
                        walletConfig = s.walletConfig,
                        elements = elements,
                        paymentMethods = paymentMethods,
                        billingPrefill = config.billingAddress,
                        isProcessing = s.isProcessing,
                        errorMessage = s.errorMessage,
                        onPay = { tokenizedCard, savedPmId, email, billing ->
                            // Saved card: emit its existing id. New card / Google Pay: create a
                            // payment method from the tokenization, then emit it.
                            if (savedPmId != null) {
                                vm.useSavedPaymentMethod(savedPmId, email)
                            } else {
                                // The Activity is needed only to present a mandated 3DS challenge.
                                localCtx.findActivity()?.let { activity ->
                                    vm.createPaymentMethod(activity, tokenizedCard, email, billing)
                                }
                            }
                        },
                        // BLIK: emit the entered code — the integrator's backend confirms + polls.
                        onPayBlik = { code, _ -> vm.submitBlik(code) },
                        onRemoveSavedCard = { pmId -> vm.removeSavedCard(pmId) },
                        onProcessingStart = { vm.signalProcessing() },
                        onTokenizeError = { wallet, e -> vm.onTokenizationFailed(wallet, e) },
                        onWalletError = { e -> vm.onWalletFailed(e) },
                    )
                }

                is PaymentSheetState.Failed -> {
                    Box(Modifier.fillMaxWidth().padding(16.dp), contentAlignment = Alignment.Center) {
                        Text(
                            text = s.message,
                            color = MaterialTheme.colorScheme.error,
                            style = MaterialTheme.typography.bodyMedium,
                            textAlign = TextAlign.Center,
                        )
                    }
                }

                is PaymentSheetState.Result -> {
                    onResult(s.result)
                }
            }
        }
        }
    }
}

/**
 * The 3-D Secure provider, authenticating against the 3DS authentication endpoint. Runs on manual
 * card payments; wallet tokens skip it (see the view model).
 */
internal fun makeThreeDSProvider(
    config: PaypercutConfig,
    applicationContext: Context,
): ThreeDSProvider =
    BasisTheoryThreeDSProvider(
        authenticationEndpoint = config.environment.threeDSAuthenticationUrl,
        applicationContext = applicationContext,
        merchantKey = config.publishableKey,
        account = config.account,
        amount = config.amount,
        currency = config.currency,
        currencyScale = config.currencyScale,
        challengeResultEndpoint = config.environment.threeDSChallengeResultUrl,
        proceedOnUnavailable = config.proceedOnThreeDSUnavailable,
    )

/** Unwraps the [Activity] backing a Compose [Context], or `null` if there isn't one. */
private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}
