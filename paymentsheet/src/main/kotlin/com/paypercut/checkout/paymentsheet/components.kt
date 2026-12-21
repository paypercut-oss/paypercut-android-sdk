package com.paypercut.checkout.paymentsheet

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import java.util.Locale
import androidx.annotation.DrawableRes
import androidx.compose.foundation.Image
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.basistheory.elements.view.TextElement
import com.paypercut.checkout.core.models.BillingAddress
import com.paypercut.checkout.core.models.CheckoutSession
import com.paypercut.checkout.core.models.SavedPaymentMethod
import com.paypercut.checkout.core.models.TokenizedCard
import com.paypercut.checkout.elements.PaypercutElements

// Shared field metrics so the card fields, email, and cardholder inputs render identically —
// a consistent 48dp height, the theme corner radius (Appearance.borderRadius), and a 1px outline.
private val FieldHeight = 48.dp

@Composable
private fun fieldBorderColor(isError: Boolean = false): Color =
    if (isError) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.outline

/** A bordered box used to wrap the card element views. */
@Composable
private fun BorderedFieldBox(
    modifier: Modifier = Modifier,
    isError: Boolean = false,
    content: @Composable () -> Unit,
) {
    Box(
        modifier = modifier
            .height(FieldHeight)
            .border(1.dp, fieldBorderColor(isError), MaterialTheme.shapes.small)
            .padding(horizontal = 12.dp),
        contentAlignment = Alignment.CenterStart,
    ) { content() }
}

/**
 * A single-line text input: a bordered rounded rect at [FieldHeight] with an in-field placeholder
 * (no floating label). Used for email + cardholder name.
 */
@Composable
internal fun BorderedTextField(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    modifier: Modifier = Modifier,
    keyboardType: KeyboardType = KeyboardType.Text,
    capitalization: KeyboardCapitalization = KeyboardCapitalization.None,
    isError: Boolean = false,
    onFocusGained: () -> Unit = {},
    onFocusLost: () -> Unit = {},
) {
    var focused by remember { mutableStateOf(false) }
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(FieldHeight)
            .border(1.dp, fieldBorderColor(isError), MaterialTheme.shapes.small)
            .padding(horizontal = 12.dp),
        contentAlignment = Alignment.CenterStart,
    ) {
        BasicTextField(
            value = value,
            onValueChange = onValueChange,
            singleLine = true,
            textStyle = MaterialTheme.typography.bodyLarge.copy(color = MaterialTheme.colorScheme.onSurface),
            cursorBrush = SolidColor(MaterialTheme.colorScheme.secondary),
            keyboardOptions = KeyboardOptions(keyboardType = keyboardType, capitalization = capitalization),
            modifier = Modifier
                .fillMaxWidth()
                .onFocusChanged { state ->
                    if (!focused && state.isFocused) onFocusGained()
                    if (focused && !state.isFocused) onFocusLost()
                    focused = state.isFocused
                },
            decorationBox = { inner ->
                if (value.isEmpty()) {
                    Text(
                        text = placeholder,
                        style = MaterialTheme.typography.bodyLarge,
                        color = fieldPlaceholderColor(),
                    )
                }
                inner()
            },
        )
    }
}

@Composable
internal fun EmailField(value: String, onValueChange: (String) -> Unit, isError: Boolean = false) {
    BorderedTextField(
        value = value,
        onValueChange = onValueChange,
        placeholder = stringResource(R.string.ppc_email_label),
        keyboardType = KeyboardType.Email,
        isError = isError,
    )
}

@Composable
internal fun CardholderNameField(value: String, onValueChange: (String) -> Unit) {
    BorderedTextField(
        value = value,
        onValueChange = onValueChange,
        placeholder = stringResource(R.string.ppc_cardholder_name_label),
        capitalization = KeyboardCapitalization.Words,
    )
}

/**
 * The buyer-facing "save card for future payments" checkbox shown inside the card form. The whole row
 * is tappable; the box tints with the brand colour (primary) when checked.
 */
@Composable
internal fun SaveCardCheckbox(
    label: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    enabled: Boolean = true,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(enabled = enabled) { onCheckedChange(!checked) },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // Corner radius follows the theme (Appearance.borderRadius via MaterialTheme.shapes.small),
        // same as the inputs and the Pay button, so a merchant's borderRadius customization applies
        // consistently across every component.
        val checkColor = MaterialTheme.colorScheme.onPrimary
        Box(
            modifier = Modifier
                .size(20.dp)
                .then(
                    if (checked) Modifier.background(MaterialTheme.colorScheme.primary, MaterialTheme.shapes.small)
                    else Modifier.border(1.5.dp, MaterialTheme.colorScheme.outline, MaterialTheme.shapes.small)
                ),
            contentAlignment = Alignment.Center,
        ) {
            if (checked) {
                Canvas(Modifier.size(12.dp)) {
                    val w = size.width
                    val h = size.height
                    val stroke = w * 0.14f
                    drawLine(checkColor, Offset(w * 0.15f, h * 0.55f), Offset(w * 0.42f, h * 0.78f), strokeWidth = stroke, cap = StrokeCap.Round)
                    drawLine(checkColor, Offset(w * 0.42f, h * 0.78f), Offset(w * 0.85f, h * 0.28f), strokeWidth = stroke, cap = StrokeCap.Round)
                }
            }
        }
        Spacer(Modifier.width(12.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurface,
        )
    }
}

