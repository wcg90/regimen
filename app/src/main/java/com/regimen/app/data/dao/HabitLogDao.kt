package com.regimen.app.data.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import com.regimen.app.data.entity.HabitLog
import kotlinx.coroutines.flow.Flow

@Dao
interface HabitLogDao {
    @Query("SELECT * FROM habit_logs WHERE dateEpochDay >= :startEpochDay ORDER BY dateEpochDay ASC")
    fun observeLogsFrom(startEpochDay: Long): Flow<List<HabitLog>>

    @Query("SELECT * FROM habit_logs WHERE habitId = :habitId ORDER BY dateEpochDay ASC")
    fun observeLogsForHabit(habitId: Long): Flow<List<HabitLog>>

    @Query("SELECT COUNT(*) FROM habit_logs")
    fun observeAllCount(): Flow<Int>

    @Query("SELECT * FROM habit_logs ORDER BY id ASC")
    suspend fun getAll(): List<HabitLog>

    @Query("SELECT * FROM habit_logs WHERE habitId = :habitId AND dateEpochDay = :dateEpochDay LIMIT 1")
    suspend fun getByHabitAndDate(habitId: Long, dateEpochDay: Long): HabitLog?

    @Query("SELECT * FROM habit_logs WHERE habitId = :habitId AND dateEpochDay BETWEEN :startEpochDay AND :endEpochDay ORDER BY dateEpochDay ASC")
    suspend fun getLogsForHabitInRange(habitId: Long, startEpochDay: Long, endEpochDay: Long): List<HabitLog>

    @Query("SELECT * FROM habit_logs WHERE dateEpochDay BETWEEN :startEpochDay AND :endEpochDay ORDER BY dateEpochDay ASC")
    suspend fun getLogsInRange(startEpochDay: Long, endEpochDay: Long): List<HabitLog>

    @Query("SELECT MIN(dateEpochDay) FROM habit_logs WHERE habitId = :habitId AND source = 'HEALTH_CONNECT' AND skipped = 0")
    suspend fun getEarliestHealthConnectEpochDay(habitId: Long): Long?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(log: HabitLog): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(logs: List<HabitLog>)

    @Update
    suspend fun update(log: HabitLog)

    @Query("DELETE FROM habit_logs WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query("DELETE FROM habit_logs")
    suspend fun deleteAll()
}
