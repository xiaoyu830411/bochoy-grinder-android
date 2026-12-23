package com.yanglinkui.bochoy.grinder.ui.settings

import androidx.annotation.StringRes
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.outlined.Bluetooth
import androidx.compose.material.icons.outlined.BluetoothDisabled
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.GppMaybe
import androidx.compose.material.icons.outlined.IosShare
import androidx.compose.material.icons.outlined.KeyboardArrowDown
import androidx.compose.material.icons.outlined.LinkOff
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.invisibleToUser
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.yanglinkui.bochoy.grinder.R
import com.yanglinkui.bochoy.grinder.core.ble.TransportException
import com.yanglinkui.bochoy.grinder.data.preferences.AppLanguage
import com.yanglinkui.bochoy.grinder.domain.DemoSeed
import com.yanglinkui.bochoy.grinder.domain.Grinder
import com.yanglinkui.bochoy.grinder.ui.components.LargeTitle
import com.yanglinkui.bochoy.grinder.ui.components.PrototypeCard
import com.yanglinkui.bochoy.grinder.ui.components.SoftBadge
import com.yanglinkui.bochoy.grinder.ui.onboarding.DiscoveredGrinder
import com.yanglinkui.bochoy.grinder.ui.safety.SafetyUseSheet
import com.yanglinkui.bochoy.grinder.ui.theme.BochoyColors
import com.yanglinkui.bochoy.grinder.ui.theme.BochoyGrinderTheme
import java.util.UUID
import kotlin.math.roundToInt
import kotlinx.coroutines.launch

private enum class LanguageOption(
    @StringRes val labelRes: Int,
    val language: AppLanguage,
) {
    System(R.string.settings_language_system, AppLanguage.system),
    ZhHans(R.string.settings_language_zh_hans, AppLanguage.zhHans),
    En(R.string.settings_language_en, AppLanguage.en),
}

/**
 * Settings tab matching frozen iOS `SettingsView` groups and hierarchy in Material 3:
 *
 * 1. Collapsible paired grinders (sorted by creation time, persisted Default) with inline
 *    connect/retry/disconnect, left-swipe (plus long-press / TalkBack) Edit, Set Default & Delete,
 *    and Pair Grinder entry opening [GrinderPairingSheet].
 * 2. Grinder Control: Disable App Start & Stop.
 * 3. Grind Records: Record New Grinds.
 * 4. Language: Follow System / 简体中文 / English (immediate [onLanguageChange]).
 * 5. Safe Use review sheet (same copy as first-run gate, no acknowledge button).
 * 6. Export Diagnostics (medium sheet -> system Share or [onShareDiagnostics]).
 * 7. App brand + version display, plus optional Bluetooth permission status hooks.
 *
 * Unbind asks for explicit profile-transfer and default-replacement choices. The connection
 * manager performs its active-operation check before disconnecting or deleting anything.
 * No BLE object is created here and no callback ever starts a motor.
 */
