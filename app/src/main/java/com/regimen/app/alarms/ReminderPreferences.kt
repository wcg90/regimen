package com.regimen.app.alarms

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.regimen.app.data.model.TimeBlock
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

private val Context.reminderDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "regimen_reminder_prefs"
)

data class ReminderSettings(
    val snoozeMinutes: Int = DEFAULT_SNOOZE_MINUTES,
    val morningTimeMinutes: Int = DEFAULT_MORNING_MINUTES,
    val afternoonTimeMinutes: Int = DEFAULT_AFTERNOON_MINUTES,
    val eveningTimeMinutes: Int = DEFAULT_EVENING_MINUTES,
    val bedtimeTimeMinutes: Int = DEFAULT_BEDTIME_MINUTES,
    val sedentaryNudgeEnabled: Boolean = false,
    val sedentaryNudgeStartHour: Int = SedentaryNudgePolicy.DEFAULT_START_HOUR,
    val sedentaryNudgeEndHour: Int = SedentaryNudgePolicy.DEFAULT_END_HOUR,
    val sedentaryNudgeThresholdHours: Int = SedentaryNudgePolicy.DEFAULT_MIN_INACTIVE_HOURS
) {
    fun defaultMinutesFor(block: TimeBlock): Int = when (block) {
        TimeBlock.MORNING -> morningTimeMinutes
        TimeBlock.AFTERNOON -> afternoonTimeMinutes
        TimeBlock.EVENING -> eveningTimeMinutes
        TimeBlock.BEDTIME -> bedtimeTimeMinutes
    }

    fun matchingPresetBlock(timeMinutes: Int): TimeBlock? {
        val safe = timeMinutes.coerceIn(0, 1439)
        return TimeBlock.entries.firstOrNull { defaultMinutesFor(it) == safe }
    }

    fun deriveTimeBlock(timeMinutes: Int): TimeBlock {
        val safe = timeMinutes.coerceIn(0, 1439)
        matchingPresetBlock(safe)?.let { return it }
        return when {
            safe < 12 * 60 -> TimeBlock.MORNING
            safe < 17 * 60 -> TimeBlock.AFTERNOON
            safe < 21 * 60 -> TimeBlock.EVENING
            else -> TimeBlock.BEDTIME
        }
    }

    companion object {
        const val DEFAULT_SNOOZE_MINUTES = 15
        const val DEFAULT_MORNING_MINUTES = 8 * 60 + 30   // 8:30 AM (510)
        const val DEFAULT_AFTERNOON_MINUTES = 13 * 60     // 1:00 PM (780)
        const val DEFAULT_EVENING_MINUTES = 18 * 60       // 6:00 PM (1080)
        const val DEFAULT_BEDTIME_MINUTES = 22 * 60       // 10:00 PM (1320)

        val ALLOWED_SNOOZE_OPTIONS: List<Int> = listOf(5, 10, 15, 30, 60)

        fun sanitizeSnoozeMinutes(minutes: Int?): Int {
            return if (minutes != null && minutes in ALLOWED_SNOOZE_OPTIONS) {
                minutes
            } else {
                DEFAULT_SNOOZE_MINUTES
            }
        }
    }
}

class ReminderPreferences(context: Context) {
    private val dataStore = context.applicationContext.reminderDataStore

    val settingsFlow: Flow<ReminderSettings> = dataStore.data.map { prefs ->
        ReminderSettings(
            snoozeMinutes = ReminderSettings.sanitizeSnoozeMinutes(prefs[KEY_SNOOZE_MINUTES]),
            morningTimeMinutes = (prefs[KEY_MORNING_MINUTES] ?: ReminderSettings.DEFAULT_MORNING_MINUTES)
                .coerceIn(0, 1439),
            afternoonTimeMinutes = (prefs[KEY_AFTERNOON_MINUTES] ?: ReminderSettings.DEFAULT_AFTERNOON_MINUTES)
                .coerceIn(0, 1439),
            eveningTimeMinutes = (prefs[KEY_EVENING_MINUTES] ?: ReminderSettings.DEFAULT_EVENING_MINUTES)
                .coerceIn(0, 1439),
            bedtimeTimeMinutes = (prefs[KEY_BEDTIME_MINUTES] ?: ReminderSettings.DEFAULT_BEDTIME_MINUTES)
                .coerceIn(0, 1439),
            sedentaryNudgeEnabled = prefs[KEY_SEDENTARY_NUDGE_ENABLED] ?: false,
            sedentaryNudgeStartHour = (prefs[KEY_SEDENTARY_NUDGE_START_HOUR]
                ?: SedentaryNudgePolicy.DEFAULT_START_HOUR).coerceIn(5, 18),
            sedentaryNudgeEndHour = (prefs[KEY_SEDENTARY_NUDGE_END_HOUR]
                ?: SedentaryNudgePolicy.DEFAULT_END_HOUR).coerceIn(6, 23),
            sedentaryNudgeThresholdHours = SedentaryNudgePolicy.sanitizeThresholdHours(
                prefs[KEY_SEDENTARY_NUDGE_THRESHOLD_HOURS]
            )
        )
    }

