package com.regimen.app.data

import androidx.room.TypeConverter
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
}
