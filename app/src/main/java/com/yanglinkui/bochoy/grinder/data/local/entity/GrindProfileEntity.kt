package com.yanglinkui.bochoy.grinder.data.local.entity

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import com.yanglinkui.bochoy.grinder.domain.GrindStep
import java.util.UUID

/**
 * Room row for a grind profile.
 * Ordered steps (1..5) and order-preserving bean links are stored as JSON.
 */
@Entity(
    tableName = "grind_profiles",
    indices = [Index(value = ["drinkId"]), Index(value = ["grinderId"]), Index(value = ["createdAt"])],
)
data class GrindProfileEntity(
    @PrimaryKey val id: String,
    val name: String,
    val drinkId: String?,
    val beanIds: List<UUID>,
    val grinderId: String?,
    val steps: List<GrindStep>,
    val createdAt: Long,
)
