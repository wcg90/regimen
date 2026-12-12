package com.regimen.app.data

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.TypeConverters
import com.regimen.app.data.dao.MedLogDao
import com.regimen.app.data.dao.MedScheduleDao
import com.regimen.app.data.dao.MedicationDao
import com.regimen.app.data.entity.MedLog
import com.regimen.app.data.entity.MedSchedule
import com.regimen.app.data.entity.Medication

@Database(
    entities = [
        Medication::class,
        MedSchedule::class,
        MedLog::class
    ],
    version = 1,
    exportSchema = true
)
@TypeConverters(Converters::class)
abstract class RegimenDatabase : RoomDatabase() {
    abstract fun medicationDao(): MedicationDao
    abstract fun medScheduleDao(): MedScheduleDao
    abstract fun medLogDao(): MedLogDao

    companion object {
        @Volatile
        private var instance: RegimenDatabase? = null

        fun getInstance(context: Context): RegimenDatabase {
            return instance ?: synchronized(this) {
                instance ?: Room.databaseBuilder(
                    context.applicationContext,
                    RegimenDatabase::class.java,
                    "regimen.db"
                ).build().also { instance = it }
            }
        }
    }
}
