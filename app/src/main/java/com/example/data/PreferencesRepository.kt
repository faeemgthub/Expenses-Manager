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
    val biometricEnabled: Boolean = false,
    val lastBackupAt: Long = 0L,
    val hideBalances: Boolean = false,
    val githubRepo: String = BuildConfig.GITHUB_REPO,
    val lastNotifiedUpdateCode: Int = 0,
    val driveSyncUri: String = "",
    val driveSyncFileName: String = "",
    val autoDriveSync: Boolean = true,
    val lastDriveSyncAt: Long = 0L,
    val autoSmsDetect: Boolean = true,
    val autoNotifDetect: Boolean = true,
    val autoDetectedCount: Int = 0,
    val recurringRemindersEnabled: Boolean = true,
    val recurringReminderHour: Int = 9,
    val skippedRecurringKeys: Set<String> = emptySet(),   // "<recId>:<ym>"
    val notifiedRecurringKeys: Set<String> = emptySet()   // "<recId>:<yyyy-MM-dd>"
)

class PreferencesRepository(private val context: Context) {
    private object Keys {
        val MONTHLY_BUDGET = doublePreferencesKey("monthly_budget")
        val CURRENCY = stringPreferencesKey("currency")
        val PALETTE_KEY = stringPreferencesKey("palette_key")
        val THEME_MODE = stringPreferencesKey("theme_mode")
        val LAST_CATEGORY = stringPreferencesKey("last_category")
        val LAST_PAYMENT_MODE = stringPreferencesKey("last_payment_mode")
        val PIN_HASH = stringPreferencesKey("pin_hash")
        val BIOMETRIC_ENABLED = booleanPreferencesKey("biometric_enabled")
        val LAST_BACKUP_AT = longPreferencesKey("last_backup_at")
        val HIDE_BALANCES = booleanPreferencesKey("hide_balances")
        val GITHUB_REPO = stringPreferencesKey("github_repo")
        val LAST_NOTIFIED_UPDATE_CODE = intPreferencesKey("last_notified_update_code")
        val DRIVE_SYNC_URI = stringPreferencesKey("drive_sync_uri")
        val DRIVE_SYNC_FILE_NAME = stringPreferencesKey("drive_sync_file_name")
        val AUTO_DRIVE_SYNC = booleanPreferencesKey("auto_drive_sync")
        val LAST_DRIVE_SYNC_AT = longPreferencesKey("last_drive_sync_at")
        val AUTO_SMS_DETECT = booleanPreferencesKey("auto_sms_detect")
        val AUTO_NOTIF_DETECT = booleanPreferencesKey("auto_notif_detect")
        val AUTO_DETECTED_COUNT = intPreferencesKey("auto_detected_count")
        val RECURRING_REMINDERS_ENABLED = booleanPreferencesKey("recurring_reminders_enabled")
        val RECURRING_REMINDER_HOUR = intPreferencesKey("recurring_reminder_hour")
        val SKIPPED_RECURRING_CSV = stringPreferencesKey("skipped_recurring_csv")
        val NOTIFIED_RECURRING_CSV = stringPreferencesKey("notified_recurring_csv")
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
            biometricEnabled = prefs[Keys.BIOMETRIC_ENABLED] ?: false,
            lastBackupAt = prefs[Keys.LAST_BACKUP_AT] ?: 0L,
            hideBalances = prefs[Keys.HIDE_BALANCES] ?: false,
            githubRepo = savedRepo.ifBlank { BuildConfig.GITHUB_REPO },
            lastNotifiedUpdateCode = prefs[Keys.LAST_NOTIFIED_UPDATE_CODE] ?: 0,
            driveSyncUri = prefs[Keys.DRIVE_SYNC_URI] ?: "",
            driveSyncFileName = prefs[Keys.DRIVE_SYNC_FILE_NAME] ?: "",
            autoDriveSync = prefs[Keys.AUTO_DRIVE_SYNC] ?: true,
            lastDriveSyncAt = prefs[Keys.LAST_DRIVE_SYNC_AT] ?: 0L,
            autoSmsDetect = prefs[Keys.AUTO_SMS_DETECT] ?: true,
            autoNotifDetect = prefs[Keys.AUTO_NOTIF_DETECT] ?: true,
            autoDetectedCount = prefs[Keys.AUTO_DETECTED_COUNT] ?: 0,
            recurringRemindersEnabled = prefs[Keys.RECURRING_REMINDERS_ENABLED] ?: true,
            recurringReminderHour = (prefs[Keys.RECURRING_REMINDER_HOUR] ?: 9).coerceIn(6, 22),
            skippedRecurringKeys = parseCsvSet(prefs[Keys.SKIPPED_RECURRING_CSV]),
            notifiedRecurringKeys = parseCsvSet(prefs[Keys.NOTIFIED_RECURRING_CSV])
        )
    }

    suspend fun getSnapshot(): AppPreferences = preferencesFlow.first()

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

    suspend fun setAutoSmsDetect(enabled: Boolean) {
        context.settingsDataStore.edit { it[Keys.AUTO_SMS_DETECT] = enabled }
    }

    suspend fun setAutoNotifDetect(enabled: Boolean) {
        context.settingsDataStore.edit { it[Keys.AUTO_NOTIF_DETECT] = enabled }
    }

    suspend fun incrementAutoDetectedCount(by: Int = 1) {
        context.settingsDataStore.edit {
            val cur = it[Keys.AUTO_DETECTED_COUNT] ?: 0
            it[Keys.AUTO_DETECTED_COUNT] = cur + by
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
        }
    }

    suspend fun setBiometricEnabled(enabled: Boolean) {
        context.settingsDataStore.edit { it[Keys.BIOMETRIC_ENABLED] = enabled }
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
}
