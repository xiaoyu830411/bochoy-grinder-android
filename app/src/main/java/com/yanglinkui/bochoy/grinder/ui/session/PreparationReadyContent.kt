package com.yanglinkui.bochoy.grinder.ui.session

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowForward
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.yanglinkui.bochoy.grinder.R
import com.yanglinkui.bochoy.grinder.session.GrindSessionCoordinator.PreparationBackAction
import com.yanglinkui.bochoy.grinder.session.GrindSessionCoordinator.SessionFailure
import com.yanglinkui.bochoy.grinder.ui.components.PrototypeCard
import com.yanglinkui.bochoy.grinder.ui.components.SlideActionControl
import com.yanglinkui.bochoy.grinder.ui.theme.BochoyColors
import kotlinx.coroutines.delay

/**
 * Full-screen preparation / verified-ready flow matching iOS `ReadyView` + `MultiStepRunView`.
 *
 * - Never starts the motor automatically; the caller owns the single permitted
 *   `synchronizePreparedParameters()` [androidx.compose.runtime.LaunchedEffect].
 * - Back before any real start cancels preparation without confirmation or STOP.
 * - Back after a multi-step run has started opens the abandon confirmation sheet, which calls
 *   `endRemainingSteps()` (never STOP).
 * - `Starting` stays on this page with back hidden until the device reports real grinding.
 */
