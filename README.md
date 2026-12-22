# Paypercut Checkout — Android SDK

A drop-in native Android payment sheet — **card, Google Pay, and saved cards** — that returns a **payment method** for you to charge.

The SDK is **checkout-less**: you supply the transaction context (publishable key + amount + currency) directly — no checkout session to create first. It collects payment details, tokenizes the card into Paypercut's PCI-compliant vault on-device, and hands you back a payment method id (`pm_…`). Your backend then confirms the payment with it. Card data **never passes through your app or your servers**.

## Installation

The SDK is published to GitHub Packages, which requires a GitHub token even for public packages. Add the SDK's repository and the repositories its card-field and 3-D Secure dependencies come from:

```kotlin
// settings.gradle.kts
dependencyResolutionManagement {
    repositories {
        google()
        mavenCentral()
        // Card fields
        maven("https://jitpack.io")
        // Paypercut Android SDK
        maven {
            url = uri("https://maven.pkg.github.com/paypercut-oss/paypercut-android-sdk")
            credentials {
                username = providers.gradleProperty("gpr.user").orNull ?: System.getenv("GITHUB_ACTOR")
                password = providers.gradleProperty("gpr.key").orNull ?: System.getenv("GITHUB_TOKEN")
            }
        }
        // 3-D Secure
        maven {
            url = uri("https://maven.pkg.github.com/basis-theory/android-threeds")
            credentials {
                username = providers.gradleProperty("gpr.user").orNull ?: System.getenv("GITHUB_ACTOR")
                password = providers.gradleProperty("gpr.key").orNull ?: System.getenv("GITHUB_TOKEN")
            }
        }
        maven("https://maven.ravelin.com/public/repositories/threeds2service/")
    }
}
```

```kotlin
// app/build.gradle.kts
dependencies {
    implementation("com.paypercut:checkout-android:2.0.4")
}
```

Put your GitHub username and a token with the `read:packages` scope in your user-level `~/.gradle/gradle.properties`, outside version control (or set `GITHUB_ACTOR` / `GITHUB_TOKEN` in CI):

```
gpr.user=your-github-username
gpr.key=ghp_xxxxxxxxxxxxxxxxxxxx
```

### Create the GitHub token

