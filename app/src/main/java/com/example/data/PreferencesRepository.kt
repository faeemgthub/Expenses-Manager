package com.example.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.doublePreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.BuildConfig
import com.example.domain.ItemReminderConfig
import com.example.domain.ReminderPlannerEngine
import com.example.domain.SavedSearchPreset
import com.example.domain.SearchAndInsightsEngine
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

private val Context.settingsDataStore: DataStore<Preferences> by preferencesDataStore(name = "expense_settings")

data class AppPreferences(
    val monthlyBudget: Double = 0.0,
    val currency: String = "₹",
    val paletteKey: String = "espresso", // espresso (Copper & Charcoal), material_you, emerald, indigo, terra, oled
    val themeMode: String = "auto",          // auto, dark, light
    val lastCategory: String = "Food",
    val lastPaymentMode: String = "a:1",
    val pinHash: String? = null,
    val pinFailedAttempts: Int = 0,
    val pinLockoutUntilMs: Long = 0L,
    val biometricEnabled: Boolean = false,
    val flagSecureEnabled: Boolean? = null,
    val dbEncryptionEnabled: Boolean = false,
    val lastDbSealedAtMs: Long = 0L,
    val lastBackupAt: Long = 0L,
    val hideBalances: Boolean = false,
    val githubRepo: String = BuildConfig.GITHUB_REPO,
    val lastNotifiedUpdateCode: Int = 0,
    val driveSyncUri: String = "",
    val driveSyncFileName: String = "",
    val autoDriveSync: Boolean = true,
    val lastDriveSyncAt: Long = 0L,
    val recurringRemindersEnabled: Boolean = true,
    val recurringReminderHour: Int = 9,
    val skippedRecurringKeys: Set<String> = emptySet(),   // "<recId>:<ym>"
    val notifiedRecurringKeys: Set<String> = emptySet(),  // "<recId>:<yyyy-MM-dd>"
    val itemReminderConfigs: Map<String, ItemReminderConfig> = emptyMap(),
    val budgetAlertsEnabled: Boolean = true,
    val notifiedBudgetKeys: Set<String> = emptySet(),
    val dailySummaryEnabled: Boolean = false,
    val dailySummaryHour: Int = 20,
    val lastDailySummaryYmd: String = "",
    val lastReminderCheckAtMs: Long = 0L,
    val nextReminderAlarmAtMs: Long = 0L,
    val exactAlarmPreferred: Boolean = false,
    val vaultPasscodeHash: String? = null,
    val vaultPasscodeSalt: String? = null,
    val vaultFailedAttempts: Int = 0,
    val vaultLockoutUntilMs: Long = 0L,
    val vaultBiometricEnabled: Boolean = false,
    val vaultAutoLockMinutes: Int = 3,
    val lastVaultReportAt: Long = 0L,
    val customInvestmentCategories: List<String> = emptyList(),
    val readinessChecklistKeys: Set<String> = emptySet(),
    val bankReviewMonths: Int = 12,
    val investmentReviewMonths: Int = 9,
    val insuranceReviewMonths: Int = 6,
    val nomineeReviewMonths: Int = 12,
    val propertyReviewMonths: Int = 24,
    val contactReviewMonths: Int = 6,
    val savedSearchPresets: List<SavedSearchPreset> = emptyList(),
    val lastDataHealthCheckAtMs: Long = 0L,
    val lastDataHealthDbVersion: Int = 0,
    val lastDataHealthTrigger: String = "",
    val dismissedHealthKeys: Set<String> = emptySet()
) {
    /**
     * Screen-capture protection (`FLAG_SECURE`): active by default whenever a PIN lock is configured,
     * unless the user explicitly overrides the setting.
     */
    fun isFlagSecureActive(): Boolean = flagSecureEnabled ?: !pinHash.isNullOrBlank()
}

