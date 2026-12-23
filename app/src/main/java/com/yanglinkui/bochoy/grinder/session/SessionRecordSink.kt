package com.yanglinkui.bochoy.grinder.session

import com.yanglinkui.bochoy.grinder.connection.GrinderConnectionRepository
import com.yanglinkui.bochoy.grinder.domain.GrindRecord

/** Narrow persistence boundary keeps the real-state session machine JVM-testable. */
fun interface SessionRecordSink {
    suspend fun insert(record: GrindRecord): GrindRecord
}

class RepositorySessionRecordSink(
    private val repository: GrinderConnectionRepository,
) : SessionRecordSink {
    override suspend fun insert(record: GrindRecord): GrindRecord = repository.insertRecord(record)
}
