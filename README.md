# DueNextBill

An Android app that tracks credit card bills across all your cards, so a due date is never missed.

It reads the transaction SMS your banks already send, works out each card's current bill and the next bill so far (including EMI installments), and reminds you before the due date. Manual entry is the fallback for anything the SMS doesn't cover.

## Status

Personal project, in development.

| Milestone | Scope | Status |
|---|---|---|
| M0 | Project setup | ✅ Done (`v0.0.1`) |
| M1 | Billing engine: cycles, bills, payment status, reminders | ✅ Done (`v0.1.0`) |
| M2 | Data layer (Room, encryption) and CI | ✅ Done (`v0.2.0`) |
| M3 | Manual-entry app (Compose UI) | ✅ Done |
| M4 | Bank SMS parsers (SBI Card, ICICI) | ✅ Done |
| M5 | SMS capture | 🚧 In progress: capture and review list done; setup help next |
| M6 | Reminder notifications | Planned |
| M7 | Release | Planned |

## Principles

Credit cards already come with enough fine print and pressure. DueNextBill exists to make them less stressful, so every feature has to earn the user's trust.

1. **Calm, never alarming.** Reminders state the facts ("₹3,595 due on 28 Oct, 3 days left") without fake urgency.
2. **Honest about uncertainty.** Estimates are labelled as estimates ("so far", "may move to the next bill"). No false precision.
3. **Plain language.** "Bill generated", "due in 3 days", "paid" instead of bank jargon. Card terms that matter, like the minimum due or interest, are explained in one line.
4. **On the user's side.** The app points out fees, warns about the minimum-due trap, and shows the real cost of converting a spend to EMI.
5. **No dark patterns.** No ads, no loans, no nagging, no hidden opt-ins. Your data is easy to export and the app is easy to leave.
6. **Trust is earned by being right.** Predictions are checked against the real statement, every cycle.

## Privacy

- **Everything stays on the phone.** No server, no account, and no internet permission.
- **Only the bank name and the last 4 digits** of a card are stored. Never the full card number, CVV or PIN.
- **OTP messages are never stored.**
- **The database is encrypted** with SQLCipher (AES-256). Its key is random, made on the phone, and stored only in a form wrapped by an Android Keystore key, which never leaves the phone's secure hardware. The wrapped key is excluded from backups.

## How bills are computed

Bills follow the same formula as a bank statement:

```
closing = opening − payments − credits + charges + EMI
```

- Each card has a **statement day** and a **due offset** (e.g. statement on the 8th, due 20 days later). Short months are handled: a statement day of 31 becomes the 30th in April and the 28th or 29th in February.
- Calculation starts from the last **official statement total** (the anchor), and each bill's closing balance becomes the next bill's opening. A real statement always overrides what was computed.
- A spend **converted to EMI** is not billed in full; only its monthly installments (principal + interest + tax) are.
- Spends made in the last days before the statement are flagged as **may move to the next bill**, because banks bill by the date the merchant settles.
- Money is stored as whole **paise in a `Long`**, never as floating point, and is formatted the Indian way (₹1,00,000.00).

## Project structure

| Module | What it is |
|---|---|
| `app` | The Android app (Jetpack Compose UI), and the SMS receiver and inbox reader that hand card SMS to `SmsImporter` |
| `core/engine` | Pure Kotlin, no Android: money, billing cycles, bills, payment status, reminders |
| `core/data` | Encrypted Room database (cards, ledger entries, EMI installments, statement totals), schema migrations, `CardRepository`, which feeds the stored data through the engine and publishes a live overview per card, `SmsImporter`, which turns card SMS into entries (or keeps them for review) and reads each SMS only once, and `SmsReview`, the list of SMS waiting for you |
| `core/sms` | Pure Kotlin, no Android: reads one bank SMS into a card event (spend, payment, refund, statement, EMI conversion), tested against a masked corpus of real messages |

## Tech stack

- Kotlin, Jetpack Compose, Material 3
- Room (SQLite), with KSP code generation and exported schemas for tested migrations
- SQLCipher and the Android Keystore for encryption at rest
- Kotlin coroutines and `Flow` for data that updates itself
- Gradle (Kotlin DSL) with a version catalog; JDK 25 for the build, Java 11 bytecode
- Tests: JUnit 5 and JUnit 4, Kotest assertions and property tests, Robolectric for database tests on the JVM, and on-device tests for encryption
- Min SDK 26 (Android 8.0), target SDK 37

## Build and test

Requirements: Android Studio with the Android SDK. Gradle downloads JDK 25 automatically if it isn't installed.

```bash
./gradlew :core:engine:test                # engine tests
./gradlew :core:sms:test                   # SMS parser tests
./gradlew :core:data:testDebugUnitTest     # database tests (Robolectric, no phone needed)
./gradlew :core:data:connectedDebugAndroidTest  # encryption tests on a connected phone
./gradlew :app:assembleDebug               # build the debug APK
```

Every pull request runs the engine, SMS parser and database tests, lint and a debug build on GitHub Actions (`.github/workflows/ci.yml`). The on-device encryption tests need a real phone, so they are run by hand before merging changes to the encryption code.

## Development workflow

- One feature branch per piece of work, merged to `main` through a squash-merged pull request.
- Commit messages follow [Conventional Commits](https://www.conventionalcommits.org/) (`feat:`, `fix:`, `test:`, `ci:`, `docs:`).
- Each milestone is tagged (`v0.0.1`, `v0.1.0`, …).