class PreferencesRepository(private val context: Context) {
    private object Keys {
        val MONTHLY_BUDGET = doublePreferencesKey("monthly_budget")
        val CURRENCY = stringPreferencesKey("currency")
        val PALETTE_KEY = stringPreferencesKey("palette_key")
        val THEME_MODE = stringPreferencesKey("theme_mode")
        val LAST_CATEGORY = stringPreferencesKey("last_category")
        val LAST_PAYMENT_MODE = stringPreferencesKey("last_payment_mode")
        val PIN_HASH = stringPreferencesKey("pin_hash")
        val PIN_FAILED_ATTEMPTS = intPreferencesKey("pin_failed_attempts")
        val PIN_LOCKOUT_UNTIL_MS = longPreferencesKey("pin_lockout_until_ms")
        val BIOMETRIC_ENABLED = booleanPreferencesKey("biometric_enabled")
        val FLAG_SECURE_ENABLED = booleanPreferencesKey("flag_secure_enabled")
        val DB_ENCRYPTION_ENABLED = booleanPreferencesKey("db_encryption_enabled")
        val LAST_DB_SEALED_AT_MS = longPreferencesKey("last_db_sealed_at_ms")
        val LAST_BACKUP_AT = longPreferencesKey("last_backup_at")
        val HIDE_BALANCES = booleanPreferencesKey("hide_balances")
        val GITHUB_REPO = stringPreferencesKey("github_repo")
        val LAST_NOTIFIED_UPDATE_CODE = intPreferencesKey("last_notified_update_code")
        val DRIVE_SYNC_URI = stringPreferencesKey("drive_sync_uri")
        val DRIVE_SYNC_FILE_NAME = stringPreferencesKey("drive_sync_file_name")
        val AUTO_DRIVE_SYNC = booleanPreferencesKey("auto_drive_sync")
        val LAST_DRIVE_SYNC_AT = longPreferencesKey("last_drive_sync_at")
        val RECURRING_REMINDERS_ENABLED = booleanPreferencesKey("recurring_reminders_enabled")
        val RECURRING_REMINDER_HOUR = intPreferencesKey("recurring_reminder_hour")
        val SKIPPED_RECURRING_CSV = stringPreferencesKey("skipped_recurring_csv")
        val NOTIFIED_RECURRING_CSV = stringPreferencesKey("notified_recurring_csv")
        val ITEM_REMINDER_CONFIGS_JSON = stringPreferencesKey("item_reminder_configs_json")
        val BUDGET_ALERTS_ENABLED = booleanPreferencesKey("budget_alerts_enabled")
        val NOTIFIED_BUDGET_ALERTS_CSV = stringPreferencesKey("notified_budget_alerts_csv")
        val DAILY_SUMMARY_ENABLED = booleanPreferencesKey("daily_summary_enabled")
        val DAILY_SUMMARY_HOUR = intPreferencesKey("daily_summary_hour")
        val LAST_DAILY_SUMMARY_YMD = stringPreferencesKey("last_daily_summary_ymd")
        val LAST_REMINDER_CHECK_AT_MS = longPreferencesKey("last_reminder_check_at_ms")
        val NEXT_REMINDER_ALARM_AT_MS = longPreferencesKey("next_reminder_alarm_at_ms")
        val EXACT_ALARM_PREFERRED = booleanPreferencesKey("exact_alarm_preferred")
        val VAULT_PASSCODE_HASH = stringPreferencesKey("vault_passcode_hash")
        val VAULT_PASSCODE_SALT = stringPreferencesKey("vault_passcode_salt")
        val VAULT_FAILED_ATTEMPTS = intPreferencesKey("vault_failed_attempts")
        val VAULT_LOCKOUT_UNTIL_MS = longPreferencesKey("vault_lockout_until_ms")
        val VAULT_BIOMETRIC_ENABLED = booleanPreferencesKey("vault_biometric_enabled")
        val VAULT_AUTO_LOCK_MINUTES = intPreferencesKey("vault_auto_lock_minutes")
        val LAST_VAULT_REPORT_AT = longPreferencesKey("last_vault_report_at")
        val CUSTOM_INVESTMENT_CATS_CSV = stringPreferencesKey("custom_investment_cats_csv")
        val READINESS_CHECKLIST_CSV = stringPreferencesKey("readiness_checklist_csv")
        val BANK_REVIEW_MONTHS = intPreferencesKey("readiness_bank_review_months")
        val INVESTMENT_REVIEW_MONTHS = intPreferencesKey("readiness_investment_review_months")
        val INSURANCE_REVIEW_MONTHS = intPreferencesKey("readiness_insurance_review_months")
        val NOMINEE_REVIEW_MONTHS = intPreferencesKey("readiness_nominee_review_months")
        val PROPERTY_REVIEW_MONTHS = intPreferencesKey("readiness_property_review_months")
        val CONTACT_REVIEW_MONTHS = intPreferencesKey("readiness_contact_review_months")
        val SAVED_SEARCH_PRESETS_JSON = stringPreferencesKey("saved_search_presets_json")
        val LAST_DATA_HEALTH_CHECK_AT_MS = longPreferencesKey("last_data_health_check_at_ms")
        val LAST_DATA_HEALTH_DB_VERSION = intPreferencesKey("last_data_health_db_version")
        val LAST_DATA_HEALTH_TRIGGER = stringPreferencesKey("last_data_health_trigger")
        val DISMISSED_HEALTH_KEYS_CSV = stringPreferencesKey("dismissed_health_keys_csv")
    }

