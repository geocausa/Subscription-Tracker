package com.outflow.data

import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit

data class AppSettings(
    val defaultCurrency: String = "£",
    val defaultReminderMinutes: Int = 1440,
    val defaultReminderHour: Int = 9,
    val defaultReminderMinute: Int = 0,
    val ringtoneUri: String? = null,
    val vibrationPattern: VibrationPattern = VibrationPattern.SHORT,
    val appTheme: AppTheme = AppTheme.MIDNIGHT_BLUE,
    val language: AppLanguage = AppLanguage.ENGLISH,
    val onboardingCompleted: Boolean = false,
    val lastBackupAt: String? = null,
    // Phase 6: user-controlled, off by default so we don't nag without consent
    val backupRemindersEnabled: Boolean = false
)

enum class AppTheme(val storageValue: String) {
    MIDNIGHT_BLUE("midnight_blue"),
    CLASSIC_MINIMALIST("classic_minimalist"),
    LIQUID_GLASS("liquid_glass");

    companion object {
        fun fromStorage(value: String?): AppTheme =
            entries.firstOrNull { it.storageValue == value } ?: MIDNIGHT_BLUE
    }
}

enum class AppLanguage(val storageValue: String, val flag: String) {
    ENGLISH("en", "🇬🇧"),
    SPANISH("es", "🇪🇸"),
    FRENCH("fr", "🇫🇷"),
    GERMAN("de", "🇩🇪"),
    ITALIAN("it", "🇮🇹"),
    ROMANIAN("ro", "🇷🇴");

    companion object {
        fun fromStorage(value: String?): AppLanguage =
            entries.firstOrNull { it.storageValue == value } ?: ENGLISH
    }
}

enum class VibrationPattern(val storageValue: String, val timings: LongArray) {
    OFF("off", longArrayOf(0)),
    SHORT("short", longArrayOf(0, 180)),
    LONG("long", longArrayOf(0, 450)),
    PULSE("pulse", longArrayOf(0, 180, 120, 180, 120, 180)),
    DOUBLE_PULSE("double_pulse", longArrayOf(0, 150, 100, 250));

    companion object {
        fun fromStorage(value: String?): VibrationPattern =
            entries.firstOrNull { it.storageValue == value } ?: SHORT
    }
}

class PreferenceManager(context: Context, preferenceFile: String = "outflow_prefs") {
    private val prefs: SharedPreferences =
        context.getSharedPreferences(preferenceFile, Context.MODE_PRIVATE)

    companion object {
        private const val KEY_DEFAULT_CURRENCY = "default_currency"
        private const val KEY_DEFAULT_REMINDER = "default_reminder"
        private const val KEY_DEFAULT_REMINDER_HOUR = "default_reminder_hour"
        private const val KEY_DEFAULT_REMINDER_MINUTE = "default_reminder_minute"
        private const val KEY_RINGTONE_URI = "ringtone_uri"
        private const val KEY_VIBRATION_PATTERN = "vibration_pattern"
        private const val KEY_THEME = "theme"
        private const val KEY_LANGUAGE = "language"
        private const val KEY_ONBOARDING_COMPLETED = "onboarding_completed"
        private const val KEY_LAST_BACKUP_AT = "last_backup_at"
        private const val KEY_BACKUP_REMINDERS_ENABLED = "backup_reminders_enabled"
    }

