package com.paypercut.checkout.paymentsheet

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

/** How much of the field's text colour an empty field's placeholder keeps. */
internal const val PLACEHOLDER_ALPHA = 0.45f

/** A placeholder colour: [textColor] dimmed to [PLACEHOLDER_ALPHA], so it reads as a hint, not input. */
internal fun placeholderColor(textColor: Color): Color = textColor.copy(alpha = textColor.alpha * PLACEHOLDER_ALPHA)

/** The placeholder colour for the sheet's input fields, derived from their text colour. */
@Composable
internal fun fieldPlaceholderColor(): Color = placeholderColor(MaterialTheme.colorScheme.onSurface)
