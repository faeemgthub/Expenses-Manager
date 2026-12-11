package com.example.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.doublePreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

private val Context.settingsDataStore: DataStore<Preferences> by preferencesDataStore(name = "expense_settings")

data class AppPreferences(
    val monthlyBudget: Double = 0.0,
    val currency: String = "₹",
    val paletteKey: String = "espresso", // espresso, emerald, indigo, terra, oled
    val themeMode: String = "dark",      // dark, light, auto
    val lastCategory: String = "Food",
    val lastPaymentMode: String = "a:1",
    val pinHash: String? = null,
    val lastBackupAt: Long = 0L,
    val hideBalances: Boolean = false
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
        val LAST_BACKUP_AT = longPreferencesKey("last_backup_at")
        val HIDE_BALANCES = booleanPreferencesKey("hide_balances")
    }

    val preferencesFlow: Flow<AppPreferences> = context.settingsDataStore.data.map { prefs ->
        AppPreferences(
            monthlyBudget = prefs[Keys.MONTHLY_BUDGET] ?: 0.0,
            currency = prefs[Keys.CURRENCY] ?: "₹",
            paletteKey = prefs[Keys.PALETTE_KEY] ?: "espresso",
            themeMode = prefs[Keys.THEME_MODE] ?: "dark",
            lastCategory = prefs[Keys.LAST_CATEGORY] ?: "Food",
            lastPaymentMode = prefs[Keys.LAST_PAYMENT_MODE] ?: "a:1",
            pinHash = prefs[Keys.PIN_HASH],
            lastBackupAt = prefs[Keys.LAST_BACKUP_AT] ?: 0L,
            hideBalances = prefs[Keys.HIDE_BALANCES] ?: false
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
            if (hash.isNullOrEmpty()) it.remove(Keys.PIN_HASH)
            else it[Keys.PIN_HASH] = hash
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
}
