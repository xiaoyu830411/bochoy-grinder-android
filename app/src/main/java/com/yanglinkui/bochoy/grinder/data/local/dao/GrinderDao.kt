package com.yanglinkui.bochoy.grinder.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import com.yanglinkui.bochoy.grinder.data.local.entity.GrinderEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface GrinderDao {
    @Query("SELECT * FROM grinders ORDER BY createdAt ASC")
    fun observeAll(): Flow<List<GrinderEntity>>

    @Query("SELECT * FROM grinders ORDER BY createdAt ASC")
    suspend fun getAll(): List<GrinderEntity>

    @Query("SELECT * FROM grinders WHERE id = :id")
    suspend fun getById(id: String): GrinderEntity?

    @Query("SELECT * FROM grinders WHERE isDefault = 1 LIMIT 1")
    suspend fun getDefault(): GrinderEntity?

    @Query("SELECT COUNT(*) FROM grinders")
    suspend fun count(): Int

    @Query("UPDATE grinders SET isDefault = 0 WHERE isDefault = 1")
    suspend fun clearDefault()

    @Query("UPDATE grinders SET isDefault = 1 WHERE id = :id")
    suspend fun setDefault(id: String)

    @Query("SELECT * FROM grinders WHERE transportAddress = :transportAddress")
    suspend fun getByTransportAddress(transportAddress: String): GrinderEntity?

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insert(entity: GrinderEntity)

    @Update
    suspend fun update(entity: GrinderEntity)

    @Query("DELETE FROM grinders WHERE id = :id")
    suspend fun deleteById(id: String)
}
