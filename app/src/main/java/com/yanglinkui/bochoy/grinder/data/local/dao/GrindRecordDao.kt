package com.yanglinkui.bochoy.grinder.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import com.yanglinkui.bochoy.grinder.data.local.entity.GrindRecordEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface GrindRecordDao {
    @Query("SELECT * FROM grind_records ORDER BY startedAt DESC, id ASC")
    fun observeAll(): Flow<List<GrindRecordEntity>>

    @Query("SELECT * FROM grind_records WHERE pending = 1 ORDER BY startedAt DESC, id ASC")
    fun observePending(): Flow<List<GrindRecordEntity>>

    @Query("SELECT * FROM grind_records ORDER BY startedAt DESC, id ASC")
    suspend fun getAll(): List<GrindRecordEntity>

    @Query("SELECT * FROM grind_records WHERE id = :id")
    suspend fun getById(id: String): GrindRecordEntity?

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insert(entity: GrindRecordEntity)

    @Update
    suspend fun update(entity: GrindRecordEntity)

    @Query("DELETE FROM grind_records WHERE id = :id")
    suspend fun deleteById(id: String)
}
