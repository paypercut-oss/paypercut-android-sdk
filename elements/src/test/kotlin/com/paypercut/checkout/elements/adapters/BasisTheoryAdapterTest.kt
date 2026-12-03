package com.paypercut.checkout.elements.adapters

import com.basistheory.elements.model.Token
import com.basistheory.elements.model.TokenIntent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.OffsetDateTime
import java.util.Optional
import java.util.UUID

class BasisTheoryAdapterTest {

    private val entered = EnteredCardDetails(brand = "visa", bin = "424242", last4 = "4242")

    private val tenant = UUID.randomUUID()
    private val now = OffsetDateTime.now()

    private fun token(data: Any? = null, enrichments: Any? = null) = Token(
        id = "tok_1", tenantId = tenant, type = "card", data = data, enrichments = enrichments,
        fingerprint = "fp_1", createdBy = tenant, createdAt = now, containers = emptyList(),
    )

    private fun intent(card: Any? = null) = TokenIntent(
        id = "ti_1", tenantId = tenant, type = "card", card = card, fingerprint = "fp_1",
        expiresAt = now, createdBy = tenant, createdAt = now,
    )

    @Test fun `a bare token uses the entered card details`() {
        val card = BasisTheoryAdapter.toTokenizedCard(token(), cardholderName = "Jane", saveCard = true, entered = entered)
        assertEquals("visa", card.brand)
        assertEquals("4242", card.last4)
        assertEquals("424242", card.bin)
        assertEquals("fp_1", card.fingerprint)
    }

    @Test fun `optional-wrapped token data is read, as the tokenization client returns it`() {
        val card = BasisTheoryAdapter.toTokenizedCard(
            token(
                data = Optional.of(mapOf("number" to "400002XXXXXX0000", "expiration_month" to 11, "expiration_year" to 2030)),
                enrichments = Optional.of(mapOf("card_details" to Optional.of(mapOf("bin" to "40000200", "last4" to "0000")))),
            ),
            cardholderName = "Jane", saveCard = true, entered = entered,
        )
        assertEquals(11, card.expMonth)
        assertEquals(2030, card.expYear)
        assertEquals("40000200", card.bin)
        assertEquals("0000", card.last4)
    }

    @Test fun `empty optional token data falls back to entered details`() {
        val card = BasisTheoryAdapter.toTokenizedCard(
            token(data = Optional.empty<Any>(), enrichments = Optional.empty<Any>()),
            cardholderName = "Jane", saveCard = true, entered = entered,
        )
        assertNull(card.expMonth)
        assertNull(card.expYear)
        assertEquals("4242", card.last4)
    }

    @Test fun `token response values win over entered details`() {
        val card = BasisTheoryAdapter.toTokenizedCard(
            token(
                data = mapOf("number" to "555555XXXXXX4444", "expiration_month" to 7, "expiration_year" to "2031"),
                enrichments = mapOf("card_details" to mapOf("brand" to "mastercard", "bin" to "555555")),
            ),
            cardholderName = null,
            saveCard = true,
            entered = entered,
        )
        assertEquals("mastercard", card.brand)
        assertEquals("4444", card.last4)
        assertEquals("555555", card.bin)
        assertEquals(7, card.expMonth)
        assertEquals(2031, card.expYear)
    }

    @Test fun `nothing known leaves token details null, never placeholders`() {
        val card = BasisTheoryAdapter.toTokenizedCard(token(), cardholderName = null, saveCard = true, entered = null)
        assertNull(card.brand)
        assertNull(card.last4)
        assertNull(card.bin)
        assertNull(card.expMonth)
        assertNull(card.expYear)
    }

    @Test fun `a zero expiry is treated as unknown`() {
        val card = BasisTheoryAdapter.toTokenizedCard(
            token(data = mapOf("expiration_month" to 0, "expiration_year" to "0")), cardholderName = null, saveCard = true,
        )
        assertNull(card.expMonth)
        assertNull(card.expYear)
    }

    @Test fun `token intent response values win and gaps fall back to entered details`() {
        val card = BasisTheoryAdapter.toTokenizedCard(
            intent(card = mapOf("brand" to "mastercard", "expiration_month" to 3, "expiration_year" to 2030)),
            cardholderName = null,
            saveCard = false,
            entered = entered,
        )
        assertEquals("mastercard", card.brand)
        assertEquals("4242", card.last4)
        assertEquals(3, card.expMonth)
        assertEquals(2030, card.expYear)
        assertEquals("ti_1", card.tokenIntentId)
    }

    @Test fun `nothing known leaves token intent details null, never placeholders`() {
        val card = BasisTheoryAdapter.toTokenizedCard(intent(), cardholderName = null, saveCard = false, entered = null)
        assertNull(card.brand)
        assertNull(card.last4)
        assertNull(card.expMonth)
        assertNull(card.expYear)
    }

    @Test fun `entered details drop blanks and partial last4`() {
        val details = EnteredCardDetails(brand = " ", bin = "", last4 = "42")
        assertNull(details.brand)
        assertNull(details.bin)
        assertNull(details.last4)
        assertEquals("4242", EnteredCardDetails(brand = null, bin = null, last4 = " 4242 ").last4)
    }
}
