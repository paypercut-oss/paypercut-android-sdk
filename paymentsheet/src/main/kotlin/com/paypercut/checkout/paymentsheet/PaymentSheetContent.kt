package com.paypercut.checkout.paymentsheet

import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.paypercut.checkout.core.models.BillingAddress
import com.paypercut.checkout.core.models.CheckoutSession
import com.paypercut.checkout.core.models.PaymentMethodConfig
import com.paypercut.checkout.core.models.PaymentMode
import com.paypercut.checkout.core.models.SavedPmMode
import com.paypercut.checkout.core.models.TokenizedCard
import com.paypercut.checkout.elements.PaypercutElements
import kotlinx.coroutines.launch
import java.text.NumberFormat
import java.util.Currency

/**
 * The checkout UI, session-driven. Layout:
 *   1. Wallet buttons (Google Pay) — when the session includes "google_pay"
 *   2. Or separator
 *   3. Email field — shown only when the session has no pre-known customer email
 *   4. Saved payment method selector (if any)
 *   5. Card fields (CardNumber / Expiry / CVC / CardholderName)
 *   6. Save-card checkbox (mode-aware)
 *   7. Pay button (disabled until all fields valid)
 *   8. Footer
 *
 * Email logic:
 *   - session.customerEmail (top-level) takes precedence over session.customer.email
 *   - If either is set, hide the email field and send the known email silently in confirm
 *   - If neither is set, show the field and require a valid address before enabling Pay
 */
