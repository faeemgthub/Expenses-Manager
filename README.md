# Expense Manager (Android)

An offline-first personal finance, loan/card tracker, and Family Legacy Vault app built with **Kotlin**, **Jetpack Compose (Material 3 Expressive)**, **Room (`SCHEMA_VERSION = 14`)**, and **Exact Decimal Arithmetic (`MoneyUtils`)**.

---

## Key Capabilities

- **Ledger & Cashflow Separation**:
  - `Income` = earned inflows, refunds offset consumption, reimbursements tracked cleanly.
  - `Spending` = consumption expenses + loan interest + loan fees/charges + insurance premiums.
  - `Debt repaid` = loan principal & credit-card bill settlements (excluded from consumption to prevent double-counting).
  - `Saved` = contributions to savings goals and investments.
  - `Net worth` = `accounts + assets + goals + money to receive - loans - credit cards - money to pay` (plus unlinked Family Vault records).
- **Trustworthy Debt & Assets**:
  - **Loan Interest Trust**: enter or estimate missing principal/interest splits per EMI; displays `up to X%` amber notice when any EMI lacks interest split.
  - **Debt Strategy Advisor**: Prepay Next ranking, tenure vs EMI reduction comparison, floating rate change history, foreclosure/processing fee modeling, and amortization overlay against actual payments.
  - **Assets**: Property, Vehicle, Gold, FD, PPF, EPF, NPS, Mutual Funds, and Other with monthly net worth snapshots.
- **Faster Entry & Intelligence**:
  - Top 6 frequent templates as one-tap chips, **Quick-Text Parser** (`"chai 15"`, `"salary 11305 income"`), **Needs Review** inbox (`Auto-classified: ...`), **Transaction Detail ("How this is counted")**, and offline **Ask Your Data** natural-language Q&A.
  - Column-mapping CSV/PDF bank statement import wizard with saved templates, duplicate detection, and one-tap **Undo Import Batch**.
  - Group & Household **Split Expenses** (`Equal`, `Exact`, `Percent`) with balanced settlements.
- **Reliable Reminders & Platform Reach**:
  - Per-item EMI, card bill, insurance, and recurring bill reminders with `Mark paid`, `Snooze 1 day`, and `Open` notification actions, dedicated channels (`Due soon`, `Budget alerts`, `Daily summary`), reboot/timezone rescheduling, and an in-app **Reminders Health Check**.
  - Home Screen Overview & Upcoming Dues widgets, Quick Settings Tile, App Shortcuts, adaptive phone/tablet/foldable navigation rail, and full **English + Hindi (`values-hi`)** localization.
- **Security & Privacy**:
  - Local-only Room database with optional **AES-256-GCM at-rest field protection** backed by Android Keystore, **PIN lock** (`PBKDF2WithHmacSHA256`), **Biometric lock**, `FLAG_SECURE`, and redacted local crash logs.
  - Passphrase-encrypted export bundles (`AES-256-GCM`, `PBKDF2WithHmacSHA256` with per-export random salt) for JSON backups and PDF statements, plus opt-in unencrypted export with explicit confirmation.
  - Cloud Auto Backup (`backup_rules.xml`, `data_extraction_rules.xml`) explicitly excludes the database, DataStore PIN preferences, SharedPreferences, and Family Vault folders.
  - Zero `READ_SMS` and zero `BIND_NOTIFICATION_LISTENER_SERVICE`; media and imports use system pickers.

---

## Architecture & Project Structure

| Module / Path | Purpose |
|---|---|
| `app/src/main/java/com/example/data/` | Room entities (`Entities.kt`), `ExpenseDao.kt`, `ExpenseDatabase.kt` (`SCHEMA_VERSION = 14`, non-destructive `ALL_MIGRATIONS` v1→v14, pre-upgrade backup helper), `ExpenseRepository.kt`, `PreferencesRepository.kt` |
| `app/src/main/java/com/example/domain/` | `MoneyUtils.kt`, `FinancialAnalyticsEngine.kt`, `DataHealthEngine.kt`, `QuickTextEntryParser.kt`, `AskYourDataEngine.kt`, `SplitGroupEngine.kt`, `CsvExcelStatementParser.kt`, `PdfStatementGenerator.kt`, `SecurityUtils.kt`, `ExportEncryptionManager.kt`, `DatabaseEncryptionManager.kt`, `RecurringReminderManager.kt`, `AppUpdateManager.kt` |
| `app/src/main/java/com/example/ui/` | Compose Material 3 Copper & Espresso UI (`SpendScreen`, `TransactionsScreen`, `DebtsScreen`, `InsightsScreen`, `MoreScreen`, `PinLockOverlay`, adaptive tablet rail, modal sheets) |
| `app/src/main/java/com/example/vault/` | Encrypted Family Legacy Vault (members, bank accounts, investments, insurances, assets, liabilities, encrypted documents, multi-nominee readiness) |
| `app/schemas/` | Exported Room schema JSON files (`13.json`, `14.json`, ...) verified in unit tests |
| `benchmark/` | Jetpack Macrobenchmark module (`StartupAndScrollBenchmark`) targeting `com.aistudio.expensemanager.vkxrtm` for on-device/CI startup & frame-timing runs |
| `scripts/check_localization.py` | CI & local localization parity gate (`en` vs `hi` keys, Devanagari translation check, format specifiers, resource ref resolution) |
| `config/detekt/detekt.yml` | Detekt static analysis configuration |
| `.github/workflows/` | Signed release CI (`build-apk.yml`) and one-time keystore bootstrap (`setup-release-keystore.yml`) |

