package com.kodetech.investimentos.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

enum class ThemeMode { SISTEMA, CLARO, ESCURO }

/** §8 settings. No keys, tokens or accounts exist to store (D8). */
data class Settings(
    val onboardingDone: Boolean = false,
    val lockEnabled: Boolean = true,
    /** INV-BR-12 relock delay in minutes: 0 (imediatamente), 1, 5 or 15. */
    val relockMinutes: Int = 1,
    /** INV-BR-13 / [INV-OQ-13]: on by default. */
    val screenProtection: Boolean = true,
    val theme: ThemeMode = ThemeMode.SISTEMA,
    /** INV-BR-44 / [INV-OQ-5]: fund files (several MB) also over mobile data. Off by default. */
    val fundsOnMobile: Boolean = false,
    /** INV-BR-38 "Não pagou este mês": "assetId|YYYY-MM". */
    val incomeDismissed: Set<String> = emptySet(),
    /** INV-BR-57 discreet mode: amounts shown as "R$ •••••". */
    val discreet: Boolean = false,
    /** INV-BR-47 "Mostrar valores no widget" (default on). */
    val widgetValues: Boolean = true,
    /** §14.3 demo data loaded (debug builds): no downloads, so real prices never mix into the synthetic history. */
    val demo: Boolean = false,
    /** INV-BR-53: last backup, epoch millis; 0 = never. */
    val lastBackupAt: Long = 0,
    /** INV-BR-50: the "dados financeiros" warning was shown before the first export. */
    val exportWarned: Boolean = false,
    /** INV-BR-53: the Carteira reminder was dismissed for this month ("YYYY-MM"). */
    val backupReminderMonth: String = "",
    /** Carteira sections in the order the user arranged them (CarteiraSection names); empty = the default order. */
    val carteiraOrder: List<String> = emptyList(),
)

private val Context.store: DataStore<Preferences> by preferencesDataStore("settings")

class SettingsRepository(context: Context) {
    private val ds = context.applicationContext.store

    private object K {
        val onboarding = booleanPreferencesKey("onboarding_done")
        val lock = booleanPreferencesKey("lock_enabled")
        val relock = intPreferencesKey("relock_minutes")
        val secure = booleanPreferencesKey("screen_protection")
        val theme = stringPreferencesKey("theme")
        val fundsMobile = booleanPreferencesKey("funds_on_mobile")
        val dismissed = stringSetPreferencesKey("income_dismissed")
        val discreet = booleanPreferencesKey("discreet")
        val widgetValues = booleanPreferencesKey("widget_values")
        val demo = booleanPreferencesKey("demo")
        val lastBackup = longPreferencesKey("last_backup_at")
        val exportWarned = booleanPreferencesKey("export_warned")
        val reminderMonth = stringPreferencesKey("backup_reminder_month")
        val carteiraOrder = stringPreferencesKey("carteira_order")
    }

    val settings: Flow<Settings> = ds.data.map { p ->
        val d = Settings()
        Settings(
            onboardingDone = p[K.onboarding] ?: d.onboardingDone,
            lockEnabled = p[K.lock] ?: d.lockEnabled,
            relockMinutes = p[K.relock] ?: d.relockMinutes,
            screenProtection = p[K.secure] ?: d.screenProtection,
            theme = p[K.theme]?.let { runCatching { ThemeMode.valueOf(it) }.getOrNull() } ?: d.theme,
            fundsOnMobile = p[K.fundsMobile] ?: d.fundsOnMobile,
            incomeDismissed = p[K.dismissed] ?: d.incomeDismissed,
            discreet = p[K.discreet] ?: d.discreet,
            widgetValues = p[K.widgetValues] ?: d.widgetValues,
            demo = p[K.demo] ?: d.demo,
            lastBackupAt = p[K.lastBackup] ?: d.lastBackupAt,
            exportWarned = p[K.exportWarned] ?: d.exportWarned,
            backupReminderMonth = p[K.reminderMonth] ?: d.backupReminderMonth,
            carteiraOrder = p[K.carteiraOrder]?.split(",")?.filter { it.isNotBlank() } ?: d.carteiraOrder,
        )
    }

    suspend fun setOnboardingDone() { ds.edit { it[K.onboarding] = true } }
    suspend fun setLock(on: Boolean) { ds.edit { it[K.lock] = on } }
    suspend fun setRelockMinutes(m: Int) { ds.edit { it[K.relock] = m } }
    suspend fun setScreenProtection(on: Boolean) { ds.edit { it[K.secure] = on } }
    suspend fun setTheme(t: ThemeMode) { ds.edit { it[K.theme] = t.name } }
    suspend fun setFundsOnMobile(on: Boolean) { ds.edit { it[K.fundsMobile] = on } }
    suspend fun dismissIncome(key: String) { ds.edit { it[K.dismissed] = (it[K.dismissed] ?: emptySet()) + key } }
    suspend fun setDiscreet(on: Boolean) { ds.edit { it[K.discreet] = on } }
    suspend fun setWidgetValues(on: Boolean) { ds.edit { it[K.widgetValues] = on } }
    suspend fun setDemo(on: Boolean) { ds.edit { it[K.demo] = on } }
    suspend fun setLastBackup(millis: Long) { ds.edit { it[K.lastBackup] = millis } }
    suspend fun setExportWarned() { ds.edit { it[K.exportWarned] = true } }
    suspend fun setBackupReminderMonth(m: String) { ds.edit { it[K.reminderMonth] = m } }
    suspend fun setCarteiraOrder(order: List<String>) { ds.edit { it[K.carteiraOrder] = order.joinToString(",") } }

    /** INV-BR-52: settings that travel in a backup. */
    suspend fun restore(s: Settings) {
        ds.edit {
            it[K.onboarding] = true
            it[K.lock] = s.lockEnabled
            it[K.relock] = s.relockMinutes
            it[K.secure] = s.screenProtection
            it[K.theme] = s.theme.name
            it[K.fundsMobile] = s.fundsOnMobile
            it[K.dismissed] = s.incomeDismissed
            it[K.discreet] = s.discreet
            it[K.widgetValues] = s.widgetValues
            it[K.demo] = s.demo
        }
    }

    /** INV-BR-55: every setting removed. */
    suspend fun clear() { ds.edit { it.clear() } }
}
