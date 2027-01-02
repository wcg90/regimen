package com.regimen.app.data.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import com.regimen.app.data.entity.Glp1Shot
import com.regimen.app.data.entity.Glp1ShotVialUsage
import com.regimen.app.data.entity.Glp1Vial
import kotlinx.coroutines.flow.Flow

@Dao
interface Glp1Dao {
    // Vials
    @Query("SELECT * FROM glp1_vials ORDER BY id ASC")
    fun observeAllVials(): Flow<List<Glp1Vial>>

    @Query("SELECT * FROM glp1_vials ORDER BY id ASC")
    suspend fun getAllVials(): List<Glp1Vial>

    @Query("SELECT * FROM glp1_vials WHERE id = :id")
    suspend fun getVialById(id: Long): Glp1Vial?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertVial(vial: Glp1Vial): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAllVials(vials: List<Glp1Vial>): List<Long>

    @Update
    suspend fun updateVial(vial: Glp1Vial)

    @Query("DELETE FROM glp1_vials WHERE id = :id")
    suspend fun deleteVialById(id: Long)

    @Query("DELETE FROM glp1_vials")
    suspend fun deleteAllVials()

    // Shots (all-time, no 12-month cap)
    @Query("SELECT * FROM glp1_shots ORDER BY loggedAt DESC, id DESC")
    fun observeAllShots(): Flow<List<Glp1Shot>>

    @Query("SELECT * FROM glp1_shots ORDER BY loggedAt ASC, id ASC")
    suspend fun getAllShots(): List<Glp1Shot>

    @Query("SELECT * FROM glp1_shots WHERE id = :id")
    suspend fun getShotById(id: Long): Glp1Shot?

    @Query("SELECT * FROM glp1_shots WHERE linkedMedLogId = :medLogId LIMIT 1")
    suspend fun getShotByLinkedMedLogId(medLogId: Long): Glp1Shot?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertShot(shot: Glp1Shot): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAllShots(shots: List<Glp1Shot>): List<Long>

    @Update
    suspend fun updateShot(shot: Glp1Shot)

    @Query("DELETE FROM glp1_shots WHERE id = :id")
    suspend fun deleteShotById(id: Long)

    @Query("DELETE FROM glp1_shots")
    suspend fun deleteAllShots()

    // Shot-Vial Usages
    @Query("SELECT * FROM glp1_shot_vial_usages ORDER BY id ASC")
    fun observeAllShotVialUsages(): Flow<List<Glp1ShotVialUsage>>

    @Query("SELECT * FROM glp1_shot_vial_usages ORDER BY id ASC")
    suspend fun getAllShotVialUsages(): List<Glp1ShotVialUsage>

    @Query("SELECT * FROM glp1_shot_vial_usages WHERE shotId = :shotId ORDER BY id ASC")
    suspend fun getUsagesForShot(shotId: Long): List<Glp1ShotVialUsage>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertUsage(usage: Glp1ShotVialUsage): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAllUsages(usages: List<Glp1ShotVialUsage>)

    @Query("DELETE FROM glp1_shot_vial_usages WHERE shotId = :shotId")
    suspend fun deleteUsagesForShot(shotId: Long)

    @Query("DELETE FROM glp1_shot_vial_usages")
    suspend fun deleteAllUsages()
}
