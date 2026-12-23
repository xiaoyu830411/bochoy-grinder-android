package com.yanglinkui.bochoy.grinder

import android.content.Context
import com.yanglinkui.bochoy.grinder.connection.DemoGrinderDevice
import com.yanglinkui.bochoy.grinder.connection.GrinderConnectionManager
import com.yanglinkui.bochoy.grinder.connection.ManagedTransport
import com.yanglinkui.bochoy.grinder.core.ble.AndroidGattTransport
import com.yanglinkui.bochoy.grinder.core.ble.DiagnosticLog
import com.yanglinkui.bochoy.grinder.core.ble.FakeGattTransport
import com.yanglinkui.bochoy.grinder.data.LibraryRepository
import com.yanglinkui.bochoy.grinder.data.ensureDemoSeeded
import com.yanglinkui.bochoy.grinder.data.local.BochoyDatabase
import com.yanglinkui.bochoy.grinder.data.photo.PhotoStore
import com.yanglinkui.bochoy.grinder.data.preferences.AppPreferences
import com.yanglinkui.bochoy.grinder.data.preferences.create
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.runBlocking

/** Composition root. Native BLE is created lazily only when the post-safety UI requests connections. */
class AppContainer(
    context: Context,
    private val appScope: CoroutineScope,
) {
    private val appContext = context.applicationContext
    val isDemo: Boolean = BuildConfig.DEMO_MODE
    val photoStore = PhotoStore(File(appContext.noBackupFilesDir, "photos"))
    val preferences = AppPreferences.create(appContext)
    val database: BochoyDatabase = BochoyDatabase.create(
        context = appContext,
        onDestructiveUpgrade = {
            photoStore.deleteAllForDestructiveUpgrade()
            // Room runs this callback synchronously on its open executor after v1 has been discarded.
            runBlocking { preferences.resetFirstPairingForDestructiveUpgrade() }
        },
    )
    val repository = LibraryRepository(database, photoStore)
    val diagnostics = DiagnosticLog()

    private val demoDevices = mutableMapOf<FakeGattTransport, DemoGrinderDevice>()

    val connections: GrinderConnectionManager by lazy(LazyThreadSafetyMode.NONE) {
        val scanner = if (isDemo) null else AndroidGattTransport(appContext, diagnostics, appScope)
        GrinderConnectionManager(
            repository = repository,
            preferences = preferences,
            diagnostics = diagnostics,
            scope = appScope,
            isDemo = isDemo,
            transportFactory = { grinder ->
                if (isDemo) {
                    val fake = FakeGattTransport()
                    val device = DemoGrinderDevice(fake, appScope)
                    demoDevices[fake] = device
                    ManagedTransport(
                        gatt = fake,
                        connect = { fake.connect() },
                        close = {
                            demoDevices.remove(fake)?.close()
                            fake.close()
                        },
                    )
                } else {
                    val native = AndroidGattTransport(appContext, diagnostics, appScope)
                    ManagedTransport(
                        gatt = native,
                        connect = { native.connect(grinder.transportAddress) },
                        close = native::close,
                    )
                }
            },
            scanDevices = scanner?.let { native -> { native.scanDevices() } },
            stopPlatformScan = { scanner?.stopScan() },
            closeScanner = { scanner?.close() },
        )
    }

    /** Called only after the real safety gate, or immediately by the demo root. */
    suspend fun activateConnections() {
        if (isDemo) {
            repository.ensureDemoSeeded()
        }
        connections.setForeground(true)
    }
}
