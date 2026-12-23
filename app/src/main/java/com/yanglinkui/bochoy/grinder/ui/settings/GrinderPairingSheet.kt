package com.yanglinkui.bochoy.grinder.ui.settings

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.SettingsInputAntenna
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.ModalBottomSheetProperties
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.yanglinkui.bochoy.grinder.R
import com.yanglinkui.bochoy.grinder.ui.components.PrimaryButton
import com.yanglinkui.bochoy.grinder.ui.components.PrototypeCard
import com.yanglinkui.bochoy.grinder.ui.components.SecondaryButton
import com.yanglinkui.bochoy.grinder.ui.onboarding.DiscoveredGrinder
import com.yanglinkui.bochoy.grinder.ui.theme.BochoyColors
import com.yanglinkui.bochoy.grinder.ui.theme.BochoyGrinderTheme

/**
 * Add-another-grinder scan sheet (frozen iOS `GrinderPairingSheet`).
 *
 * Keeps the frozen iOS empty state as-is: when idle with no results, only the Scan button is
 * shown above an empty list area (no extra illustration or redesigned empty copy).
 * Selecting a device invokes [onSelectDevice]; the caller owns visibility and dismisses via
 * [onDismiss] once pairing succeeds (matching frozen iOS `if await model.pair(...) { dismiss() }`).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GrinderPairingSheet(
    discoveredGrinders: List<DiscoveredGrinder>,
    isScanning: Boolean,
    onStartScan: () -> Unit,
    onStopScan: () -> Unit,
    onSelectDevice: (DiscoveredGrinder) -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    unavailableAddresses: Set<String> = emptySet(),
    pairingDeviceAddress: String? = null,
    pairingError: SettingsError? = null,
) {
    val isPairing = pairingDeviceAddress != null
    val currentIsPairing by rememberUpdatedState(isPairing)
    val sheetState = rememberModalBottomSheetState(
        skipPartiallyExpanded = true,
        confirmValueChange = { value -> value != SheetValue.Hidden || !currentIsPairing },
    )
    DisposableEffect(Unit) {
        onDispose { onStopScan() }
    }

    ModalBottomSheet(
        onDismissRequest = { if (!isPairing) onDismiss() },
        modifier = modifier,
        containerColor = BochoyColors.Surface,
        contentColor = BochoyColors.Ink,
        sheetState = sheetState,
        properties = ModalBottomSheetProperties(shouldDismissOnBackPress = false),
    ) {
        BackHandler {
            if (!isPairing) onDismiss()
        }
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .fillMaxHeight(0.85f)
                .navigationBarsPadding()
                .testTag("settings.pairing.sheet"),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp),
            ) {
                TextButton(
                    onClick = onDismiss,
                    enabled = !isPairing,
                    modifier = Modifier
                        .align(Alignment.CenterStart)
                        .padding(start = 12.dp)
                        .testTag("settings.pairing.done"),
                ) {
                    Text(
                        text = stringResource(R.string.action_done),
                        color = BochoyColors.AccentDark,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
                Text(
                    text = stringResource(R.string.settings_pair_grinder),
                    modifier = Modifier.align(Alignment.Center),
                    style = MaterialTheme.typography.titleMedium,
                    color = BochoyColors.Ink,
                )
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 22.dp)
                    .padding(bottom = 22.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                if (isScanning) {
                    SecondaryButton(
                        text = stringResource(R.string.action_stop_scan),
                        onClick = onStopScan,
                        enabled = !isPairing,
                        modifier = Modifier.testTag("settings.pairing.stopScan"),
                    )
                    Row(
                        modifier = Modifier.align(Alignment.CenterHorizontally),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(16.dp),
                            color = BochoyColors.AccentDark,
                            strokeWidth = 2.dp,
                        )
                        Text(
                            text = stringResource(R.string.settings_scanning),
                            fontSize = 12.sp,
                            color = BochoyColors.Muted,
                        )
                    }
                } else {
                    PrimaryButton(
                        text = stringResource(R.string.action_scan),
                        onClick = onStartScan,
                        enabled = !isPairing,
                        modifier = Modifier.testTag("settings.pairing.scan"),
                    )
                }

                if (pairingError != null) {
                    Text(
                        text = stringResource(pairingError.messageRes),
                        fontSize = 13.sp,
                        color = BochoyColors.Danger,
                        modifier = Modifier.testTag("settings.pairing.error"),
                    )
                }

                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f, fill = false)
                        .heightIn(min = 120.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    items(discoveredGrinders, key = { it.transportAddress }) { device ->
                        val unavailable = device.transportAddress in unavailableAddresses
                        val isPairingRow = pairingDeviceAddress == device.transportAddress
                        PrototypeCard(
                            modifier = Modifier
                                .fillMaxWidth()
                                .alpha(if (unavailable) 0.5f else 1f)
                                .clickable(enabled = !isPairing && !unavailable) {
                                    onSelectDevice(device)
                                }
                                .testTag("settings.pairing.device.${device.name}"),
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(16.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.SettingsInputAntenna,
                                    contentDescription = null,
                                    tint = BochoyColors.AccentDark,
                                )
                                Spacer(Modifier.width(12.dp))
                                Text(
                                    text = device.name,
                                    fontSize = 16.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = BochoyColors.Ink,
                                    modifier = Modifier.weight(1f),
                                )
                                if (isPairingRow) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(16.dp),
                                        color = BochoyColors.AccentDark,
                                        strokeWidth = 2.dp,
                                    )
                                    Spacer(Modifier.width(8.dp))
                                    Text(
                                        text = stringResource(R.string.state_connecting),
                                        fontSize = 12.sp,
                                        color = BochoyColors.Muted,
                                    )
                                } else {
                                    Text(
                                        text = "${device.rssi} dBm",
                                        fontSize = 12.sp,
                                        color = BochoyColors.Muted,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Preview(showBackground = true, backgroundColor = 0xFF12181F)
@Composable
private fun GrinderPairingSheetPreview() {
    BochoyGrinderTheme {
        GrinderPairingSheet(
            discoveredGrinders = listOf(
                DiscoveredGrinder("02:00:00:00:0A:12", "CRYSTAL-A12", -42),
            ),
            isScanning = true,
            onStartScan = {},
            onStopScan = {},
            onSelectDevice = {},
            onDismiss = {},
        )
    }
}
