package com.regimen.app.backup

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

private val Context.autoBackupDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "regimen_auto_backup_prefs"
)

data class AutoBackupSettings(
    val autoBackupEnabled: Boolean = false,
    val autoBackupUri: String? = null,
    val autoBackupDisplayName: String? = null,
    val autoBackupHour: Int = 10,
    val autoBackupMinute: Int = 0,
    val lastAutoBackupAt: Long? = null,
    val lastAutoBackupError: String? = null
)

class AutoBackupPreferences(context: Context) {
    private val dataStore = context.applicationContext.autoBackupDataStore

    val settingsFlow: Flow<AutoBackupSettings> = dataStore.data.map { prefs ->
        AutoBackupSettings(
            autoBackupEnabled = prefs[KEY_ENABLED] ?: false,
            autoBackupUri = prefs[KEY_URI],
            autoBackupDisplayName = prefs[KEY_DISPLAY_NAME],
            autoBackupHour = (prefs[KEY_HOUR] ?: 10).coerceIn(0, 23),
            autoBackupMinute = (prefs[KEY_MINUTE] ?: 0).coerceIn(0, 59),
            lastAutoBackupAt = prefs[KEY_LAST_BACKUP_AT],
            lastAutoBackupError = prefs[KEY_LAST_BACKUP_ERROR]
        )
    }

    suspend fun getSettings(): AutoBackupSettings = settingsFlow.first()

    suspend fun setEnabled(enabled: Boolean) {
        dataStore.edit { prefs ->
            prefs[KEY_ENABLED] = enabled
        }
    }

    suspend fun setTargetFile(uri: String, displayName: String) {
        dataStore.edit { prefs ->
            prefs[KEY_URI] = uri
            prefs[KEY_DISPLAY_NAME] = displayName
            prefs.remove(KEY_LAST_BACKUP_ERROR)
        }
    }

    suspend fun setScheduleTime(hour: Int, minute: Int) {
        dataStore.edit { prefs ->
            prefs[KEY_HOUR] = hour.coerceIn(0, 23)
            prefs[KEY_MINUTE] = minute.coerceIn(0, 59)
        }
    }

    suspend fun recordSuccess(timestampMillis: Long) {
        dataStore.edit { prefs ->
            prefs[KEY_LAST_BACKUP_AT] = timestampMillis
            prefs.remove(KEY_LAST_BACKUP_ERROR)
        }
    }

    suspend fun recordError(message: String) {
        dataStore.edit { prefs ->
            prefs[KEY_LAST_BACKUP_ERROR] = message
        }
    }

    companion object {
        private val KEY_ENABLED = booleanPreferencesKey("auto_backup_enabled")
        private val KEY_URI = stringPreferencesKey("auto_backup_uri")
        private val KEY_DISPLAY_NAME = stringPreferencesKey("auto_backup_display_name")
        private val KEY_HOUR = intPreferencesKey("auto_backup_hour")
        private val KEY_MINUTE = intPreferencesKey("auto_backup_minute")
        private val KEY_LAST_BACKUP_AT = longPreferencesKey("last_auto_backup_at")
        private val KEY_LAST_BACKUP_ERROR = stringPreferencesKey("last_auto_backup_error")
    }
}
