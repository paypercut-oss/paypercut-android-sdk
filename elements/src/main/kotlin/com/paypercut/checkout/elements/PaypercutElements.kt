package com.paypercut.checkout.elements

import android.content.Context
import com.basistheory.elements.model.CreateTokenIntentRequest
import com.basistheory.elements.model.CreateTokenRequest
import com.basistheory.elements.service.BasisTheoryElements
import com.basistheory.elements.view.CardExpirationDateElement
import com.basistheory.elements.view.CardNumberElement
import com.basistheory.elements.view.CardVerificationCodeElement
import com.paypercut.checkout.core.models.Appearance
import com.paypercut.checkout.core.models.PaymentMode
import com.paypercut.checkout.core.models.TokenizedCard
import com.paypercut.checkout.elements.adapters.BasisTheoryAdapter
import com.paypercut.checkout.elements.adapters.EnteredCardDetails
import com.paypercut.checkout.elements.style.applyToView

/**
 * Low-level building block for merchants who want to build a custom card UI.
 * Wraps the native secure card-input views; the card PAN never leaves those views —
 * Paypercut code only ever sees the resulting [TokenizedCard].
 *
 * Usage:
 * ```kotlin
 * val elements = PaypercutElements(context, publishableKey, appearance)
 * // Mount elements.cardNumber, elements.expiry, elements.cvc into your layout.
 * val token = elements.tokenize(cardholderName = "Jane Doe", saveCard = true)
 * ```
 */
class PaypercutElements(
    context: Context,
    private val publishableKey: String,
    private val appearance: Appearance = Appearance(),
) {
    private val bt: BasisTheoryElements = BasisTheoryElements.builder()
        .apiKey(publishableKey)
        .build()

    val cardNumber: CardNumberElement = CardNumberElement(context).apply {
        appearance.applyToView(this)
        hint = context.getString(R.string.ppc_hint_card_number)
    }

    val expiry: CardExpirationDateElement = CardExpirationDateElement(context).apply {
        appearance.applyToView(this)
        hint = context.getString(R.string.ppc_hint_expiry)
    }

    val cvc: CardVerificationCodeElement = CardVerificationCodeElement(context).apply {
        appearance.applyToView(this)
        hint = context.getString(R.string.ppc_hint_cvv)
    }

    /**
     * Tokenizes the card data entered into the elements.
     * Suspends until tokenization resolves; throws on failure.
     *
     * A `payment`-mode checkout uses a **token intent** (deferred, expires in 24-48h) so it can be
     * confirmed inline, *unless* the card is being saved or future usage is required;
     * `setup`/`subscription` checkouts always mint a permanent **token**.
     */
    suspend fun tokenize(
        cardholderName: String? = null,
        saveCard: Boolean = false,
        mode: PaymentMode = PaymentMode.payment,
        futureUsageRequired: Boolean = false,
    ): TokenizedCard {
        // Capture element refs before entering the anonymous object scope.
        val numEl = cardNumber
        val expEl = expiry
        val cvcEl = cvc
        val cardData = object {
            val number = numEl
            val expiration_month = expEl.month()
            val expiration_year = expEl.year()
            val cvc = cvcEl
        }

        val metadata = numEl.cardMetadata
        val entered = EnteredCardDetails(brand = metadata?.brand, bin = metadata?.bin, last4 = metadata?.last4)

        val useToken = mode == PaymentMode.setup ||
            mode == PaymentMode.subscription ||
            (mode == PaymentMode.payment && (saveCard || futureUsageRequired))

        return if (useToken) {
            val token = bt.createToken(CreateTokenRequest(type = "card", data = cardData))
            BasisTheoryAdapter.toTokenizedCard(token, cardholderName, saveCard, entered)
        } else {
            val intent = bt.createTokenIntent(CreateTokenIntentRequest(type = "card", data = cardData))
            BasisTheoryAdapter.toTokenizedCard(intent, cardholderName, saveCard, entered)
        }
    }

    fun validate(): ElementValidationResult {
        return ElementValidationResult(
            cardNumberValid = cardNumber.isComplete && !cardNumber.isEmpty,
            expiryValid = expiry.isComplete && !expiry.isEmpty,
            cvcValid = cvc.isComplete && !cvc.isEmpty,
        )
    }
}

data class ElementValidationResult(
    val cardNumberValid: Boolean,
    val expiryValid: Boolean,
    val cvcValid: Boolean,
) {
    val isValid: Boolean get() = cardNumberValid && expiryValid && cvcValid
}