/**
 * The billing-address form shown in the card flow when billing collection is enabled. Fields:
 * country, line 1, line 2 (optional), postal code, city. Collapsible via a chevron — a pre-filled
 * address renders as a one-line summary until the buyer expands it to edit.
 */
@Composable
internal fun BillingForm(
    country: String,
    onCountryChange: (String) -> Unit,
    line1: String,
    onLine1Change: (String) -> Unit,
    line2: String,
    onLine2Change: (String) -> Unit,
    city: String,
    onCityChange: (String) -> Unit,
    postalCode: String,
    onPostalCodeChange: (String) -> Unit,
    expanded: Boolean,
    onExpandedChange: (Boolean) -> Unit,
    errors: Set<BillingField>,
    showIncompleteHint: Boolean,
    onFieldLeft: (BillingField) -> Unit,
    onLaterFieldFocused: () -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { onExpandedChange(!expanded) },
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = stringResource(R.string.ppc_billing_header),
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Chevron(pointingUp = expanded, tint = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            if (showIncompleteHint) FieldErrorText(stringResource(R.string.ppc_billing_incomplete))
        }
        if (expanded) {
            RequiredField(BillingField.COUNTRY in errors) {
                CountryDropdown(
                    country = country,
                    onCountryChange = onCountryChange,
                    isError = BillingField.COUNTRY in errors,
                )
            }
            RequiredField(BillingField.LINE1 in errors) {
                BorderedTextField(
                    value = line1,
                    onValueChange = onLine1Change,
                    placeholder = requiredPlaceholder(stringResource(R.string.ppc_billing_line1)),
                    capitalization = KeyboardCapitalization.Words,
                    isError = BillingField.LINE1 in errors,
                    onFocusGained = onLaterFieldFocused,
                    onFocusLost = { onFieldLeft(BillingField.LINE1) },
                )
            }
            BorderedTextField(
                value = line2,
                onValueChange = onLine2Change,
                placeholder = stringResource(R.string.ppc_billing_line2),
                capitalization = KeyboardCapitalization.Words,
                onFocusGained = onLaterFieldFocused,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                RequiredField(BillingField.POSTAL_CODE in errors, Modifier.weight(1f)) {
                    BorderedTextField(
                        value = postalCode,
                        onValueChange = onPostalCodeChange,
                        placeholder = requiredPlaceholder(stringResource(R.string.ppc_billing_postal_code)),
                        isError = BillingField.POSTAL_CODE in errors,
                        onFocusGained = onLaterFieldFocused,
                        onFocusLost = { onFieldLeft(BillingField.POSTAL_CODE) },
                    )
                }
                RequiredField(BillingField.CITY in errors, Modifier.weight(1f)) {
                    BorderedTextField(
                        value = city,
                        onValueChange = onCityChange,
                        placeholder = requiredPlaceholder(stringResource(R.string.ppc_billing_city)),
                        capitalization = KeyboardCapitalization.Words,
                        isError = BillingField.CITY in errors,
                        onFocusGained = onLaterFieldFocused,
                        onFocusLost = { onFieldLeft(BillingField.CITY) },
                    )
                }
            }
        } else {
            Text(
                text = billingSummary(line1, line2, postalCode, city, country),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/** A field with a "Required" line beneath it while [showError]. */
@Composable
private fun RequiredField(showError: Boolean, modifier: Modifier = Modifier, field: @Composable () -> Unit) {
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        field()
        if (showError) FieldErrorText(stringResource(R.string.ppc_billing_field_required))
    }
}

@Composable
private fun FieldErrorText(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.error,
        modifier = Modifier.fillMaxWidth(),
    )
}

/** A bordered country picker anchoring a scrollable dropdown of ISO region names, sorted by name. */
@Composable
private fun CountryDropdown(
    country: String,
    onCountryChange: (String) -> Unit,
    isError: Boolean,
) {
    var open by remember { mutableStateOf(false) }
    val locale = LocalContext.current.resources.configuration.locales.get(0) ?: Locale.getDefault()
    val countries = remember(locale) {
        Locale.getISOCountries()
            .map { code -> code to Locale("", code).getDisplayCountry(locale) }
            .filter { it.second.isNotBlank() }
            .sortedBy { it.second }
    }
    val label = country.takeIf { it.isNotBlank() }
        ?.let { Locale("", it).getDisplayCountry(locale).ifBlank { it } }

    Box {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(48.dp)
                .border(1.dp, fieldBorderColor(isError), MaterialTheme.shapes.small)
                .clickable { open = true }
                .padding(horizontal = 12.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = label ?: requiredPlaceholder(stringResource(R.string.ppc_billing_country)),
                style = MaterialTheme.typography.bodyLarge,
                color = if (label == null) fieldPlaceholderColor()
                        else MaterialTheme.colorScheme.onSurface,
            )
            Chevron(pointingUp = false, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        DropdownMenu(
            expanded = open,
            onDismissRequest = { open = false },
            modifier = Modifier.heightIn(max = 360.dp),
        ) {
            countries.forEach { (code, name) ->
                DropdownMenuItem(text = { Text(name) }, onClick = { onCountryChange(code); open = false })
            }
        }
    }
}

/** A one-line summary of the address for the collapsed state. */
private fun billingSummary(line1: String, line2: String, postalCode: String, city: String, country: String): String {
    val countryName = country.takeIf { it.isNotBlank() }
        ?.let { Locale("", it).getDisplayCountry(Locale.getDefault()).ifBlank { it } }
    return listOf(line1, line2, postalCode, city, countryName ?: country)
        .map { it.trim() }
        .filter { it.isNotEmpty() }
        .joinToString(", ")
}

// A small chevron (downward "v"), rotated 180° when [pointingUp]. Drawn directly to avoid pulling in
// the material-icons dependency for a single glyph.
@Composable
private fun Chevron(pointingUp: Boolean, tint: Color) {
    Canvas(
        modifier = Modifier
            .size(12.dp)
            .rotate(if (pointingUp) 180f else 0f),
    ) {
        val stroke = size.width * 0.12f
        drawLine(tint, Offset(size.width * 0.2f, size.height * 0.35f), Offset(size.width * 0.5f, size.height * 0.65f), stroke, StrokeCap.Round)
        drawLine(tint, Offset(size.width * 0.5f, size.height * 0.65f), Offset(size.width * 0.8f, size.height * 0.35f), stroke, StrokeCap.Round)
    }
}

/**
 * The buyer's single payment selection across saved cards, a new card, and BLIK. A sealed type so
 * only one option is ever active (one radio group).
 */
internal sealed interface PaymentChoice {
    data class Saved(val id: String) : PaymentChoice
    object NewCard : PaymentChoice
    object Blik : PaymentChoice
}

/**
 * A single selectable method row (used for the "Card" and "BLIK" options), with a leading icon.
 * [tintIcon] recolours a monochrome glyph (e.g. the card outline) to [onSurface] so it stays
 * visible in dark theme; leave it false for full-colour brand logos (e.g. BLIK).
 */
@Composable
internal fun MethodRadioRow(
    label: String,
    @DrawableRes iconRes: Int,
    selected: Boolean,
    enabled: Boolean,
    tintIcon: Boolean,
    onSelect: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(enabled = enabled) { onSelect() }
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RadioButton(selected = selected, onClick = onSelect, enabled = enabled, colors = RadioButtonDefaults.colors(selectedColor = MaterialTheme.colorScheme.secondary))
        val iconModifier = Modifier.height(18.dp).padding(start = 4.dp)
        if (tintIcon) {
            Icon(
                painter = painterResource(iconRes),
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurface,
                modifier = iconModifier,
            )
        } else {
            Image(
                painter = painterResource(iconRes),
                contentDescription = null,
                modifier = iconModifier,
            )
        }
        Text(
            text = label,
            modifier = Modifier.padding(start = 8.dp),
            style = MaterialTheme.typography.bodyMedium,
        )
    }
}

@Composable
internal fun BlikField(
    value: String,
    onValueChange: (String) -> Unit,
    enabled: Boolean,
    awaitingAuthorization: Boolean,
) {
    Column {
        OutlinedTextField(
            value = value,
            onValueChange = onValueChange,
            label = { Text(stringResource(R.string.ppc_blik_label)) },
            placeholder = { Text(stringResource(R.string.ppc_blik_placeholder), color = fieldPlaceholderColor()) },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            enabled = enabled && !awaitingAuthorization,
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )
        if (awaitingAuthorization) {
            Spacer(Modifier.height(8.dp))
            Text(
                text = stringResource(R.string.ppc_blik_awaiting),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/**
 * Renders the card fields as bordered inputs: card number on the first row, expiry + CVV
 * side-by-side on the second.
 *
 * Layout:
 * ┌──────────────────────────────────┐
 * │  Card number                     │
 * ├─────────────────┬────────────────┤
 * │  MM / YY        │  CVV           │
 * └─────────────────┴────────────────┘
 */
@Composable
internal fun CardFields(elements: PaypercutElements, onValidChange: (Boolean) -> Unit) {
    val textColor = MaterialTheme.colorScheme.onSurface.toArgb()
    val hintColor = fieldPlaceholderColor().toArgb()

    var cardNumberComplete by remember { mutableStateOf(false) }
    var expiryComplete by remember { mutableStateOf(false) }
    var cvcComplete by remember { mutableStateOf(false) }

    // Per-field validity for inline errors: a field is flagged only once it's been touched (blurred)
    // and holds non-empty, invalid content — so the border/message don't appear while still typing.
    var numberValid by remember { mutableStateOf(true) }
    var expiryValid by remember { mutableStateOf(true) }
    var cvcValid by remember { mutableStateOf(true) }
    var numberEmpty by remember { mutableStateOf(true) }
    var expiryEmpty by remember { mutableStateOf(true) }
    var cvcEmpty by remember { mutableStateOf(true) }
    var numberTouched by remember { mutableStateOf(false) }
    var expiryTouched by remember { mutableStateOf(false) }
    var cvcTouched by remember { mutableStateOf(false) }

    val numberError = numberTouched && !numberEmpty && !numberValid
    val expiryError = expiryTouched && !expiryEmpty && !expiryValid
    val cvcError = cvcTouched && !cvcEmpty && !cvcValid

    // Attach the element change listeners once per elements instance. There is no
    // remove-listener API, so listeners accumulate only if the session key changes
    // (which triggers a new PaypercutElements instance via remember(key)).
    DisposableEffect(elements) {
        elements.cardNumber.addChangeEventListener { e ->
            cardNumberComplete = e.isComplete; numberValid = e.isValid; numberEmpty = e.isEmpty
            onValidChange(cardNumberComplete && expiryComplete && cvcComplete)
        }
        elements.expiry.addChangeEventListener { e ->
            expiryComplete = e.isComplete; expiryValid = e.isValid; expiryEmpty = e.isEmpty
            onValidChange(cardNumberComplete && expiryComplete && cvcComplete)
        }
        elements.cvc.addChangeEventListener { e ->
            cvcComplete = e.isComplete; cvcValid = e.isValid; cvcEmpty = e.isEmpty
            onValidChange(cardNumberComplete && expiryComplete && cvcComplete)
        }
        onDispose { }
    }

    // Section label row — "Card details" with card brand icons on the right.
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = stringResource(R.string.ppc_card_details_label),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurface,
        )
        Row(verticalAlignment = Alignment.CenterVertically) {
            // The Visa wordmark swaps to a light variant on a dark surface so it stays legible.
            val darkSurface = MaterialTheme.colorScheme.surface.luminance() < 0.5f
            Image(
                painter = painterResource(
                    if (darkSurface) R.drawable.ppc_ic_visa_light else R.drawable.ppc_ic_visa_logo
                ),
                contentDescription = "Visa",
                modifier = Modifier.height(10.dp),
            )
            Spacer(Modifier.width(6.dp))
            Image(
                painter = painterResource(R.drawable.ppc_ic_mastercard_logo),
                contentDescription = "Mastercard",
                modifier = Modifier.height(16.dp),
            )
        }
    }
    Spacer(Modifier.height(4.dp))

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        BorderedFieldBox(Modifier.fillMaxWidth(), isError = numberError) {
            BtElementField(elements.cardNumber, textColor, hintColor) { focused ->
                if (!focused) numberTouched = true
            }
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            BorderedFieldBox(Modifier.weight(1f), isError = expiryError) {
                BtElementField(elements.expiry, textColor, hintColor) { focused ->
                    if (!focused) expiryTouched = true
                }
            }
            BorderedFieldBox(Modifier.weight(1f), isError = cvcError) {
                BtElementField(elements.cvc, textColor, hintColor) { focused ->
                    if (!focused) cvcTouched = true
                }
            }
        }
    }

    // Inline validation messages, stacked below the fields so they wrap and never overlap a field.
    val errorMessages = buildList {
        if (numberError) add(stringResource(R.string.ppc_card_number_invalid))
        if (expiryError) add(stringResource(R.string.ppc_card_expiry_invalid))
        if (cvcError) add(stringResource(R.string.ppc_card_cvc_invalid))
    }
    if (errorMessages.isNotEmpty()) {
        Spacer(Modifier.height(6.dp))
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            errorMessages.forEach { msg ->
                Text(
                    text = msg,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
    }
}

// The native card-input view rendered inside a BorderedFieldBox, which supplies the outline + height.
// The inner edit view's own background is nulled and its padding/height zeroed so the Compose
// border is the only visual outline and the text centres within the 48dp box.
@Composable
private fun BtElementField(
    view: TextElement,
    textColor: Int,
    hintColor: Int,
    onFocusChange: ((Boolean) -> Unit)? = null,
) {
    AndroidView(
        factory = { view },
        update = { v ->
            v.textColor = textColor
            v.hintTextColor = hintColor
            v.isFocusableInTouchMode = true
            v.isClickable = true
            v.setPadding(0, 0, 0, 0)
            findInnerEditText(v)?.let { inner ->
                inner.background = null
                inner.minHeight = 0
                inner.minimumHeight = 0
                inner.setPadding(0, 0, 0, 0)
                inner.includeFontPadding = false
                inner.gravity = android.view.Gravity.CENTER_VERTICAL
                inner.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, 16f)
                inner.isFocusableInTouchMode = true
                inner.isClickable = true
                inner.setTextColor(textColor)
                inner.setHintTextColor(hintColor)
                inner.setOnFocusChangeListener { _, hasFocus -> onFocusChange?.invoke(hasFocus) }
                inner.setOnClickListener {
                    inner.requestFocus()
                    val imm = inner.context.getSystemService(
                        android.content.Context.INPUT_METHOD_SERVICE
                    ) as android.view.inputmethod.InputMethodManager
                    imm.showSoftInput(inner, android.view.inputmethod.InputMethodManager.SHOW_IMPLICIT)
                }
            }
        },
        modifier = Modifier.fillMaxWidth(),
    )
}

private fun findInnerEditText(v: android.view.View): android.widget.EditText? = when (v) {
    is android.widget.EditText -> v
    is android.view.ViewGroup ->
        (0 until v.childCount).firstNotNullOfOrNull { findInnerEditText(v.getChildAt(it)) }
    else -> null
}

// Maps a card brand to its wordmark drawable, or null for brands without a bundled logo
// (the row then falls back to showing the brand name text).
@DrawableRes
private fun brandLogoRes(brand: String, darkSurface: Boolean): Int? = when (brand.lowercase()) {
    // The Visa wordmark swaps to a light variant on a dark surface so it stays legible.
    "visa" -> if (darkSurface) R.drawable.ppc_ic_visa_light else R.drawable.ppc_ic_visa_logo
    "mastercard" -> R.drawable.ppc_ic_mastercard_logo
    else -> null
}

// Inline error banner rendered inside the sheet, above the form. Uses Material3's error-container
// role so it adapts to light/dark. No dismiss control — it clears on the next Pay attempt.
@Composable
internal fun ErrorBanner(message: String) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.errorContainer, MaterialTheme.shapes.small)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = message,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onErrorContainer,
        )
    }
}

