package com.regimen.app.data

import androidx.room.TypeConverter
import com.regimen.app.data.model.Glp1Compound
import com.regimen.app.data.model.Glp1SupplyType
import com.regimen.app.data.model.Glp1VialStatus
import com.regimen.app.data.model.HabitComparisonMode
import com.regimen.app.data.model.HabitFrequencyType
import com.regimen.app.data.model.HabitLogSource
import com.regimen.app.data.model.HabitType
import com.regimen.app.data.model.HealthConnectMetric
import com.regimen.app.data.model.InjectionPain
import com.regimen.app.data.model.InjectionSite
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

    @TypeConverter
    fun fromGlp1Compound(value: Glp1Compound): String = value.name

    @TypeConverter
    fun toGlp1Compound(value: String): Glp1Compound = Glp1Compound.fromRaw(value)

    @TypeConverter
    fun fromInjectionSite(value: InjectionSite?): String? = value?.name

    @TypeConverter
    fun toInjectionSite(value: String?): InjectionSite? = value?.let { InjectionSite.fromRaw(it) }

    @TypeConverter
    fun fromInjectionPain(value: InjectionPain?): String? = value?.name

    @TypeConverter
    fun toInjectionPain(value: String?): InjectionPain? = value?.let { InjectionPain.fromRaw(it) }

    @TypeConverter
    fun fromGlp1SupplyType(value: Glp1SupplyType): String = value.name

    @TypeConverter
    fun toGlp1SupplyType(value: String): Glp1SupplyType = Glp1SupplyType.fromRaw(value)

    @TypeConverter
    fun fromGlp1VialStatus(value: Glp1VialStatus): String = value.name

    @TypeConverter
    fun toGlp1VialStatus(value: String): Glp1VialStatus = Glp1VialStatus.fromRaw(value)
}
