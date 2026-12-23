package com.yanglinkui.bochoy.grinder.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import com.yanglinkui.bochoy.grinder.data.local.entity.GrindProfileEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface GrindProfileDao {
    @Query("SELECT * FROM grind_profiles ORDER BY createdAt ASC")
    fun observeAll(): Flow<List<GrindProfileEntity>>

    @Query("SELECT * FROM grind_profiles WHERE drinkId = :drinkId ORDER BY createdAt ASC")
    fun observeForDrink(drinkId: String): Flow<List<GrindProfileEntity>>

    @Query("SELECT * FROM grind_profiles ORDER BY createdAt ASC")
    suspend fun getAll(): List<GrindProfileEntity>

    @Query("SELECT * FROM grind_profiles WHERE drinkId = :drinkId ORDER BY createdAt ASC")
    suspend fun getForDrink(drinkId: String): List<GrindProfileEntity>

    @Query("SELECT * FROM grind_profiles WHERE id = :id")
    suspend fun getById(id: String): GrindProfileEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: GrindProfileEntity)

    @Query("UPDATE grind_profiles SET beanIds = :beanIds WHERE id = :id")
    suspend fun updateBeanIds(id: String, beanIds: List<java.util.UUID>)

    @Query("UPDATE grind_profiles SET grinderId = NULL WHERE grinderId = :grinderId")
    suspend fun clearGrinderReference(grinderId: String)

    @Query("UPDATE grind_profiles SET grinderId = :targetGrinderId WHERE grinderId = :sourceGrinderId")
    suspend fun transferGrinderReference(sourceGrinderId: String, targetGrinderId: String)

    @Query("UPDATE grind_profiles SET grinderId = :grinderId WHERE grinderId IS NULL")
    suspend fun linkUnassignedProfiles(grinderId: String)

    @Query("SELECT COUNT(*) FROM grind_profiles WHERE grinderId = :grinderId")
    suspend fun countForGrinder(grinderId: String): Int

    @Query("DELETE FROM grind_profiles WHERE id = :id")
    suspend fun deleteById(id: String)

    @Query("DELETE FROM grind_profiles WHERE drinkId = :drinkId")
    suspend fun deleteForDrink(drinkId: String)
}
