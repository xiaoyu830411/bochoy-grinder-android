package com.yanglinkui.bochoy.grinder.ui

import android.Manifest
import android.app.Activity
import android.bluetooth.BluetoothManager
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.StringRes
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Coffee
import androidx.compose.material.icons.outlined.Eco
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.yanglinkui.bochoy.grinder.AppContainer
import com.yanglinkui.bochoy.grinder.BochoyGrinderApp
import com.yanglinkui.bochoy.grinder.BuildConfig
import com.yanglinkui.bochoy.grinder.R
import com.yanglinkui.bochoy.grinder.connection.ConnectionError
import com.yanglinkui.bochoy.grinder.data.preferences.AppLanguage
import com.yanglinkui.bochoy.grinder.data.preferences.AppPreferences
import com.yanglinkui.bochoy.grinder.data.preferences.PreferencesSnapshot
import com.yanglinkui.bochoy.grinder.diagnostics.DiagnosticLogExporter
import com.yanglinkui.bochoy.grinder.domain.Drink
import com.yanglinkui.bochoy.grinder.domain.GrindProfile
import com.yanglinkui.bochoy.grinder.domain.GrindStepPlan
import com.yanglinkui.bochoy.grinder.session.GrindSessionCoordinator
import com.yanglinkui.bochoy.grinder.session.GrindSessionService
import com.yanglinkui.bochoy.grinder.session.SessionForegroundPolicy
import com.yanglinkui.bochoy.grinder.ui.beans.BeansTab
import com.yanglinkui.bochoy.grinder.ui.components.ToastView
import com.yanglinkui.bochoy.grinder.ui.drinks.DrinksTab
import com.yanglinkui.bochoy.grinder.ui.language.LocalizedContent
import com.yanglinkui.bochoy.grinder.ui.onboarding.OnboardingScreen
import com.yanglinkui.bochoy.grinder.ui.permissions.PlatformPermissions
import com.yanglinkui.bochoy.grinder.ui.profiles.ProfileDetailScreen
import com.yanglinkui.bochoy.grinder.ui.profiles.ProfileSessionCallbacks
import com.yanglinkui.bochoy.grinder.ui.profiles.ProfileSessionUiState
import com.yanglinkui.bochoy.grinder.ui.records.RecordsTab
import com.yanglinkui.bochoy.grinder.ui.safety.SafetyPresentation
import com.yanglinkui.bochoy.grinder.ui.safety.SafetyUseScreen
import com.yanglinkui.bochoy.grinder.ui.session.GrindSessionScreen
import com.yanglinkui.bochoy.grinder.ui.settings.BluetoothPermissionUiState
import com.yanglinkui.bochoy.grinder.ui.settings.GrinderConnectionStatus
import com.yanglinkui.bochoy.grinder.ui.settings.ProfileAssociationSheet
import com.yanglinkui.bochoy.grinder.ui.settings.SettingsError
import com.yanglinkui.bochoy.grinder.ui.settings.SettingsTab
import com.yanglinkui.bochoy.grinder.ui.settings.SettingsUiState
import com.yanglinkui.bochoy.grinder.ui.theme.BochoyColors
import java.util.UUID
import kotlinx.coroutines.launch
import com.yanglinkui.bochoy.grinder.core.ble.DiscoveredGrinder as CoreDiscoveredGrinder
import com.yanglinkui.bochoy.grinder.ui.onboarding.DiscoveredGrinder as UiDiscoveredGrinder

enum class MainTab(@StringRes val label: Int, val icon: ImageVector) {
    Drinks(R.string.tab_drinks, Icons.Outlined.Coffee),
    Beans(R.string.tab_beans, Icons.Outlined.Eco),
    Records(R.string.tab_records, Icons.Outlined.History),
    Settings(R.string.tab_settings, Icons.Outlined.Settings),
}

@Composable
fun BochoyGrinderRoot() {
    val application = LocalContext.current.applicationContext as BochoyGrinderApp
    BochoyGrinderRoot(application.container)
}

@Composable
internal fun BochoyGrinderRoot(container: AppContainer) {
    val scope = rememberCoroutineScope()
    val hostActivity = LocalContext.current.findActivity()
    val preferences by container.preferences.snapshot
        .collectAsStateWithLifecycle<PreferencesSnapshot?>(initialValue = null)
    val snapshot = preferences
    if (snapshot == null) {
        RootLoading()
        return
    }

    LocalizedContent(snapshot.language) {
        if (SafetyPresentation.shouldRequireAcknowledgment(
                isRealMode = !container.isDemo,
                acknowledgedVersion = snapshot.safetyAcknowledgedVersion,
            )
        ) {
            SafetyUseScreen(
                onAcknowledge = {
                    scope.launch { container.preferences.acknowledgeSafetyUse() }
                },
            )
        } else {
            PostSafetyRoot(container, snapshot, hostActivity)
        }
    }
}

