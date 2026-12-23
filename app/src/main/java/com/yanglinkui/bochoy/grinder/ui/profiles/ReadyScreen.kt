package com.yanglinkui.bochoy.grinder.ui.profiles

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowForward
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.yanglinkui.bochoy.grinder.R
import com.yanglinkui.bochoy.grinder.ui.components.PrimaryButton
import com.yanglinkui.bochoy.grinder.ui.components.PrototypeCard
import com.yanglinkui.bochoy.grinder.ui.components.PrototypeTopBar
import com.yanglinkui.bochoy.grinder.ui.components.SecondaryButton
import com.yanglinkui.bochoy.grinder.ui.components.SlideActionControl
import com.yanglinkui.bochoy.grinder.ui.theme.BochoyColors
import kotlinx.coroutines.delay

/**
 * Full-screen preparation / Ready view. Purely renders [session] and forwards intents via callbacks.
 * Never instantiates BLE or starts a motor automatically.
 */
@Composable
fun ReadyScreen(
    session: ProfileSessionUiState,
    drinkName: String,
    onCancel: (() -> Unit)?,
    onStart: () -> Unit,
    onRetryPreparation: () -> Unit,
    onRecheckParameters: () -> Unit = {},
    onAbandonRemaining: () -> Unit = {},
    onAcknowledgeStartError: () -> Unit = {},
    onCompletedWithoutRecord: () -> Unit = {},
    modifier: Modifier = Modifier,
    initialBackAction: ReadyBackAction = session.backAction,
) {
    var showAbandonDialog by remember { mutableStateOf(false) }

    LaunchedEffect(session.phase) {
        if (session.phase == ReadyPhase.CompletedWithoutRecord) onCompletedWithoutRecord()
    }

    val awaitingContinuation = session.multiStepRun?.awaitingContinuation == true
    val nextSyncAt = session.multiStepRun?.nextSyncAtMillis
    val failureRes = session.failureMessageRes ?: defaultFailureRes(session.failureMessage)
    val hasFailure = session.hasFailure
    val startDisabled = !session.isReadyForStart

    val headingRes = when {
        awaitingContinuation -> R.string.multi_continue_heading
        hasFailure -> R.string.ready_sync_failed_heading
        session.isPhysicalSessionActive -> R.string.ready_physical_grinding
        session.currentPreparedStep == null -> if (session.showsReadyContent) R.string.ready_heading else R.string.ready_syncing_heading
        else -> if (session.showsReadyContent) R.string.ready_step_ready else R.string.ready_step_syncing
    }
    val stepNumber = (session.multiStepRun?.currentStepIndex ?: 0) + 1
    val headingText = if (session.currentPreparedStep != null && !session.isPhysicalSessionActive && !awaitingContinuation && !hasFailure) {
        stringResource(headingRes, stepNumber)
    } else {
        stringResource(headingRes)
    }

    val hintRes = when {
        awaitingContinuation -> R.string.multi_continue_hint
        hasFailure -> R.string.ready_sync_failed_hint
        session.isPhysicalSessionActive -> null
        session.showsReadyContent && session.parametersAlreadyInPlace -> R.string.ready_already_in_place
        session.showsReadyContent -> R.string.ready_ready_hint
        else -> R.string.ready_syncing_hint
    }

    Surface(
        modifier = modifier.fillMaxSize().testTag("screen.ready"),
        color = BochoyColors.Background,
        contentColor = BochoyColors.Ink,
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            PrototypeTopBar(
                title = stringResource(R.string.ready_title),
                onBack = if (onCancel != null && initialBackAction != ReadyBackAction.Hidden) {
                    {
                        if (initialBackAction == ReadyBackAction.AbandonRemaining) {
                            showAbandonDialog = true
                        } else {
                            onCancel()
                        }
                    }
                } else null,
                backContentDescription = stringResource(R.string.action_back),
                modifier = Modifier.padding(horizontal = 22.dp),
            )

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 22.dp),
                verticalArrangement = Arrangement.spacedBy(22.dp),
            ) {
                Text(
                    text = stringResource(R.string.ready_kicker, drinkName),
                    fontSize = 12.sp,
                    color = BochoyColors.AccentDark,
                )

                session.multiStepRun?.let { run ->
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Warning,
                            contentDescription = null,
                            tint = BochoyColors.Warm,
                            modifier = Modifier.size(18.dp),
                        )
                        Text(
                            text = stringResource(R.string.multi_do_not_quit),
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = BochoyColors.Warm,
                        )
                    }
                    Text(
                        text = stringResource(R.string.multi_step_progress, run.currentStepIndex + 1, run.totalSteps),
                        fontSize = 15.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = BochoyColors.AccentDark,
                        modifier = Modifier.testTag("multi.stepProgress"),
                    )
                }

                Column(verticalArrangement = Arrangement.spacedBy(9.dp)) {
                    Text(
                        text = headingText,
                        fontSize = 28.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = (-0.6).sp,
                    )
                    if (hintRes != null) {
                        Text(
                            text = stringResource(hintRes),
                            fontSize = 13.sp,
                            color = BochoyColors.Muted,
                            modifier = Modifier.testTag(
                                if (hintRes == R.string.ready_already_in_place) {
                                    "ready.alreadyInPlace"
                                } else {
                                    "ready.preparationHint"
                                }
                            ),
                        )
                    }
                }

                if (nextSyncAt != null) {
                    val remainingSeconds by produceState(
                        initialValue = secondsUntil(nextSyncAt),
                        key1 = nextSyncAt,
                    ) {
                        while (true) {
                            value = secondsUntil(nextSyncAt)
                            delay(200L)
                        }
                    }
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            text = stringResource(R.string.multi_next_check, remainingSeconds),
                            fontSize = 14.sp,
                            color = BochoyColors.Muted,
                            modifier = Modifier.testTag("multi.waiting"),
                        )
                        Text(
                            text = stringResource(R.string.multi_waiting_hint),
                            fontSize = 12.sp,
                            color = BochoyColors.Muted,
                        )
                    }
                }

                PrototypeCard(modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier.padding(18.dp),
                        verticalArrangement = Arrangement.spacedBy(16.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth().heightIn(min = 62.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Box(
                                modifier = Modifier.size(19.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                if (!startDisabled) {
                                    Box(
                                        modifier = Modifier
                                            .size(19.dp)
                                            .clip(CircleShape)
                                            .background(BochoyColors.BlueSoft),
                                    )
                                }
                                Box(
                                    modifier = Modifier
                                        .size(9.dp)
                                        .clip(CircleShape)
                                        .background(if (startDisabled) BochoyColors.Muted else BochoyColors.Accent),
                                )
                            }
                            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text(
                                    text = session.grinderName.ifEmpty { "CRYSTAL" },
                                    fontSize = 16.sp,
                                    fontWeight = FontWeight.SemiBold,
                                )
                                DeviceStatusText(session = session, failureRes = failureRes)
                            }
                            Spacer(Modifier.weight(1f))
                        }

                        ReadyCheck(
                            title = stringResource(R.string.ready_sent),
                            isComplete = session.hasVerifiedParameters,
                            isFailed = hasFailure,
                            identifier = "ready.parameters",
                        )
                        ReadyCheck(
                            title = stringResource(R.string.ready_connected),
                            isComplete = session.isConnected,
                            isFailed = false,
                            identifier = "ready.connection",
                        )
                        if (session.systemState == ReadySystemState.Unknown) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(stringResource(R.string.state_system), fontSize = 14.sp)
                                Spacer(Modifier.weight(1f))
                                Icon(
                                    imageVector = Icons.Outlined.Warning,
                                    contentDescription = null,
                                    tint = BochoyColors.Danger,
                                    modifier = Modifier.size(15.dp),
                                )
                                Spacer(Modifier.width(6.dp))
                                Text(
                                    text = stringResource(R.string.state_unknown),
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = BochoyColors.Danger,
                                )
                            }
                        }
                    }
                }

                val prepared = session.currentPreparedStep
                val pushed = session.pushedParameters
                if (prepared != null || pushed != null) {
                    Column {
                        Box(modifier = Modifier.fillMaxWidth().height(1.dp).background(BochoyColors.Line))
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(vertical = 17.dp),
                        ) {
                            if (prepared != null) {
                                ReadyParam(title = stringResource(R.string.params_grind), value = "${prepared.grind}", modifier = Modifier.weight(1f))
                                ReadyParam(title = stringResource(R.string.params_motor), value = "${prepared.motor}", modifier = Modifier.weight(1f))
                                ReadyParam(title = stringResource(R.string.params_feed), value = "${prepared.feed}", modifier = Modifier.weight(1f))
                                ReadyParam(
                                    title = stringResource(R.string.params_dose),
                                    value = prepared.doseGrams?.let { formatReadyDose(it) } ?: "—",
                                    modifier = Modifier.weight(1f).testTag("ready.step.dose.value"),
                                )
                            } else if (pushed != null) {
                                ReadyParam(title = stringResource(R.string.params_grind), value = "${pushed.grind}", modifier = Modifier.weight(1f))
                                ReadyParam(title = stringResource(R.string.params_motor), value = "${pushed.motor}", modifier = Modifier.weight(1f))
                                ReadyParam(title = stringResource(R.string.params_feed), value = "${pushed.feed}", modifier = Modifier.weight(1f))
                            }
                        }
                        Box(modifier = Modifier.fillMaxWidth().height(1.dp).background(BochoyColors.Line))
                    }
                }
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 24.dp)
                    .padding(bottom = 28.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                if (awaitingContinuation) {
                    PrimaryButton(
                        text = stringResource(R.string.multi_continue),
                        onClick = onRetryPreparation,
                        enabled = session.isConnected && session.systemState == ReadySystemState.Idle,
                        modifier = Modifier.testTag("multi.continue"),
                    )
                } else if (hasFailure && failureRes == R.string.push_unconfirmed) {
                    SecondaryButton(
                        text = stringResource(R.string.action_recheck),
                        onClick = onRecheckParameters,
                        enabled = session.pushedParameters != null,
                        modifier = Modifier.testTag("ready.recheck"),
                    )
                } else if (hasFailure) {
                    SecondaryButton(
                        text = stringResource(
                            if (failureRes == R.string.grinder_not_connected) {
                                R.string.ready_retry_connection
                            } else {
                                R.string.ready_resync
                            }
                        ),
                        onClick = onRetryPreparation,
                        enabled = session.pushedParameters != null,
                        modifier = Modifier.testTag("ready.retry"),
                    )
                }
                if (!session.isPhysicalSessionActive && !awaitingContinuation) {
                    if (session.isAppControlDisabled) {
                        if (session.isReadyForStart) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 64.dp)
                                    .testTag("ready.physicalPrompt"),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    text = stringResource(R.string.ready_physical_prompt),
                                    fontSize = 16.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    textAlign = TextAlign.Center,
                                )
                            }
                        }
                    } else {
                        Text(
                            text = stringResource(R.string.ready_caption),
                            fontSize = 13.sp,
                            color = BochoyColors.Muted,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.fillMaxWidth(),
                        )
                        SlideActionControl(
                            title = stringResource(R.string.action_slide_to_start),
                            disabledTitle = stringResource(R.string.action_slide_waiting),
                            accessibilityLabel = stringResource(R.string.action_start),
                            icon = Icons.AutoMirrored.Outlined.ArrowForward,
                            tint = BochoyColors.Accent,
                            progressTint = BochoyColors.BlueSoft,
                            enabled = !startDisabled,
                            onTrigger = onStart,
                            identifier = "slide.start",
                        )
                        Text(
                            text = stringResource(R.string.ready_physical),
                            fontSize = 12.sp,
                            color = BochoyColors.Muted,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
            }
        }
    }

    val startErrorText = session.startErrorRes?.let { stringResource(it) } ?: session.startError
    if (startErrorText != null) {
        val isBusy = session.startErrorRes == R.string.grinder_busy || session.startError == "grinder.busy"
        AlertDialog(
            onDismissRequest = onAcknowledgeStartError,
            title = { Text(text = startErrorText) },
            text = {
                Text(text = stringResource(if (isBusy) R.string.ready_busy_hint else R.string.error_start_message))
            },
            confirmButton = {
                TextButton(onClick = onAcknowledgeStartError) {
                    Text(stringResource(R.string.action_ok), color = BochoyColors.Accent)
                }
            },
            containerColor = BochoyColors.Surface,
            titleContentColor = BochoyColors.Ink,
            textContentColor = BochoyColors.Muted,
        )
    }

    if (showAbandonDialog) {
        AlertDialog(
            onDismissRequest = { showAbandonDialog = false },
            title = { Text(stringResource(R.string.multi_end_remaining_title)) },
            text = { Text(stringResource(R.string.multi_end_remaining_message)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        showAbandonDialog = false
                        onAbandonRemaining()
                    },
                ) {
                    Text(stringResource(R.string.multi_end_remaining_confirm), color = BochoyColors.Danger)
                }
            },
            dismissButton = {
                TextButton(onClick = { showAbandonDialog = false }) {
                    Text(stringResource(R.string.action_cancel), color = BochoyColors.Accent)
                }
            },
            containerColor = BochoyColors.Surface,
            titleContentColor = BochoyColors.Ink,
            textContentColor = BochoyColors.Muted,
        )
    }
}