@Composable
internal fun PaymentSheetContent(
    session: CheckoutSession,
    environment: com.paypercut.checkout.core.PaypercutEnvironment,
    walletConfig: com.paypercut.checkout.elements.WalletConfig?,
    elements: PaypercutElements,
    paymentMethods: PaymentMethodConfig,
    billingPrefill: BillingAddress?,
    isProcessing: Boolean,
    errorMessage: String?,
    onPay: (TokenizedCard, savedPmId: String?, email: String?, billing: BillingAddress?) -> Unit,
    onPayBlik: (code: String, email: String?) -> Unit,
    onRemoveSavedCard: (pmId: String) -> Unit,
    onProcessingStart: () -> Unit,
    onTokenizeError: (wallet: String?, error: Throwable) -> Unit,
    onWalletError: (error: Throwable) -> Unit = {},
) {
    val scope = rememberCoroutineScope()

    // Resolve customer email: top-level field wins over customer object.
    val knownEmail: String? = session.customerEmail?.takeIf { it.isNotBlank() }
        ?: session.customer?.email?.takeIf { it.isNotBlank() }
    val showEmailField = knownEmail == null

    var email by remember { mutableStateOf(knownEmail ?: "") }
    var emailTouched by remember { mutableStateOf(false) }
    val emailValid = !showEmailField || isValidEmail(email)

    val focusManager = androidx.compose.ui.platform.LocalFocusManager.current
    var cardholderName by remember { mutableStateOf("") }
    var isTokenizing by remember { mutableStateOf(false) }
    var cardFieldsValid by remember { mutableStateOf(false) }
    // The buyer's "save card" opt-in, shown only when session.showSaveCardCheckbox is true (payment mode).
    var saveCard by remember { mutableStateOf(false) }
    var blikCode by remember { mutableStateOf("") }
    val blikValid = blikCode.length == 6 && blikCode.all { it.isDigit() }

    // Billing address — collected in the card form when the session requires it. `required` always
    // collects; `auto` collects only when the integrator supplied a (non-empty) prefill. Pre-filled from
    // that address; the section renders collapsed when a non-empty address was provided. Setup mode
    // (Add Card) just saves the card, so billing is never collected there regardless of the policy.
    val collectBilling = session.mode != PaymentMode.setup &&
        (session.billingAddressCollection == "required" ||
            (session.billingAddressCollection == "auto" && billingPrefill?.isEmpty == false))
    var billingCountry by remember { mutableStateOf(billingPrefill?.country ?: "") }
    var billingLine1 by remember { mutableStateOf(billingPrefill?.line1 ?: "") }
    var billingLine2 by remember { mutableStateOf(billingPrefill?.line2 ?: "") }
    var billingCity by remember { mutableStateOf(billingPrefill?.city ?: "") }
    var billingPostalCode by remember { mutableStateOf(billingPrefill?.postalCode ?: "") }
    var billingExpanded by remember { mutableStateOf(billingStartsExpanded(billingPrefill)) }
    val billingPrefillMissing = remember { prefillMissingFields(billingPrefill) }
    var billingLeftEmpty by remember { mutableStateOf(emptySet<BillingField>()) }

    val billingMissing = missingBillingFields(billingCountry, billingLine1, billingCity, billingPostalCode)
    val billingComplete = billingMissing.isEmpty()
    val billingErrors = billingFieldErrors(billingMissing, billingPrefillMissing, billingLeftEmpty)
    // The collected billing address, or null when billing isn't being collected.
    fun collectedBilling(): BillingAddress? {
        if (!collectBilling) return null
        fun trimmed(s: String) = s.trim().ifBlank { null }
        return BillingAddress(
            line1 = trimmed(billingLine1), line2 = trimmed(billingLine2), city = trimmed(billingCity),
            state = null, postalCode = trimmed(billingPostalCode), country = trimmed(billingCountry),
        )
    }

    val savedMethods = session.customer?.paymentMethods ?: emptyList()
    val canRemoveSaved = paymentMethods.savedPaymentMethods == SavedPmMode.REMOVE_ALLOWED
    // Setup mode exists to capture a new card to save, so existing saved methods aren't offered.
    val showSavedMethods = paymentMethods.savedPaymentMethods != SavedPmMode.DISABLED &&
        savedMethods.isNotEmpty() && session.mode != PaymentMode.setup


    val orderedMethods = walletConfig?.orderedPaymentMethodTypesAndWallets ?: emptyList()
    val requestedMethods = session.paymentMethodTypes
    val methodTypes = (if (requestedMethods.isEmpty()) orderedMethods
        else orderedMethods.filter { it in requestedMethods })
        .filter { it == "card" || it == "blik" }

    // One unified selection across saved cards + new card + BLIK, so exactly one radio is ever
    // active. Default: the first saved card with its form hidden, else the first method type.
    // Keyed on the saved ids + method types so a removed/selected card re-seeds to a valid choice.
    val defaultChoice: PaymentChoice = when {
        showSavedMethods -> PaymentChoice.Saved(savedMethods.first().id)
        methodTypes.firstOrNull() == "blik" -> PaymentChoice.Blik
        else -> PaymentChoice.NewCard
    }
    var choice by remember(savedMethods.map { it.id }, methodTypes) { mutableStateOf(defaultChoice) }

    val isNewCard = choice is PaymentChoice.NewCard
    val isBlik = choice is PaymentChoice.Blik
    val selectedSavedPmId = (choice as? PaymentChoice.Saved)?.id

    // Show explicit radios only when there is more than one thing to pick.
    val showSelector = showSavedMethods || methodTypes.size > 1

    // Format the amount using the locale from the (potentially localized) context.
    val locale = LocalContext.current.resources.configuration.locales.get(0)
        ?: java.util.Locale.getDefault()
    val amountFormatted = remember(session, locale) {
        try {
            val amount = session.amountTotal / Math.pow(10.0, session.currency.scale.toDouble())
            val formatter = NumberFormat.getCurrencyInstance(locale)
            formatter.currency = Currency.getInstance(session.currency.iso.uppercase())
            formatter.format(amount)
        } catch (_: Exception) {
            "%.${session.currency.scale}f ${session.currency.iso.uppercase()}".format(
                session.amountTotal / Math.pow(10.0, session.currency.scale.toDouble())
            )
        }
    }

    // Busy = tokenizing on-device OR the confirm/3DS round-trip is in flight (isProcessing,
    // driven by the ViewModel). The form stays mounted throughout so state and inline errors persist.
    val isBusy = isTokenizing || isProcessing

    // Pay is only enabled when every required field is valid and nothing is in flight. In setup mode
    // the save checkbox is required consent, so the CTA waits for it to be ticked.
    val canPay = !isBusy && emailValid && when {
        isBlik -> blikValid
        selectedSavedPmId != null -> true
        // New card: cardholder name is required alongside valid card fields; billing must be complete
        // when collected.
        else -> cardFieldsValid && cardholderName.isNotBlank() &&
            (!collectBilling || billingComplete)
    }

    // In setup mode there is no charge — the CTA saves the card instead of paying.
    val isSetupMode = session.mode == PaymentMode.setup
    val buttonLabel = when {
        isBusy -> stringResource(R.string.ppc_processing_button)
        isSetupMode -> stringResource(R.string.ppc_save_card_button)
        else -> when (session.submitType) {
            "book" -> stringResource(R.string.ppc_book_button)
            "donate" -> stringResource(R.string.ppc_donate_button)
            "subscribe" -> stringResource(R.string.ppc_subscribe_button)
            else -> stringResource(R.string.ppc_pay_button, amountFormatted)
        }
    }

    Box(Modifier.fillMaxSize()) {
      // Dim the sheet and swallow all touches while a payment is in flight, so the customer
      // can't edit the card fields, tap Google Pay, or switch method mid-confirm. The card
      // fields are embedded Android Views, so a per-field `enabled` flag wouldn't reach them —
      // a top-level input scrim is the reliable gate.
      // Scroll the whole sheet so an expanded billing form fits. Keyboard insets are left to the host
      // window, so the sheet behaves natively when the keyboard opens.
      Column(
          Modifier
              .verticalScroll(rememberScrollState())
              .padding(16.dp)
              .alpha(if (isBusy) 0.6f else 1f)
      ) {

        // Google Pay — card wallet at the top when the device supports it (renders nothing
        // otherwise). Independent of the radio selection; its "or pay with" separator introduces
        // the method list below.
        GooglePayButton(
            session = session,
            walletConfig = walletConfig,
            billingAddressRequired = collectBilling,
            // Prefer the email Google Pay returned; fall back to the session/typed email. For billing,
            // prefer what Google Pay collected and fall back to the address passed at init, so the
            // payment carries a billing address even when Google Pay returns none.
            onToken = { token, walletEmail, walletBilling ->
                // Google Pay tokenizes in its own sheet; the mask-worthy window is the create call.
                onProcessingStart()
                onPay(token, null, walletEmail ?: knownEmail ?: email.trim().ifBlank { null }, walletBilling ?: billingPrefill)
            },
            onTokenizeError = { onTokenizeError("google_pay", it) },
            onWalletError = onWalletError,
        )

        // Inline error — shown above the form so the customer sees the real reason and can retry
        // without the host app handling it.
        errorMessage?.let { msg ->
            ErrorBanner(message = msg)
            Spacer(Modifier.height(12.dp))
        }

        // Email — shown when no customer email is pre-known from the session.
        if (showEmailField) {
            EmailField(
                value = email,
                onValueChange = { email = it; emailTouched = true },
                isError = emailTouched && !emailValid,
            )
            Spacer(Modifier.height(20.dp))
        }

        // Unified payment-method list — ONE radio group inside a bordered container: saved cards
        // first, then card/BLIK in the session's declared order, with hairline dividers between rows.
        // The selected method's form renders under its row, inside the same box.
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(MaterialTheme.shapes.small)
                .border(1.dp, MaterialTheme.colorScheme.outline, MaterialTheme.shapes.small),
        ) {
            var rowShown = false
            if (showSavedMethods) {
                savedMethods.forEach { pm ->
                    if (rowShown) HorizontalDivider(color = MaterialTheme.colorScheme.outline)
                    Box(Modifier.padding(horizontal = 14.dp)) {
                        SavedPaymentMethodRow(
                            method = pm,
                            selected = selectedSavedPmId == pm.id,
                            canRemove = canRemoveSaved,
                            enabled = !isBusy,
                            onSelect = { choice = PaymentChoice.Saved(pm.id) },
                            onRemove = { onRemoveSavedCard(pm.id) },
                        )
                    }
                    rowShown = true
                }
            }

            methodTypes.forEach { type ->
                if (rowShown) HorizontalDivider(color = MaterialTheme.colorScheme.outline)
                rowShown = true
                Column(Modifier.padding(horizontal = 14.dp)) {
                    when (type) {
                        "card" -> {
                            if (showSelector) {
                                MethodRadioRow(
                                    label = stringResource(R.string.ppc_method_card),
                                    iconRes = R.drawable.ppc_ic_card_payment,
                                    selected = isNewCard,
                                    enabled = !isBusy,
                                    tintIcon = true, // monochrome outline → follow theme (white on dark)
                                    onSelect = { choice = PaymentChoice.NewCard },
                                )
                            }
                            if (isNewCard) {
                                Spacer(Modifier.height(if (showSelector) 4.dp else 12.dp))
                                CardFields(elements = elements, onValidChange = { cardFieldsValid = it })
                                Spacer(Modifier.height(12.dp))
                                CardholderNameField(value = cardholderName, onValueChange = { cardholderName = it })
                                if (collectBilling) {
                                    Spacer(Modifier.height(12.dp))
                                    BillingForm(
                                        country = billingCountry, onCountryChange = { billingCountry = it },
                                        line1 = billingLine1, onLine1Change = { billingLine1 = it },
                                        line2 = billingLine2, onLine2Change = { billingLine2 = it },
                                        city = billingCity, onCityChange = { billingCity = it },
                                        postalCode = billingPostalCode, onPostalCodeChange = { billingPostalCode = it },
                                        expanded = billingExpanded, onExpandedChange = { billingExpanded = it },
                                        errors = billingErrors,
                                        showIncompleteHint = showBillingIncompleteHint(billingMissing, billingErrors),
                                        onFieldLeft = { field -> billingLeftEmpty = billingLeftEmpty + field },
                                        onLaterFieldFocused = { billingLeftEmpty = onLaterBillingFieldFocused(billingLeftEmpty) },
                                    )
                                }
                                Spacer(Modifier.height(12.dp))
                            }
                        }
                        "blik" -> {
                            if (showSelector) {
                                MethodRadioRow(
                                    label = stringResource(R.string.ppc_method_blik),
                                    iconRes = R.drawable.ppc_ic_blik,
                                    selected = isBlik,
                                    enabled = !isBusy,
                                    tintIcon = false, // full-colour BLIK brand logo — do not recolour
                                    onSelect = { choice = PaymentChoice.Blik },
                                )
                            }
                            if (isBlik) {
                                Spacer(Modifier.height(if (showSelector) 4.dp else 12.dp))
                                BlikField(
                                    value = blikCode,
                                    onValueChange = { blikCode = it.filter(Char::isDigit).take(6) },
                                    enabled = !isBusy,
                                    awaitingAuthorization = isProcessing,
                                )
                                Spacer(Modifier.height(12.dp))
                            }
                        }
                    }
                }
            }
        }

        // Save-card checkbox — outside the method box, shown only for the new-card flow when saving
        // is allowed.
        if (isNewCard && session.showSaveCardCheckbox) {
            Spacer(Modifier.height(12.dp))
            SaveCardCheckbox(
                label = stringResource(R.string.ppc_save_my_info),
                checked = saveCard,
                onCheckedChange = { saveCard = it },
                enabled = !isBusy,
            )
        }
        Spacer(Modifier.height(16.dp))

        // 7. Pay button — disabled until all required fields are valid. Radius follows Appearance.borderRadius.
        Button(
            modifier = Modifier.fillMaxWidth().height(50.dp),
            shape = MaterialTheme.shapes.small,
            enabled = canPay,
            colors = ButtonDefaults.buttonColors(
                // Label uses the brand-contrast colour (Appearance.brandColorContrast) via onPrimary.
                contentColor = MaterialTheme.colorScheme.onPrimary,
                // Keep the brand colour visible when disabled — Material3's default drops to 12% alpha
                // which is nearly invisible against the background.
                disabledContainerColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.5f),
                disabledContentColor = MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.7f),
            ),
            onClick = {
                focusManager.clearFocus()
                if (isBlik) {
                    onPayBlik(blikCode, knownEmail ?: email.trim().ifBlank { null })
                } else if (selectedSavedPmId != null) {
                    val saved = savedMethods.first { it.id == selectedSavedPmId }
                    onPay(
                        TokenizedCard(
                            tokenId = "",
                            brand = saved.card.brand,
                            last4 = saved.card.last4,
                            expMonth = saved.card.expMonth,
                            expYear = saved.card.expYear,
                            cardholderName = saved.card.cardholderName,
                        ),
                        selectedSavedPmId,
                        knownEmail ?: email.trim().ifBlank { null },
                        null,
                    )
                } else {
                    val validation = elements.validate()
                    if (!validation.isValid) return@Button
                    // Signal processing as soon as on-device tokenization starts, so the integrator
                    // can mask the full tokenize→create window (not just the network create call).
                    onProcessingStart()
                    isTokenizing = true
                    scope.launch {
                        runCatching {
                            elements.tokenize(
                                cardholderName = cardholderName.ifBlank { null },
                                saveCard = resolveSaveForFutureUse(session.mode, saveCard),
                                mode = session.mode,
                                futureUsageRequired = session.setupFutureUsage != null,
                            )
                        }.onSuccess { token ->
                            isTokenizing = false
                            onPay(token, null, knownEmail ?: email.trim().ifBlank { null }, collectedBilling())
                        }.onFailure {
                            isTokenizing = false
                            onTokenizeError(null, it)
                        }
                    }
                }
            },
        ) {
            if (isBusy) {
                CircularProgressIndicator(
                    modifier = Modifier.size(18.dp),
                    strokeWidth = 2.dp,
                    color = MaterialTheme.colorScheme.onPrimary,
                )
                Spacer(Modifier.width(8.dp))
            }
            Text(buttonLabel)
        }

        // 8. Footer
        CheckoutFooter()
      }

      // Transparent input scrim over the whole sheet while busy. Consuming events in the
      // Initial pass (parent → child) stops them reaching the embedded card Views / Google Pay.
      if (isBusy) {
          Box(
              Modifier
                  .matchParentSize()
                  .pointerInput(Unit) {
                      awaitPointerEventScope {
                          while (true) {
                              awaitPointerEvent(PointerEventPass.Initial).changes.forEach { it.consume() }
                          }
                      }
                  }
          )
      }
    }
}

private fun isValidEmail(email: String): Boolean =
    email.isNotBlank() && android.util.Patterns.EMAIL_ADDRESS.matcher(email).matches()