@Composable
private fun RootLoading() {
    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        CircularProgressIndicator(color = BochoyColors.Accent)
    }
}

@Composable
private fun PostSafetyRoot(
    container: AppContainer,
    preferences: PreferencesSnapshot,
    activity: Activity?,
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val scope = rememberCoroutineScope()
    val connections = container.connections
    val connectionState by connections.state.collectAsStateWithLifecycle()
    val coordinator by connections.activeCoordinator.collectAsStateWithLifecycle()
    val sessionState = coordinator?.state?.collectAsStateWithLifecycle()?.value

    val drinksState = container.repository.drinks.collectAsStateWithLifecycle(initialValue = null)
    val profilesState = container.repository.profiles.collectAsStateWithLifecycle(initialValue = null)
    val beansState = container.repository.beans.collectAsStateWithLifecycle(initialValue = null)
    val grindersState = container.repository.grinders.collectAsStateWithLifecycle(initialValue = null)
    val recordsState = container.repository.records.collectAsStateWithLifecycle(initialValue = null)
    val drinks = drinksState.value
    val profiles = profilesState.value
    val beans = beansState.value
    val grinders = grindersState.value
    val records = recordsState.value
    if (drinks == null || profiles == null || beans == null || grinders == null || records == null) {
        RootLoading()
        return
    }

    var selectedTabName by rememberSaveable { mutableStateOf(MainTab.Drinks.name) }
    val tabStateHolder = rememberSaveableStateHolder()
    val selectedTab = MainTab.valueOf(selectedTabName)
    var selectedProfileId by rememberSaveable { mutableStateOf<String?>(null) }
    var preparationProfile by remember { mutableStateOf<GrindProfile?>(null) }
    var beansOpenedProfileId by rememberSaveable { mutableStateOf<String?>(null) }
    var drinksHidesBottomNav by rememberSaveable { mutableStateOf(false) }
    var beansHidesBottomNav by rememberSaveable { mutableStateOf(false) }
    var recordsHidesBottomNav by rememberSaveable { mutableStateOf(false) }
    var pendingQuickCaptureId by rememberSaveable { mutableStateOf<String?>(null) }
    var deferredAssociationGrinderId by rememberSaveable { mutableStateOf<String?>(null) }
    var visibleAssociationGrinderId by rememberSaveable { mutableStateOf<String?>(null) }
    var rootToast by remember { mutableStateOf<String?>(null) }
    var permissionRevision by remember { mutableStateOf(0) }
    var requestedBluetoothPermission by rememberSaveable { mutableStateOf(false) }
    var pendingScanAfterPermission by rememberSaveable { mutableStateOf(false) }
    var requestedNotificationPermission by rememberSaveable { mutableStateOf(false) }
    var activated by remember { mutableStateOf(false) }

    val selectedProfile = profiles.firstOrNull { it.id.toString() == selectedProfileId }
    val activeGrinder = grinders.firstOrNull { it.id == connectionState.activeGrinderId }
    val activeGrinderName = activeGrinder?.name ?: coordinator?.deviceName.orEmpty()
    val isConnected = sessionState?.isConnected == true
    val connectionStates = grinders.associate { grinder ->
        grinder.id to when {
            grinder.id in connectionState.connectedGrinderIds -> GrinderConnectionStatus.Connected
            grinder.id in connectionState.connectingGrinderIds -> GrinderConnectionStatus.Connecting
            else -> GrinderConnectionStatus.Disconnected
        }
    }
    val discovered = connectionState.discoveredGrinders.map { it.toUiModel() }
    val hasBluetoothPermission = container.isDemo || PlatformPermissions.hasBluetooth(context)
    val permanentlyDeniedBluetooth = !container.isDemo && requestedBluetoothPermission &&
        !hasBluetoothPermission && activity != null && PlatformPermissions.bluetooth().none {
            activity.shouldShowRequestPermissionRationale(it)
        }
    val settingsUiState = SettingsUiState(
        grinders = grinders,
        profileCountsByGrinderId = profiles.mapNotNull { it.grinderId }
            .groupingBy { it }
            .eachCount(),
        preferences = preferences,
        discoveredGrinders = discovered,
        isScanning = connectionState.isScanning,
        connectionStates = connectionStates,
        permissionState = if (container.isDemo) {
            BluetoothPermissionUiState()
        } else {
            BluetoothPermissionUiState(
                hasRequiredPermissions = hasBluetoothPermission,
                isBluetoothEnabled = isBluetoothEnabled(context),
                isPermanentlyDenied = permanentlyDeniedBluetooth,
            )
        },
        isDemoMode = container.isDemo,
        appVersion = "${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})",
        error = when (connectionState.connectionError) {
            ConnectionError.Bluetooth -> SettingsError.BluetoothUnavailable
            ConnectionError.Connect -> SettingsError.ConnectionFailed
            null -> null
        },
    )

    val notificationDeniedText = stringResource(R.string.notification_permission_denied)
    val sessionBackgroundDeniedText = stringResource(R.string.session_background_permission_denied)
    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions(),
    ) { grants ->
        requestedNotificationPermission = true
        if (grants[Manifest.permission.POST_NOTIFICATIONS] == false) {
            rootToast = notificationDeniedText
        }
    }
    val bluetoothPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions(),
    ) { grants ->
        requestedBluetoothPermission = true
        permissionRevision++
        if (grants[Manifest.permission.BLUETOOTH_CONNECT] == false &&
            sessionState?.let(SessionForegroundPolicy::requiresForeground) == true
        ) {
            rootToast = sessionBackgroundDeniedText
        }
    }

    fun startScan() {
        if (container.isDemo || PlatformPermissions.hasBluetooth(context)) {
            connections.startScan()
        } else {
            pendingScanAfterPermission = true
            bluetoothPermissionLauncher.launch(PlatformPermissions.bluetooth())
        }
    }

    fun openQuickCapture(recordId: UUID) {
        pendingQuickCaptureId = recordId.toString()
        selectedTabName = MainTab.Records.name
    }

    LaunchedEffect(Unit) {
        runCatching { container.activateConnections() }
            .onFailure {
                rootToast = if (container.isDemo) {
                    it.message ?: it.javaClass.simpleName
                } else {
                    context.getString(R.string.error_connect)
                }
            }
        activated = true
    }

    DisposableEffect(lifecycleOwner, connections) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_START -> {
                    permissionRevision++
                    if (activated) connections.setForeground(true)
                }
                Lifecycle.Event.ON_STOP -> connections.setForeground(false)
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    LaunchedEffect(pendingScanAfterPermission, permissionRevision) {
        if (pendingScanAfterPermission && PlatformPermissions.hasBluetooth(context)) {
            pendingScanAfterPermission = false
            connections.startScan()
        }
    }

    LaunchedEffect(profiles) {
        val selected = selectedProfileId?.let(UUID::fromString)
        if (selected == null || profiles.none { it.id == selected }) {
            profiles.firstOrNull()?.let { profile ->
                selectedProfileId = profile.id.toString()
                connections.selectProfile(profile)
            }
        }
    }

    LaunchedEffect(connectionState.quickCaptureRecord?.id) {
        connectionState.quickCaptureRecord?.let { openQuickCapture(it.id) }
    }

    LaunchedEffect(coordinator, sessionState, activeGrinderName, permissionRevision) {
        val currentCoordinator = coordinator
        val currentState = sessionState
        val requiresForeground = currentCoordinator != null && currentState != null &&
            SessionForegroundPolicy.requiresForeground(currentState)
        if (requiresForeground && PlatformPermissions.hasConnectedDevice(context)) {
            GrindSessionService.sync(context, currentCoordinator!!, activeGrinderName)
            if (!requestedNotificationPermission && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) !=
                PackageManager.PERMISSION_GRANTED
            ) {
                requestedNotificationPermission = true
                notificationPermissionLauncher.launch(PlatformPermissions.notifications())
            }
        } else {
            GrindSessionService.stop(context)
            if (requiresForeground && !requestedBluetoothPermission) {
                requestedBluetoothPermission = true
                bluetoothPermissionLauncher.launch(PlatformPermissions.connectedDevice())
            }
        }
    }

    val showOnboarding = AppPreferences.shouldShowOnboarding(
        isRealMode = !container.isDemo,
        pairedCount = grinders.size,
        onboardingResolved = preferences.onboardingResolved,
    )
    if (showOnboarding) {
        OnboardingScreen(
            discoveredGrinders = discovered,
            onStartScan = ::startScan,
            onStopScan = connections::stopScan,
            onPair = { device, name ->
                runCatching {
                    connections.pairOnboarding(device.toCoreModel(), name)
                    container.preferences.setOnboardingResolved()
                }
            },
            onSkip = {
                pendingScanAfterPermission = false
                connections.stopScan()
                scope.launch { container.preferences.setOnboardingResolved() }
            },
            onCompleted = {
                scope.launch { container.preferences.setOnboardingResolved() }
            },
        )
        return
    }

    val profileUiState = if (coordinator != null && sessionState != null) {
        coordinator!!.toProfileSessionUiState(sessionState, preferences.appControlDisabled)
    } else {
        ProfileSessionUiState.Disconnected
    }
    val displayProfile = preparationProfile?.let { prepared ->
        profiles.firstOrNull { it.id == prepared.id } ?: prepared
    } ?: selectedProfile ?: profiles.firstOrNull()
    val canPrepareProfile: (GrindProfile) -> Boolean = { profile ->
        val grinderId = profile.grinderId
        grinderId != null && coordinator != null &&
            connections.coordinatorFor(grinderId) === coordinator
    }
    val displayDrink = drinks.firstOrNull { it.id == displayProfile?.drinkId }
    val beansById = beans.associateBy { it.id }
    val displayBeanNames = displayProfile?.beanIds.orEmpty().mapNotNull { beansById[it]?.name }
    val sessionCallbacks = ProfileSessionCallbacks(
        onSelectProfile = { profile, _ ->
            selectedProfileId = profile.id.toString()
            preparationProfile = profile
            connections.selectProfile(profile)
        },
        onPrepare = { plan ->
            val baseProfile = preparationProfile ?: selectedProfile
            val currentCoordinator = coordinator
            if (baseProfile != null && currentCoordinator != null) {
                preparationProfile = baseProfile
                scope.launch {
                    val normalized = plan.normalizedDoses()
                    val profileForContext = baseProfile.withStepPlan(normalized)
                    val recordContext = container.repository.buildConfigContext(
                        profileForContext,
                        grinderName = activeGrinderName,
                    )
                    currentCoordinator.beginPreparation(normalized, recordContext)
                    currentCoordinator.synchronizePreparedParameters()
                }
            }
        },
        onStart = { scope.launch { coordinator?.start() } },
        onCancelPreparation = { coordinator?.cancelPreparation() },
        onRetryPreparation = { scope.launch { coordinator?.retryPreparation() } },
        onRecheckParameters = { scope.launch { coordinator?.recheckParameters() } },
        onAbandonRemaining = { coordinator?.endRemainingSteps() },
        onAcknowledgeStartError = { coordinator?.acknowledgeStartFailure() },
        onCompletedWithoutRecord = { coordinator?.dismissCompletedSession() },
    )

    val beansOpenedProfile = profiles.firstOrNull { it.id.toString() == beansOpenedProfileId }
    val beansOpenedDrink = drinks.firstOrNull { it.id == beansOpenedProfile?.drinkId }
    val hidesBottomNav = when (selectedTab) {
        MainTab.Drinks -> drinksHidesBottomNav
        MainTab.Beans -> beansHidesBottomNav || beansOpenedProfileId != null
        MainTab.Records -> recordsHidesBottomNav
        MainTab.Settings -> false
    }

    Box(modifier = Modifier.fillMaxSize()) {
        Scaffold(
            containerColor = BochoyColors.Background,
            bottomBar = {
                if (!hidesBottomNav) {
                    MainNavigationBar(
                        selectedTab = selectedTab,
                        pendingRecordCount = records.count { it.pending },
                        onSelect = { item ->
                            selectedTabName = item.name
                        },
                    )
                }
            },
        ) { padding ->
            Box(modifier = Modifier.fillMaxSize().padding(padding)) {
                tabStateHolder.SaveableStateProvider(selectedTab.name) {
                    when (selectedTab) {
                        MainTab.Drinks -> DrinksTab(
                            repository = container.repository,
                            photoStore = container.photoStore,
                            isConnected = isConnected,
                            session = profileUiState,
                            canPrepareProfile = canPrepareProfile,
                            sessionCallbacks = sessionCallbacks,
                            onShowRecords = { selectedTabName = MainTab.Records.name },
                            onDrinkDeleted = {
                                preparationProfile = null
                                selectedProfileId = null
                            },
                            onProfileDeleted = {
                                if (sessionState?.preparedStep == null) preparationProfile = null
                                selectedProfileId = null
                            },
                            onBottomNavVisibilityChange = { drinksHidesBottomNav = it },
                        )
                        MainTab.Beans -> BeansTab(
                            repository = container.repository,
                            photoStore = container.photoStore,
                            isConnected = isConnected,
                            onOpenProfile = { profile ->
                                beansOpenedProfileId = profile.id.toString()
                                selectedProfileId = profile.id.toString()
                                preparationProfile = profile
                                connections.selectProfile(profile)
                            },
                            onShowToast = { rootToast = it },
                            onBottomNavVisibilityChange = { beansHidesBottomNav = it },
                        )
                        MainTab.Records -> RecordsTab(
                            repository = container.repository,
                            recordingEnabled = preferences.recordingEnabled,
                            quickCaptureRecordId = pendingQuickCaptureId?.let(UUID::fromString),
                            onQuickCaptureHandled = {
                                pendingQuickCaptureId = null
                                connections.dismissQuickCapture()
                            },
                            onShowToast = { rootToast = it },
                            onBottomNavVisibilityChange = { recordsHidesBottomNav = it },
                        )
                        MainTab.Settings -> SettingsTab(
                            uiState = settingsUiState,
                            onStartScan = ::startScan,
                            onStopScan = connections::stopScan,
                            onConnect = { id -> runCatching { connections.retryManually(id) } },
                            onDisconnect = connections::disconnectGrinder,
                            onPairDevice = { device, name ->
                                val isNewGrinder = grinders.none {
                                    it.transportAddress == device.transportAddress
                                }
                                val result = runCatching {
                                    connections.pairOnboarding(device.toCoreModel(), name)
                                }
                                connections.clearConnectionError()
                                result.onSuccess { grinder ->
                                    if (isNewGrinder) {
                                        deferredAssociationGrinderId = grinder.id.toString()
                                    }
                                }.map { }
                            },
                            onPairingSheetClosed = {
                                connections.clearConnectionError()
                                val offered = deferredAssociationGrinderId
                                if (offered != null) {
                                    visibleAssociationGrinderId = offered
                                    deferredAssociationGrinderId = null
                                }
                            },
                            onRenameGrinder = { id, name ->
                                runCatching {
                                    val grinder = grinders.first { it.id == id }
                                    connections.renameGrinder(grinder, name)
                                }
                            },
                            onSetDefaultGrinder = { id ->
                                runCatching { container.repository.setDefaultGrinder(id) }
                            },
                            onUnbindGrinder = { id, transferProfilesTo, replacementDefault ->
                                runCatching {
                                    val grinder = grinders.first { it.id == id }
                                    connections.unpairGrinder(
                                        grinder,
                                        transferProfilesTo = transferProfilesTo,
                                        replacementDefault = replacementDefault,
                                    )
                                    val removedId = id.toString()
                                    if (deferredAssociationGrinderId == removedId) {
                                        deferredAssociationGrinderId = null
                                    }
                                    if (visibleAssociationGrinderId == removedId) {
                                        visibleAssociationGrinderId = null
                                    }
                                }
                            },
                            canDeleteGrinder = { id ->
                                connections.coordinatorFor(id)?.hasActiveOperation != true
                            },
                            onAppControlDisabledChange = { disabled ->
                                scope.launch { container.preferences.setAppControlDisabled(disabled) }
                            },
                            onRecordingEnabledChange = { enabled ->
                                scope.launch { container.preferences.setRecordingEnabled(enabled) }
                            },
                            onLanguageChange = { language ->
                                scope.launch { container.preferences.setLanguage(language) }
                            },
                            onExportDiagnostics = { container.diagnostics.export() },
                            onShareDiagnostics = {
                                val share = DiagnosticLogExporter.createShareIntent(
                                    context,
                                    container.diagnostics,
                                )
                                startExternalActivity(context, activity,
                                    Intent.createChooser(
                                        share,
                                        context.getString(R.string.diagnostics_share),
                                    ),
                                )
                            },
                            onRequestBluetoothPermission = {
                                requestedBluetoothPermission = true
                                bluetoothPermissionLauncher.launch(PlatformPermissions.bluetooth())
                            },
                            onOpenAppSettings = {
                                startExternalActivity(context, activity,
                                    Intent(
                                        Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                                        Uri.fromParts("package", context.packageName, null),
                                    ),
                                )
                            },
                            onDismissError = connections::clearConnectionError,
                        )
                    }
                }
            }
        }

        if (selectedTab == MainTab.Beans && beansOpenedProfile != null && beansOpenedDrink != null) {
            ProfileDetailScreen(
                profile = beansOpenedProfile,
                drink = beansOpenedDrink,
                allBeans = beans,
                grinders = grinders,
                repository = container.repository,
                onBack = { beansOpenedProfileId = null },
                onShowRecords = { selectedTabName = MainTab.Records.name },
                session = profileUiState,
                canPrepare = canPrepareProfile(beansOpenedProfile),
                sessionCallbacks = sessionCallbacks,
                onToast = { rootToast = it },
                onError = { rootToast = it },
            )
        }

        if (coordinator != null && sessionState != null && shouldShowRootSessionLayer(sessionState)) {
            GrindSessionScreen(
                coordinator = coordinator!!,
                drinkName = displayDrink?.name.orEmpty(),
                profileName = displayProfile?.name.orEmpty(),
                beanNames = displayBeanNames,
                grinderName = activeGrinderName,
                isAppControlDisabled = preferences.appControlDisabled,
                onExit = {},
                onOpenQuickCapture = { openQuickCapture(it.id) },
            )
        }

        if (sessionState != null && shouldMoveSessionToBackground(sessionState)) {
            BackHandler { activity?.moveTaskToBack(true) }
        } else if (selectedTab == MainTab.Beans && beansOpenedProfileId != null &&
            shouldHandleBeansProfileBack(sessionState, coordinator?.preparationBackAction)
        ) {
            BackHandler { beansOpenedProfileId = null }
        }

        val associationGrinder = grinders.firstOrNull {
            it.id.toString() == visibleAssociationGrinderId
        }
        val unassignedProfileCount = profiles.count { it.grinderId == null }
        if (associationGrinder != null && unassignedProfileCount > 0) {
            ProfileAssociationSheet(
                grinder = associationGrinder,
                unassignedProfileCount = unassignedProfileCount,
                onAccept = {
                    visibleAssociationGrinderId = null
                    scope.launch {
                        container.repository.linkUnassignedProfiles(associationGrinder.id)
                    }
                },
                onDismiss = { visibleAssociationGrinderId = null },
            )
        }

        AnimatedVisibility(
            visible = rootToast != null,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(horizontal = 24.dp, vertical = 28.dp),
        ) {
            ToastView(text = rootToast.orEmpty())
        }
        LaunchedEffect(rootToast) {
            if (rootToast != null) {
                kotlinx.coroutines.delay(2_200)
                rootToast = null
            }
        }
    }
}