    private fun parseCsvSet(raw: String?): Set<String> =
        raw?.split(",")?.map { it.trim() }?.filter { it.isNotEmpty() }?.toSet() ?: emptySet()

    val preferencesFlow: Flow<AppPreferences> = context.settingsDataStore.data.map { prefs ->
        val savedRepo = prefs[Keys.GITHUB_REPO]?.trim().orEmpty()
        AppPreferences(
            monthlyBudget = prefs[Keys.MONTHLY_BUDGET] ?: 0.0,
            currency = prefs[Keys.CURRENCY] ?: "₹",
            paletteKey = prefs[Keys.PALETTE_KEY] ?: "espresso",
            themeMode = prefs[Keys.THEME_MODE] ?: "auto",
            lastCategory = prefs[Keys.LAST_CATEGORY] ?: "Food",
            lastPaymentMode = prefs[Keys.LAST_PAYMENT_MODE] ?: "a:1",
            pinHash = prefs[Keys.PIN_HASH],
            pinFailedAttempts = (prefs[Keys.PIN_FAILED_ATTEMPTS] ?: 0).coerceAtLeast(0),
            pinLockoutUntilMs = (prefs[Keys.PIN_LOCKOUT_UNTIL_MS] ?: 0L).coerceAtLeast(0L),
            biometricEnabled = prefs[Keys.BIOMETRIC_ENABLED] ?: false,
            flagSecureEnabled = prefs[Keys.FLAG_SECURE_ENABLED],
            dbEncryptionEnabled = prefs[Keys.DB_ENCRYPTION_ENABLED] ?: false,
            lastDbSealedAtMs = (prefs[Keys.LAST_DB_SEALED_AT_MS] ?: 0L).coerceAtLeast(0L),
            lastBackupAt = prefs[Keys.LAST_BACKUP_AT] ?: 0L,
            hideBalances = prefs[Keys.HIDE_BALANCES] ?: false,
            githubRepo = savedRepo.ifBlank { BuildConfig.GITHUB_REPO },
            lastNotifiedUpdateCode = prefs[Keys.LAST_NOTIFIED_UPDATE_CODE] ?: 0,
            driveSyncUri = prefs[Keys.DRIVE_SYNC_URI] ?: "",
            driveSyncFileName = prefs[Keys.DRIVE_SYNC_FILE_NAME] ?: "",
            autoDriveSync = prefs[Keys.AUTO_DRIVE_SYNC] ?: true,
            lastDriveSyncAt = prefs[Keys.LAST_DRIVE_SYNC_AT] ?: 0L,
            recurringRemindersEnabled = prefs[Keys.RECURRING_REMINDERS_ENABLED] ?: true,
            recurringReminderHour = (prefs[Keys.RECURRING_REMINDER_HOUR] ?: 9).coerceIn(6, 22),
            skippedRecurringKeys = parseCsvSet(prefs[Keys.SKIPPED_RECURRING_CSV]),
            notifiedRecurringKeys = parseCsvSet(prefs[Keys.NOTIFIED_RECURRING_CSV]),
            itemReminderConfigs = ReminderPlannerEngine.decodeConfigsJson(prefs[Keys.ITEM_REMINDER_CONFIGS_JSON]),
            budgetAlertsEnabled = prefs[Keys.BUDGET_ALERTS_ENABLED] ?: true,
            notifiedBudgetKeys = parseCsvSet(prefs[Keys.NOTIFIED_BUDGET_ALERTS_CSV]),
            dailySummaryEnabled = prefs[Keys.DAILY_SUMMARY_ENABLED] ?: false,
            dailySummaryHour = (prefs[Keys.DAILY_SUMMARY_HOUR] ?: 20).coerceIn(6, 22),
            lastDailySummaryYmd = prefs[Keys.LAST_DAILY_SUMMARY_YMD] ?: "",
            lastReminderCheckAtMs = (prefs[Keys.LAST_REMINDER_CHECK_AT_MS] ?: 0L).coerceAtLeast(0L),
            nextReminderAlarmAtMs = (prefs[Keys.NEXT_REMINDER_ALARM_AT_MS] ?: 0L).coerceAtLeast(0L),
            exactAlarmPreferred = prefs[Keys.EXACT_ALARM_PREFERRED] ?: false,
            vaultPasscodeHash = prefs[Keys.VAULT_PASSCODE_HASH],
            vaultPasscodeSalt = prefs[Keys.VAULT_PASSCODE_SALT],
            vaultFailedAttempts = (prefs[Keys.VAULT_FAILED_ATTEMPTS] ?: 0).coerceAtLeast(0),
            vaultLockoutUntilMs = (prefs[Keys.VAULT_LOCKOUT_UNTIL_MS] ?: 0L).coerceAtLeast(0L),
            vaultBiometricEnabled = prefs[Keys.VAULT_BIOMETRIC_ENABLED] ?: false,
            vaultAutoLockMinutes = (prefs[Keys.VAULT_AUTO_LOCK_MINUTES] ?: 3).coerceIn(0, 30),
            lastVaultReportAt = prefs[Keys.LAST_VAULT_REPORT_AT] ?: 0L,
            customInvestmentCategories = parseCsvSet(prefs[Keys.CUSTOM_INVESTMENT_CATS_CSV]).toList(),
            readinessChecklistKeys = parseCsvSet(prefs[Keys.READINESS_CHECKLIST_CSV]),
            bankReviewMonths = (prefs[Keys.BANK_REVIEW_MONTHS] ?: 12).coerceIn(3, 36),
            investmentReviewMonths = (prefs[Keys.INVESTMENT_REVIEW_MONTHS] ?: 9).coerceIn(3, 36),
            insuranceReviewMonths = (prefs[Keys.INSURANCE_REVIEW_MONTHS] ?: 6).coerceIn(3, 24),
            nomineeReviewMonths = (prefs[Keys.NOMINEE_REVIEW_MONTHS] ?: 12).coerceIn(3, 36),
            propertyReviewMonths = (prefs[Keys.PROPERTY_REVIEW_MONTHS] ?: 24).coerceIn(6, 60),
            contactReviewMonths = (prefs[Keys.CONTACT_REVIEW_MONTHS] ?: 6).coerceIn(3, 24),
            savedSearchPresets = SearchAndInsightsEngine.decodeSavedPresetsJson(prefs[Keys.SAVED_SEARCH_PRESETS_JSON]),
            lastDataHealthCheckAtMs = (prefs[Keys.LAST_DATA_HEALTH_CHECK_AT_MS] ?: 0L).coerceAtLeast(0L),
            lastDataHealthDbVersion = (prefs[Keys.LAST_DATA_HEALTH_DB_VERSION] ?: 0).coerceAtLeast(0),
            lastDataHealthTrigger = prefs[Keys.LAST_DATA_HEALTH_TRIGGER] ?: "",
            dismissedHealthKeys = parseCsvSet(prefs[Keys.DISMISSED_HEALTH_KEYS_CSV])
        )
    }

