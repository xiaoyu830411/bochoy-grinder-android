package com.yanglinkui.bochoy.grinder.ui.onboarding

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Bluetooth
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.yanglinkui.bochoy.grinder.R
import com.yanglinkui.bochoy.grinder.ui.theme.BochoyColors
import com.yanglinkui.bochoy.grinder.ui.theme.BochoyGrinderTheme
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * First-pairing onboarding wizard (frozen iOS `OnboardingView`).
 *
 * - Starts scanning on entry, settles the scanning banner after [scanSettleMillis] (900 ms),
 *   and stops scanning when leaving composition, rescanning, or starting pairing.
 * - Skip and completion are reported to the parent, which owns [com.yanglinkui.bochoy.grinder.data.preferences.AppPreferences]
 *   (`setOnboardingResolved`) and demo-mode suppression.
 * - Never instantiates BLE or starts a motor; pairing is delegated to [onPair].
 */
@Composable
fun OnboardingScreen(
    discoveredGrinders: List<DiscoveredGrinder>,
    onStartScan: () -> Unit,
    onStopScan: () -> Unit,
    onPair: suspend (device: DiscoveredGrinder, name: String) -> Result<Unit>,
    onSkip: () -> Unit,
    onCompleted: () -> Unit,
    modifier: Modifier = Modifier,
    defaultName: String = stringResource(R.string.onboarding_default_name),
    scanSettleMillis: Long = 900L,
) {
    var state by remember { mutableStateOf(OnboardingUiState(defaultName = defaultName)) }
    var scanGeneration by remember { mutableIntStateOf(0) }
    val scope = rememberCoroutineScope()
    val focusManager = LocalFocusManager.current
    val haptics = LocalHapticFeedback.current
    val nameFocusRequester = remember { FocusRequester() }

    val currentOnStartScan by rememberUpdatedState(onStartScan)
    val currentOnStopScan by rememberUpdatedState(onStopScan)
    val currentOnPair by rememberUpdatedState(onPair)
    val currentOnCompleted by rememberUpdatedState(onCompleted)

    LaunchedEffect(scanGeneration) {
        if (scanGeneration > 0) {
            state = state.rescanStarted()
        }
        currentOnStartScan()
        delay(scanSettleMillis)
        state = state.scanSettled()
    }

    DisposableEffect(Unit) {
        onDispose { currentOnStopScan() }
    }

    LaunchedEffect(state.selectedTransportAddress) {
        if (state.selectedTransportAddress != null) {
            nameFocusRequester.requestFocus()
        }
    }

    fun rescan() {
        if (state.isPairing) return
        focusManager.clearFocus()
        currentOnStopScan()
        scanGeneration += 1
    }

    fun pair() {
        if (!state.canPair) return
        focusManager.clearFocus()
        val device = state.selectedDevice(discoveredGrinders)
        val trimmedName = state.trimmedName
        state = state.pairStarted()
        currentOnStopScan()
        if (device == null) {
            state = state.pairFinished(success = false)
            return
        }
        scope.launch {
            val result = runCatching { currentOnPair(device, trimmedName).getOrThrow() }
            state = state.pairFinished(success = result.isSuccess)
            if (result.isSuccess) {
                currentOnCompleted()
            }
        }
    }

    Surface(
        modifier = modifier
            .fillMaxSize()
            .testTag("screen.onboarding"),
        color = BochoyColors.Background,
        contentColor = BochoyColors.Ink,
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .verticalScroll(rememberScrollState())
                .imePadding()
                .padding(horizontal = 24.dp)
                .padding(bottom = 25.dp)
                .navigationBarsPadding(),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp),
            ) {
                Text(
                    text = stringResource(R.string.onboarding_first_setup),
                    fontSize = 12.sp,
                    color = BochoyColors.Muted,
                    modifier = Modifier.align(Alignment.Center),
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    TextButton(
                        onClick = onSkip,
                        modifier = Modifier
                            .widthIn(min = 44.dp)
                            .heightIn(min = 44.dp)
                            .testTag("onboarding.skip"),
                    ) {
                        Text(
                            text = stringResource(R.string.onboarding_skip),
                            fontSize = 14.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = BochoyColors.AccentDark,
                        )
                    }
                    Spacer(Modifier.weight(1f))
                    Spacer(Modifier.size(44.dp))
                }
            }

            Text(
                text = stringResource(R.string.onboarding_bluetooth),
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                color = BochoyColors.AccentDark,
                modifier = Modifier.padding(bottom = 10.dp),
            )
            Text(
                text = stringResource(R.string.onboarding_title),
                fontSize = 30.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = (-0.9).sp,
                lineHeight = 36.sp,
                color = BochoyColors.Ink,
            )
            Text(
                text = stringResource(R.string.onboarding_subtitle),
                fontSize = 14.sp,
                lineHeight = 23.sp,
                color = BochoyColors.Muted,
                modifier = Modifier.padding(top = 10.dp),
            )

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 28.dp, bottom = 16.dp)
                    .heightIn(min = 48.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                ScanningBluetoothBadge(isScanning = state.isScanSettling)
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(5.dp),
                ) {
                    Text(
                        text = if (state.isScanSettling) {
                            stringResource(R.string.onboarding_scanning)
                        } else {
                            stringResource(R.string.onboarding_found, discoveredGrinders.size)
                        },
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = BochoyColors.Ink,
                    )
                    Text(
                        text = if (state.isScanSettling) {
                            stringResource(R.string.onboarding_scanning_hint)
                        } else {
                            stringResource(R.string.onboarding_select_hint)
                        },
                        fontSize = 12.sp,
                        color = BochoyColors.Muted,
                    )
                }
                if (!state.isScanSettling) {
                    TextButton(
                        onClick = { rescan() },
                        enabled = !state.isPairing,
                        modifier = Modifier
                            .widthIn(min = 44.dp)
                            .heightIn(min = 44.dp)
                            .testTag("onboarding.rescan"),
                    ) {
                        Text(
                            text = stringResource(R.string.onboarding_rescan),
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = BochoyColors.AccentDark,
                        )
                    }
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                discoveredGrinders.forEach { device ->
                    key(device.transportAddress) {
                        OnboardingDeviceCard(
                            device = device,
                            isSelected = state.selectedTransportAddress == device.transportAddress,
                            enabled = !state.isDeviceInteractionLocked,
                            onClick = {
                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                state = state.select(device.transportAddress)
                            },
                        )
                    }
                }
            }

            if (state.selectedTransportAddress != null) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 24.dp),
                    verticalArrangement = Arrangement.spacedBy(7.dp),
                ) {
                    Text(
                        text = stringResource(R.string.onboarding_name_label),
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = BochoyColors.Ink,
                    )
                    OutlinedTextField(
                        value = state.name,
                        onValueChange = { state = state.updateName(it) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .focusRequester(nameFocusRequester)
                            .testTag("onboarding.name"),
                        placeholder = {
                            Text(
                                text = stringResource(R.string.onboarding_name_placeholder),
                                color = BochoyColors.Muted,
                            )
                        },
                        singleLine = true,
                        textStyle = TextStyle(fontSize = 16.sp, color = BochoyColors.Ink),
                        keyboardOptions = KeyboardOptions(
                            capitalization = KeyboardCapitalization.None,
                            autoCorrectEnabled = false,
                            imeAction = ImeAction.Done,
                        ),
                        keyboardActions = KeyboardActions(
                            onDone = { focusManager.clearFocus() },
                        ),
                        shape = RoundedCornerShape(12.dp),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedTextColor = BochoyColors.Ink,
                            unfocusedTextColor = BochoyColors.Ink,
                            focusedContainerColor = BochoyColors.Surface,
                            unfocusedContainerColor = BochoyColors.Surface,
                            focusedBorderColor = BochoyColors.Accent,
                            unfocusedBorderColor = BochoyColors.Line,
                            cursorColor = BochoyColors.Accent,
                        ),
                    )
                }
                Text(
                    text = stringResource(R.string.onboarding_name_hint),
                    fontSize = 12.sp,
                    lineHeight = 18.sp,
                    color = BochoyColors.Muted,
                    modifier = Modifier
                        .padding(horizontal = 2.dp)
                        .padding(top = 9.dp),
                )
            }

            OnboardingPairButton(
                isPairing = state.isPairing,
                enabled = state.canPair,
                onClick = { pair() },
                modifier = Modifier
                    .padding(top = 28.dp)
                    .testTag("onboarding.pair"),
            )

            if (state.showsPairingError) {
                Text(
                    text = stringResource(R.string.onboarding_connect_failed),
                    fontSize = 12.sp,
                    lineHeight = 17.sp,
                    color = BochoyColors.Danger,
                    modifier = Modifier
                        .padding(top = 10.dp)
                        .testTag("onboarding.error"),
                )
            }
        }
    }
}