1. In GitHub, open **Settings → Developer settings → Personal access tokens → Tokens (classic)** and generate a token with only the `read:packages` scope. Any GitHub account works; it doesn't need access to this repository.
2. Use a **classic** token. [GitHub Packages accepts only personal access tokens (classic)](https://docs.github.com/en/packages/working-with-a-github-packages-registry/working-with-the-apache-maven-registry#authenticating-to-github-packages) for Maven; fine-grained tokens are not accepted.
3. The same token authenticates both GitHub Packages repositories above.
4. When the token expires, dependency resolution fails until you generate a new one.

### CI

Store the token as a CI secret and expose it as `GITHUB_ACTOR` / `GITHUB_TOKEN`, which the repository configuration above falls back to. In GitHub Actions:

```yaml
- name: Build
  run: ./gradlew assembleRelease
  env:
    GITHUB_ACTOR: your-github-username
    GITHUB_TOKEN: ${{ secrets.PAYPERCUT_PACKAGES_TOKEN }}
```

Use your own token secret: a workflow's built-in `GITHUB_TOKEN` can read only packages its repository has been granted access to.

**Requirements:** `minSdkVersion 28`, Jetpack Compose.

---

## Quick start

The integration is two steps:

1. **Show the payment sheet** with your publishable key and the amount / currency.
2. **On success, confirm the payment on your backend** using the returned payment method id.

```kotlin
import com.paypercut.checkout.Paypercut
import com.paypercut.checkout.PaymentSheet
import com.paypercut.checkout.core.models.PaymentMethodResult

class CheckoutActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val paypercut = Paypercut(
            publishableKey = "pk_test_…",  // your Paypercut publishable key
            amount         = 2500,         // total in minor units (2500 = €25.00)
            currency       = "EUR",
        )

        setContent {
            paypercut.PaymentSheet { result ->
                when (result) {
                    is PaymentMethodResult.Created ->
                        confirmOnYourBackend(result.paymentMethod.paymentMethodId)
                    is PaymentMethodResult.Blik      -> confirmBlikOnYourBackend(result.code)
                    is PaymentMethodResult.Cancelled -> finish()
                    is PaymentMethodResult.Failed    -> showError(result.message)
                }
            }
        }
    }
}
```

The sheet renders the enabled methods, collects the details, and returns a payment method. **Charging it is a call from your backend** — confirm the `pm_…` with your secret key:

```bash
# Your backend — create and confirm a Payment Intent with the pm_… from the app
curl https://api.paypercut.io/v1/payment_intents \
  -H "Authorization: Bearer sk_test_…" \
  -H "Content-Type: application/json" \
  -d '{
    "amount": 2500,
    "currency": "EUR",
    "payment_method": "pm_…",
    "confirm": true
  }'
```

Then act on the Payment Intent's `status`:

- `succeeded` (or `requires_capture`) — show success.
- `requires_action` with a `use_sdk` next action — run [Re-running 3-D Secure](#re-running-3-d-secure), then re-confirm.
- `requires_payment_method` — the card was declined; show `last_payment_error.message` (see [Handling the confirm result](#handling-the-confirm-result)).

Keep the secret key on your backend only — never ship it in the app. Test the whole loop with the [test cards](https://docs.paypercut.io/docs/testing/test-cards).

---

## Choose your flow

Pick the row that matches what your app needs; every flow uses the same sheet and the same backend confirm.

| Your app needs to… | SDK `mode` | SDK `customer` | Your backend's Payment Intent | SDK `account` |
|---|---|---|---|---|
| Take a one-time payment | `payment` | optional | `amount`, `currency`, `payment_method`, `confirm: true` | omit |
| Take a payment and let the buyer save the card | `payment` | required | add `customer`; add `setup_future_usage: "on_session"` when `saveForFutureUse` is `true` | omit |
| Save a card now to charge later without the buyer present | `payment` | required | add `customer` and `setup_future_usage: "off_session"` | omit |
| Collect a card for a subscription | `subscription` | required | create the subscription with the `pm_…` and customer — see [Subscriptions](https://docs.paypercut.io/docs/subscriptions/choose-a-flow) | omit |
| Add a card without a payment | `setup` | required | not saved on its own yet — see [Saving a card for later](#saving-a-card-for-later-setup-mode) | omit |
| Do any of the above for a connected account (platforms) | as above | as above | same calls with your platform secret key and the `Paypercut-Account` header | the connected account ID |

The card is saved to the customer only after a payment with `setup_future_usage` succeeds. For platforms, see [Connected accounts](#connected-accounts-platforms).

---

## Integrate with an AI coding assistant

This repository ships an agent skill, [`skills/integrate-paypercut-android`](skills/integrate-paypercut-android/SKILL.md), that walks a coding assistant through the integration in order: map the app, choose the flow, install, present the sheet, confirm on the backend, verify with test cards. Copy the folder into your app's repository — `.claude/skills/` for Claude Code, `.agents/skills/` for Cursor and Codex — then ask the assistant to integrate Paypercut payments.

---

## Configuration

`Paypercut` — only `publishableKey`, `amount`, and `currency` are required:

| Parameter | Type | Default | Description |
|---|---|---|---|
| `publishableKey` | `String` | required | Your Paypercut publishable key (`pk_test_…` / `pk_live_…`) — resolves your account |
| `account` | `String?` | `null` | The connected account to act for, when a platform collects on behalf of a merchant (see [Connected accounts](#connected-accounts-platforms)). Printable ASCII only. Omit to use your own account |
| `amount` | `Long` | required | Transaction total in **minor units** (e.g. `2500` = €25.00; `0` for a `setup`-mode card save) |
| `currency` | `String` | required | ISO 4217 code (e.g. `"EUR"`, `"PLN"`) |
| `currencyScale` | `Int` | `2` | Minor-unit exponent for the currency (2 for EUR/USD, 0 for JPY) |
| `mode` | `PaymentMode` | `payment` | `payment` to charge now, `setup` to save a card for later (see [Saving a card for later](#saving-a-card-for-later-setup-mode)), or `subscription` to collect a card for recurring charges. In `setup` and `subscription` the card is always saved (see [Save a card for future payments](#save-a-card-for-future-payments)) |
| `submitType` | `SubmitType` | `auto` | Pay-button verb: `auto`/`pay` → "Pay <amount>"; `book`/`donate`/`subscribe` → the bare verb. Ignored in `setup` mode, where the button always reads "Save card" |
| `paymentMethodTypes` | `List<String>` | `["card"]` | Which methods to render (e.g. `listOf("card")`, `listOf("card", "blik")`). Google Pay is gated by device + account, not this list |
| `savedPaymentMethods` | `List<SavedPaymentMethodInput>` | `[]` | Saved cards to offer for one-tap reuse (fetch them server-to-server). Rendered only when non-empty |
| `allowSaveCard` | `Boolean` | `true` | Show the "save card" checkbox on the card form in `payment` mode. `setup` and `subscription` always save the card, so it is never shown there |
| `billingAddressCollection` | `BillingAddressCollection` | `auto` | Whether the card form collects a billing address. `auto` collects it only when a `billingAddress` prefill is supplied; `required` always collects it. Wallets (Google Pay) request billing under the same rule |
| `billingAddress` | `BillingAddress?` | `null` | Pre-fill the billing address. With `auto` this is also what turns billing collection on; when provided the section renders collapsed to a summary (expandable) |
| `customerEmail` | `String?` | `null` | A known buyer email. When set, the sheet hides its email field and uses it for billing + 3-D Secure |
| `customer` | `String?` | `null` | A known customer id (`01…`), when you've selected one. The SDK sends it with the payment method it creates, so pass the same customer to your Payment Intent |
| `locale` | `String?` | device locale | BCP-47 tag controlling the sheet's language (e.g. `"pl"`, `"de"`) |
| `appearance` | `Appearance` | default | Branding overrides (below) |
| `enableLogging` | `Boolean` | `false` | Verbose logging for development only — never enable in production |
| `proceedOnThreeDSUnavailable` | `Boolean` | `false` | When 3-D Secure comes back `unavailable`, or the card's 3-D Secure version is older than 2.2.0 and can't run in the app, proceed with the payment (no liability shift) instead of failing. Defaults to fail-closed |

### Connected accounts (platforms)

If you run a platform, you can present the sheet for one of your connected accounts. Initialize the
SDK with **your platform's publishable key** and the **connected account ID**:

```kotlin
val paypercut = Paypercut(
    publishableKey = "pk_test_…",                  // your platform's publishable key
    account        = "01HD7M6DRKZ4Q4QEVWJB0RC1S6", // the connected account
    amount         = 2500,
    currency       = "EUR",
)
```

- **One account per instance.** The account is fixed for the life of the `Paypercut` instance — the
  sheet and `handleNextAction` both use it. To take a payment for another connected account, create a
  new instance.
- **Accepted values.** Surrounding whitespace is removed. The ID must contain only printable ASCII
  characters; any other value makes the constructor throw `IllegalArgumentException`. Paypercut
  validates that the account exists and that your platform can act for it.
- **Omit `account`** to take payments for the account that owns the publishable key.
- **Your backend uses the same account.** Send the `Paypercut-Account` header with the connected
  account ID, together with your platform secret key, on every backend call for the payment: creating
  and confirming the Payment Intent, and reading the customer and its saved cards. Customers and saved
  cards belong to the connected account.

If the payment session returned for the key and account does not belong to the requested account, the
sheet fails to load with the error code `account_mismatch` (and `handleNextAction` throws). The SDK
never falls back to your platform's own account.

### Appearance

```kotlin
val paypercut = Paypercut(
    publishableKey = "pk_test_…",
    amount = 2500,
    currency = "EUR",
    appearance = Appearance(
        theme              = AppearanceTheme.SYSTEM, // SYSTEM | LIGHT | DARK
        brandColor          = 0xFF6366F1L,           // ARGB — CTA / brand colour (Pay button)
        brandColorContrast  = 0xFF021A1BL,           // ARGB — content on the brand (e.g. Pay button label)
        accentColor         = 0xFF6366F1L,           // ARGB — interactive accent (selected radio, link, cursor)
        accentColorContrast = 0xFF021A1BL,           // ARGB — content on the accent
        borderRadius        = 12f,                   // dp — inputs & buttons
        fontFamily          = "Inter",               // any Google Font name; null = system
        surfaceColor        = 0xFF111111L,           // ARGB — sheet background; null = transparent
        onSurfaceColor      = 0xFFFFFFFFL,           // ARGB — primary text; null = default
        outlineColor        = 0xFF333333L,           // ARGB — field borders & dividers; null = default
    ),
)
```

| Property | Type | Default | Description |
|---|---|---|---|
| `surfaceColor` | `Long?` | `null` (transparent) | ARGB sheet background fill. When `null` the sheet is transparent and sits on the host app's background; when set, the sheet paints this colour |
| `onSurfaceColor` | `Long?` | `null` (current text) | ARGB primary text colour in the sheet. `null` keeps the theme's default text colour |
| `outlineColor` | `Long?` | `null` (current border) | ARGB colour of card-field borders and dividers. `null` keeps the theme's default |

### Full example — every option

Only `publishableKey`, `amount`, and `currency` are required; everything below is optional with
sensible defaults (`Appearance()` renders Paypercut's own theme).

```kotlin
import com.paypercut.checkout.Paypercut
import com.paypercut.checkout.PaymentSheet
import com.paypercut.checkout.core.models.*

val paypercut = Paypercut(
    publishableKey = "pk_live_…",                // required — your Paypercut publishable key
    account        = "01HD7M6DRKZ4Q4QEVWJB0RC1S6", // optional — connected account (platforms only)
    amount         = 2500,                       // required — total in minor units
    currency       = "EUR",                      // required — ISO 4217
    currencyScale  = 2,                          // minor-unit exponent (default 2)
    mode           = PaymentMode.payment,       // payment | setup       (default payment)
    submitType     = SubmitType.auto,           // auto | pay | book | donate | subscribe (default auto)
    paymentMethodTypes = listOf("card", "blik"), // methods to render     (default ["card"])
    savedPaymentMethods = listOf(                 // saved cards to offer (fetched server-to-server)
        SavedPaymentMethodInput(id = "pm_123…", brand = "visa", last4 = "4242", expMonth = 12, expYear = 2028),
    ),
    allowSaveCard  = true,                       // show the "save card" checkbox (default true)
    billingAddressCollection = BillingAddressCollection.auto, // auto | required (default auto)
    billingAddress = BillingAddress(             // optional pre-fill; with `auto` this turns billing on
        line1 = "1 Test Street", city = "Warsaw", postalCode = "00-001", country = "PL",
    ),
    customerEmail  = "buyer@example.com",        // hides the email field; used for billing + 3DS
    customer       = "01ABCDEF…",                // optional known customer id
    locale         = "de",                       // BCP-47 tag; null = device locale
    appearance = Appearance(
        theme               = AppearanceTheme.SYSTEM,
        brandColor          = 0xFF6366F1L,
        brandColorContrast  = 0xFFFFFFFFL,
        accentColor         = 0xFF10B981L,
        accentColorContrast = 0xFF021A1BL,
        borderRadius        = 12f,
        fontFamily          = "Inter",
        surfaceColor        = 0xFF111111L,           // null = transparent (sheet sits on the host background)
        onSurfaceColor      = 0xFFFFFFFFL,           // null = theme's default text colour
        outlineColor        = 0xFF333333L,           // null = theme's default for borders & dividers
    ),
    enableLogging  = true,                       // dev only — never in production
    proceedOnThreeDSUnavailable = false,         // proceed vs fail when 3DS is unavailable (default false)
)

// Present the sheet (Compose):
paypercut.PaymentSheet(
    paymentMethods = PaymentMethodConfig(
        savedPaymentMethods = SavedPmMode.ENABLED,  // ENABLED | REMOVE_ALLOWED | DISABLED
    ),
    onEvent = { event ->
        // Loaded | Processing | PaymentMethodCreated | BlikCodeEntered | Error
    },
    onResult = { result ->
        when (result) {
            is PaymentMethodResult.Created   -> confirmOnYourBackend(result.paymentMethod.paymentMethodId)
            is PaymentMethodResult.Blik      -> confirmBlikOnYourBackend(result.code)
            is PaymentMethodResult.Cancelled -> finish()
            is PaymentMethodResult.Failed    -> showError(result.message)
        }
    },
)
```

`PaymentMethodConfig.savedPaymentMethods` controls how the saved cards you passed are presented:
`ENABLED` (offer for selection), `REMOVE_ALLOWED` (also let the buyer delete them), or `DISABLED`
(hide them for this presentation).

---

## Handling the result

`onResult` gives you one terminal outcome:

```kotlin
paypercut.PaymentSheet { result ->
    when (result) {
        is PaymentMethodResult.Created -> {
            val pm = result.paymentMethod
            // pm.paymentMethodId  — pass this to your backend to charge the payment
            // pm.type             — "card"
            // pm.wallet           — "google_pay", or null for a manual / saved card
            // pm.saveForFutureUse — save the card for future payments (always true in setup and subscription mode)
            // pm.billingDetails   — name / email / billing address collected on the sheet (or from Google Pay)
            confirmOnYourBackend(pm.paymentMethodId)
        }
        is PaymentMethodResult.Blik -> {
            // BLIK: not a reusable payment method — your backend confirms the payment with this
            // code and polls the status. Codes are single-use and expire (~2 min), so confirm promptly.
            confirmBlikOnYourBackend(result.code)
        }
        is PaymentMethodResult.Cancelled -> { /* buyer dismissed the sheet */ }
        is PaymentMethodResult.Failed    -> {
            // The sheet could not load (for example no network or an invalid key), so no payment
            // method can be produced. Close the sheet and show result.message or your own error.
            showError(result.message)
        }
    }
}
```

`Failed` is returned only when the sheet cannot load. An error during a payment attempt (a declined card, a failed 3-D Secure check) keeps the sheet open so the buyer can retry; it arrives as an `Error` event, not as a result.

For a card / Google Pay / saved card you get a **payment method** — your backend charges it. For **BLIK** you get the entered **code** — your backend confirms the payment with it and polls for the result. Either way, the SDK does not move money.

When `pm.saveForFutureUse` is `true`, save the card as described in [Save a card for future payments](#save-a-card-for-future-payments). Forward `pm.billingDetails` (name / email / address) as `billing_details` so the payment carries the collected address.

### Lifecycle events (optional)

Pass `onEvent` for analytics / logging. It's observational and never required — the sheet shows its own UI:

```kotlin
paypercut.PaymentSheet(
    onEvent = { event ->
        when (event) {
            is PaypercutEvent.Loaded               -> {}
            is PaypercutEvent.Processing           -> { /* show your own spinner/overlay */ }
            is PaypercutEvent.PaymentMethodCreated -> { /* id, type, wallet */ }
            is PaypercutEvent.BlikCodeEntered      -> { /* code */ }
            is PaypercutEvent.Error                -> { /* code, message */ }
        }
    },
) { result -> /* … */ }
```

**`Processing`** is emitted the moment a payment starts and brackets the whole "we're working" window — from when card tokenization begins (or when Google Pay returns its token) until the terminal `PaymentMethodCreated` or `Error`. Use it to show your own overlay/spinner around the sheet if you want; the sheet already blocks its own inputs while busy, so this is optional. It is **not** emitted for saved cards or BLIK, which resolve instantly.

These events cover the *sheet* only. The server-driven 3-D Secure retrigger is a separate, direct call that doesn't flow through `onEvent` — see [Re-running 3-D Secure](#re-running-3-d-secure).

### Error codes

The `Error` event (and `PaymentMethodResult.Failed`) carries a `code` and a buyer-safe `message`. The `message` is safe to show; the `code` tells you (and us) **which stage** failed, so you can quote it back to us when reporting an issue:

| `code` | Stage | Meaning |
|---|---|---|
| `account_mismatch` | Loading the sheet, or `handleNextAction` | The payment session belongs to a different account than the `account` you passed. |
| `tokenization_failed` | On-device tokenization | The card or wallet token couldn't be secured into the vault. |
| `threeds_authentication_failed` | 3-D Secure (in-sheet) | The issuer declined authentication, or the buyer failed / cancelled the challenge. |
| `threeds_unavailable` | 3-D Secure (in-sheet), or `handleNextAction` | 3-D Secure couldn't be started on this device for this card. The payment stops; the buyer can try another payment method. A card whose 3-D Secure version is older than 2.2.0 can't be verified in the app: the buyer is asked to use another card, or, with `proceedOnThreeDSUnavailable`, the sheet continues without 3-D Secure. |
| `wallet_not_available` | Google Pay | Google Pay failed before returning a payment (other than the buyer cancelling). |
| `card_declined`, `session_expired`, `payment_method_unavailable`, … | Starting the payment, or payment-method create | The Paypercut API rejected the call (for example an unknown `customer`); the code is the API's own error code. |
| `null` | Network / parsing | A transport or decode failure. |

The buyer sees a translated message for codes that have one (for example `card_declined`). Any other error shows the generic message followed by a reference line with the code and, when there is one, the request id — for example `Something went wrong. Please try again.` / `Ref: invalid_request · req_…` (`Ref: network` for a network failure). The SDK never shows API or provider text to the buyer.

### Error details

`Paypercut.lastError` holds the details of the most recent error the sheet showed, for your logs and support requests:

```kotlin
paypercut.PaymentSheet(
    onEvent = { event ->
        if (event is PaypercutEvent.Error) {
            val details = paypercut.lastError
            // details?.code, details?.message (what the buyer saw), details?.detail (technical reason),
            // details?.requestId, details?.stage?.value (session_load, confirmation_session, tokenization, wallet, three_ds, payment_method_create)
        }
    },
) { result -> /* … */ }
```

`detail` is never shown to the buyer and never contains card data. With `enableLogging = true` the SDK also logs it. Quote `code` and `requestId` when you contact us about an error.

---

## Re-running 3-D Secure

Confirmation is **server-to-server**: your backend confirms the payment against the Paypercut API with your secret key. Sometimes that confirm needs a fresh 3-D Secure authentication for the card — the API responds with `status: requires_action` and a **`use_sdk`** next action (`use_sdk.sdk == "three_d_secure"`). Because the challenge runs on-device, your backend relays that action's `metadata` to the app, the app runs the challenge, and the resulting proof goes back for your backend to re-confirm with.

Plan for this from your first confirm call — any card confirm can come back `requires_action`.

> **This step is a direct call, not an SDK event.** The `onEvent` stream and the `PaymentSheet` result belong to the *sheet* — they end once you have the `pm_…` (`PaymentMethodCreated` / `onResult`). The retrigger is separate: you call `handleNextAction(...)`, a `suspend` function that **returns** a `ThreeDSProof` (or throws). Nothing new arrives on `onEvent`. So the whole arc is: sheet returns the `pm_…` → your backend confirms → on `requires_action`, call `handleNextAction`, which returns the proof → your backend re-confirms with it.

**1. Your backend confirms and inspects the response.** On `requires_action`, read the `use_sdk` next action and forward its `metadata` to the app:

```jsonc
// Paypercut confirm response (server-to-server)
{
  "status": "requires_action",
  "next_action": {
    "type": "use_sdk",
    "use_sdk": {
      "sdk": "three_d_secure",
      "metadata": {
        "vault_token_ref": "tok_…",        // or "vault_token_intent_ref"
        "payment_intent": "pi_…",
        "attempt": "att_…",
        "vault": "bt",
        "action_phase": "provider_recovery"
      }
    }
  }
}
```

Trigger the app step only when `next_action.type == "use_sdk"` **and** `use_sdk.sdk == "three_d_secure"`. (A top-level `three_d_secure` next action is the *web* browser flow — it does not apply to the native SDK.)

**2. The app runs the challenge and returns a proof:**

```kotlin
// Your backend forwarded use_sdk.metadata (contains vault_token_ref / vault_token_intent_ref).
val action = PaypercutThreeDSAction.fromMetadata(serverResponse.useSdkMetadata)
try {
    val proof = paypercut.handleNextAction(activity, action)
    // Send the proof to your backend; it re-confirms (step 3).
    reConfirmThreeDSOnYourBackend(proof)
} catch (e: Exception) {
    showError(e.message ?: "Authentication failed.")
}
```

**3. Your backend re-confirms, server-to-server**, passing the proof as `payment_method_options.card.three_d_secure`. That call returns the terminal outcome (succeeded / failed).

`handleNextAction` presents the issuer's challenge if required and returns a `ThreeDSProof` (`cryptogram`, `electronicCommerceIndicator`, `transactionId`, `version`). It uses the amount, currency, and account the `Paypercut` instance was created with, and throws if authentication fails, is cancelled, or yields no proof. The SDK only produces the proof — the confirm and the re-confirm are both server-to-server calls your backend owns.

> **Reuse the same `Paypercut` instance** for the sheet and `handleNextAction`. The retrigger builds on context the SDK retained while the sheet tokenized the card, so call `handleNextAction` on the instance that presented the sheet rather than constructing a fresh one for the challenge.

> **Don't swap screens while you wait.** Confirming, the 3-D Secure challenge, and re-confirming are all one "we're working" window — keep a single loading spinner mounted and just change its label (e.g. *Authenticating* → *Confirming payment* → done), then move to your success/failure screen only on the terminal result. The sheet and the on-device challenge render their own UI on top; you don't need to hide them or push a different native screen between steps.

---

## Handling the confirm result

The confirm (and re-confirm) is **your backend's** call, so its result is handled on your side — **not** by the SDK. The SDK is checkout-less: it returns the `pm_…` and, when asked, runs the 3-D Secure retrigger; it never sees the confirm's outcome. Your backend inspects the Payment Intent's **`status`** and shows the buyer the right screen:

| `status` | What it means | What to show the buyer |
|---|---|---|
| `succeeded` | Authorized (and captured) | Success |
| `requires_capture` | Authorized, awaiting your capture | Success (authorized) |
| `processing` | Still confirming asynchronously | "Payment is still processing — don't retry"; poll the Payment Intent or wait for a webhook |
| `requires_action` | A client step is required | If `use_sdk` / `three_d_secure`, run the [retrigger](#re-running-3-d-secure); otherwise you can't complete it |
| `requires_payment_method` | The attempt was **declined** | A decline — show the reason, let the buyer try another card |
| `canceled` | The intent was canceled | Failure |

**Show the reason from the response.** On a decline (`requires_payment_method` / `canceled`) the confirm response carries **`last_payment_error`** — use its shopper-safe **`message`** (and the stable `message_code` for your own localization) as the buyer-facing reason, falling back to a generic "please use another payment method" when it's absent. Never surface raw processor diagnostics.

For the full contract and the outcome fields, see:

- [Payment Intents](https://docs.paypercut.io/docs/start-with-the-api/payment-intents) — lifecycle statuses, create + confirm, and `last_payment_error`
- [Understand payment outcomes](https://docs.paypercut.io/docs/accept-payments/understand-payment-outcomes) — `status`, outcome, `failure_code` / `failure_message`, customer vs. merchant messaging
- [Declines](https://docs.paypercut.io/docs/accept-payments/declines) — decline reasons and how to respond
- [Confirm a Payment Intent](https://docs.paypercut.io/api-reference/tag/payment-intent/post/v1/payment_intents/id/confirm) — the endpoint reference

---

## Payment methods

You control which methods appear through the config you pass:

- **Card** — an inline card form. Shown when `"card"` is in `paymentMethodTypes` (the default). When `allowSaveCard` is on, a "save card" checkbox lets the buyer opt in to reuse the card later.
- **Google Pay** — the native Google Pay button appears when the device supports it and Paypercut has enabled Google Pay for your account. Google Pay also returns the buyer's billing address. See [Google Pay setup](#google-pay-setup).
- **Saved cards** — pass one or more `savedPaymentMethods` (fetched server-to-server for your customer) and they're offered for one-tap selection; selecting one returns its `pm_…` as-is.
- **BLIK** (Poland / PLN) — add `"blik"` to `paymentMethodTypes`. Returns the entered **code** (`PaymentMethodResult.Blik`), not a payment method — your backend confirms the payment with the code and polls the result.

### Billing address & customer email

- `billingAddressCollection` controls the billing-address section. `required` always shows it; `auto` (default) shows it only when you supply a `billingAddress` prefill (rendered collapsed to a summary the buyer can expand and edit). Google Pay requests the buyer's billing address under the same rule. The collected address comes back on `pm.billingDetails.address`.
- `customerEmail` hides the sheet's email field and uses the value for `billing_details` and the 3-D Secure cardholder — pass it when you already know who the buyer is.

### Google Pay setup

Make sure all of these are true, or Google Pay won't appear / won't complete:

- [ ] Google Pay is enabled for your Paypercut account.
- [ ] You test on a **real device or emulator with Google Play services** and a Google account signed in.
- [ ] For **live** payments, your app has production access to the Google Pay API (below).

The SDK declares the `com.google.android.gms.wallet.api.enabled` manifest entry the Google Pay API needs, so you don't add it yourself.

**Sandbox** — with test keys the sheet runs Google Pay in Google's `TEST` environment. No Google registration is needed, and Google returns test card data.

**Live** — with live keys the sheet runs Google Pay in Google's `PRODUCTION` environment, which Google allows only for approved apps:

1. Complete Google's [integration checklist](https://developers.google.com/pay/api/android/guides/test-and-deploy/integration-checklist) with a test build.
2. [Request production access](https://developers.google.com/pay/api/android/guides/test-and-deploy/request-prod-access) for your app's package name in the Google Pay & Wallet Console and submit it for Google's review.
3. Once approved, test with a **release-signed** build of the approved package name.

## Save a card for future payments

The SDK does not save cards itself. It tells you whether the card should be kept, and **your backend saves it** when it confirms the payment.

Read `saveForFutureUse` on the returned payment method (`PaymentMethodCreated`):

| Mode | `saveForFutureUse` |
|---|---|
| `PaymentMode.payment` | `true` when the customer ticked **Save card for future use**, otherwise `false` |
| `PaymentMode.setup` (Add card) and `PaymentMode.subscription` | always `true` |

When it is `true`, create the Payment Intent on your backend with the customer and `setup_future_usage`:

```bash
curl https://api.paypercut.io/v1/payment_intents \
  -H "Authorization: Bearer sk_test_…" \
  -H "Content-Type: application/json" \
  -d '{
    "amount": 2500,
    "currency": "EUR",
    "payment_method": "pm_…",
    "customer": "01HD7M6DRKZ4Q4QEVWJB0RC1S6",
    "setup_future_usage": "on_session",
    "confirm": true
  }'
```

- Use `on_session` when future payments happen while the customer is present in your checkout.
- Use `off_session` when you charge the card later without the customer present, such as subscriptions or a card you save now to charge later.
- Pass the same customer to the SDK (`customer =`) and to the Payment Intent. The SDK sends that customer with the payment method it creates.
- When `saveForFutureUse` is `false`, omit `setup_future_usage`. The card is used for this payment only.

Paypercut attaches the card to the customer after the Payment Intent is confirmed and the customer completes any required authentication.

## Saving a card for later (setup mode)

Set `mode = PaymentMode.setup` to collect and save a card **without charging** — the "Add a card" flow. In setup mode the sheet:

- shows a **"Save card"** button (no amount) — the CTA always reads "Save card" regardless of `submitType`;
- always saves the card, so it shows no save-card checkbox and reports `saveForFutureUse = true`;
- **does not** offer existing saved cards — it captures a *new* card.

Pass the `customer` id so the saved card is attributed to that customer, and use `amount = 0`:

```kotlin
val paypercut = Paypercut(
    publishableKey = "pk_test_…",
    amount         = 0,                // no charge in setup mode
    currency       = "EUR",
    mode           = PaymentMode.setup,
    customer       = "01ABCDEF…",      // attribute the saved card to this customer
)
```

The result is the same as payment mode — you get a `pm_…` in `onResult`, with `saveForFutureUse` always `true`. **The SDK does not attach the card to the customer or create a setup intent** — that is a server-to-server step your backend performs with your secret key after we return the `pm_…`. See [Saving for future use](https://docs.paypercut.io/docs/start-with-the-api/payment-intents#saving-for-future-use) for how to prepare the payment method for future off-session use.

**Adding a card without a payment.** Setup mode (Add card) collects and secures the card, but it is not saved to the customer on its own. The recommended way to save a card to a customer today is to complete a payment with it through the normal flow: present the sheet in `PaymentMode.payment` mode with the customer, and when `saveForFutureUse` is `true`, confirm the Payment Intent with the same customer and `setup_future_usage`. The card is saved to the customer once that payment succeeds.

---

## Localization

The sheet is translated into 18 languages and follows the `locale` you pass (or the device locale). Customer-facing strings, currency formatting, and the amount are localized automatically.

---

## Changelog

Release history is in [CHANGELOG.md](./CHANGELOG.md).

---

## Support

- Developer docs: <https://docs.paypercut.io>
- Publishable keys are covered in the API reference.
- Bugs: open an issue (see [CONTRIBUTING.md](CONTRIBUTING.md)). Security vulnerabilities: follow [SECURITY.md](SECURITY.md).

---

## License

The SDK is released under the [MIT License](LICENSE). The Visa, Mastercard and BLIK names and marks bundled in the SDK belong to their owners and are not covered by this license.
