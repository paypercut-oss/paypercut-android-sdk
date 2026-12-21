package com.paypercut.checkout.paymentsheet

import com.paypercut.checkout.core.models.BillingAddress

/** The billing fields a payment requires. Address line 2 is optional, so it isn't listed. */
internal enum class BillingField { COUNTRY, LINE1, CITY, POSTAL_CODE }

/** A required billing field's placeholder, marked with an asterisk. */
internal fun requiredPlaceholder(label: String): String = "$label *"

/** The required billing fields that are blank. */
internal fun missingBillingFields(
    country: String?,
    line1: String?,
    city: String?,
    postalCode: String?,
): Set<BillingField> = buildSet {
    if (country.isNullOrBlank()) add(BillingField.COUNTRY)
    if (line1.isNullOrBlank()) add(BillingField.LINE1)
    if (city.isNullOrBlank()) add(BillingField.CITY)
    if (postalCode.isNullOrBlank()) add(BillingField.POSTAL_CODE)
}

internal fun BillingAddress.missingFields(): Set<BillingField> =
    missingBillingFields(country, line1, city, postalCode)

/** A prefilled address collapses to a summary only when it's complete; otherwise the form starts open. */
internal fun billingStartsExpanded(prefill: BillingAddress?): Boolean =
    prefill == null || prefill.missingFields().isNotEmpty()

/** Fields missing from a supplied prefill. An absent or empty prefill is a fresh form, so nothing is flagged. */
internal fun prefillMissingFields(prefill: BillingAddress?): Set<BillingField> =
    if (prefill == null || prefill.isEmpty) emptySet() else prefill.missingFields()

/**
 * The fields that show a "Required" error: missing fields that were already missing from the prefill,
 * or that the buyer interacted with and left empty.
 */
internal fun billingFieldErrors(
    missing: Set<BillingField>,
    prefillMissing: Set<BillingField>,
    leftEmpty: Set<BillingField>,
): Set<BillingField> = missing.filterTo(mutableSetOf()) { it in prefillMissing || it in leftEmpty }

/**
 * The country menu has no "left" event, so the country counts as visited once the buyer moves on to
 * any later billing field (every billing text field follows it). Returns the updated visited set.
 */
internal fun onLaterBillingFieldFocused(leftEmpty: Set<BillingField>): Set<BillingField> =
    leftEmpty + BillingField.COUNTRY

/** The "complete your billing address" hint shows while the address is incomplete and a field is flagged. */
internal fun showBillingIncompleteHint(missing: Set<BillingField>, errors: Set<BillingField>): Boolean =
    missing.isNotEmpty() && errors.isNotEmpty()
