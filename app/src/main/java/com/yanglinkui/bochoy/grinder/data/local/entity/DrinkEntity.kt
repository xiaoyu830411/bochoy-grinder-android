package com.yanglinkui.bochoy.grinder.data.local.entity

import androidx.room.Entity
import androidx.room.PrimaryKey

/** Room row for a drink. Contains no legacy drink-type column. */
@Entity(tableName = "drinks")
data class DrinkEntity(
    @PrimaryKey val id: String,
    val name: String,
    val sortOrder: Int,
    val bundledIconId: String?,
    val customIconPath: String?,
)
