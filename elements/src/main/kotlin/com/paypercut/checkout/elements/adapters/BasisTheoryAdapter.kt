package com.paypercut.checkout.elements.adapters

import com.basistheory.elements.model.Token
import com.basistheory.elements.model.TokenIntent
import com.paypercut.checkout.core.models.TokenizedCard
import org.json.JSONArray
import org.json.JSONObject

/**
 * Maps a tokenization result to the SDK's [TokenizedCard] domain type.
 *
 * Token response layout:
 *   data           → masked card data (expiration_month, expiration_year)
 *   enrichments    → { card_details: { brand, last4, bin, funding, authentication_recommendation } }
 */
internal object BasisTheoryAdapter {

    /**
     * Maps a plain **token**. The response's card details win; when the response omits them (it can
     * return only the id and fingerprint), [entered] fills brand, BIN and last4 from the card number
     * element. Anything still unknown is left null.
     */
    fun toTokenizedCard(
        result: Token,
        cardholderName: String?,
        saveCard: Boolean,
        entered: EnteredCardDetails? = null,
    ): TokenizedCard {
        val data = asMap(result.data)
        val cardDetails = asMap(asMap(result.enrichments)["card_details"])

        // issuer / issuer_country may be a flat string or a nested object ({ name }, { country }).
        val issuer = str(cardDetails["issuer"]) ?: nested(cardDetails["issuer"], "name")
        val issuerCountry = str(cardDetails["issuer_country"])
            ?: nested(cardDetails["issuer"], "country")
        // last4 + expiry come from the masked token data (the enrichment block is often empty on a
        // plain token); derive last4 from the masked PAN, and parse expiry robustly (Int or String).
        val maskedLast4 = str(data["number"])?.filter(Char::isDigit)?.takeLast(4)?.takeIf { it.length == 4 }

        return TokenizedCard(
            tokenId = result.id,
            brand = str(cardDetails["brand"]) ?: entered?.brand,
            last4 = str(cardDetails["last4"]) ?: maskedLast4 ?: entered?.last4,
            expMonth = positiveInt(data["expiration_month"]) ?: positiveInt(cardDetails["expiration_month"]),
            expYear = positiveInt(data["expiration_year"]) ?: positiveInt(cardDetails["expiration_year"]),
            bin = str(cardDetails["bin"]) ?: entered?.bin,
            funding = str(cardDetails["funding"]),
            scaRequired = cardDetails["authentication_recommendation"] as? String == "3DS",
            cardholderName = cardholderName,
            saveCard = saveCard,
            fingerprint = str(result.fingerprint) ?: str(cardDetails["fingerprint"]),
            displayBrand = str(cardDetails["display_brand"]),
            network = str(cardDetails["network"]),
            issuer = issuer,
            issuerCountry = issuerCountry,
            segment = str(cardDetails["segment"]),
        )
    }

    /**
     * Maps a **token intent** (payment-mode deferred tokenization) to [TokenizedCard]. Unlike the
     * plain-token response, the intent carries the enriched card summary directly under `card`
     * (brand, last4, expiration, bin, funding, …) plus a top-level `fingerprint`.
     * Sets `tokenIntentId` so the confirm sends `token_intent_id` (not `token_id`).
     */
    fun toTokenizedCard(
        result: TokenIntent,
        cardholderName: String?,
        saveCard: Boolean,
        entered: EnteredCardDetails? = null,
    ): TokenizedCard {
        val card = asMap(result.card)
        val issuer = str(card["issuer"]) ?: nested(card["issuer"], "name")
        val issuerCountry = str(card["issuer_country"]) ?: nested(card["issuer"], "country")

        return TokenizedCard(
            tokenId = result.id,
            tokenIntentId = result.id,
            brand = str(card["brand"]) ?: entered?.brand,
            last4 = str(card["last4"]) ?: entered?.last4,
            expMonth = positiveInt(card["expiration_month"] ?: card["expirationMonth"]),
            expYear = positiveInt(card["expiration_year"] ?: card["expirationYear"]),
            bin = str(card["bin"]) ?: entered?.bin,
            funding = str(card["funding"]),
            scaRequired = card["authentication"] as? String == "sca_required",
            cardholderName = cardholderName,
            saveCard = saveCard,
            fingerprint = str(result.fingerprint),
            displayBrand = str(card["display_brand"]),
            network = str(card["network"]),
            issuer = issuer,
            issuerCountry = issuerCountry,
            segment = str(card["segment"]),
        )
    }

    private fun str(value: Any?): String? = (value as? String)?.takeIf { it.isNotBlank() }

    // A month or year of 0 (or below) means "not known", so it's treated as absent.
    private fun positiveInt(value: Any?): Int? = when (value) {
        is Number -> value.toInt()
        is String -> value.trim().toIntOrNull()
        else -> null
    }?.takeIf { it > 0 }

    private fun nested(value: Any?, key: String): String? = str(asMap(value)[key])

    /**
     * The element models expose `card` / `data` / `enrichments` as untyped `Any?`. Depending on the
     * underlying JSON layer that value may arrive as a [Map], an [org.json.JSONObject], or a JSON
     * string — a plain `as? Map` cast silently drops the card enrichment (brand, last4, `authentication`)
     * whenever it isn't literally a `kotlin.Map`. Normalize all shapes to a string-keyed map, recursing
     * into nested objects so `issuer` etc. resolve too.
     */
    private fun asMap(value: Any?): Map<String, Any?> = when (value) {
        null -> emptyMap()
        // The tokenization client wraps optional response fields (e.g. `data`) in java.util.Optional.
        is java.util.Optional<*> -> asMap(value.orElse(null))
        is Map<*, *> -> value.entries.associate { (k, v) -> k.toString() to unwrap(v) }
        is JSONObject -> value.keys().asSequence().associateWith { unwrap(value.opt(it)) }
        is String -> runCatching { asMap(JSONObject(value)) }.getOrDefault(emptyMap())
        else -> runCatching { asMap(JSONObject(value.toString())) }.getOrDefault(emptyMap())
    }

    private fun unwrap(value: Any?): Any? = when (value) {
        JSONObject.NULL, null -> null
        is java.util.Optional<*> -> unwrap(value.orElse(null))
        is JSONObject -> asMap(value)
        is JSONArray -> (0 until value.length()).map { unwrap(value.opt(it)) }
        else -> value
    }
}

/**
 * Card details known on-device from the card number field, used when the tokenization response
 * leaves them out. Blank values are dropped and [last4] must be exactly four digits.
 */
internal class EnteredCardDetails(brand: String?, bin: String?, last4: String?) {
    val brand: String? = brand?.trim()?.takeIf { it.isNotEmpty() }
    val bin: String? = bin?.trim()?.takeIf { it.isNotEmpty() }
    val last4: String? = last4?.trim()?.takeIf { it.length == 4 && it.all(Char::isDigit) }
}