    suspend fun getSnapshot(): AppPreferences = preferencesFlow.first()

    suspend fun setVaultPasscode(hash: String, salt: String) {
        context.settingsDataStore.edit {
            it[Keys.VAULT_PASSCODE_HASH] = hash
            it[Keys.VAULT_PASSCODE_SALT] = salt
            it[Keys.VAULT_FAILED_ATTEMPTS] = 0
            it[Keys.VAULT_LOCKOUT_UNTIL_MS] = 0L
        }
    }

    suspend fun setVaultLockoutState(failedAttempts: Int, lockoutUntilMs: Long) {
        context.settingsDataStore.edit {
            it[Keys.VAULT_FAILED_ATTEMPTS] = failedAttempts.coerceAtLeast(0)
            it[Keys.VAULT_LOCKOUT_UNTIL_MS] = lockoutUntilMs.coerceAtLeast(0L)
        }
    }

    suspend fun setVaultBiometricEnabled(enabled: Boolean) {
        context.settingsDataStore.edit { it[Keys.VAULT_BIOMETRIC_ENABLED] = enabled }
    }

    suspend fun setVaultAutoLockMinutes(minutes: Int) {
        context.settingsDataStore.edit { it[Keys.VAULT_AUTO_LOCK_MINUTES] = minutes.coerceIn(0, 30) }
    }

