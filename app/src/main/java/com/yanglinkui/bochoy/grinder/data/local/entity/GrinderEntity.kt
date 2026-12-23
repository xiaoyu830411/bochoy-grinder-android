package com.yanglinkui.bochoy.grinder.data.local.entity

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

/** Room row for a paired grinder: local UUID primary key + unique Bluetooth transport address. */
@Entity(
    tableName = "grinders",
    indices = [Index(value = ["transportAddress"], unique = true)],
)
data class GrinderEntity(
    @PrimaryKey val id: String,
    val transportAddress: String,
    val name: String,
    val createdAt: Long,
    val isDefault: Boolean = false,
)
