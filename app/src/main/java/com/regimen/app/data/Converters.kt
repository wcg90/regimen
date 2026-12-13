package com.regimen.app.data

import androidx.room.TypeConverter
import com.regimen.app.data.model.HabitComparisonMode
import com.regimen.app.data.model.HabitFrequencyType
import com.regimen.app.data.model.HabitLogSource
import com.regimen.app.data.model.HabitType
import com.regimen.app.data.model.HealthConnectMetric
import com.regimen.app.data.model.MedLogStatus
import com.regimen.app.data.model.TimeBlock

class Converters {
    @TypeConverter
    fun fromTimeBlock(value: TimeBlock): String = value.name

    @TypeConverter
    fun toTimeBlock(value: String): TimeBlock = TimeBlock.valueOf(value)

    @TypeConverter
    fun fromMedLogStatus(value: MedLogStatus): String = value.name

    @TypeConverter
    fun toMedLogStatus(value: String): MedLogStatus = MedLogStatus.valueOf(value)

    @TypeConverter
    fun fromHabitType(value: HabitType): String = value.name

    @TypeConverter
    fun toHabitType(value: String): HabitType = HabitType.valueOf(value)

    @TypeConverter
    fun fromHabitFrequencyType(value: HabitFrequencyType): String = value.name

    @TypeConverter
    fun toHabitFrequencyType(value: String): HabitFrequencyType = HabitFrequencyType.valueOf(value)

    @TypeConverter
    fun fromHealthConnectMetric(value: HealthConnectMetric): String = value.name

    @TypeConverter
    fun toHealthConnectMetric(value: String): HealthConnectMetric =
        HealthConnectMetric.valueOf(value)

    @TypeConverter
    fun fromHabitLogSource(value: HabitLogSource): String = value.name

    @TypeConverter
    fun toHabitLogSource(value: String): HabitLogSource = HabitLogSource.valueOf(value)

    @TypeConverter
    fun fromHabitComparisonMode(value: HabitComparisonMode): String = value.name

    @TypeConverter
    fun toHabitComparisonMode(value: String): HabitComparisonMode =
        HabitComparisonMode.fromRaw(value)
}