@Composable
private fun DeviceStatusText(session: ProfileSessionUiState, failureRes: Int?) {
    val text: String
    val color: androidx.compose.ui.graphics.Color
    when {
        session.hasFailure -> {
            text = failureRes?.let { stringResource(it) } ?: session.failureMessage.orEmpty()
            color = BochoyColors.Danger
        }
        session.isPhysicalSessionActive -> {
            text = stringResource(R.string.ready_physical_grinding)
            color = BochoyColors.Accent
        }
        session.isStarting -> {
            text = stringResource(R.string.state_starting)
            color = BochoyColors.Muted
        }
        !session.isConnected &&
            (session.phase == ReadyPhase.AwaitingSync || session.phase == ReadyPhase.Sending) -> {
            text = stringResource(R.string.ready_connecting_and_checking)
            color = BochoyColors.Muted
        }
        session.isReadyForStart -> {
            text = stringResource(R.string.ready_device_ready)
            color = BochoyColors.Muted
        }
        session.isParameterAdjusting -> {
            text = stringResource(R.string.ready_parameter_adjusting)
            color = BochoyColors.Muted
        }
        session.systemState == ReadySystemState.Grinding -> {
            text = stringResource(R.string.grinder_busy)
            color = BochoyColors.Danger
        }
        session.phase == ReadyPhase.ReadyToStart -> {
            text = stringResource(R.string.ready_state_pending)
            color = BochoyColors.Muted
        }
        else -> {
            text = stringResource(R.string.ready_preparing)
            color = BochoyColors.Muted
        }
    }
    Text(text = text, fontSize = 12.sp, color = color)
}

