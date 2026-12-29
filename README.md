# LegacyCoin RSA Wallet (SG-wallet)

Educational dark-mode Android cryptocurrency wallet built with Kotlin and Jetpack Compose, demonstrating real `BigInteger` RSA-80 and RSA-2048 cryptography, post-quantum cryptography demos, Base45/QR payment signing, replay protection, and key compromise detection.

## Project Structure

- `app/src/main/java/com/example/MainActivity.kt` — App entry point, adaptive navigation (`NavigationBar` / `NavigationRail`), and Google Sign-In auth gating.
- `app/src/main/java/com/example/crypto/` — `RsaCrypto.kt`, `PqcCrypto.kt`, and `Base45.kt`.
- `app/src/main/java/com/example/data/` — `WalletRepository.kt`, `FirestoreWalletRepository.kt`, and `FirestoreErrorHandler.kt`.
- `app/src/main/java/com/example/qr/` — ZXing QR code generation and CameraX/ML Kit barcode scanner sheet.
- `app/src/main/java/com/example/ui/` — Theme, reusable components, and screens (`AuthScreen`, `WalletReceiveScreen`, `SendCoinsScreen`, `VerifyPaymentScreen`).
- `app/src/main/java/com/example/viewmodel/WalletViewModel.kt` — State management and wallet workflows.
- `firestore.rules` & `firebase-blueprint.json` — Firestore security rules and schema blueprint.
- `firestore.test.js` — Firestore emulator security rules tests.

## Core Features

- **Wallet & Receive:** Displays account balance, RSA/PQC keypair management, receive QR code, and key inspection/visibility controls.
- **Send Coins:** Creates cryptographically signed offline/online payment payloads with QR code export.
- **Verify Payment:** Camera QR scanner and manual JSON/Base45 verification with replay protection and key compromise detection.
- **Cloud Sync:** Firebase Auth (Google Sign-In via Credential Manager) and Cloud Firestore persistence using a named database.

## Setup Notes

- Run `./gradlew assembleDebug` to build the debug APK.
- Run `./gradlew testDebugUnitTest` to execute unit tests (`RsaCryptoTest`, `PqcCryptoTest`).
- Before Google Sign-In and Firestore sync work in a new environment, Firebase must be configured with the environment's debug keystore SHA-1/SHA-256 fingerprints so `app/google-services.json` matches the APK signing certificate.