package com.yanglinkui.bochoy.grinder.data.local.entity

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import com.yanglinkui.bochoy.grinder.domain.RecordOrigin
import com.yanglinkui.bochoy.grinder.domain.RunStatus
import com.yanglinkui.bochoy.grinder.domain.RunStepSnapshot
import java.util.UUID

/**
 * Room row for a grind record. All source names and snapshots are self-contained:
 * there are intentionally no foreign keys to drinks, beans, profiles, or grinders.
 * Legacy countdown and record-level taste fields are omitted.
 */
@Entity(
    tableName = "grind_records",
    indices = [Index(value = ["configId", "startedAt"]), Index(value = ["pending"])],
)
data class GrindRecordEntity(
    @PrimaryKey val id: String,
    val origin: RecordOrigin,
    val manuallyStopped: Boolean,
    val startedAt: Long,
    val endedAt: Long,
    val runStatus: RunStatus,
    val plannedStepCount: Int,
    val stepSnapshots: List<RunStepSnapshot>,
    val configId: String?,
    val configName: String?,
    val drinkName: String?,
    val beanIds: List<UUID>,
    val beanNames: List<String>,
    val grinderName: String?,
    val grind: Int?,
    val motor: Int?,
    val feed: Int?,
    val beanWeight: Double?,
    val groundWeight: Double?,
    val temperature: Double?,
    val humidity: Double?,
    val liquidWeight: Double?,
    val brewTime: Double?,
    val rating: Int?,
    val notes: String?,
    val pending: Boolean,
)