@Composable
private fun MainNavigationBar(
    selectedTab: MainTab,
    pendingRecordCount: Int,
    onSelect: (MainTab) -> Unit,
) {
    NavigationBar(containerColor = BochoyColors.NavBackground) {
        MainTab.entries.forEach { item ->
            NavigationBarItem(
                selected = item == selectedTab,
                onClick = { onSelect(item) },
                modifier = Modifier.testTag("tab.${item.name}"),
                icon = {
                    if (item == MainTab.Records && pendingRecordCount > 0) {
                        BadgedBox(
                            badge = { Badge { Text(pendingRecordCount.toString()) } },
                        ) {
                            Icon(item.icon, contentDescription = null)
                        }
                    } else {
                        Icon(item.icon, contentDescription = null)
                    }
                },
                label = { Text(stringResource(item.label)) },
                colors = NavigationBarItemDefaults.colors(
                    selectedIconColor = BochoyColors.AccentDark,
                    selectedTextColor = BochoyColors.AccentDark,
                    indicatorColor = BochoyColors.BlueSoft,
                    unselectedIconColor = BochoyColors.Muted,
                    unselectedTextColor = BochoyColors.Muted,
                ),
            )
        }
    }
}

private fun CoreDiscoveredGrinder.toUiModel() = UiDiscoveredGrinder(
    transportAddress = transportAddress,
    name = name,
    rssi = rssi,
)

private fun UiDiscoveredGrinder.toCoreModel() = CoreDiscoveredGrinder(
    transportAddress = transportAddress,
    name = name,
    rssi = rssi,
)

private fun startExternalActivity(context: Context, activity: Activity?, intent: Intent) {
    if (activity != null) {
        activity.startActivity(intent)
    } else {
        context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }
}

private fun Context.findActivity(): Activity? {
    var current = this
    while (current is ContextWrapper) {
        if (current is Activity) return current
        current = current.baseContext
    }
    return null
}

private fun isBluetoothEnabled(context: Context): Boolean = runCatching {
    context.getSystemService(BluetoothManager::class.java)?.adapter?.isEnabled == true
}.getOrDefault(false)