    suspend fun getSettings(): ReminderSettings = settingsFlow.first()

    suspend fun setSnoozeMinutes(minutes: Int) {
        val sanitized = ReminderSettings.sanitizeSnoozeMinutes(minutes)
        dataStore.edit { prefs ->
            prefs[KEY_SNOOZE_MINUTES] = sanitized
        }
    }

    suspend fun setDefaultTimeForBlock(block: TimeBlock, timeMinutes: Int) {
        val safeMinutes = timeMinutes.coerceIn(0, 1439)
        val key = when (block) {
            TimeBlock.MORNING -> KEY_MORNING_MINUTES
            TimeBlock.AFTERNOON -> KEY_AFTERNOON_MINUTES
            TimeBlock.EVENING -> KEY_EVENING_MINUTES
            TimeBlock.BEDTIME -> KEY_BEDTIME_MINUTES
        }
        dataStore.edit { prefs ->
            prefs[key] = safeMinutes
        }
    }

    suspend fun getSlotSnoozeCount(
        dateEpochDay: Long,
        timeBlock: TimeBlock,
        timeMinutes: Int
    ): Int {
        val key = intPreferencesKey(SlotSnoozePolicy.keyName(dateEpochDay, timeBlock, timeMinutes))
        return dataStore.data.first()[key] ?: 0
    }

    suspend fun incrementSlotSnoozeCount(
        dateEpochDay: Long,
        timeBlock: TimeBlock,
        timeMinutes: Int
    ): Int {
        val targetKey = intPreferencesKey(SlotSnoozePolicy.keyName(dateEpochDay, timeBlock, timeMinutes))
        var updatedCount = 0
        dataStore.edit { prefs ->
            val staleKeys = prefs.asMap().keys.filter { key ->
                SlotSnoozePolicy.isStaleKey(key.name, currentEpochDay = dateEpochDay)
            }
            for (staleKey in staleKeys) {
                prefs.remove(staleKey)
            }
            updatedCount = (prefs[targetKey] ?: 0) + 1
            prefs[targetKey] = updatedCount
        }
        return updatedCount
    }

    suspend fun clearSlotSnoozeCount(
        dateEpochDay: Long,
        timeBlock: TimeBlock,
        timeMinutes: Int
    ) {
        val key = intPreferencesKey(SlotSnoozePolicy.keyName(dateEpochDay, timeBlock, timeMinutes))
        dataStore.edit { prefs ->
            prefs.remove(key)
        }
    }

    suspend fun getHabitSnoozeCount(dateEpochDay: Long, habitId: Long): Int {
        val key = intPreferencesKey(HabitSnoozePolicy.keyName(dateEpochDay, habitId))
        return dataStore.data.first()[key] ?: 0
    }

    suspend fun incrementHabitSnoozeCount(dateEpochDay: Long, habitId: Long): Int {
        val targetKey = intPreferencesKey(HabitSnoozePolicy.keyName(dateEpochDay, habitId))
        var updatedCount = 0
        dataStore.edit { prefs ->
            val staleKeys = prefs.asMap().keys.filter { key ->
                HabitSnoozePolicy.isStaleKey(key.name, currentEpochDay = dateEpochDay)
            }
            for (staleKey in staleKeys) {
                prefs.remove(staleKey)
            }
            updatedCount = (prefs[targetKey] ?: 0) + 1
            prefs[targetKey] = updatedCount
        }
        return updatedCount
    }

    suspend fun clearHabitSnoozeCount(dateEpochDay: Long, habitId: Long) {
        val key = intPreferencesKey(HabitSnoozePolicy.keyName(dateEpochDay, habitId))
        dataStore.edit { prefs ->
            prefs.remove(key)
        }
    }

    suspend fun getHabitSlotSnoozeCount(
        dateEpochDay: Long,
        timeBlock: TimeBlock,
        timeMinutes: Int
    ): Int {
        val key = intPreferencesKey(HabitSlotSnoozePolicy.keyName(dateEpochDay, timeBlock, timeMinutes))
        return dataStore.data.first()[key] ?: 0
    }

