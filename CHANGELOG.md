# Changelog

All notable changes to **Expense Manager** (`com.aistudio.expensemanager.vkxrtm`) are documented here.

---

## [1.4.0] - Phase 9: Prove It, Harden It, Finish It

### Added
- **Gap Closure & Core UX**:
  - **Transaction Detail ("How this is counted")**: Clear plain-English explanation of whether an entry counts as Income, Spending, Debt repaid, Saved, Transfer, or Excluded, plus quick-action classification confirmation and link prompts.
  - **Needs Review Inbox**: Surfaces auto-classified EMI and credit-card bill entries for one-tap confirmation or correction without rewriting historical records.
  - **Quick-Text Entry**: Instant parsing in the Add sheet (`"chai 15"`, `"milk 37 cash"`, `"salary 11305 income"`).
  - **Ask Your Data**: Offline natural-language Q&A sheet covering category totals, biggest expenses, savings, debt payoff, net worth, and counts.
  - **Adaptive Large-Screen Layouts**: Navigation rail and multi-pane accommodations across tablets and foldables.
  - **Full Hindi Localization (`values-hi`)**: 180+ translated UI strings checked by `scripts/check_localization.py`.
- **Database Performance & Scale (`SCHEMA_VERSION = 14`)**:
  - Added composite Room indices (`index_transactions_date_isIncome`, `index_transactions_category_date`, `index_transactions_paymentMode_date`) via non-destructive `MIGRATION_13_14` and indexed DAO range queries.
  - Added `PerformanceAndQueryPlanTest` seeding 20,000 synthetic transactions and verifying `EXPLAIN QUERY PLAN` index usage and sub-budget analytics latency.
  - Added `:benchmark` Macrobenchmark module (`StartupAndScrollBenchmark`) for on-device/CI cold startup and Compose scroll frame-timing measurement.
- **Security, Financial Trust & Data Integrity**:
  - Seeded property-based randomized ledger invariant tests (`PropertyBasedLedgerIntegrityTest`) and exhaustive `v1..v14` Room migration chain validation against exported `14.json`.
  - Passphrase-encrypted JSON/PDF exports (`PBKDF2WithHmacSHA256` + `AES-256-GCM`) with explicit warning before any unencrypted export, plus PIN verification tests and PII-redacted crash logging.
  - Reliable reminder scheduling validation across month-end dates (`29–31`), leap years, timezone shifts, and Android 13+ permission/channel diagnostics.
- **Documentation & In-App Privacy Policy**:
  - Interactive **Privacy & Data Handling** sheet in **More → About**, localized in English & Hindi.
  - Added `README.md` (architecture, accounting rules, verification, signing key rotation) and this `CHANGELOG.md`.

### Changed
- **Release Pipeline Hardening (`.github/workflows/build-apk.yml`)**:
  - Removed `continue-on-error` from release publish and instrumentation test jobs.
  - Added `python3 scripts/check_localization.py`, `:app:detekt`, `apksigner` SHA-256 certificate verification, `debuggable=false` assertion, and monotonic `versionCode` enforcement.
  - Published `ExpenseManager.apk.sha256`, `update-manifest.json`, and commit-generated release notes on every push/dispatched release.
- **Accessibility Polish**:
  - Enforced `48.dp` minimum interactive touch targets across compact toggles, chips, summary rows, and icon buttons; verified contrast (`>= 4.5:1` WCAG AA) across all 6 color palettes in light and dark modes at `1.0x`, `1.3x`, and `2.0x` font scales.

---

## [1.3.0] - Phase 8: Depth, Reliability, Reach
- Smarter Debt Strategy advisor (`Prepay next`, reduce tenure vs EMI, floating rate change history, foreclosure & processing fee simulation, planned vs actual amortization overlay).
- Per-item reminders with `Mark paid`, `Snooze 1 day`, `Open`, notification channels (`Due soon`, `Budget alerts`, `Daily summary`), reboot/timezone rescheduling, 80%/100% budget alerts, and Upcoming Dues widget.
- Group & Household Split Expenses (`Equal`, `Exact`, `Percent`), CSV/PDF Column Mapping Import Wizard with undoable import batches, saved search presets, and launcher shortcuts (`SCHEMA_VERSION` `9 → 13`).

## [1.2.0] - Phase 7: Trust, Assets, Safety
- Loan interest trust splits (`Enter interest`, date-aware estimate, amber `"up to X%"` savings-rate guard when interest is missing).
- Assets & Liabilities (`Property`, `Vehicle`, `Gold`, `FD`, `PPF`, `EPF`, `NPS`, `Mutual Funds`, `Other`) and monthly Net Worth snapshots (`SCHEMA_VERSION = 9`).
- Frequent-entry templates, home widget, and automatic pre-upgrade SQLite backups.

## [1.1.0] - Material 3 Expressive Redesign & Classification Fixes
- Copper & Espresso Material 3 Expressive theme with bundled Roboto Flex / Devanagari fallback typography (`tnum` aligned figures).
- Word-boundary phrase rules for loan EMIs and credit card bills with `Auto-classified` review badges and strict `"premium"` insurance disambiguation.