    suspend fun markVaultReportExportedNow() {
        context.settingsDataStore.edit { it[Keys.LAST_VAULT_REPORT_AT] = System.currentTimeMillis() }
    }

    suspend fun addCustomInvestmentCategory(category: String) {
        val clean = category.trim()
        if (clean.isEmpty()) return
        context.settingsDataStore.edit {
            val existing = parseCsvSet(it[Keys.CUSTOM_INVESTMENT_CATS_CSV]).toMutableSet()
            existing.add(clean)
            it[Keys.CUSTOM_INVESTMENT_CATS_CSV] = existing.joinToString(",")
        }
    }

    suspend fun toggleReadinessChecklistKey(key: String, checked: Boolean) {
        val clean = key.trim()
        if (clean.isEmpty()) return
        context.settingsDataStore.edit {
            val set = parseCsvSet(it[Keys.READINESS_CHECKLIST_CSV]).toMutableSet()
            if (checked) set.add(clean) else set.remove(clean)
            it[Keys.READINESS_CHECKLIST_CSV] = set.joinToString(",")
        }
    }

    suspend fun setReadinessReviewIntervals(
        bankMonths: Int,
        investmentMonths: Int,
        insuranceMonths: Int,
        nomineeMonths: Int,
        propertyMonths: Int,
        contactMonths: Int
    ) {
        context.settingsDataStore.edit {
            it[Keys.BANK_REVIEW_MONTHS] = bankMonths.coerceIn(3, 36)
            it[Keys.INVESTMENT_REVIEW_MONTHS] = investmentMonths.coerceIn(3, 36)
            it[Keys.INSURANCE_REVIEW_MONTHS] = insuranceMonths.coerceIn(3, 24)
            it[Keys.NOMINEE_REVIEW_MONTHS] = nomineeMonths.coerceIn(3, 36)
            it[Keys.PROPERTY_REVIEW_MONTHS] = propertyMonths.coerceIn(6, 60)
            it[Keys.CONTACT_REVIEW_MONTHS] = contactMonths.coerceIn(3, 24)
        }
    }

