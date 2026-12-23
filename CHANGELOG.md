# Changelog

All notable changes to the Paypercut Android SDK are documented here.

The format is based on [Keep a Changelog](https://keepachangelog.com/en/1.1.0/), and the project
follows [Semantic Versioning](https://semver.org/spec/v2.0.0.html). A release is cut by pushing a
`vMAJOR.MINOR.PATCH` git tag, which CI publishes to GitHub Packages as
`com.paypercut:checkout-android:MAJOR.MINOR.PATCH`.

> 2.0.3 is the first public release. Earlier versions were internal releases, published before this
> repository was public; they are not available from it and are not supported.

## [Unreleased]

### Added
- `Paypercut.lastError` with the code, buyer message, technical detail, request id and stage (`session_load`, `confirmation_session`, `tokenization`, `wallet`, `three_ds`, `payment_method_create`) of the most recent error the sheet showed.

### Changed
- Errors without a translated message show the generic message with a reference line (error code and request id) instead of API or provider text. Google Pay failures show the wallet-unavailable message.
- `PaypercutApiException` carries the `requestId` of the failed call.
- `PaymentMethodResult.Failed` is now returned when the sheet cannot load, after the `Error` event. Errors during a payment attempt still keep the sheet open and arrive only as `Error` events.

### Removed
- `PaypercutEvent.Expired`. It was never emitted; remove it from your `when (event)` branches. A session that expires arrives as an `Error` event with code `session_expired`.

### Fixed
- The Google Pay sheet shows your business name instead of Paypercut.
- A card whose 3-D Secure version is older than 2.2.0 now shows "This card can't be verified in the app. Please use another card." instead of a temporary-unavailability message. With `proceedOnThreeDSUnavailable`, the sheet continues without 3-D Secure.

## [2.0.4] - 2026-12-21

### Fixed
- Google Pay appears only when it is enabled for your account.
- Sandbox Google Pay payments are processed in the test environment.
- The SDK now declares the `com.google.android.gms.wallet.api.enabled` manifest entry the Google Pay API requires.

### Added
- README: Google Pay setup (sandbox, and production access for live).

## [2.0.3] - 2026-12-02

First public release of the Paypercut Android SDK.

### Added
- Native Jetpack Compose payment sheet — card, Google Pay, and saved cards — presented with a single
  call. Card data is tokenized on-device into Paypercut's PCI-compliant vault; the SDK returns a
  payment method (`pm_…`) for your backend to charge and never moves money itself.
- Initialize with your publishable key, amount, and currency.
- `PaymentMethodResult` (`Created` / `Blik` / `Cancelled` / `Failed`) and observational `PaypercutEvent`s.
- BLIK — returns the entered code for your backend to confirm and poll.
- 3-D Secure — automatic in-sheet authentication, plus `handleNextAction(activity, action)` for a
  server-driven step-up after confirm.
- Google Pay for both device-tokenized cards and cards saved to the customer's Google account, with
  3-D Secure for the latter.
- `submitType`-driven Pay-button labels, and a setup-mode ("Save card") flow with an opt-in to save
  the card for future payments.
- Connected account support for platforms.
- Optional billing-address collection (`billingAddressCollection`).
- `Appearance` branding overrides (colours, corner radius, font, and surface / text / outline) and a
  localized UI.
- An agent skill for integrating the SDK with AI coding assistants.

### Fixed
- Google Pay tokens created at the vault now expire after 48 hours instead of being kept
  indefinitely. Nothing reads them after the payment is authorized.

### Requirements
- `minSdkVersion 28`, Jetpack Compose.

[Unreleased]: https://github.com/paypercut-oss/paypercut-android-sdk/compare/v2.0.4...HEAD
[2.0.4]: https://github.com/paypercut-oss/paypercut-android-sdk/compare/v2.0.3...v2.0.4
[2.0.3]: https://github.com/paypercut-oss/paypercut-android-sdk/releases/tag/v2.0.3