@Composable
fun SettingsTab(
    uiState: SettingsUiState,
    modifier: Modifier = Modifier,
    onStartScan: () -> Unit = {},
    onStopScan: () -> Unit = {},
    onConnect: suspend (UUID) -> Result<Unit> = { Result.success(Unit) },
    onDisconnect: (UUID) -> Unit = {},
    onPairDevice: suspend (device: DiscoveredGrinder, name: String) -> Result<Unit> =
        { _, _ -> Result.success(Unit) },
    onPairingSheetClosed: () -> Unit = {},
    onRenameGrinder: suspend (UUID, String) -> Result<Unit> = { _, _ -> Result.success(Unit) },
    onSetDefaultGrinder: suspend (UUID) -> Result<Unit> = { Result.success(Unit) },
    onUnbindGrinder: suspend (UUID, UUID?, UUID?) -> Result<Unit> =
        { _, _, _ -> Result.success(Unit) },
    canDeleteGrinder: (UUID) -> Boolean = { true },
    onAppControlDisabledChange: (Boolean) -> Unit = {},
    onRecordingEnabledChange: (Boolean) -> Unit = {},
    onLanguageChange: (AppLanguage) -> Unit = {},
    onExportDiagnostics: suspend () -> String = { "" },
    onShareDiagnostics: ((String) -> Unit)? = null,
    onRequestBluetoothPermission: (() -> Unit)? = null,
    onOpenAppSettings: (() -> Unit)? = null,
    onDismissError: () -> Unit = {},
) {
    val scope = rememberCoroutineScope()
    val sortedGrinders = remember(uiState.grinders) {
        SettingsPresentation.sortedGrinders(uiState.grinders)
    }

    var expanded by rememberSaveable { mutableStateOf(true) }
    var showPairing by rememberSaveable { mutableStateOf(false) }
    var showSafety by rememberSaveable { mutableStateOf(false) }
    var editingGrinderAddress by rememberSaveable { mutableStateOf<String?>(null) }
    var unbindGrinderAddress by rememberSaveable { mutableStateOf<String?>(null) }
    var openGrinderId by remember { mutableStateOf<UUID?>(null) }
    var locallyConnectingIds by remember { mutableStateOf<Set<UUID>>(emptySet()) }
    var pairingDeviceAddress by remember { mutableStateOf<String?>(null) }
    var pairingError by remember { mutableStateOf<SettingsError?>(null) }
    var diagnosticText by remember { mutableStateOf<String?>(null) }
    var localError by remember { mutableStateOf<SettingsError?>(null) }

    val editingGrinder = sortedGrinders.firstOrNull { it.transportAddress == editingGrinderAddress }
    val unbindGrinder = sortedGrinders.firstOrNull { it.transportAddress == unbindGrinderAddress }
    val activeError = uiState.error ?: localError

    fun connectPaired(grinder: Grinder) {
        openGrinderId = null
        if (grinder.id in locallyConnectingIds) return
        locallyConnectingIds = locallyConnectingIds + grinder.id
        scope.launch {
            try {
                val result = runCatching { onConnect(grinder.id).getOrThrow() }
                if (result.isFailure) {
                    localError = result.exceptionOrNull()?.toSettingsError()
                        ?: SettingsError.ConnectionFailed
                }
            } finally {
                locallyConnectingIds = locallyConnectingIds - grinder.id
            }
        }
    }

    fun pairDiscovered(device: DiscoveredGrinder) {
        if (pairingDeviceAddress != null) return
        pairingDeviceAddress = device.transportAddress
        pairingError = null
        onStopScan()
        scope.launch {
            try {
                val result = runCatching { onPairDevice(device, device.name).getOrThrow() }
                if (result.isSuccess) {
                    showPairing = false
                    onPairingSheetClosed()
                } else {
                    pairingError = result.exceptionOrNull()?.toSettingsError()
                        ?: SettingsError.ConnectionFailed
                }
            } finally {
                pairingDeviceAddress = null
            }
        }
    }

    fun exportDiagnostics() {
        scope.launch {
            val text = runCatching { onExportDiagnostics() }.getOrDefault("")
            diagnosticText = text
        }
    }

    Surface(
        modifier = modifier
            .fillMaxSize()
            .testTag("screen.settings"),
        color = BochoyColors.Background,
        contentColor = BochoyColors.Ink,
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .testTag("settings.list"),
        ) {
            item(key = "header") {
                LargeTitle(
                    title = stringResource(R.string.tab_settings),
                    subtitle = stringResource(R.string.settings_hint),
                    modifier = Modifier.padding(horizontal = 22.dp),
                )
            }

            item(key = "grinders_header") {
                GrindersSectionHeader(
                    count = sortedGrinders.size,
                    expanded = expanded,
                    onToggle = {
                        expanded = !expanded
                        if (!expanded) openGrinderId = null
                    },
                )
            }

            if (expanded) {
                items(sortedGrinders, key = { it.id }) { grinder ->
                    val isDefault = grinder.isDefault
                    val reportedStatus = SettingsPresentation.connectionStatus(
                        grinder.id,
                        uiState.connectionStates,
                    )
                    val status = if (
                        grinder.id in locallyConnectingIds &&
                        reportedStatus == GrinderConnectionStatus.Disconnected
                    ) {
                        GrinderConnectionStatus.Connecting
                    } else {
                        reportedStatus
                    }
                    SwipeableGrinderRow(
                        grinder = grinder,
                        status = status,
                        isDefault = isDefault,
                        isOpen = openGrinderId == grinder.id,
                        onOpen = { openGrinderId = grinder.id },
                        onClose = { if (openGrinderId == grinder.id) openGrinderId = null },
                        onConnect = { connectPaired(grinder) },
                        onDisconnect = {
                            openGrinderId = null
                            onDisconnect(grinder.id)
                        },
                        onEdit = {
                            openGrinderId = null
                            editingGrinderAddress = grinder.transportAddress
                        },
                        onSetDefault = {
                            openGrinderId = null
                            scope.launch { onSetDefaultGrinder(grinder.id) }
                        },
                        onUnbind = {
                            openGrinderId = null
                            if (canDeleteGrinder(grinder.id)) {
                                unbindGrinderAddress = grinder.transportAddress
                            }
                        },
                        canDelete = canDeleteGrinder(grinder.id),
                    )
                }

                item(key = "pair_grinder") {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 22.dp)
                            .padding(top = 5.dp),
                    ) {
                        TextButton(
                            onClick = {
                                pairingError = null
                                showPairing = true
                            },
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("settings.pairGrinder"),
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Bluetooth,
                                contentDescription = null,
                                tint = BochoyColors.AccentDark,
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = stringResource(R.string.settings_pair_grinder),
                                fontSize = 14.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = BochoyColors.AccentDark,
                            )
                        }
                    }
                }
            }

            if (!uiState.isDemoMode && uiState.permissionState.needsAttention) {
                item(key = "permission_status") {
                    PermissionStatusCard(
                        permissionState = uiState.permissionState,
                        onRequestPermission = onRequestBluetoothPermission,
                        onOpenSettings = onOpenAppSettings,
                    )
                }
            }

            item(key = "control_header") {
                SettingsSectionHeader(titleRes = R.string.settings_control)
            }
            item(key = "control_toggle") {
                SettingsSwitchRow(
                    title = stringResource(R.string.settings_app_control_disabled),
                    hint = stringResource(R.string.settings_app_control_disabled_hint),
                    checked = uiState.preferences.appControlDisabled,
                    onCheckedChange = onAppControlDisabledChange,
                    modifier = Modifier.testTag("settings.appControl.toggle"),
                )
            }

            item(key = "records_header") {
                SettingsSectionHeader(titleRes = R.string.settings_records)
            }
            item(key = "records_toggle") {
                SettingsSwitchRow(
                    title = stringResource(R.string.settings_record_new_grinds),
                    hint = stringResource(R.string.settings_record_new_grinds_hint),
                    checked = uiState.preferences.recordingEnabled,
                    onCheckedChange = onRecordingEnabledChange,
                    showDivider = true,
                    modifier = Modifier.testTag("settings.recording.toggle"),
                )
            }

            item(key = "language") {
                LanguagePickerRow(
                    selected = uiState.preferences.language,
                    onSelect = onLanguageChange,
                )
            }

            item(key = "safety") {
                SettingsActionRow(
                    icon = Icons.Outlined.GppMaybe,
                    titleRes = R.string.settings_safety,
                    minHeight = 48.dp,
                    onClick = { showSafety = true },
                    modifier = Modifier.testTag("settings.safety"),
                )
            }

            item(key = "diagnostics") {
                SettingsActionRow(
                    icon = Icons.Outlined.IosShare,
                    titleRes = R.string.diagnostics_export,
                    minHeight = 68.dp,
                    onClick = { exportDiagnostics() },
                    modifier = Modifier.testTag("diagnostics.export"),
                )
            }

            item(key = "version") {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 22.dp)
                        .heightIn(min = 48.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = stringResource(R.string.app_brand),
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = BochoyColors.Ink,
                    )
                    Spacer(Modifier.weight(1f))
                    Text(
                        text = uiState.appVersion,
                        fontSize = 13.sp,
                        color = BochoyColors.Muted,
                        modifier = Modifier.testTag("settings.version"),
                    )
                }
            }

            item(key = "bottom_inset") {
                Spacer(
                    Modifier
                        .height(24.dp)
                        .navigationBarsPadding(),
                )
            }
        }
    }

    if (showPairing) {
        val unavailableAddresses = remember(
            uiState.discoveredGrinders,
            sortedGrinders,
            uiState.connectionStates,
        ) {
            uiState.discoveredGrinders
                .filter {
                    SettingsPresentation.isDiscoveredDeviceUnavailable(
                        device = it,
                        grinders = sortedGrinders,
                        connectionStates = uiState.connectionStates,
                    )
                }
                .mapTo(mutableSetOf()) { it.transportAddress }
        }
        GrinderPairingSheet(
            discoveredGrinders = uiState.discoveredGrinders,
            isScanning = uiState.isScanning,
            onStartScan = onStartScan,
            onStopScan = onStopScan,
            onSelectDevice = { device -> pairDiscovered(device) },
            onDismiss = {
                showPairing = false
                onPairingSheetClosed()
            },
            unavailableAddresses = unavailableAddresses,
            pairingDeviceAddress = pairingDeviceAddress,
            pairingError = pairingError,
        )
    }

    if (editingGrinder != null) {
        GrinderRenameSheet(
            grinder = editingGrinder,
            onSave = { newName ->
                scope.launch { onRenameGrinder(editingGrinder.id, newName) }
            },
            onDismiss = { editingGrinderAddress = null },
        )
    }

    if (unbindGrinder != null) {
        UnbindGrinderConfirmationSheet(
            grinder = unbindGrinder,
            remainingGrinders = sortedGrinders.filter { it.id != unbindGrinder.id },
            affectedProfileCount = uiState.profileCountsByGrinderId[unbindGrinder.id] ?: 0,
            onConfirm = { transferProfilesTo, replacementDefault ->
                unbindGrinderAddress = null
                scope.launch {
                    onUnbindGrinder(unbindGrinder.id, transferProfilesTo, replacementDefault)
                }
            },
            onDismiss = { unbindGrinderAddress = null },
        )
    }

    if (showSafety) {
        SafetyUseSheet(onDismiss = { showSafety = false })
    }

    val exportText = diagnosticText
    if (exportText != null) {
        DiagnosticExportSheet(
            text = exportText,
            onShare = onShareDiagnostics?.let { share -> { share(exportText) } },
            onDismiss = { diagnosticText = null },
        )
    }

    if (activeError != null) {
        AlertDialog(
            onDismissRequest = {
                localError = null
                onDismissError()
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        localError = null
                        onDismissError()
                    },
                    modifier = Modifier.testTag("settings.error.ok"),
                ) {
                    Text(
                        text = stringResource(R.string.action_ok),
                        color = BochoyColors.AccentDark,
                    )
                }
            },
            title = {
                Text(
                    text = stringResource(R.string.error_title),
                    color = BochoyColors.Ink,
                )
            },
            text = {
                Text(
                    text = stringResource(activeError.messageRes),
                    color = BochoyColors.Muted,
                )
            },
            containerColor = BochoyColors.Surface,
            modifier = Modifier.testTag("settings.error.dialog"),
        )
    }
}