    suspend fun setBudgetAndCurrency(budget: Double, currency: String) {
        context.settingsDataStore.edit {
            it[Keys.MONTHLY_BUDGET] = budget.coerceAtLeast(0.0)
            it[Keys.CURRENCY] = currency
        }
    }

    suspend fun setPalette(paletteKey: String) {
        context.settingsDataStore.edit { it[Keys.PALETTE_KEY] = paletteKey }
    }

    suspend fun setThemeMode(mode: String) {
        context.settingsDataStore.edit { it[Keys.THEME_MODE] = mode }
    }

    suspend fun setHideBalances(hide: Boolean) {
        context.settingsDataStore.edit { it[Keys.HIDE_BALANCES] = hide }
    }

    suspend fun setGitHubRepo(repo: String) {
        context.settingsDataStore.edit { it[Keys.GITHUB_REPO] = repo.trim() }
    }

    suspend fun setLastNotifiedUpdateCode(code: Int) {
        context.settingsDataStore.edit { it[Keys.LAST_NOTIFIED_UPDATE_CODE] = code }
    }

    suspend fun setDriveSyncFile(uri: String, fileName: String) {
        context.settingsDataStore.edit {
            it[Keys.DRIVE_SYNC_URI] = uri
            it[Keys.DRIVE_SYNC_FILE_NAME] = fileName
        }
    }

    suspend fun clearDriveSyncFile() {
        context.settingsDataStore.edit {
            it.remove(Keys.DRIVE_SYNC_URI)
            it.remove(Keys.DRIVE_SYNC_FILE_NAME)
        }
    }

    suspend fun setAutoDriveSync(enabled: Boolean) {
        context.settingsDataStore.edit { it[Keys.AUTO_DRIVE_SYNC] = enabled }
    }

    suspend fun markDriveSyncNow() {
        val now = System.currentTimeMillis()
        context.settingsDataStore.edit {
            it[Keys.LAST_DRIVE_SYNC_AT] = now
            it[Keys.LAST_BACKUP_AT] = now
        }
    }

    suspend fun setRecurringRemindersEnabled(enabled: Boolean) {
        context.settingsDataStore.edit { it[Keys.RECURRING_REMINDERS_ENABLED] = enabled }
    }

    suspend fun setRecurringReminderHour(hour: Int) {
        context.settingsDataStore.edit { it[Keys.RECURRING_REMINDER_HOUR] = hour.coerceIn(6, 22) }
    }

    suspend fun markRecurringSkipped(recId: Long, ym: Int) {
        context.settingsDataStore.edit {
            val set = parseCsvSet(it[Keys.SKIPPED_RECURRING_CSV]).toMutableSet()
            set.add("$recId:$ym")
            // Keep bounded size by trimming very old entries
            it[Keys.SKIPPED_RECURRING_CSV] = set.toList().takeLast(200).joinToString(",")
        }
    }

    suspend fun clearRecurringSkipped(recId: Long, ym: Int) {
        context.settingsDataStore.edit {
            val set = parseCsvSet(it[Keys.SKIPPED_RECURRING_CSV]).toMutableSet()
            set.remove("$recId:$ym")
            it[Keys.SKIPPED_RECURRING_CSV] = set.joinToString(",")
        }
    }

    suspend fun markRecurringNotified(recId: Long, dateYmd: String) {
        context.settingsDataStore.edit {
            val set = parseCsvSet(it[Keys.NOTIFIED_RECURRING_CSV]).toMutableSet()
            set.add("$recId:$dateYmd")
            it[Keys.NOTIFIED_RECURRING_CSV] = set.toList().takeLast(120).joinToString(",")
        }
    }