@Composable
internal fun PreparationReadyContent(
    model: SessionScreenModel.Preparation,
    onCancelPreparation: () -> Unit,
    onConfirmAbandon: () -> Unit,
    onContinue: () -> Unit,
    onResync: () -> Unit,
    onRecheck: () -> Unit = {},
    onStart: () -> Unit,
    onAcknowledgeStartError: () -> Unit,
    modifier: Modifier = Modifier,
    nowMillis: () -> Long = { System.currentTimeMillis() },
    showAccessibleStartButton: Boolean = true,
) {
    var showAbandonSheet by rememberSaveable { mutableStateOf(false) }

    fun requestBack() {
        when (model.backAction) {
            PreparationBackAction.CancelPreparation -> onCancelPreparation()
            PreparationBackAction.ConfirmAbandon -> showAbandonSheet = true
            PreparationBackAction.Hidden -> Unit
        }
    }

    BackHandler(
        enabled = model.backAction != PreparationBackAction.Hidden && !showAbandonSheet,
        onBack = ::requestBack,
    )

    Surface(
        modifier = modifier
            .fillMaxSize()
            .testTag("screen.ready"),
        color = BochoyColors.Background,
        contentColor = BochoyColors.Ink,
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding(),
        ) {
            SessionTopBar(
                title = stringResource(R.string.ready_title),
                onBack = if (model.backAction != PreparationBackAction.Hidden) ::requestBack else null,
                modifier = Modifier.padding(horizontal = 22.dp),
            )

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 22.dp)
                    .padding(top = 8.dp),
                verticalArrangement = Arrangement.spacedBy(22.dp),
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = stringResource(R.string.ready_kicker, model.drinkName),
                        fontSize = 12.sp,
                        color = BochoyColors.AccentDark,
                    )
                    val contextLine = formatProfileAndBeans(model.profileName, model.beanNames)
                    if (contextLine.isNotEmpty()) {
                        Text(
                            text = contextLine,
                            fontSize = 12.sp,
                            color = BochoyColors.Muted,
                            modifier = Modifier.testTag("ready.context"),
                        )
                    }
                }

                if (model.showDoNotQuit) {
                    DoNotQuitWarning(fontSize = 13.sp, iconSize = 18.dp)
                }
                model.stepProgress?.let { progress ->
                    Text(
                        text = stringResource(R.string.multi_step_progress, progress.current, progress.total),
                        fontSize = 15.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = BochoyColors.AccentDark,
                        modifier = Modifier.testTag("multi.stepProgress"),
                    )
                }

                Column(verticalArrangement = Arrangement.spacedBy(9.dp)) {
                    val heading = model.heading
                    Text(
                        text = if (heading.stepNumber != null) {
                            stringResource(heading.textRes, heading.stepNumber)
                        } else {
                            stringResource(heading.textRes)
                        },
                        fontSize = 28.sp,
                        lineHeight = 34.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = (-0.6).sp,
                        color = BochoyColors.Ink,
                    )
                    model.hintRes?.let { hintRes ->
                        Text(
                            text = stringResource(hintRes),
                            fontSize = 13.sp,
                            lineHeight = 19.sp,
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

                model.nextSyncAtMillis?.let { nextSyncAt ->
                    val remainingSeconds by produceState(
                        initialValue = remainingSyncSeconds(nextSyncAt, nowMillis()),
                        key1 = nextSyncAt,
                        key2 = nowMillis,
                    ) {
                        while (true) {
                            value = remainingSyncSeconds(nextSyncAt, nowMillis())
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
                            lineHeight = 17.sp,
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
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 62.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            StatusPillDot(active = model.isReadyForStart)
                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                Text(
                                    text = model.grinderName,
                                    fontSize = 16.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = BochoyColors.Ink,
                                )
                                val statusColor = when (model.deviceStatus.tone) {
                                    DeviceStatusPresentation.Tone.Muted -> BochoyColors.Muted
                                    DeviceStatusPresentation.Tone.Accent -> BochoyColors.Accent
                                    DeviceStatusPresentation.Tone.Danger -> BochoyColors.Danger
                                }
                                Text(
                                    text = stringResource(model.deviceStatus.textRes),
                                    fontSize = 12.sp,
                                    lineHeight = 17.sp,
                                    color = statusColor,
                                    modifier = Modifier.testTag("ready.deviceStatus"),
                                )
                            }
                        }

                        ReadyCheckRow(
                            title = stringResource(R.string.ready_sent),
                            isComplete = model.hasVerifiedParameters,
                            isFailed = model.hasFailure,
                            identifier = "ready.parameters",
                        )
                        ReadyCheckRow(
                            title = stringResource(R.string.ready_connected),
                            isComplete = model.isConnected,
                            isFailed = false,
                            identifier = "ready.connection",
                        )
                        if (model.showUnknownSystemState) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = stringResource(R.string.state_system),
                                    fontSize = 14.sp,
                                    color = BochoyColors.Ink,
                                )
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

                val step = model.currentStep
                val pushed = model.pushedParameters
                if (step != null) {
                    ParameterStrip(
                        items = listOf(
                            ParameterDisplayItem(stringResource(R.string.params_grind), "${step.grind}"),
                            ParameterDisplayItem(stringResource(R.string.params_motor), "${step.motor}"),
                            ParameterDisplayItem(stringResource(R.string.params_feed), "${step.feed}"),
                            ParameterDisplayItem(
                                title = stringResource(R.string.params_dose),
                                value = formatReferenceDose(step.doseGrams),
                                valueTestTag = "ready.step.dose.value",
                            ),
                        ),
                    )
                } else if (pushed != null) {
                    ParameterStrip(
                        items = listOf(
                            ParameterDisplayItem(stringResource(R.string.params_grind), "${pushed.grind}"),
                            ParameterDisplayItem(stringResource(R.string.params_motor), "${pushed.motor}"),
                            ParameterDisplayItem(stringResource(R.string.params_feed), "${pushed.feed}"),
                        ),
                    )
                }

                Spacer(Modifier.size(2.dp))
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .navigationBarsPadding()
                    .padding(horizontal = 24.dp)
                    .padding(top = 8.dp, bottom = 20.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                when {
                    model.awaitingContinuation -> SessionPrimaryButton(
                        text = stringResource(R.string.multi_continue),
                        onClick = onContinue,
                        enabled = model.canContinue,
                        modifier = Modifier.testTag("multi.continue"),
                    )
                    model.failure == SessionFailure.PushUnconfirmed -> SessionSecondaryButton(
                        text = stringResource(R.string.action_recheck),
                        onClick = onRecheck,
                        enabled = model.canResync,
                        modifier = Modifier.testTag("ready.recheck"),
                    )
                    model.hasFailure -> SessionSecondaryButton(
                        text = stringResource(
                            if (model.failure == SessionFailure.GrinderNotConnected) {
                                R.string.ready_retry_connection
                            } else {
                                R.string.ready_resync
                            }
                        ),
                        onClick = onResync,
                        enabled = model.canResync,
                        modifier = Modifier.testTag("ready.retry"),
                    )
                }

                if (model.showStartControls) {
                    if (model.showPhysicalStartPrompt) {
                        if (model.isReadyForStart) {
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
                                    color = BochoyColors.Ink,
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
                            enabled = model.isReadyForStart,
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
                        if (showAccessibleStartButton) {
                            SessionSecondaryButton(
                                text = stringResource(R.string.action_start),
                                onClick = onStart,
                                enabled = model.isReadyForStart,
                                modifier = Modifier.testTag("slide.start.accessible"),
                            )
                        }
                    }
                }
            }
        }
    }

    model.startError?.let { error ->
        StartErrorDialog(error = error, onAcknowledge = onAcknowledgeStartError)
    }

    if (showAbandonSheet) {
        AbandonRunConfirmationSheet(
            onConfirm = {
                showAbandonSheet = false
                onConfirmAbandon()
            },
            onDismiss = { showAbandonSheet = false },
        )
    }
}

@Composable
internal fun DoNotQuitWarning(
    modifier: Modifier = Modifier,
    fontSize: androidx.compose.ui.unit.TextUnit = 12.sp,
    iconSize: androidx.compose.ui.unit.Dp = 16.dp,
) {
    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Icon(
            imageVector = Icons.Outlined.Warning,
            contentDescription = null,
            tint = BochoyColors.Warm,
            modifier = Modifier.size(iconSize),
        )
        Text(
            text = stringResource(R.string.multi_do_not_quit),
            fontSize = fontSize,
            lineHeight = (fontSize.value + 5).sp,
            fontWeight = FontWeight.SemiBold,
            color = BochoyColors.Warm,
        )
    }
}

