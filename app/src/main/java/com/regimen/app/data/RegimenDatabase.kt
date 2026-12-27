package com.regimen.app.data

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.TypeConverters
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import com.regimen.app.data.dao.HabitDao
import com.regimen.app.data.dao.HabitLogDao
import com.regimen.app.data.dao.MedLogDao
import com.regimen.app.data.dao.MedScheduleDao
import com.regimen.app.data.dao.MedicationDao
import com.regimen.app.data.entity.Habit
import com.regimen.app.data.entity.HabitLog
import com.regimen.app.data.entity.MedLog
import com.regimen.app.data.entity.MedSchedule
import com.regimen.app.data.entity.Medication

@Database(
    entities = [
        Medication::class,
        MedSchedule::class,
        MedLog::class,
        Habit::class,
        HabitLog::class
    ],
    version = 7,
    exportSchema = true
)
@TypeConverters(Converters::class)
abstract class RegimenDatabase : RoomDatabase() {
    abstract fun medicationDao(): MedicationDao
    abstract fun medScheduleDao(): MedScheduleDao
    abstract fun medLogDao(): MedLogDao
    abstract fun habitDao(): HabitDao
    abstract fun habitLogDao(): HabitLogDao

    companion object {
        val MIGRATION_1_2: Migration = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `habits` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `name` TEXT NOT NULL,
                        `type` TEXT NOT NULL,
                        `targetValue` REAL,
                        `unit` TEXT,
                        `frequencyType` TEXT NOT NULL,
                        `frequencyTarget` INTEGER NOT NULL,
                        `healthConnectMetric` TEXT NOT NULL,
                        `sortOrder` INTEGER NOT NULL,
                        `isArchived` INTEGER NOT NULL,
                        `createdAt` INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `habit_logs` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `habitId` INTEGER NOT NULL,
                        `dateEpochDay` INTEGER NOT NULL,
                        `value` REAL NOT NULL,
                        `completed` INTEGER NOT NULL,
                        `source` TEXT NOT NULL,
                        `updatedAt` INTEGER NOT NULL,
                        FOREIGN KEY(`habitId`) REFERENCES `habits`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    CREATE UNIQUE INDEX IF NOT EXISTS `index_habit_logs_habitId_dateEpochDay`
                    ON `habit_logs` (`habitId`, `dateEpochDay`)
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    CREATE INDEX IF NOT EXISTS `index_habit_logs_dateEpochDay`
                    ON `habit_logs` (`dateEpochDay`)
                    """.trimIndent()
                )
            }
        }

        val MIGRATION_2_3: Migration = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `habits` ADD COLUMN `reminderTimeMinutes` INTEGER")
            }
        }

        val MIGRATION_3_4: Migration = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `habit_logs` ADD COLUMN `skipped` INTEGER NOT NULL DEFAULT 0")
            }
        }

        val MIGRATION_4_5: Migration = object : Migration(4, 5) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `habits` ADD COLUMN `healthConnectSubtype` TEXT")
                db.execSQL(
                    "ALTER TABLE `habits` ADD COLUMN `comparisonMode` TEXT NOT NULL DEFAULT 'AT_LEAST'"
                )
            }
        }

        val MIGRATION_5_6: Migration = object : Migration(5, 6) {
            override fun migrate(db: SupportSQLiteDatabase) {
                val nowMillis = System.currentTimeMillis()
                db.execSQL("ALTER TABLE `medications` ADD COLUMN `createdAt` INTEGER NOT NULL DEFAULT 0")
                db.execSQL(
                    """
                    UPDATE `medications`
                    SET `createdAt` = COALESCE(
                        (SELECT MIN(`scheduledFor`) FROM `med_logs` WHERE `med_logs`.`medId` = `medications`.`id`),
                        $nowMillis
                    )
                    WHERE `createdAt` <= 0
                    """.trimIndent()
                )
            }
        }

        val MIGRATION_6_7: Migration = object : Migration(6, 7) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `habits` ADD COLUMN `healthConnectSourcePackage` TEXT")
            }
        }

        @Volatile
        private var instance: RegimenDatabase? = null

        fun getInstance(context: Context): RegimenDatabase {
            return instance ?: synchronized(this) {
                instance ?: Room.databaseBuilder(
                    context.applicationContext,
                    RegimenDatabase::class.java,
                    "regimen.db"
                )
                    .addMigrations(
                        MIGRATION_1_2,
                        MIGRATION_2_3,
                        MIGRATION_3_4,
                        MIGRATION_4_5,
                        MIGRATION_5_6,
                        MIGRATION_6_7
                    )
                    .build()
                    .also { instance = it }
            }
        }
    }
}