@Composable
private fun ScanningBluetoothBadge(
    isScanning: Boolean,
    modifier: Modifier = Modifier,
) {
    val transition = rememberInfiniteTransition(label = "onboardingScan")
    val animatedAlpha by transition.animateFloat(
        initialValue = 1f,
        targetValue = 0.45f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 600, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "scanAlpha",
    )
    val animatedScale by transition.animateFloat(
        initialValue = 1f,
        targetValue = 0.94f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 600, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "scanScale",
    )

    Box(
        modifier = modifier
            .size(40.dp)
            .graphicsLayer {
                alpha = if (isScanning) animatedAlpha else 1f
                val scale = if (isScanning) animatedScale else 1f
                scaleX = scale
                scaleY = scale
            }
            .background(BochoyColors.BlueSoft, RoundedCornerShape(12.dp))
            .testTag("onboarding.bluetoothIcon"),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = Icons.Outlined.Bluetooth,
            contentDescription = null,
            tint = BochoyColors.AccentDark,
            modifier = Modifier.size(19.dp),
        )
    }
}

@Composable
private fun OnboardingDeviceCard(
    device: DiscoveredGrinder,
    isSelected: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val shape = RoundedCornerShape(15.dp)
    Row(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 78.dp)
            .alpha(if (enabled) 1f else 0.5f)
            .clip(shape)
            .background(if (isSelected) BochoyColors.BlueSoft else BochoyColors.Surface)
            .border(
                width = if (isSelected) 1.5.dp else 1.dp,
                color = if (isSelected) BochoyColors.Accent else BochoyColors.Line,
                shape = shape,
            )
            .selectable(
                selected = isSelected,
                enabled = enabled,
                role = Role.RadioButton,
                onClick = onClick,
            )
            .padding(horizontal = 15.dp, vertical = 14.dp)
            .testTag("onboarding.device.${device.name}")
            .semantics {
                selected = isSelected
            },
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(20.dp)
                .border(
                    width = 1.5.dp,
                    color = if (isSelected) BochoyColors.Accent else Color(0xFFB3ADA6),
                    shape = CircleShape,
                ),
            contentAlignment = Alignment.Center,
        ) {
            if (isSelected) {
                Box(
                    modifier = Modifier
                        .size(10.dp)
                        .background(BochoyColors.Accent, CircleShape),
                )
            }
        }
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Text(
                text = device.name,
                fontSize = 15.sp,
                fontWeight = FontWeight.SemiBold,
                color = BochoyColors.Ink,
            )
            Text(
                text = stringResource(
                    R.string.onboarding_grinder_kind,
                    stringResource(device.signalStrength.labelRes),
                ),
                fontSize = 12.sp,
                color = BochoyColors.Muted,
            )
        }
        Icon(
            imageVector = Icons.Outlined.Bluetooth,
            contentDescription = null,
            tint = BochoyColors.Muted,
            modifier = Modifier.size(18.dp),
        )
    }
}

