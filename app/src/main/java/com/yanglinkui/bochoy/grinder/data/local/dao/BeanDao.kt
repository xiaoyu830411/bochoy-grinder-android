package com.yanglinkui.bochoy.grinder.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import com.yanglinkui.bochoy.grinder.data.local.entity.BeanEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface BeanDao {
    @Query("SELECT * FROM beans ORDER BY isFinished ASC, createdAt ASC")
    fun observeAll(): Flow<List<BeanEntity>>

    @Query("SELECT * FROM beans ORDER BY isFinished ASC, createdAt ASC")
    suspend fun getAll(): List<BeanEntity>

    @Query("SELECT * FROM beans WHERE id = :id")
    suspend fun getById(id: String): BeanEntity?

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insert(entity: BeanEntity)

    @Update
    suspend fun update(entity: BeanEntity)

    @Query("DELETE FROM beans WHERE id = :id")
    suspend fun deleteById(id: String)
}
