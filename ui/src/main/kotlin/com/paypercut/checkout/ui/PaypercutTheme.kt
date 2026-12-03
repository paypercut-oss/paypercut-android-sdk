package com.paypercut.checkout.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.googlefonts.Font
import androidx.compose.ui.text.googlefonts.GoogleFont
import androidx.compose.ui.unit.dp
import com.paypercut.checkout.core.models.Appearance
import com.paypercut.checkout.core.models.AppearanceTheme

// Google Fonts downloadable-font provider — same GMS authority used by all Android apps.
// The certificate array (font_certs.xml) verifies the provider's identity so only the
// authentic Google Play Services package can supply fonts.
private val googleFontProvider = GoogleFont.Provider(
    providerAuthority = "com.google.android.gms.fonts",
    providerPackage   = "com.google.android.gms",
    certificates      = R.array.com_google_android_gms_fonts_certs,
)

/**
 * Wraps Material3 with Appearance-driven overrides so every Paypercut Composable
 * automatically inherits the merchant's branding.
 *
 * [AppearanceTheme.SYSTEM] follows the device dark-mode setting.
 * [AppearanceTheme.LIGHT] / [AppearanceTheme.DARK] override it explicitly.
 *
 * [Appearance.fontFamily] accepts any Google Fonts name (e.g. "Inter", "Lato",
 * "Roboto Mono"). The font is downloaded at runtime via Google Play Services —
 * no bundling required. Falls back to the system font if null or unavailable.
 */
@Composable
fun PaypercutTheme(
    appearance: Appearance,
    content: @Composable () -> Unit,
) {
    val useDarkTheme = when (appearance.theme) {
        AppearanceTheme.LIGHT  -> false
        AppearanceTheme.DARK   -> true
        AppearanceTheme.SYSTEM -> isSystemInDarkTheme()
    }

    val brand   = Color(appearance.brandColor)
    val onBrand = Color(appearance.brandColorContrast)
    // Accent (interactive elements) → the `secondary` colour role.
    val accent   = Color(appearance.accentColor)
    val onAccent = Color(appearance.accentColorContrast)

    // Paypercut design tokens mapped to Material3 colour roles.
    val onSurface        = appearance.onSurfaceColor?.let { Color(it) } ?: (if (useDarkTheme) Color(0xFFDDDDDDL) else Color(0xFF1C2024L))
    val onSurfaceVariant = if (useDarkTheme) Color(0xFFC8C8C8L) else Color(0xFF495F63L)
    val surface          = appearance.surfaceColor?.let { Color(it) } ?: (if (useDarkTheme) Color(0xFF3A3A3BL) else Color(0xFFFFFFFFFL))
    val outline          = appearance.outlineColor?.let { Color(it) } ?: (if (useDarkTheme) Color(0xFF686666L) else Color(0xFFE3E9EAL))

    val colorScheme = if (useDarkTheme) {
        darkColorScheme(
            primary          = brand,
            onPrimary        = onBrand,
            secondary        = accent,
            onSecondary      = onAccent,
            onSurface        = onSurface,
            onSurfaceVariant = onSurfaceVariant,
            surface          = surface,
            outline          = outline,
        )
    } else {
        lightColorScheme(
            primary          = brand,
            onPrimary        = onBrand,
            secondary        = accent,
            onSecondary      = onAccent,
            onSurface        = onSurface,
            onSurfaceVariant = onSurfaceVariant,
            surface          = surface,
            outline          = outline,
        )
    }

    val cornerRadius = appearance.borderRadius.dp
    val shapes = Shapes(
        extraSmall = RoundedCornerShape(cornerRadius),
        small      = RoundedCornerShape(cornerRadius),
        medium     = RoundedCornerShape(cornerRadius),
        large      = RoundedCornerShape(cornerRadius),
    )

    val typography = appearance.fontFamily
        ?.let { name -> buildTypographyFromGoogleFont(name) }
        ?: Typography()

    MaterialTheme(
        colorScheme = colorScheme,
        shapes      = shapes,
        typography  = typography,
        content     = content,
    )
}

private fun buildTypographyFromGoogleFont(name: String): Typography {
    val font = GoogleFont(name)
    val family = FontFamily(
        Font(googleFont = font, fontProvider = googleFontProvider, weight = FontWeight.Normal),
        Font(googleFont = font, fontProvider = googleFontProvider, weight = FontWeight.Medium),
        Font(googleFont = font, fontProvider = googleFontProvider, weight = FontWeight.SemiBold),
        Font(googleFont = font, fontProvider = googleFontProvider, weight = FontWeight.Bold),
    )
    val base = Typography()
    return Typography(
        displayLarge  = base.displayLarge.copy(fontFamily  = family),
        displayMedium = base.displayMedium.copy(fontFamily = family),
        displaySmall  = base.displaySmall.copy(fontFamily  = family),
        headlineLarge  = base.headlineLarge.copy(fontFamily  = family),
        headlineMedium = base.headlineMedium.copy(fontFamily = family),
        headlineSmall  = base.headlineSmall.copy(fontFamily  = family),
        titleLarge  = base.titleLarge.copy(fontFamily  = family),
        titleMedium = base.titleMedium.copy(fontFamily = family),
        titleSmall  = base.titleSmall.copy(fontFamily  = family),
        bodyLarge  = base.bodyLarge.copy(fontFamily  = family),
        bodyMedium = base.bodyMedium.copy(fontFamily = family),
        bodySmall  = base.bodySmall.copy(fontFamily  = family),
        labelLarge  = base.labelLarge.copy(fontFamily  = family),
        labelMedium = base.labelMedium.copy(fontFamily = family),
        labelSmall  = base.labelSmall.copy(fontFamily  = family),
    )
}
