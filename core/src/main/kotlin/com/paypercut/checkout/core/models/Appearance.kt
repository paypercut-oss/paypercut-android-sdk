package com.paypercut.checkout.core.models

/**
 * Branding overrides a merchant can apply to the payment sheet.
 *
 * Uses plain primitives to keep core free of Compose or View-framework dependencies.
 * Consumers in :ui and :elements convert to framework types (Color, Dp, etc.) locally.
 */
data class Appearance(
    val theme: AppearanceTheme = AppearanceTheme.SYSTEM,
    val brandColor: Long = 0xFF33E39AL,           // ARGB — CTA / brand colour (#33e39a)
    val brandColorContrast: Long = 0xFF021A1BL,   // ARGB — content colour on the brand colour
    val accentColor: Long = 0xFF33E39AL,          // ARGB — interactive accent (radio/link/cursor)
    val accentColorContrast: Long = 0xFF021A1BL,  // ARGB — content colour on the accent colour
    val borderRadius: Float = 8f,                  // density-independent pixels
    val fontFamily: String? = null,                // system font when null
    /**
     * ARGB fill for the sheet's background. `null` ⇒ transparent: the sheet sits on the host
     * app's background (current behaviour). When set, the sheet paints this colour.
     */
    val surfaceColor: Long? = null,
    /** ARGB primary text colour in the sheet. `null` ⇒ current behaviour. */
    val onSurfaceColor: Long? = null,
    /** ARGB colour of card-field borders and dividers. `null` ⇒ current behaviour. */
    val outlineColor: Long? = null,
)

enum class AppearanceTheme {
    /** Follow the device system setting (default). */
    SYSTEM,
    /** Force light mode regardless of system setting. */
    LIGHT,
    /** Force dark mode regardless of system setting. */
    DARK,
}