    suspend fun setItemReminderConfig(config: ItemReminderConfig) {
        context.settingsDataStore.edit {
            val map = ReminderPlannerEngine.decodeConfigsJson(it[Keys.ITEM_REMINDER_CONFIGS_JSON]).toMutableMap()
            map[config.itemKey] = config
            it[Keys.ITEM_REMINDER_CONFIGS_JSON] = ReminderPlannerEngine.encodeConfigsJson(map)
        }
    }

    suspend fun snoozeItemReminder(itemKey: String, snoozedUntilYmd: String) {
        context.settingsDataStore.edit {
            val map = ReminderPlannerEngine.decodeConfigsJson(it[Keys.ITEM_REMINDER_CONFIGS_JSON]).toMutableMap()
            val prev = map[itemKey] ?: ItemReminderConfig(itemKey = itemKey)
            map[itemKey] = prev.copy(snoozedUntilYmd = snoozedUntilYmd)
            it[Keys.ITEM_REMINDER_CONFIGS_JSON] = ReminderPlannerEngine.encodeConfigsJson(map)
        }
    }

    suspend fun setBudgetAlertsEnabled(enabled: Boolean) {
        context.settingsDataStore.edit { it[Keys.BUDGET_ALERTS_ENABLED] = enabled }
    }

    suspend fun markBudgetAlertNotified(alertKey: String) {
        context.settingsDataStore.edit {
            val set = parseCsvSet(it[Keys.NOTIFIED_BUDGET_ALERTS_CSV]).toMutableSet()
            set.add(alertKey)
            it[Keys.NOTIFIED_BUDGET_ALERTS_CSV] = set.toList().takeLast(150).joinToString(",")
        }
    }

    suspend fun setDailySummaryEnabled(enabled: Boolean) {
        context.settingsDataStore.edit { it[Keys.DAILY_SUMMARY_ENABLED] = enabled }
    }

    suspend fun setDailySummaryHour(hour: Int) {
        context.settingsDataStore.edit { it[Keys.DAILY_SUMMARY_HOUR] = hour.coerceIn(6, 22) }
    }

    suspend fun markDailySummarySent(ymd: String) {
        context.settingsDataStore.edit { it[Keys.LAST_DAILY_SUMMARY_YMD] = ymd }
    }

    suspend fun recordReminderScheduleHealth(checkedAtMs: Long? = null, nextAlarmAtMs: Long? = null) {
        context.settingsDataStore.edit {
            if (checkedAtMs != null) it[Keys.LAST_REMINDER_CHECK_AT_MS] = checkedAtMs
            if (nextAlarmAtMs != null) it[Keys.NEXT_REMINDER_ALARM_AT_MS] = nextAlarmAtMs
        }
    }

    suspend fun setExactAlarmPreferred(enabled: Boolean) {
        context.settingsDataStore.edit { it[Keys.EXACT_ALARM_PREFERRED] = enabled }
    }

    suspend fun setLastSelection(category: String, paymentMode: String) {
        context.settingsDataStore.edit {
            it[Keys.LAST_CATEGORY] = category
            it[Keys.LAST_PAYMENT_MODE] = paymentMode
        }
    }

    suspend fun setLastCategory(category: String) {
        context.settingsDataStore.edit { it[Keys.LAST_CATEGORY] = category }
    }

    suspend fun setPinHash(hash: String?) {
        context.settingsDataStore.edit {
            if (hash.isNullOrEmpty()) {
                it.remove(Keys.PIN_HASH)
                it[Keys.BIOMETRIC_ENABLED] = false
            } else {
                it[Keys.PIN_HASH] = hash
            }
            it[Keys.PIN_FAILED_ATTEMPTS] = 0
            it[Keys.PIN_LOCKOUT_UNTIL_MS] = 0L
        }
    }

