package com.yanglinkui.bochoy.grinder.connection

import com.yanglinkui.bochoy.grinder.domain.GrindProfile
import com.yanglinkui.bochoy.grinder.domain.GrindRecord
import com.yanglinkui.bochoy.grinder.domain.Grinder
import com.yanglinkui.bochoy.grinder.domain.RecordFactory
import java.util.UUID
import kotlinx.coroutines.flow.Flow

/** Persistence surface required by on-demand pairing and stable per-device coordinators. */
interface GrinderConnectionRepository {
    val grinders: Flow<List<Grinder>>

    suspend fun getGrinder(id: UUID): Grinder?
    suspend fun getDefaultGrinder(): Grinder?
    suspend fun getGrinderByTransportAddress(address: String): Grinder?

    suspend fun buildConfigContext(
        profile: GrindProfile,
        grinderName: String? = null,
    ): RecordFactory.ConfigContext

    suspend fun registerGrinder(
        transportAddress: String,
        name: String,
        id: UUID = UUID.randomUUID(),
    ): Grinder

    suspend fun renameGrinder(id: UUID, newName: String): Grinder

    suspend fun deleteGrinder(
        id: UUID,
        transferProfilesTo: UUID? = null,
        replacementDefault: UUID? = null,
    )

    suspend fun insertRecord(record: GrindRecord): GrindRecord
}
