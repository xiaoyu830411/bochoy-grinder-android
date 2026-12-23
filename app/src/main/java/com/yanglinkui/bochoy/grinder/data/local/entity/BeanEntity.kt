package com.yanglinkui.bochoy.grinder.data.local.entity

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

/** Room row for a coffee bean. */
@Entity(
    tableName = "beans",
    indices = [Index(value = ["isFinished", "createdAt"])],
)
data class BeanEntity(
    @PrimaryKey val id: String,
    val name: String,
    val roaster: String,
    val color: String,
    val photoPath: String?,
    val isFinished: Boolean,
    val isFavorite: Boolean,
    val rating: Int?,
    val acidity: Int?,
    val sweetness: Int?,
    val bitterness: Int?,
    val astringency: Int?,
    val createdAt: Long,
)
