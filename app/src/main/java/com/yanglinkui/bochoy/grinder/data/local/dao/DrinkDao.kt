package com.yanglinkui.bochoy.grinder.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import com.yanglinkui.bochoy.grinder.data.local.entity.DrinkEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface DrinkDao {
    @Query("SELECT * FROM drinks ORDER BY sortOrder ASC")
    fun observeAll(): Flow<List<DrinkEntity>>

    @Query("SELECT * FROM drinks ORDER BY sortOrder ASC")
    suspend fun getAll(): List<DrinkEntity>

    @Query("SELECT * FROM drinks WHERE id = :id")
    suspend fun getById(id: String): DrinkEntity?

    @Query("SELECT COALESCE(MAX(sortOrder), -1) FROM drinks")
    suspend fun maxSortOrder(): Int

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insert(entity: DrinkEntity)

    @Update
    suspend fun update(entity: DrinkEntity)

    @Query("UPDATE drinks SET sortOrder = :sortOrder WHERE id = :id")
    suspend fun updateSortOrder(id: String, sortOrder: Int)

    @Query("DELETE FROM drinks WHERE id = :id")
    suspend fun deleteById(id: String)
}
