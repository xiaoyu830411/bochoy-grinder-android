package com.yanglinkui.bochoy.grinder.data.local

import androidx.room.ProvidedTypeConverter
import androidx.room.TypeConverter
import com.yanglinkui.bochoy.grinder.domain.GrindStep
import com.yanglinkui.bochoy.grinder.domain.RecordOrigin
import com.yanglinkui.bochoy.grinder.domain.RunStatus
import com.yanglinkui.bochoy.grinder.domain.RunStepSnapshot
import java.util.UUID
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json

/** Room type converters backed by kotlinx.serialization JSON for lists and steps. */
@ProvidedTypeConverter
class DomainConverters(private val json: Json = DomainJson) {

    @TypeConverter
    fun uuidListToJson(value: List<UUID>): String =
        json.encodeToString(ListSerializer(String.serializer()), value.map { it.toString() })

    @TypeConverter
    fun jsonToUuidList(value: String): List<UUID> =
        json.decodeFromString(ListSerializer(String.serializer()), value).map { UUID.fromString(it) }

    @TypeConverter
    fun stringListToJson(value: List<String>): String =
        json.encodeToString(ListSerializer(String.serializer()), value)

    @TypeConverter
    fun jsonToStringList(value: String): List<String> =
        json.decodeFromString(ListSerializer(String.serializer()), value)

    @TypeConverter
    fun grindStepListToJson(value: List<GrindStep>): String =
        json.encodeToString(ListSerializer(GrindStep.serializer()), value)

    @TypeConverter
    fun jsonToGrindStepList(value: String): List<GrindStep> =
        json.decodeFromString(ListSerializer(GrindStep.serializer()), value)

    @TypeConverter
    fun runStepSnapshotListToJson(value: List<RunStepSnapshot>): String =
        json.encodeToString(ListSerializer(RunStepSnapshot.serializer()), value)

    @TypeConverter
    fun jsonToRunStepSnapshotList(value: String): List<RunStepSnapshot> =
        json.decodeFromString(ListSerializer(RunStepSnapshot.serializer()), value)

    @TypeConverter
    fun recordOriginToString(value: RecordOrigin): String = value.rawValue

    @TypeConverter
    fun stringToRecordOrigin(value: String): RecordOrigin =
        RecordOrigin.entries.first { it.rawValue == value }

    @TypeConverter
    fun runStatusToString(value: RunStatus): String = value.rawValue

    @TypeConverter
    fun stringToRunStatus(value: String): RunStatus =
        RunStatus.entries.first { it.rawValue == value }
}