    suspend fun setPinLockoutState(failedAttempts: Int, lockoutUntilMs: Long) {
        context.settingsDataStore.edit {
            it[Keys.PIN_FAILED_ATTEMPTS] = failedAttempts.coerceAtLeast(0)
            it[Keys.PIN_LOCKOUT_UNTIL_MS] = lockoutUntilMs.coerceAtLeast(0L)
        }
    }

    suspend fun setBiometricEnabled(enabled: Boolean) {
        context.settingsDataStore.edit { it[Keys.BIOMETRIC_ENABLED] = enabled }
    }

    suspend fun setFlagSecureEnabled(enabled: Boolean) {
        context.settingsDataStore.edit { it[Keys.FLAG_SECURE_ENABLED] = enabled }
    }

    suspend fun setDbEncryptionState(enabled: Boolean, sealedAtMs: Long) {
        context.settingsDataStore.edit {
            it[Keys.DB_ENCRYPTION_ENABLED] = enabled
            it[Keys.LAST_DB_SEALED_AT_MS] = sealedAtMs.coerceAtLeast(0L)
        }
    }

    suspend fun markBackupNow() {
        context.settingsDataStore.edit { it[Keys.LAST_BACKUP_AT] = System.currentTimeMillis() }
    }

    suspend fun restoreFromBackup(
        budget: Double,
        currency: String,
        paletteKey: String,
        themeMode: String,
        lastCategory: String,
        lastPaymentMode: String
    ) {
        context.settingsDataStore.edit {
            it[Keys.MONTHLY_BUDGET] = budget
            it[Keys.CURRENCY] = currency
            it[Keys.PALETTE_KEY] = paletteKey
            it[Keys.THEME_MODE] = themeMode
            it[Keys.LAST_CATEGORY] = lastCategory
            it[Keys.LAST_PAYMENT_MODE] = lastPaymentMode
        }
    }

    suspend fun saveSearchPreset(preset: SavedSearchPreset) {
        context.settingsDataStore.edit {
            val current = SearchAndInsightsEngine.decodeSavedPresetsJson(it[Keys.SAVED_SEARCH_PRESETS_JSON])
                .filterNot { existing -> existing.id == preset.id || existing.name.equals(preset.name, ignoreCase = true) }
            val updated = (listOf(preset.copy(isBuiltIn = false)) + current).take(20)
            it[Keys.SAVED_SEARCH_PRESETS_JSON] = SearchAndInsightsEngine.encodeSavedPresetsJson(updated)
        }
    }

    suspend fun deleteSearchPreset(presetId: String) {
        context.settingsDataStore.edit {
            val current = SearchAndInsightsEngine.decodeSavedPresetsJson(it[Keys.SAVED_SEARCH_PRESETS_JSON])
                .filterNot { existing -> existing.id == presetId }
            it[Keys.SAVED_SEARCH_PRESETS_JSON] = SearchAndInsightsEngine.encodeSavedPresetsJson(current)
        }
    }

    suspend fun recordDataHealthCheck(checkedAtMs: Long, dbVersion: Int, triggerReason: String) {
        context.settingsDataStore.edit {
            it[Keys.LAST_DATA_HEALTH_CHECK_AT_MS] = checkedAtMs
            it[Keys.LAST_DATA_HEALTH_DB_VERSION] = dbVersion
            it[Keys.LAST_DATA_HEALTH_TRIGGER] = triggerReason.trim()
        }
    }

    suspend fun dismissDataHealthKey(key: String) {
        val clean = key.trim()
        if (clean.isEmpty()) return
        context.settingsDataStore.edit {
            val set = parseCsvSet(it[Keys.DISMISSED_HEALTH_KEYS_CSV]).toMutableSet()
            set.add(clean)
            it[Keys.DISMISSED_HEALTH_KEYS_CSV] = set.toList().takeLast(200).joinToString(",")
        }
    }

    suspend fun clearDismissedDataHealthKeys() {
        context.settingsDataStore.edit {
            it.remove(Keys.DISMISSED_HEALTH_KEYS_CSV)
        }
    }
}