@Composable
private fun OnboardingPairButton(
    isPairing: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Button(
        onClick = onClick,
        modifier = modifier
            .fillMaxWidth()
            .height(52.dp)
            .alpha(if (enabled) 1f else 0.4f),
        enabled = enabled,
        shape = RoundedCornerShape(15.dp),
        colors = ButtonDefaults.buttonColors(
            containerColor = BochoyColors.Accent,
            contentColor = Color.Black,
            disabledContainerColor = BochoyColors.Accent,
            disabledContentColor = Color.Black,
        ),
    ) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (isPairing) {
                CircularProgressIndicator(
                    modifier = Modifier.size(20.dp),
                    color = Color.Black,
                    strokeWidth = 2.dp,
                )
            } else {
                Icon(
                    imageVector = Icons.Outlined.Bluetooth,
                    contentDescription = null,
                    tint = Color.Black,
                    modifier = Modifier.size(20.dp),
                )
            }
            Text(
                text = stringResource(
                    if (isPairing) R.string.onboarding_connecting else R.string.onboarding_connect_home,
                ),
                fontSize = 16.sp,
                fontWeight = FontWeight.SemiBold,
            )
        }
    }
}

@Preview(showBackground = true, backgroundColor = 0xFF000000)
@Composable
private fun OnboardingScreenPreview() {
    BochoyGrinderTheme {
        OnboardingScreen(
            discoveredGrinders = listOf(
                DiscoveredGrinder("02:00:00:00:0A:12", "CRYSTAL-A12", -42),
                DiscoveredGrinder("02:00:00:00:0B:07", "CRYSTAL-B07", -68),
            ),
            onStartScan = {},
            onStopScan = {},
            onPair = { _, _ -> Result.success(Unit) },
            onSkip = {},
            onCompleted = {},
        )
    }
}
