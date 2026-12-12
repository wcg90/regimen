package com.regimen.app.data.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import com.regimen.app.data.entity.MedSchedule
import kotlinx.coroutines.flow.Flow

@Dao
interface MedScheduleDao {
    @Query("SELECT * FROM med_schedules ORDER BY timeMinutes ASC, id ASC")
    fun observeAll(): Flow<List<MedSchedule>>

    @Query("SELECT * FROM med_schedules ORDER BY id ASC")
    suspend fun getAll(): List<MedSchedule>

    @Query(
        """
        SELECT s.* FROM med_schedules s
        INNER JOIN medications m ON m.id = s.medId
        WHERE m.isActive = 1 AND m.isPrn = 0
        ORDER BY s.timeMinutes ASC
        """
    )
    suspend fun getActiveSchedules(): List<MedSchedule>

    @Query("SELECT * FROM med_schedules WHERE medId = :medId ORDER BY timeMinutes ASC")
    suspend fun getByMedId(medId: Long): List<MedSchedule>

    @Query("SELECT * FROM med_schedules WHERE id = :id")
    suspend fun getById(id: Long): MedSchedule?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(schedule: MedSchedule): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(schedules: List<MedSchedule>)

    @Update
    suspend fun update(schedule: MedSchedule)

    @Query("DELETE FROM med_schedules WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query("DELETE FROM med_schedules WHERE medId = :medId")
    suspend fun deleteByMedId(medId: Long)

    @Query("DELETE FROM med_schedules")
    suspend fun deleteAll()
}