private fun Throwable.toSettingsError(): SettingsError =
    if (this is TransportException.BluetoothUnavailable) {
        SettingsError.BluetoothUnavailable
    } else {
        SettingsError.ConnectionFailed
    }

@Composable
private fun GrindersSectionHeader(
    count: Int,
    expanded: Boolean,
    onToggle: () -> Unit,
) {
    val chevronRotation by animateFloatAsState(
        targetValue = if (expanded) 180f else 0f,
        animationSpec = spring(dampingRatio = 0.85f, stiffness = 400f),
        label = "grindersChevron",
    )
    val expandedLabel = stringResource(if (expanded) R.string.action_done else R.string.action_continue)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onToggle)
            .padding(horizontal = 22.dp)
            .heightIn(min = 44.dp)
            .testTag("settings.grinders.toggle")
            .semantics {
                stateDescription = expandedLabel
            },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = stringResource(R.string.settings_paired_count, count),
            fontSize = 12.sp,
            fontWeight = FontWeight.Medium,
            color = BochoyColors.Muted,
        )
        Spacer(Modifier.weight(1f))
        Icon(
            imageVector = Icons.Outlined.KeyboardArrowDown,
            contentDescription = null,
            tint = BochoyColors.Muted,
            modifier = Modifier
                .size(19.dp)
                .rotate(chevronRotation),
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun SwipeableGrinderRow(
    grinder: Grinder,
    status: GrinderConnectionStatus,
    isDefault: Boolean,
    isOpen: Boolean,
    onOpen: () -> Unit,
    onClose: () -> Unit,
    onConnect: () -> Unit,
    onDisconnect: () -> Unit,
    onEdit: () -> Unit,
    onSetDefault: () -> Unit,
    onUnbind: () -> Unit,
    canDelete: Boolean,
) {
    val actionWidth = 76.dp
    val actionCount = (if (isDefault) 2 else 3) - if (canDelete) 0 else 1
    val totalActionsWidth = actionWidth * actionCount
    val density = LocalDensity.current
    val totalActionsWidthPx = remember(density) { with(density) { totalActionsWidth.toPx() } }
    var dragDelta by remember { mutableFloatStateOf(0f) }
    var showActionsMenu by remember { mutableStateOf(false) }

    val baseOffset = if (isOpen) -totalActionsWidthPx else 0f
    val animatedBase by animateFloatAsState(
        targetValue = baseOffset,
        animationSpec = spring(dampingRatio = 0.85f, stiffness = 400f),
        label = "grinderSwipeOffset",
    )
    val currentOffset = (animatedBase + dragDelta).coerceIn(-totalActionsWidthPx, 0f)

    val editLabel = stringResource(R.string.action_edit) + grinder.name
    val setDefaultLabel = stringResource(R.string.settings_set_default) + grinder.name
    val unbindLabel = stringResource(R.string.action_delete_grinder) + grinder.name

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 68.dp),
    ) {
        Row(
            modifier = Modifier
                .matchParentSize()
                .padding(end = 22.dp)
                .semantics { if (!isOpen) invisibleToUser() },
            horizontalArrangement = Arrangement.End,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (!isDefault) {
                SwipeActionButton(
                    icon = Icons.Outlined.Check,
                    label = stringResource(R.string.settings_set_default),
                    contentDescription = setDefaultLabel,
                    containerColor = BochoyColors.Accent,
                    contentColor = BochoyColors.Background,
                    width = actionWidth,
                    onClick = onSetDefault,
                    modifier = Modifier.testTag("settings.grinder.default.${grinder.id}"),
                )
            }
            SwipeActionButton(
                icon = Icons.Outlined.Edit,
                label = stringResource(R.string.action_edit),
                contentDescription = editLabel,
                containerColor = BochoyColors.BlueSoft,
                contentColor = BochoyColors.AccentDark,
                width = actionWidth,
                onClick = onEdit,
                modifier = Modifier.testTag("settings.grinder.edit.${grinder.id}"),
            )
            if (canDelete) {
                SwipeActionButton(
                    icon = Icons.Outlined.LinkOff,
                    label = stringResource(R.string.action_delete_grinder),
                    contentDescription = unbindLabel,
                    containerColor = BochoyColors.Danger,
                    contentColor = BochoyColors.Ink,
                    width = actionWidth,
                    onClick = onUnbind,
                    modifier = Modifier.testTag("settings.grinder.unbind.${grinder.id}"),
                )
            }
        }

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .offset { IntOffset(currentOffset.roundToInt(), 0) }
                .background(BochoyColors.Background)
                .testTag("settings.grinder.row.${grinder.id}")
                .combinedClickable(
                    onClick = { if (isOpen) onClose() },
                    onLongClick = { showActionsMenu = true },
                )
                .pointerInput(totalActionsWidthPx) {
                    detectHorizontalDragGestures(
                        onDragStart = { dragDelta = 0f },
                        onDragEnd = {
                            val shouldOpen = !isOpen && dragDelta < -totalActionsWidthPx * 0.35f
                            val shouldClose = isOpen && dragDelta > totalActionsWidthPx * 0.35f
                            dragDelta = 0f
                            if (shouldOpen) onOpen()
                            if (shouldClose) onClose()
                        },
                        onDragCancel = { dragDelta = 0f },
                    ) { _, dragAmount ->
                        dragDelta = (dragDelta + dragAmount)
                            .coerceIn(-totalActionsWidthPx - baseOffset, -baseOffset)
                    }
                }
                .semantics {
                    customActions = buildList {
                        if (!isDefault) {
                            add(CustomAccessibilityAction(setDefaultLabel) {
                                onSetDefault()
                                true
                            })
                        }
                        add(CustomAccessibilityAction(editLabel) {
                            onEdit()
                            true
                        })
                        if (canDelete) {
                            add(CustomAccessibilityAction(unbindLabel) {
                                onUnbind()
                                true
                            })
                        }
                    }
                },
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 68.dp)
                    .padding(horizontal = 22.dp),
                horizontalArrangement = Arrangement.spacedBy(13.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    imageVector = Icons.Outlined.Settings,
                    contentDescription = null,
                    tint = BochoyColors.Accent,
                    modifier = Modifier.size(21.dp),
                )
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Text(
                        text = grinder.name,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = BochoyColors.Ink,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = stringResource(status.labelRes()),
                        fontSize = 11.sp,
                        color = BochoyColors.Muted,
                    )
                }
                if (isDefault) {
                    SoftBadge(text = stringResource(R.string.settings_default))
                }
                when (status) {
                    GrinderConnectionStatus.Connecting -> {
                        TextButton(
                            onClick = {},
                            enabled = false,
                            modifier = Modifier
                                .widthIn(min = 60.dp)
                                .heightIn(min = 44.dp),
                        ) {
                            Text(
                                text = stringResource(R.string.state_connecting),
                                fontSize = 13.sp,
                                fontWeight = FontWeight.SemiBold,
                            )
                        }
                    }

                    GrinderConnectionStatus.Connected -> {
                        TextButton(
                            onClick = onDisconnect,
                            modifier = Modifier
                                .widthIn(min = 60.dp)
                                .heightIn(min = 44.dp)
                                .testTag("settings.grinder.disconnect.${grinder.id}"),
                        ) {
                            Text(
                                text = stringResource(R.string.action_disconnect),
                                fontSize = 14.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = BochoyColors.Muted,
                            )
                        }
                    }

                    GrinderConnectionStatus.Disconnected -> {
                        TextButton(
                            onClick = onConnect,
                            modifier = Modifier
                                .widthIn(min = 60.dp)
                                .heightIn(min = 44.dp)
                                .testTag("settings.grinder.connect.${grinder.id}"),
                        ) {
                            Text(
                                text = stringResource(R.string.action_retry),
                                fontSize = 14.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = BochoyColors.AccentDark,
                            )
                        }
                    }
                }
            }
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(1.dp)
                    .background(BochoyColors.Line),
            )
        }

        Box(modifier = Modifier.align(Alignment.CenterEnd)) {
            DropdownMenu(
                expanded = showActionsMenu,
                onDismissRequest = { showActionsMenu = false },
                modifier = Modifier.background(BochoyColors.Surface),
            ) {
                if (!isDefault) {
                    DropdownMenuItem(
                        text = { Text(setDefaultLabel, color = BochoyColors.Ink) },
                        leadingIcon = {
                            Icon(
                                Icons.Outlined.Check,
                                contentDescription = null,
                                tint = BochoyColors.AccentDark,
                            )
                        },
                        onClick = {
                            showActionsMenu = false
                            onSetDefault()
                        },
                        modifier = Modifier.testTag("settings.grinder.default.menu.${grinder.id}"),
                    )
                }
                DropdownMenuItem(
                    text = { Text(editLabel, color = BochoyColors.Ink) },
                    leadingIcon = {
                        Icon(
                            Icons.Outlined.Edit,
                            contentDescription = null,
                            tint = BochoyColors.AccentDark,
                        )
                    },
                    onClick = {
                        showActionsMenu = false
                        onEdit()
                    },
                )
                if (canDelete) {
                    DropdownMenuItem(
                        text = { Text(unbindLabel, color = BochoyColors.Danger) },
                        leadingIcon = {
                            Icon(
                                Icons.Outlined.LinkOff,
                                contentDescription = null,
                                tint = BochoyColors.Danger,
                            )
                        },
                        onClick = {
                            showActionsMenu = false
                            onUnbind()
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun SwipeActionButton(
    icon: ImageVector,
    label: String,
    contentDescription: String,
    containerColor: androidx.compose.ui.graphics.Color,
    contentColor: androidx.compose.ui.graphics.Color,
    width: androidx.compose.ui.unit.Dp,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .width(width)
            .fillMaxHeight()
            .background(containerColor)
            .clickable(onClick = onClick)
            .semantics { this.contentDescription = contentDescription },
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = contentColor,
            modifier = Modifier.size(20.dp),
        )
        Spacer(Modifier.height(4.dp))
        Text(
            text = label,
            fontSize = 12.sp,
            color = contentColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun SettingsSectionHeader(
    @StringRes titleRes: Int,
) {
    Text(
        text = stringResource(titleRes),
        fontSize = 12.sp,
        fontWeight = FontWeight.Medium,
        color = BochoyColors.Muted,
        modifier = Modifier.padding(start = 22.dp, end = 22.dp, top = 20.dp, bottom = 6.dp),
    )
}

@Composable
private fun SettingsSwitchRow(
    title: String,
    hint: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    showDivider: Boolean = false,
) {
    Column(modifier = modifier) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .toggleable(
                    value = checked,
                    role = Role.Switch,
                    onValueChange = onCheckedChange,
                )
                .padding(horizontal = 22.dp, vertical = 8.dp)
                .heightIn(min = 48.dp),
            horizontalArrangement = Arrangement.spacedBy(14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(
                    text = title,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = BochoyColors.Ink,
                )
                Text(
                    text = hint,
                    fontSize = 11.sp,
                    lineHeight = 15.sp,
                    color = BochoyColors.Muted,
                )
            }
            Switch(
                checked = checked,
                onCheckedChange = null,
                colors = SwitchDefaults.colors(
                    checkedTrackColor = BochoyColors.Accent,
                    checkedThumbColor = androidx.compose.ui.graphics.Color.White,
                    checkedBorderColor = BochoyColors.Accent,
                    uncheckedTrackColor = BochoyColors.SecondaryButton,
                    uncheckedThumbColor = BochoyColors.Muted,
                    uncheckedBorderColor = BochoyColors.Line,
                ),
            )
        }
        if (showDivider) {
            HorizontalDivider(
                modifier = Modifier.padding(horizontal = 22.dp),
                thickness = 1.dp,
                color = BochoyColors.Line,
            )
        }
    }
}

@Composable
private fun LanguagePickerRow(
    selected: AppLanguage,
    onSelect: (AppLanguage) -> Unit,
) {
    var menuExpanded by remember { mutableStateOf(false) }
    val options = LanguageOption.entries
    val selectedOption = options.firstOrNull { it.language == selected } ?: LanguageOption.System

    Column {
        Box(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { menuExpanded = true }
                    .padding(horizontal = 22.dp, vertical = 8.dp)
                    .heightIn(min = 48.dp)
                    .testTag("settings.language.picker"),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = stringResource(R.string.settings_language),
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = BochoyColors.Ink,
                )
                Spacer(Modifier.weight(1f))
                Text(
                    text = stringResource(selectedOption.labelRes),
                    fontSize = 14.sp,
                    color = BochoyColors.Muted,
                )
                Spacer(Modifier.width(6.dp))
                Icon(
                    imageVector = Icons.Outlined.KeyboardArrowDown,
                    contentDescription = null,
                    tint = BochoyColors.Muted,
                    modifier = Modifier.size(18.dp),
                )
            }
            DropdownMenu(
                expanded = menuExpanded,
                onDismissRequest = { menuExpanded = false },
                modifier = Modifier.background(BochoyColors.Surface),
            ) {
                options.forEach { option ->
                    DropdownMenuItem(
                        text = {
                            Text(
                                text = stringResource(option.labelRes),
                                color = BochoyColors.Ink,
                            )
                        },
                        leadingIcon = {
                            if (option == selectedOption) {
                                Icon(
                                    imageVector = Icons.Outlined.Check,
                                    contentDescription = null,
                                    tint = BochoyColors.AccentDark,
                                )
                            } else {
                                Spacer(Modifier.size(24.dp))
                            }
                        },
                        onClick = {
                            menuExpanded = false
                            onSelect(option.language)
                        },
                        modifier = Modifier.testTag("settings.language.${option.language.rawValue}"),
                    )
                }
            }
        }
        HorizontalDivider(
            modifier = Modifier.padding(horizontal = 22.dp),
            thickness = 1.dp,
            color = BochoyColors.Line,
        )
    }
}

@Composable
private fun SettingsActionRow(
    icon: ImageVector,
    @StringRes titleRes: Int,
    minHeight: androidx.compose.ui.unit.Dp,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(4.dp))
                .clickable(onClick = onClick)
                .padding(horizontal = 22.dp)
                .heightIn(min = minHeight),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = BochoyColors.AccentDark,
                modifier = Modifier.size(20.dp),
            )
            Spacer(Modifier.width(12.dp))
            Text(
                text = stringResource(titleRes),
                fontSize = 14.sp,
                fontWeight = FontWeight.Medium,
                color = BochoyColors.Ink,
                modifier = Modifier.weight(1f),
            )
            Icon(
                imageVector = Icons.AutoMirrored.Outlined.KeyboardArrowRight,
                contentDescription = null,
                tint = BochoyColors.Muted,
                modifier = Modifier.size(18.dp),
            )
        }
        HorizontalDivider(
            modifier = Modifier.padding(horizontal = 22.dp),
            thickness = 1.dp,
            color = BochoyColors.Line,
        )
    }
}

