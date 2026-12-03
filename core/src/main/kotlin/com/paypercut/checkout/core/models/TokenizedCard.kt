package com.paypercut.checkout.core.models

/**
 * The on-device result of tokenizing a card. This is the confirm payload — the PAN is never in
 * this object.
 */
data class TokenizedCard(
    val tokenId: String,                      // token id
    val tokenIntentId: String? = null,        // token intent id (when using token intents)
    // Card details are null when they aren't known; they're never filled with placeholders.
    val brand: String? = null,
    val last4: String? = null,
    val expMonth: Int? = null,
    val expYear: Int? = null,
    val bin: String? = null,
    val funding: String? = null,              // "credit" | "debit" | "prepaid"
    val scaRequired: Boolean = false,
    val saveCard: Boolean = false,
    val cardholderName: String? = null,
    // Card enrichment — all optional.
    val fingerprint: String? = null,
    val displayBrand: String? = null,         // co-badge / domestic network (e.g. "cartes_bancaires")
    val network: String? = null,
    val issuer: String? = null,               // issuing bank name
    val issuerCountry: String? = null,        // ISO country → confirm `card.country`
    val segment: String? = null,              // "consumer" | "commercial"
    // Wallet fields — only set for Google Pay / Apple Pay tokenization.
    val walletType: String? = null,           // "google_pay"
    val tokenAuthMethod: String? = null,      // "PAN_ONLY" | "CRYPTOGRAM_3DS"
    val tokenResourceType: String? = null,    // "google_pay" | "token_intent"
) {
    /** The token id 3-D Secure runs against — the token intent (payment mode) or the token (setup). */
    val threeDSTokenId: String get() = tokenIntentId ?: tokenId
}
