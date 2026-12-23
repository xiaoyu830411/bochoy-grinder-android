package com.yanglinkui.bochoy.grinder.connection

import com.yanglinkui.bochoy.grinder.core.ble.DiagnosticLog
import com.yanglinkui.bochoy.grinder.core.ble.FakeGattTransport
import com.yanglinkui.bochoy.grinder.core.ble.TransportException
import com.yanglinkui.bochoy.grinder.data.preferences.PreferencesSnapshot
import com.yanglinkui.bochoy.grinder.domain.GrindProfile
import com.yanglinkui.bochoy.grinder.domain.GrindRecord
import com.yanglinkui.bochoy.grinder.domain.GrindStep
import com.yanglinkui.bochoy.grinder.domain.Grinder
import com.yanglinkui.bochoy.grinder.domain.RecordFactory
import java.util.UUID
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class GrinderConnectionManagerTest {
    private val grinder = Grinder(
        id = UUID.fromString("00000000-0000-0000-0000-000000000101"),
        transportAddress = "AA:BB:CC:DD:EE:01",
        name = "Kitchen",
        isDefault = true,
    )

    @Test
    fun coldStartProfileSelectionAndForegroundNeverCreateTransport() = runTest {
        var factoryCalls = 0
        val fixture = fixture(
            transportFactory = {
                factoryCalls++
                TestManaged().instance()
            },
        )

        fixture.manager.setForeground(true)
        fixture.manager.setForeground(false)
        fixture.manager.selectProfile(GrindProfile(name = "Unassigned", grinderId = null))
        assertNull(fixture.manager.state.value.activeGrinderId)
        fixture.manager.selectProfile(GrindProfile(name = "Assigned", grinderId = grinder.id))
        runCurrent()

        assertSame(
            fixture.manager.coordinatorFor(grinder.id),
            fixture.manager.activeCoordinator.value,
        )
        assertEquals(0, factoryCalls)
    }

    @Test
    fun firstFailureRetriesOnceAfterDelayThenSucceeds() = runTest {
        var factoryCalls = 0
        val delays = mutableListOf<Duration>()
        val fixture = fixture(
            transportFactory = {
                factoryCalls++
                TestManaged(
                    onConnect = {
                        if (factoryCalls == 1) throw TransportException.DeviceNotFound
                    },
                ).instance()
            },
            sleep = { delays += it },
        )

        fixture.manager.connectGrinder(grinder.id)
        runCurrent()

        assertEquals(2, factoryCalls)
        assertEquals(listOf(3.seconds), delays)
        assertTrue(fixture.manager.isConnected(grinder.id))
        assertEquals(setOf(grinder.id), fixture.manager.state.value.connectedGrinderIds)
        assertNull(fixture.manager.state.value.connectionError)
    }

    @Test
    fun twoFailuresAreExactlyTwoAttemptsAndSharedByAllAwaiters() = runTest {
        var factoryCalls = 0
        val delays = mutableListOf<Duration>()
        val fixture = fixture(
            transportFactory = {
                factoryCalls++
                TestManaged(onConnect = { throw TransportException.DeviceNotFound }).instance()
            },
            sleep = { delays += it },
        )

        val first = async { runCatching { fixture.manager.connectGrinder(grinder.id) } }
        val second = async { runCatching { fixture.manager.connectGrinder(grinder.id) } }
        advanceUntilIdle()

        assertTrue(first.await().exceptionOrNull() is TransportException.DeviceNotFound)
        assertTrue(second.await().exceptionOrNull() is TransportException.DeviceNotFound)
        assertEquals(2, factoryCalls)
        assertEquals(listOf(3.seconds), delays)
        assertEquals(ConnectionError.Connect, fixture.manager.state.value.connectionError)
        assertTrue(fixture.manager.state.value.connectingGrinderIds.isEmpty())
    }

    @Test
    fun concurrentConnectionUsesOneInflightAttemptAndStableCoordinator() = runTest {
        val gate = CompletableDeferred<Unit>()
        var factoryCalls = 0
        val fixture = fixture(
            transportFactory = {
                factoryCalls++
                TestManaged(onConnect = { gate.await() }).instance()
            },
        )
        val original = fixture.manager.coordinatorFor(grinder.id)

        val first = async { fixture.manager.connectGrinder(grinder.id) }
        val second = async { fixture.manager.connectGrinder(grinder.id) }
        runCurrent()
        assertEquals(1, factoryCalls)
        assertEquals(setOf(grinder.id), fixture.manager.state.value.connectingGrinderIds)

        gate.complete(Unit)
        advanceUntilIdle()

        first.await()
        second.await()
        assertSame(original, fixture.manager.coordinatorFor(grinder.id))
        assertEquals(1, factoryCalls)
    }

    @Test
    fun unexpectedAndManualDisconnectNeverAutomaticallyReconnect() = runTest {
        val managed = mutableListOf<TestManaged>()
        val fixture = fixture(
            transportFactory = {
                TestManaged().also { managed += it }.instance()
            },
        )
        fixture.manager.connectGrinder(grinder.id)
        runCurrent()
        val original = fixture.manager.coordinatorFor(grinder.id)

        managed.single().gatt.simulateDisconnect()
        advanceTimeBy(60_000)
        runCurrent()
        assertEquals(1, managed.size)
        assertSame(original, fixture.manager.coordinatorFor(grinder.id))
        assertFalse(fixture.manager.isConnected(grinder.id))

        fixture.manager.connectGrinder(grinder.id)
        runCurrent()
        assertEquals(2, managed.size)
        assertSame(original, fixture.manager.coordinatorFor(grinder.id))

        fixture.manager.disconnectGrinder(grinder.id)
        fixture.manager.setForeground(true)
        advanceTimeBy(60_000)
        runCurrent()
        assertEquals(2, managed.size)
        assertFalse(fixture.manager.isConnected(grinder.id))
    }

    @Test
    fun deletionCancelsInflightConnectionAndLateCompletionCannotRestoreDevice() = runTest {
        val gate = CompletableDeferred<Unit>()
        lateinit var pendingTransport: TestManaged
        var factoryCalls = 0
        val fixture = fixture(
            transportFactory = {
                factoryCalls++
                TestManaged(onConnect = { gate.await() }).also {
                    pendingTransport = it
                }.instance()
            },
        )

        val connection = async {
            runCatching { fixture.manager.connectGrinder(grinder.id) }.exceptionOrNull()
        }
        runCurrent()
        assertEquals(1, factoryCalls)

        fixture.manager.unpairGrinder(grinder)
        gate.complete(Unit)
        advanceUntilIdle()

        assertTrue(connection.await() is CancellationException)
        assertEquals(1, pendingTransport.closeCount)
        assertNull(fixture.manager.coordinatorFor(grinder.id))
        assertNull(fixture.repository.getGrinder(grinder.id))
        assertFalse(grinder.id in fixture.manager.state.value.connectedGrinderIds)
        assertFalse(grinder.id in fixture.manager.state.value.connectingGrinderIds)
        assertEquals(1, factoryCalls)
    }

    @Test
    fun assignedProfileSendConnectsOnDemand() = runTest {
        var factoryCalls = 0
        val fixture = fixture(
            transportFactory = {
                factoryCalls++
                TestManaged().apply {
                    gatt.setReadValues(
                        mapOf(
                            com.yanglinkui.bochoy.grinder.core.ble.CrystalGATT.Characteristic.SYSTEM_STATE to 0,
                            com.yanglinkui.bochoy.grinder.core.ble.CrystalGATT.Characteristic.SERVO_ANGLE to 830,
                            com.yanglinkui.bochoy.grinder.core.ble.CrystalGATT.Characteristic.MOTOR_RPM to 1200,
                            com.yanglinkui.bochoy.grinder.core.ble.CrystalGATT.Characteristic.FEED_RPM to 88,
                        ),
                    )
                }.instance()
            },
        )
        val profile = GrindProfile(
            name = "Assigned",
            grinderId = grinder.id,
            steps = listOf(GrindStep(grind = 830, motor = 1200, feed = 88)),
        )
        fixture.manager.selectProfile(profile)
        val coordinator = fixture.manager.activeCoordinator.value!!

        coordinator.beginPreparation(profile.stepPlan, RecordFactory.ConfigContext.Empty)
        coordinator.synchronizePreparedParameters()
        runCurrent()

        assertEquals(1, factoryCalls)
        assertTrue(fixture.manager.isConnected(grinder.id))
        assertTrue(coordinator.state.value.parametersAlreadyInPlace)
        assertTrue(coordinator.isReadyForStart)
    }

    private fun TestScope.fixture(
        transportFactory: (Grinder) -> ManagedTransport,
        sleep: suspend (Duration) -> Unit = { delay(it) },
    ): Fixture {
        val repository = FakeRepository(listOf(grinder))
        val manager = GrinderConnectionManager(
            repository = repository,
            preferences = FakePreferences(),
            diagnostics = DiagnosticLog(),
            scope = backgroundScope,
            isDemo = false,
            transportFactory = transportFactory,
            scanDevices = { emptyFlow() },
            sleep = sleep,
        )
        runCurrent()
        return Fixture(manager, repository)
    }

    private data class Fixture(
        val manager: GrinderConnectionManager,
        val repository: FakeRepository,
    )

    private class TestManaged(
        val gatt: FakeGattTransport = FakeGattTransport(),
        private val onConnect: suspend () -> Unit = {},
    ) {
        var closeCount = 0
            private set

        fun instance() = ManagedTransport(
            gatt = gatt,
            connect = {
                onConnect()
                gatt.connect()
            },
            close = {
                closeCount++
                gatt.close()
            },
        )
    }

    private class FakePreferences : GrinderConnectionPreferences {
        override val snapshot: Flow<PreferencesSnapshot> = MutableStateFlow(PreferencesSnapshot())
    }

    private class FakeRepository(initial: List<Grinder>) : GrinderConnectionRepository {
        private val rows = MutableStateFlow(initial)
        override val grinders: Flow<List<Grinder>> = rows

        override suspend fun getGrinder(id: UUID): Grinder? = rows.value.firstOrNull { it.id == id }

        override suspend fun getDefaultGrinder(): Grinder? = rows.value.firstOrNull { it.isDefault }

        override suspend fun getGrinderByTransportAddress(address: String): Grinder? =
            rows.value.firstOrNull { it.transportAddress == address }

        override suspend fun buildConfigContext(
            profile: GrindProfile,
            grinderName: String?,
        ): RecordFactory.ConfigContext = RecordFactory.ConfigContext(
            configId = profile.id,
            configName = profile.name,
            beanIds = profile.beanIds,
            grinderName = grinderName,
            referenceDoseGrams = profile.doseGrams,
        )

        override suspend fun registerGrinder(
            transportAddress: String,
            name: String,
            id: UUID,
        ): Grinder {
            getGrinderByTransportAddress(transportAddress)?.let { return it }
            val created = Grinder(
                id = id,
                transportAddress = transportAddress,
                name = name,
                isDefault = rows.value.isEmpty(),
            )
            rows.value += created
            return created
        }

        override suspend fun renameGrinder(id: UUID, newName: String): Grinder {
            val renamed = getGrinder(id)!!.copy(name = newName)
            rows.value = rows.value.map { if (it.id == id) renamed else it }
            return renamed
        }

        override suspend fun deleteGrinder(
            id: UUID,
            transferProfilesTo: UUID?,
            replacementDefault: UUID?,
        ) {
            rows.value = rows.value.filterNot { it.id == id }
        }

        override suspend fun insertRecord(record: GrindRecord): GrindRecord = record
    }
}