@Composable
internal fun OrSeparator() {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
        HorizontalDivider(Modifier.weight(1f))
        Text(stringResource(R.string.ppc_or_separator), modifier = Modifier.padding(horizontal = 8.dp), style = MaterialTheme.typography.labelSmall)
        HorizontalDivider(Modifier.weight(1f))
    }
}

@Composable
internal fun CheckoutFooter() {
    val uriHandler = LocalUriHandler.current

    // Two centered lines: the "powered by" attribution and the Privacy Policy link.
    // A plain Column is used instead of FlowRow because FlowRow is @ExperimentalLayoutApi
    // and not binary-stable across the host app's Compose version (see NoSuchMethodError
    // when the consumer bundles a different compose-foundation than the SDK compiled against).
    //
    // The labels trim their line box to the glyph height so the arrangement below is the real gap.
    val footerLabel = MaterialTheme.typography.labelSmall.copy(
        platformStyle = PlatformTextStyle(includeFontPadding = false),
        lineHeightStyle = LineHeightStyle(
            alignment = LineHeightStyle.Alignment.Center,
            trim = LineHeightStyle.Trim.Both,
        ),
    )
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 12.dp, bottom = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
                painter = painterResource(R.drawable.ppc_ic_lock),
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.height(11.dp),
            )
            Spacer(Modifier.width(4.dp))
            Text(
                text = stringResource(R.string.ppc_footer_powered_by),
                style = footerLabel,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.width(6.dp))
            // The Paypercut wordmark, in the variant that reads against the current surface colour.
            val darkSurface = MaterialTheme.colorScheme.surface.luminance() < 0.5f
            Image(
                painter = painterResource(
                    if (darkSurface) R.drawable.ppc_logo_footer_dark else R.drawable.ppc_logo_footer
                ),
                contentDescription = stringResource(R.string.ppc_footer_brand),
                modifier = Modifier.height(12.dp).aspectRatio(160f / 21f),
            )
        }
        // A plain clickable link (not a TextButton), which would enforce Material's 48dp minimum
        // interactive height and blow the gap open.
        Text(
            text = stringResource(R.string.ppc_footer_privacy_policy),
            style = footerLabel,
            // Dark theme: brand colour (matches the Pay button); light theme: primary text so it stays
            // readable on the light background.
            color = if (MaterialTheme.colorScheme.surface.luminance() < 0.5f) {
                MaterialTheme.colorScheme.primary
            } else {
                MaterialTheme.colorScheme.onSurface
            },
            modifier = Modifier.clickable {
                uriHandler.openUri("https://paypercut.com/privacy-policy")
            },
        )
    }
}