---

## Database Schema & Pre-Upgrade Safety

- Current Room `SCHEMA_VERSION`: **14** (`expense_manager.db`).
- Composite `transactions` indices added in v14 (`MIGRATION_13_14`):
  - `index_transactions_date_isIncome` (`date`, `isIncome`)
  - `index_transactions_category_date` (`category`, `date`)
  - `index_transactions_paymentMode_date` (`paymentMode`, `date`)
- **Non-destructive Guarantee**: `fallbackToDestructiveMigration()` is never used. Every version transition `v1 → v2 → ... → v14` has an additive `Migration` tested against exported `14.json`.
- **Automatic Pre-Upgrade Backup**: `ExpenseDatabase.createPreUpgradeBackupIfNeeded()` inspects SQLite's `user_version` header bytes before opening Room and snapshots the database (plus `-wal`/`-shm` sidecars, rotating the last 5 snapshots) prior to running any migration.

---

## Local Verification Commands

```bash
# 1. Localization parity check (English & Hindi)
python3 scripts/check_localization.py

# 2. Static analysis (fails on any code smells)
./gradlew :app:detekt

# 3. Android Lint + JVM/Robolectric unit, property, migration & a11y tests
./gradlew :app:lintDebug :app:testDebugUnitTest

# 4. Compile instrumentation tests & Macrobenchmark APK
./gradlew :app:compileDebugAndroidTestKotlin :benchmark:assembleBenchmark

# 5. Build debug APK
./gradlew :app:assembleDebug
```

### On-Device / Emulator-Only Checks

Because CI/headless containers without an attached Android device cannot run ART instrumentation or display rendering tests locally, execute these on a physical device or API 29+ emulator:

```bash
./gradlew :app:connectedDebugAndroidTest
./gradlew :benchmark:connectedBenchmarkAndroidTest
```

---

## CI Release Pipeline & Signing Key Rotation

The release workflow (`.github/workflows/build-apk.yml`) enforces strict quality gates with no `continue-on-error` bypasses on publish or instrumentation tests:

1. `python3 scripts/check_localization.py`
2. `./gradlew :app:detekt`
3. `./gradlew :app:lintDebug`
4. `./gradlew :app:testDebugUnitTest`
5. `:app:connectedDebugAndroidTest` on Android emulator
6. Signed release APK build (`./gradlew :app:assembleRelease`) using `RELEASE_KEYSTORE_BASE64`, `RELEASE_STORE_PASSWORD`, and `RELEASE_KEY_PASSWORD`
7. Post-build `apksigner` checks: verifies certificate SHA-256 equals `RELEASE_CERT_SHA256`, confirms `debuggable == false`, and verifies `versionCode` strictly exceeds the previous GitHub Release.
8. Publishes `ExpenseManager.apk`, `ExpenseManager.apk.sha256`, `update-manifest.json`, and commit-derived release notes.

### Signing Key Rotation Procedure

Android refuses in-place updates if a new APK is signed with a different certificate, and the built-in `AppUpdateManager` also enforces certificate SHA-256 matching (`ApkInspection.signatureMatches`). If you must rotate the release signing key:

1. **Back up user data first** — advise users to export:
   - **More → Encrypted Backup & Restore** (passphrase-encrypted `.json`/archive)
   - **Family Vault → Export Encrypted Migration Bundle** (if Vault is used)
2. **Generate a new PKCS12 keystore** (see `RELEASE_SIGNING.md` or run `.github/workflows/setup-release-keystore.yml` with `force: yes`) keeping alias `upload`, RSA 4096.
3. **Update GitHub Repository Secrets**:
   - `RELEASE_KEYSTORE_BASE64`
   - `RELEASE_STORE_PASSWORD`
   - `RELEASE_KEY_PASSWORD`
   - `RELEASE_CERT_SHA256` (exact SHA-256 hex digest of the new `upload` certificate — `build-apk.yml` fails if `apksigner` does not match this).
4. **Publish & Migrate**:
   - Note clearly in the GitHub Release notes that the signing certificate rotated, so existing users must **uninstall the prior version** and **install the new APK fresh**, then restore their Encrypted Backup + Vault Bundle.
   - Note: Prior installed versions running `AppUpdateManager` will automatically block in-app updates against the mismatched `signingSha256` until reinstalled fresh.