@Composable
private fun ReadyCheck(
    title: String,
    isComplete: Boolean,
    isFailed: Boolean,
    identifier: String,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(text = title, fontSize = 14.sp, color = BochoyColors.Ink)
        Spacer(Modifier.weight(1f))
        when {
            isFailed -> Icon(
                imageVector = Icons.Outlined.Close,
                contentDescription = null,
                tint = BochoyColors.Danger,
                modifier = Modifier.size(18.dp).testTag("$identifier.failed"),
            )
            isComplete -> Icon(
                imageVector = Icons.Outlined.Check,
                contentDescription = null,
                tint = BochoyColors.AccentDark,
                modifier = Modifier.size(18.dp).testTag("$identifier.complete"),
            )
            else -> CircularProgressIndicator(
                modifier = Modifier.size(16.dp).testTag("$identifier.pending"),
                strokeWidth = 2.dp,
                color = BochoyColors.Muted,
            )
        }
    }
}

@Composable
private fun ReadyParam(
    title: String,
    value: String,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Text(text = title, fontSize = 12.sp, color = BochoyColors.Muted)
        Text(text = value, fontSize = 21.sp, fontWeight = FontWeight.SemiBold, color = BochoyColors.Ink)
    }
}

private fun secondsUntil(nextSyncAtMillis: Long): Int =
    ((nextSyncAtMillis - System.currentTimeMillis()).coerceAtLeast(0L) + 999L).div(1000L).toInt()

fun formatReadyDose(grams: Double): String {
    val normalized = java.math.BigDecimal.valueOf(grams).stripTrailingZeros().toPlainString()
    return "$normalized g"
}
