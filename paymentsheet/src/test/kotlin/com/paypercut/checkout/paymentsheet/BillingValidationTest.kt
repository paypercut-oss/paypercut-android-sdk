package com.paypercut.checkout.paymentsheet

import com.paypercut.checkout.core.models.BillingAddress
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BillingValidationTest {

    private val complete = BillingAddress(line1 = "1 Vitosha Blvd", city = "Sofia", postalCode = "1000", country = "BG")
    private val all = BillingField.values().toSet()

    // A partial address: postal code and city only.
    private val incomplete = BillingAddress(postalCode = "1000", city = "Sofia")

    @Test fun `complete address has nothing missing`() {
        assertEquals(emptySet<BillingField>(), complete.missingFields())
    }

    @Test fun `blank or missing required fields are reported`() {
        assertEquals(setOf(BillingField.COUNTRY, BillingField.LINE1), incomplete.missingFields())
        assertEquals(all, missingBillingFields(null, " ", "", "\t"))
    }

    @Test fun `line 2 is optional`() {
        assertEquals(emptySet<BillingField>(), complete.copy(line2 = null).missingFields())
    }

    @Test fun `a complete prefill starts collapsed`() {
        assertFalse(billingStartsExpanded(complete))
    }

    @Test fun `an incomplete prefill starts expanded`() {
        assertTrue(billingStartsExpanded(incomplete))
        assertTrue(billingStartsExpanded(complete.copy(country = "")))
    }

    @Test fun `no prefill or an empty one starts expanded`() {
        assertTrue(billingStartsExpanded(null))
        assertTrue(billingStartsExpanded(BillingAddress()))
    }

    @Test fun `an incomplete prefill flags its missing fields immediately`() {
        val prefillMissing = prefillMissingFields(incomplete)
        val errors = billingFieldErrors(incomplete.missingFields(), prefillMissing, leftEmpty = emptySet())
        assertEquals(setOf(BillingField.COUNTRY, BillingField.LINE1), errors)
        assertTrue(showBillingIncompleteHint(incomplete.missingFields(), errors))
    }

    @Test fun `a flagged prefill field clears once filled in`() {
        val prefillMissing = prefillMissingFields(incomplete)
        val missing = missingBillingFields(country = "BG", line1 = null, city = "Sofia", postalCode = "1000")
        assertEquals(setOf(BillingField.LINE1), billingFieldErrors(missing, prefillMissing, emptySet()))
    }

    @Test fun `a fresh form shows no errors until a field is left empty`() {
        val prefillMissing = prefillMissingFields(null)
        assertEquals(emptySet<BillingField>(), prefillMissing)
        assertEquals(emptySet<BillingField>(), prefillMissingFields(BillingAddress()))
        assertEquals(emptySet<BillingField>(), billingFieldErrors(all, prefillMissing, leftEmpty = emptySet()))
        assertFalse(showBillingIncompleteHint(all, emptySet()))
        assertEquals(
            setOf(BillingField.CITY),
            billingFieldErrors(all, prefillMissing, leftEmpty = setOf(BillingField.CITY)),
        )
    }

    @Test fun `a field left empty then filled in shows no error`() {
        val missing = missingBillingFields(country = "BG", line1 = "1 Vitosha Blvd", city = "Sofia", postalCode = "1000")
        assertEquals(emptySet<BillingField>(), billingFieldErrors(missing, emptySet(), leftEmpty = all))
    }

    @Test fun `an empty country is not flagged while the menu opens and closes without a pick`() {
        // Opening and dismissing the country menu doesn't change what's been visited.
        val missing = missingBillingFields(country = "", line1 = "", city = "", postalCode = "")
        assertEquals(emptySet<BillingField>(), billingFieldErrors(missing, prefillMissingFields(null), leftEmpty = emptySet()))
    }

    @Test fun `an empty country is flagged once a later billing field gets focus`() {
        val visited = onLaterBillingFieldFocused(emptySet())
        val missing = missingBillingFields(country = "", line1 = "", city = "", postalCode = "")
        assertEquals(setOf(BillingField.COUNTRY), billingFieldErrors(missing, emptySet(), visited))
        assertTrue(showBillingIncompleteHint(missing, setOf(BillingField.COUNTRY)))
    }

    @Test fun `a chosen country is not flagged after moving on`() {
        val visited = onLaterBillingFieldFocused(emptySet())
        val missing = missingBillingFields(country = "BG", line1 = "", city = "", postalCode = "")
        assertEquals(emptySet<BillingField>(), billingFieldErrors(missing, emptySet(), visited))
    }

    @Test fun `focusing a later field keeps fields already left empty`() {
        assertEquals(
            setOf(BillingField.LINE1, BillingField.COUNTRY),
            onLaterBillingFieldFocused(setOf(BillingField.LINE1)),
        )
    }

    @Test fun `the hint hides once the address is complete`() {
        assertFalse(showBillingIncompleteHint(emptySet(), emptySet()))
        assertTrue(showBillingIncompleteHint(setOf(BillingField.LINE1), setOf(BillingField.LINE1)))
    }

    @Test fun `required placeholders end with an asterisk`() {
        assertEquals("Country *", requiredPlaceholder("Country"))
    }
}