    suspend fun incrementHabitSlotSnoozeCount(
        dateEpochDay: Long,
        timeBlock: TimeBlock,
        timeMinutes: Int
    ): Int {
        val targetKey = intPreferencesKey(HabitSlotSnoozePolicy.keyName(dateEpochDay, timeBlock, timeMinutes))
        var updatedCount = 0
        dataStore.edit { prefs ->
            val staleKeys = prefs.asMap().keys.filter { key ->
                HabitSlotSnoozePolicy.isStaleKey(key.name, currentEpochDay = dateEpochDay) ||
                    HabitSnoozePolicy.isStaleKey(key.name, currentEpochDay = dateEpochDay)
            }
            for (staleKey in staleKeys) {
                prefs.remove(staleKey)
            }
            updatedCount = (prefs[targetKey] ?: 0) + 1
            prefs[targetKey] = updatedCount
        }
        return updatedCount
    }

    suspend fun clearHabitSlotSnoozeCount(
        dateEpochDay: Long,
        timeBlock: TimeBlock,
        timeMinutes: Int
    ) {
        val key = intPreferencesKey(HabitSlotSnoozePolicy.keyName(dateEpochDay, timeBlock, timeMinutes))
        dataStore.edit { prefs ->
            prefs.remove(key)
        }
    }

    suspend fun getAlertedLowSupplyMedIds(): Set<Long> {
        val raw = dataStore.data.first()[KEY_ALERTED_LOW_SUPPLY_MED_IDS].orEmpty()
        return raw.mapNotNull { it.toLongOrNull() }.toSet()
    }

    suspend fun setAlertedLowSupplyMedIds(ids: Set<Long>) {
        dataStore.edit { prefs ->
            if (ids.isEmpty()) {
                prefs.remove(KEY_ALERTED_LOW_SUPPLY_MED_IDS)
            } else {
                prefs[KEY_ALERTED_LOW_SUPPLY_MED_IDS] = ids.map { it.toString() }.toSet()
            }
        }
    }

    suspend fun setSedentaryNudgeEnabled(enabled: Boolean) {
        dataStore.edit { prefs ->
            prefs[KEY_SEDENTARY_NUDGE_ENABLED] = enabled
        }
    }

    suspend fun setSedentaryNudgeWindow(startHour: Int, endHour: Int) {
        val safeStart = startHour.coerceIn(5, 18)
        val safeEnd = endHour.coerceIn(safeStart + 1, 23)
        dataStore.edit { prefs ->
            prefs[KEY_SEDENTARY_NUDGE_START_HOUR] = safeStart
            prefs[KEY_SEDENTARY_NUDGE_END_HOUR] = safeEnd
        }
    }

    suspend fun setSedentaryNudgeThresholdHours(hours: Int) {
        dataStore.edit { prefs ->
            prefs[KEY_SEDENTARY_NUDGE_THRESHOLD_HOURS] = SedentaryNudgePolicy.sanitizeThresholdHours(hours)
        }
    }

    suspend fun getLastSedentaryNudgeEpochMs(): Long {
        return dataStore.data.first()[KEY_LAST_SEDENTARY_NUDGE_EPOCH_MS] ?: 0L
    }

    suspend fun setLastSedentaryNudgeEpochMs(epochMs: Long) {
        dataStore.edit { prefs ->
            prefs[KEY_LAST_SEDENTARY_NUDGE_EPOCH_MS] = epochMs
        }
    }

    companion object {
        private val KEY_SNOOZE_MINUTES = intPreferencesKey("snooze_minutes")
        private val KEY_MORNING_MINUTES = intPreferencesKey("morning_time_minutes")
        private val KEY_AFTERNOON_MINUTES = intPreferencesKey("afternoon_time_minutes")
        private val KEY_EVENING_MINUTES = intPreferencesKey("evening_time_minutes")
        private val KEY_BEDTIME_MINUTES = intPreferencesKey("bedtime_time_minutes")
        private val KEY_ALERTED_LOW_SUPPLY_MED_IDS = stringSetPreferencesKey("low_supply_alerted_med_ids")
        private val KEY_SEDENTARY_NUDGE_ENABLED = booleanPreferencesKey("sedentary_nudge_enabled")
        private val KEY_SEDENTARY_NUDGE_START_HOUR = intPreferencesKey("sedentary_nudge_start_hour")
        private val KEY_SEDENTARY_NUDGE_END_HOUR = intPreferencesKey("sedentary_nudge_end_hour")
        private val KEY_SEDENTARY_NUDGE_THRESHOLD_HOURS = intPreferencesKey("sedentary_nudge_threshold_hours")
        private val KEY_LAST_SEDENTARY_NUDGE_EPOCH_MS = longPreferencesKey("last_sedentary_nudge_epoch_ms")
    }
}