@Composable
private fun ReadyCheckRow(
    title: String,
    isComplete: Boolean,
    isFailed: Boolean,
    identifier: String,
) {
    val stateDescription = when {
        isFailed -> stringResource(R.string.error_title)
        isComplete -> stringResource(R.string.action_done)
        else -> stringResource(R.string.state_connecting)
    }
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(text = title, fontSize = 14.sp, color = BochoyColors.Ink)
        Spacer(Modifier.weight(1f))
        when {
            isFailed -> Icon(
                imageVector = Icons.Outlined.Close,
                contentDescription = stateDescription,
                tint = BochoyColors.Danger,
                modifier = Modifier
                    .size(18.dp)
                    .testTag("$identifier.failed"),
            )
            isComplete -> Icon(
                imageVector = Icons.Outlined.Check,
                contentDescription = stateDescription,
                tint = BochoyColors.AccentDark,
                modifier = Modifier
                    .size(18.dp)
                    .testTag("$identifier.complete"),
            )
            else -> CircularProgressIndicator(
                modifier = Modifier
                    .size(16.dp)
                    .testTag("$identifier.pending")
                    .semantics { contentDescription = stateDescription },
                strokeWidth = 2.dp,
                color = BochoyColors.Muted,
            )
        }
    }
}

@Composable
private fun StartErrorDialog(
    error: SessionFailure,
    onAcknowledge: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onAcknowledge,
        modifier = Modifier.testTag("ready.startError"),
        title = {
            Text(
                text = stringResource(sessionFailureMessageRes(error)),
                color = BochoyColors.Ink,
            )
        },
        text = {
            Text(
                text = stringResource(
                    if (error == SessionFailure.GrinderBusy) R.string.ready_busy_hint else R.string.error_start_message,
                ),
                color = BochoyColors.Muted,
            )
        },
        confirmButton = {
            TextButton(
                onClick = onAcknowledge,
                modifier = Modifier.testTag("ready.startError.ok"),
            ) {
                Text(stringResource(R.string.action_ok), color = BochoyColors.Accent)
            }
        },
        containerColor = BochoyColors.Surface,
        titleContentColor = BochoyColors.Ink,
        textContentColor = BochoyColors.Muted,
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AbandonRunConfirmationSheet(
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = BochoyColors.Surface,
        contentColor = BochoyColors.Ink,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 280.dp)
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding()
                .padding(horizontal = 22.dp)
                .padding(bottom = 22.dp)
                .testTag("prototype.confirmation"),
            verticalArrangement = Arrangement.spacedBy(15.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(
                text = stringResource(R.string.multi_end_remaining_title),
                fontSize = 21.sp,
                fontWeight = FontWeight.Bold,
                color = BochoyColors.Ink,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(top = 10.dp),
            )
            Text(
                text = stringResource(R.string.multi_end_remaining_message),
                fontSize = 13.sp,
                lineHeight = 19.sp,
                color = BochoyColors.Muted,
                textAlign = TextAlign.Center,
            )
            SessionDangerButton(
                text = stringResource(R.string.multi_end_remaining_confirm),
                onClick = onConfirm,
                modifier = Modifier.testTag("multi.endRemaining.confirm"),
            )
            SessionSecondaryButton(
                text = stringResource(R.string.action_cancel),
                onClick = onDismiss,
                modifier = Modifier.testTag("multi.endRemaining.cancel"),
            )
        }
    }
}