    fun getSettings(): AppSettings = AppSettings(
        defaultCurrency = prefs.getString(KEY_DEFAULT_CURRENCY, "£") ?: "£",
        defaultReminderMinutes = prefs.getInt(KEY_DEFAULT_REMINDER, 1440),
        defaultReminderHour = prefs.getInt(KEY_DEFAULT_REMINDER_HOUR, 9),
        defaultReminderMinute = prefs.getInt(KEY_DEFAULT_REMINDER_MINUTE, 0),
        ringtoneUri = prefs.getString(KEY_RINGTONE_URI, null),
        vibrationPattern = VibrationPattern.fromStorage(
            prefs.getString(KEY_VIBRATION_PATTERN, VibrationPattern.SHORT.storageValue)
        ),
        appTheme = AppTheme.fromStorage(prefs.getString(KEY_THEME, AppTheme.MIDNIGHT_BLUE.storageValue)),
        language = AppLanguage.fromStorage(prefs.getString(KEY_LANGUAGE, AppLanguage.ENGLISH.storageValue)),
        onboardingCompleted = prefs.getBoolean(KEY_ONBOARDING_COMPLETED, false),
        lastBackupAt = prefs.getString(KEY_LAST_BACKUP_AT, null),
        backupRemindersEnabled = prefs.getBoolean(KEY_BACKUP_REMINDERS_ENABLED, false)
    )

    /** One synchronous preference commit; caller can detect a failed write. */
    internal fun replaceSettings(value: AppSettings): Boolean = prefs.edit()
        .putString(KEY_DEFAULT_CURRENCY, value.defaultCurrency)
        .putInt(KEY_DEFAULT_REMINDER, value.defaultReminderMinutes)
        .putInt(KEY_DEFAULT_REMINDER_HOUR, value.defaultReminderHour)
        .putInt(KEY_DEFAULT_REMINDER_MINUTE, value.defaultReminderMinute)
        .putString(KEY_RINGTONE_URI, value.ringtoneUri)
        .putString(KEY_VIBRATION_PATTERN, value.vibrationPattern.storageValue)
        .putString(KEY_THEME, value.appTheme.storageValue)
        .putString(KEY_LANGUAGE, value.language.storageValue)
        .putBoolean(KEY_ONBOARDING_COMPLETED, value.onboardingCompleted)
        .putString(KEY_LAST_BACKUP_AT, value.lastBackupAt)
        .putBoolean(KEY_BACKUP_REMINDERS_ENABLED, value.backupRemindersEnabled)
        .commit()

    fun setDefaultCurrency(value: String) {
        prefs.edit { putString(KEY_DEFAULT_CURRENCY, value) }
    }

    fun setDefaultReminder(value: Int) {
        prefs.edit { putInt(KEY_DEFAULT_REMINDER, value) }
    }

    fun setDefaultReminderTime(hour: Int, minute: Int) {
        prefs.edit {
            putInt(KEY_DEFAULT_REMINDER_HOUR, hour)
            putInt(KEY_DEFAULT_REMINDER_MINUTE, minute)
        }
    }

    fun setRingtoneUri(value: String?) {
        prefs.edit { putString(KEY_RINGTONE_URI, value) }
    }

    fun setVibrationPattern(value: VibrationPattern) {
        prefs.edit { putString(KEY_VIBRATION_PATTERN, value.storageValue) }
    }

    fun setTheme(value: AppTheme) {
        prefs.edit { putString(KEY_THEME, value.storageValue) }
    }

    fun setLanguage(value: AppLanguage) {
        prefs.edit { putString(KEY_LANGUAGE, value.storageValue) }
    }

    fun setOnboardingCompleted(value: Boolean) {
        prefs.edit { putBoolean(KEY_ONBOARDING_COMPLETED, value) }
    }

    fun setLastBackupAt(value: String) {
        prefs.edit { putString(KEY_LAST_BACKUP_AT, value) }
    }

    fun setBackupRemindersEnabled(value: Boolean) {
        prefs.edit { putBoolean(KEY_BACKUP_REMINDERS_ENABLED, value) }
    }

    fun getLanguage(): AppLanguage =
        AppLanguage.fromStorage(prefs.getString(KEY_LANGUAGE, AppLanguage.ENGLISH.storageValue))

    fun isBackupRemindersEnabled(): Boolean =
        prefs.getBoolean(KEY_BACKUP_REMINDERS_ENABLED, false)
}