@Composable
private fun PermissionStatusCard(
    permissionState: BluetoothPermissionUiState,
    onRequestPermission: (() -> Unit)?,
    onOpenSettings: (() -> Unit)?,
) {
    PrototypeCard(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 22.dp, vertical = 8.dp)
            .testTag("settings.permission.card"),
    ) {
        Row(
            modifier = Modifier.padding(16.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                imageVector = Icons.Outlined.BluetoothDisabled,
                contentDescription = null,
                tint = BochoyColors.AccentDark,
            )
            Text(
                text = stringResource(R.string.error_bluetooth),
                fontSize = 12.sp,
                lineHeight = 17.sp,
                color = BochoyColors.Muted,
                modifier = Modifier.weight(1f),
            )
        }
        val action: (() -> Unit)? = when {
            !permissionState.hasRequiredPermissions && !permissionState.isPermanentlyDenied ->
                onRequestPermission
            else -> onOpenSettings ?: onRequestPermission
        }
        if (action != null) {
            TextButton(
                onClick = action,
                modifier = Modifier
                    .align(Alignment.End)
                    .padding(end = 8.dp, bottom = 4.dp)
                    .testTag("settings.permission.action"),
            ) {
                Text(
                    text = stringResource(
                        if (!permissionState.hasRequiredPermissions && !permissionState.isPermanentlyDenied) {
                            R.string.action_continue
                        } else {
                            R.string.action_retry
                        },
                    ),
                    color = BochoyColors.AccentDark,
                    fontWeight = FontWeight.SemiBold,
                )
            }
        }
    }
}

@Preview(showBackground = true, backgroundColor = 0xFF000000, heightDp = 900)
@Composable
private fun SettingsTabPreview() {
    val grinder = DemoSeed.demoGrinder()
    BochoyGrinderTheme {
        SettingsTab(
            uiState = SettingsUiState(
                grinders = listOf(grinder),
                connectionStates = mapOf(grinder.id to GrinderConnectionStatus.Disconnected),
            ),
        )
    }
}
