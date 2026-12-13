package com.regimen.app.data.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import com.regimen.app.data.entity.MedLog
import kotlinx.coroutines.flow.Flow

@Dao
interface MedLogDao {
    @Query("SELECT * FROM med_logs WHERE scheduledFor >= :startMillis AND scheduledFor < :endMillis ORDER BY loggedAt DESC")
    fun observeLogsInRange(startMillis: Long, endMillis: Long): Flow<List<MedLog>>

    @Query("SELECT COUNT(*) FROM med_logs")
    fun observeAllCount(): Flow<Int>

    @Query("SELECT * FROM med_logs ORDER BY id ASC")
    suspend fun getAll(): List<MedLog>

    @Query(
        """
        SELECT * FROM med_logs
        WHERE scheduleId = :scheduleId
          AND scheduledFor >= :startMillis
          AND scheduledFor < :endMillis
        ORDER BY loggedAt DESC
        LIMIT 1
        """
    )
    suspend fun getLogForScheduleInRange(
        scheduleId: Long,
        startMillis: Long,
        endMillis: Long
    ): MedLog?

    @Query(
        """
        SELECT * FROM med_logs
        WHERE scheduleId = :scheduleId
          AND scheduledFor >= :startMillis
          AND scheduledFor < :endMillis
        ORDER BY loggedAt DESC
        """
    )
    suspend fun getLogsForScheduleInRange(
        scheduleId: Long,
        startMillis: Long,
        endMillis: Long
    ): List<MedLog>

    @Query("SELECT * FROM med_logs WHERE scheduledFor >= :startMillis AND scheduledFor < :endMillis ORDER BY loggedAt DESC")
    suspend fun getLogsInRange(startMillis: Long, endMillis: Long): List<MedLog>

    @Query("SELECT * FROM med_logs WHERE id = :id")
    suspend fun getById(id: Long): MedLog?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(log: MedLog): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(logs: List<MedLog>)

    @Update
    suspend fun update(log: MedLog)

    @Query("DELETE FROM med_logs WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query("DELETE FROM med_logs")
    suspend fun deleteAll()
}