/** One saved-card row in the unified method list — a radio, brand/last4 + expiry, optional remove. */
@Composable
internal fun SavedPaymentMethodRow(
    method: SavedPaymentMethod,
    selected: Boolean,
    canRemove: Boolean,
    enabled: Boolean,
    onSelect: () -> Unit,
    onRemove: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(enabled = enabled) { onSelect() }
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RadioButton(selected = selected, onClick = onSelect, enabled = enabled, colors = RadioButtonDefaults.colors(selectedColor = MaterialTheme.colorScheme.secondary))
        val darkSurface = MaterialTheme.colorScheme.surface.luminance() < 0.5f
        val brandLogo = brandLogoRes(method.card.brand, darkSurface)
        if (brandLogo != null) {
            // The Visa wordmark reads larger than the Mastercard symbol at the same height, so it
            // gets a shorter height — and a slight downward nudge to optically centre on the row text.
            val isVisa = method.card.brand.lowercase() == "visa"
            Image(
                painter = painterResource(brandLogo),
                contentDescription = method.card.brand,
                modifier = Modifier
                    .height(if (isVisa) 10.dp else 16.dp)
                    .offset(y = if (isVisa) 1.dp else 0.dp)
                    .padding(start = 4.dp),
            )
        }
        Row(
            modifier = Modifier
                .weight(1f)
                .padding(start = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                // With a brand logo the wordmark is redundant; fall back to the name otherwise.
                text = if (brandLogo != null) "•••• ${method.card.last4}"
                else "${method.card.brand.replaceFirstChar { it.titlecase() }} •••• ${method.card.last4}",
                style = MaterialTheme.typography.bodyMedium,
            )
            Spacer(Modifier.width(8.dp))
            Text(
                text = stringResource(
                    R.string.ppc_card_expires,
                    method.card.expMonth.toString().padStart(2, '0'),
                    method.card.expYear.toString(),
                ),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        if (canRemove) {
            TextButton(onClick = onRemove, enabled = enabled) {
                Text(stringResource(R.string.ppc_remove))
            }
        }
    }
}

/**
 * Google Pay button backed by the Android Google Pay API.
 *
 * Flow:
 *   1. PaymentsClient.isReadyToPay() → hide button if Google Pay unavailable
 *   2. On click: PaymentsClient.loadPaymentData() → native Google Pay sheet
 *   3. Extract tokenizationData.token from PaymentData JSON
 *   4. GooglePayTokenizer.tokenize() → token
 *   5. onToken(tokenizedCard) → the sheet creates the payment method
 *
 * Requirements:
 *   - a gateway merchant id (session.btTenantId) must be available in live mode
 *   - Play Services must be available on the device
 */
@Composable
internal fun GooglePayButton(
    session: CheckoutSession,
    walletConfig: com.paypercut.checkout.elements.WalletConfig?,
    // Request the buyer's billing address from Google Pay, per the session's billing rule.
    billingAddressRequired: Boolean,
    onToken: (TokenizedCard, walletEmail: String?, walletBilling: BillingAddress?) -> Unit,
    // Called when the returned Google Pay token fails to tokenize into the vault (not on buyer cancel).
    onTokenizeError: (Throwable) -> Unit = {},
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    val merchantName = session.accountSettings?.displayName ?: "Paypercut"

    var isAvailable by remember { mutableStateOf(false) }
    var isBusy by remember { mutableStateOf(false) }
    var errorMessage by remember { mutableStateOf<String?>(null) }

    // Wallet tokenization credentials from the wallet config — not the publishable key. Loaded once
    // by the ViewModel on session load.
    val btTenantId = walletConfig?.btTenantId ?: session.btTenantId
    val googlePayMerchantRef = walletConfig?.googlePayMerchantRef
        ?: session.domain?.wallets?.googlePay?.merchantRef
        ?: "BCR2DN5T735375Y7"  // Google's public test merchant ID (sandbox fallback)

    val walletOptions = remember(session.livemode) {
        com.google.android.gms.wallet.Wallet.WalletOptions.Builder()
            .setEnvironment(
                if (session.livemode) com.google.android.gms.wallet.WalletConstants.ENVIRONMENT_PRODUCTION
                else com.google.android.gms.wallet.WalletConstants.ENVIRONMENT_TEST
            )
            .build()
    }

    val paymentsClient = remember(walletOptions) {
        com.google.android.gms.wallet.Wallet.getPaymentsClient(context, walletOptions)
    }

    // Activity result launcher — used when Google Pay needs an Activity to resolve.
    val paymentDataLauncher = androidx.activity.compose.rememberLauncherForActivityResult(
        contract = androidx.activity.result.contract.ActivityResultContracts.StartIntentSenderForResult(),
    ) { result ->
        if (result.resultCode == android.app.Activity.RESULT_OK && result.data != null) {
            val paymentData = com.google.android.gms.wallet.PaymentData.getFromIntent(result.data!!)
            if (paymentData != null) {
                val walletEmail = extractEmail(paymentData)
                val walletBilling = extractBillingAddress(paymentData)
                scope.launch {
                    runCatching {
                        val btKey = walletConfig?.btPublicKey?.takeIf { it.isNotBlank() }
                            ?: error("Wallet configuration unavailable: the payment session is not loaded")
                        val encryptedToken = extractEncryptedToken(paymentData)
                        com.paypercut.checkout.elements.GooglePayTokenizer.tokenize(
                            encryptedPaymentToken = encryptedToken,
                            publishableKey = btKey,
                            livemode = session.livemode,
                        )
                    }.onSuccess { token ->
                        isBusy = false; onToken(token, walletEmail, walletBilling)
                    }.onFailure { e ->
                        isBusy = false; errorMessage = e.message; onTokenizeError(e)
                    }
                }
            } else {
                isBusy = false
            }
        } else {
            isBusy = false
        }
    }

    // Check availability on mount.
    LaunchedEffect(paymentsClient) {
        if (btTenantId == null && session.livemode) {
            return@LaunchedEffect  // live mode requires a gateway merchant id
        }
        runCatching {
            val isReadyRequest = com.google.android.gms.wallet.IsReadyToPayRequest.fromJson(
                buildIsReadyToPayJson()
            )
            paymentsClient.isReadyToPay(isReadyRequest).await()
        }.onSuccess { ready -> isAvailable = ready }
         .onFailure { isAvailable = false }
    }

    if (!isAvailable) return

    val amountStr = "%.${session.currency.scale}f".format(
        session.amountTotal / Math.pow(10.0, session.currency.scale.toDouble())
    )
    val paymentDataRequestJson = buildPaymentDataRequestJson(
        billingAddressRequired = billingAddressRequired,
        btTenantId = btTenantId ?: "sandbox-tenant",
        googleMerchantId = googlePayMerchantRef,
        merchantName = merchantName,
        amountStr = amountStr,
        currencyIso = session.currency.iso.uppercase(),
        countryCode = session.accountSettings?.country,
    )

    val onGooglePayClick: () -> Unit = {
        if (!isBusy) {
            isBusy = true
            errorMessage = null
            scope.launch {
                val paymentDataRequest = com.google.android.gms.wallet.PaymentDataRequest.fromJson(
                    paymentDataRequestJson
                )
                val task = paymentsClient.loadPaymentData(paymentDataRequest)
                runCatching {
                    task.await()
                }.onSuccess { paymentData ->
                    val walletEmail = extractEmail(paymentData)
                    val walletBilling = extractBillingAddress(paymentData)
                    runCatching {
                        val btKey = walletConfig?.btPublicKey?.takeIf { it.isNotBlank() }
                            ?: error("Wallet configuration unavailable: the payment session is not loaded")
                        val encryptedToken = extractEncryptedToken(paymentData)
                        com.paypercut.checkout.elements.GooglePayTokenizer.tokenize(
                            encryptedPaymentToken = encryptedToken,
                            publishableKey = btKey,
                            livemode = session.livemode,
                        )
                    }.onSuccess { token ->
                        isBusy = false; onToken(token, walletEmail, walletBilling)
                    }.onFailure { e ->
                        isBusy = false; errorMessage = e.message; onTokenizeError(e)
                    }
                }.onFailure { e ->
                    // ResolvableApiException means the sheet needs an Activity to present.
                    val resolvable = e as? com.google.android.gms.common.api.ResolvableApiException
                    if (resolvable != null) {
                        val intentSender = androidx.activity.result.IntentSenderRequest
                            .Builder(resolvable.resolution).build()
                        paymentDataLauncher.launch(intentSender)
                    } else {
                        isBusy = false
                        if (e.message?.contains("cancel", ignoreCase = true) == true ||
                            e.message?.contains("CANCELED", ignoreCase = true) == true) {
                            errorMessage = null  // user canceled — silent
                        } else {
                            errorMessage = e.message
                        }
                    }
                }
            }
        }
    }

    Column {
        // Official Google Pay button — renders the branded (colourful) mark per Google's brand
        // guidelines. Theme = Light (white button) on dark surfaces, Dark (black) on light ones.
        val isDarkTheme = MaterialTheme.colorScheme.surface.luminance() < 0.5f
        val buttonType = when (session.submitType) {
            "book" -> com.google.pay.button.ButtonType.Book
            "donate" -> com.google.pay.button.ButtonType.Donate
            "subscribe" -> com.google.pay.button.ButtonType.Subscribe
            else -> com.google.pay.button.ButtonType.Pay
        }
        com.google.pay.button.PayButton(
            onClick = onGooglePayClick,
            allowedPaymentMethods = allowedPaymentMethodsJson(),
            theme = if (isDarkTheme) com.google.pay.button.ButtonTheme.Light
                    else com.google.pay.button.ButtonTheme.Dark,
            type = buttonType,
            radius = 8.dp,
            enabled = !isBusy,
            modifier = Modifier.fillMaxWidth().height(48.dp),
        )
        errorMessage?.let { msg ->
            Text(
                text = msg,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.error,
                modifier = Modifier.padding(top = 4.dp),
            )
        }
        // Separator below the wallet row — always rendered as part of this composable
        // so the parent (PaymentSheetContent) doesn't need to track availability.
        Spacer(Modifier.height(12.dp))
        OrSeparator()
        Spacer(Modifier.height(12.dp))
    }
}

// The buyer email Google Pay returns (top-level `email`) when emailRequired is set.
private fun extractEmail(paymentData: com.google.android.gms.wallet.PaymentData): String? =
    org.json.JSONObject(paymentData.toJson()).optString("email").takeIf { it.isNotBlank() }

// The billing address Google Pay returns at paymentMethodData.info.billingAddress when
// billingAddressRequired (FULL) is set. Maps Google's field names to our BillingAddress; returns
// null when absent so the create call simply omits billing_details.
private fun extractBillingAddress(paymentData: com.google.android.gms.wallet.PaymentData): BillingAddress? {
    val billing = org.json.JSONObject(paymentData.toJson())
        .optJSONObject("paymentMethodData")
        ?.optJSONObject("info")
        ?.optJSONObject("billingAddress")
        ?: return null
    fun field(key: String): String? = billing.optString(key).takeIf { it.isNotBlank() }
    val address = BillingAddress(
        line1 = field("address1"),
        line2 = listOfNotNull(field("address2"), field("address3")).joinToString(", ").ifBlank { null },
        city = field("locality"),
        state = field("administrativeArea"),
        postalCode = field("postalCode"),
        country = field("countryCode"),
    )
    return address.takeUnless { it.isEmpty }
}

// Extract the encrypted payment token from the PaymentData JSON.
// Google Pay returns it at paymentMethodData.tokenizationData.token.
private fun extractEncryptedToken(paymentData: com.google.android.gms.wallet.PaymentData): String {
    val json = org.json.JSONObject(paymentData.toJson())
    return json.getJSONObject("paymentMethodData")
        .getJSONObject("tokenizationData")
        .getString("token")
}

// IsReadyToPayRequest JSON — the allowedPaymentMethods config.
private fun buildIsReadyToPayJson(): String = org.json.JSONObject().run {
    put("apiVersion", 2)
    put("apiVersionMinor", 0)
    put("allowedPaymentMethods", org.json.JSONArray().put(
        org.json.JSONObject().apply {
            put("type", "CARD")
            put("parameters", org.json.JSONObject().apply {
                put("allowedAuthMethods", org.json.JSONArray().put("CRYPTOGRAM_3DS").put("PAN_ONLY"))
                put("allowedCardNetworks", org.json.JSONArray().put("MASTERCARD").put("VISA"))
            })
        }
    ))
    toString()
}

// The allowedPaymentMethods array as a standalone JSON string — required by the official
// Google Pay Compose PayButton to render the correct branded button.
private fun allowedPaymentMethodsJson(): String = org.json.JSONArray().put(
    org.json.JSONObject().apply {
        put("type", "CARD")
        put("parameters", org.json.JSONObject().apply {
            put("allowedAuthMethods", org.json.JSONArray().put("CRYPTOGRAM_3DS").put("PAN_ONLY"))
            put("allowedCardNetworks", org.json.JSONArray().put("MASTERCARD").put("VISA"))
        })
    }
).toString()

// Full PaymentDataRequest JSON for the Google Pay sheet.
private fun buildPaymentDataRequestJson(
    billingAddressRequired: Boolean,
    btTenantId: String,
    googleMerchantId: String,
    merchantName: String,
    amountStr: String,
    currencyIso: String,
    countryCode: String?,
): String = org.json.JSONObject().run {
    put("apiVersion", 2)
    put("apiVersionMinor", 0)
    put("allowedPaymentMethods", org.json.JSONArray().put(
        org.json.JSONObject().apply {
            put("type", "CARD")
            put("parameters", org.json.JSONObject().apply {
                put("allowedAuthMethods", org.json.JSONArray().put("CRYPTOGRAM_3DS").put("PAN_ONLY"))
                put("allowedCardNetworks", org.json.JSONArray().put("MASTERCARD").put("VISA"))
                // Collect the buyer's full billing address (for billing_details) only when the session
                // requires it — matching the card form's billing rule.
                if (billingAddressRequired) {
                    put("billingAddressRequired", true)
                    put("billingAddressParameters", org.json.JSONObject().apply {
                        put("format", "FULL")
                        put("phoneNumberRequired", false)
                    })
                }
            })
            put("tokenizationSpecification", org.json.JSONObject().apply {
                put("type", "PAYMENT_GATEWAY")
                put("parameters", org.json.JSONObject().apply {
                    put("gateway", "basistheory")
                    put("gatewayMerchantId", btTenantId)
                })
            })
        }
    ))
    put("merchantInfo", org.json.JSONObject().apply {
        put("merchantId", googleMerchantId)
        put("merchantName", merchantName)
    })
    put("transactionInfo", org.json.JSONObject().apply {
        put("totalPriceStatus", "FINAL")
        put("totalPriceLabel", "Total")
        put("totalPrice", amountStr)
        put("currencyCode", currencyIso)
        if (countryCode != null) put("countryCode", countryCode)
    })
    // A customer email is required on confirm; Google Pay returns the buyer's email
    // (in paymentData.email) when emailRequired is set, so we don't have to prompt for it.
    put("emailRequired", true)
    // NOTE: no `callbackIntents`. That is a callback-flow (onPaymentAuthorized) concept and
    // requires the app to register a PaymentDataCallbacks service; with the classic
    // loadPaymentData + ActivityResult flow used here, declaring it makes Google Pay try to bind
    // a PAYMENT_DATA_CALLBACKS service in the app, fail, and crash before returning a result.
    toString()
}
