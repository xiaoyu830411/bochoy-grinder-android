package com.yanglinkui.bochoy.grinder.ui.records

import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.BackHand
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.yanglinkui.bochoy.grinder.R
import com.yanglinkui.bochoy.grinder.domain.GrindRecord
import com.yanglinkui.bochoy.grinder.domain.RunStatus
import com.yanglinkui.bochoy.grinder.ui.components.PrimaryButton
import com.yanglinkui.bochoy.grinder.ui.components.SecondaryButton
import com.yanglinkui.bochoy.grinder.ui.components.SoftBadge
import com.yanglinkui.bochoy.grinder.ui.theme.BochoyColors
import kotlinx.coroutines.delay

/**
 * Quick capture sheet (iOS `QuickCaptureView`) for field data only.
 *
 * Auto-saves after 10 seconds of inactivity (any pointer tap or field edit resets the countdown).
 * Saving via [QuickCaptureValues] never clears [GrindRecord.pending] by itself.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun QuickCaptureSheet(
    record: GrindRecord,
    onSave: (QuickCaptureValues) -> Unit,
    onSkip: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var draft by remember(record.id) { mutableStateOf(QuickCaptureDraft.from(record)) }
    val countdown = remember(record.id) { QuickCaptureCountdown() }
    var remainingSeconds by remember(record.id) { mutableIntStateOf(countdown.remainingSeconds) }
    var completed by remember(record.id) { mutableStateOf(false) }
    val currentOnSave by rememberUpdatedState(onSave)

    fun resetInactivityTimer() {
        countdown.onInteraction()
        remainingSeconds = countdown.remainingSeconds
    }

    LaunchedEffect(record.id) {
        while (!countdown.isExpired && !completed) {
            delay(1000L)
            remainingSeconds = countdown.remainingSeconds
            if (countdown.tick()) {
                val values = draft.valuesOrNull()
                if (values != null && !completed) {
                    completed = true
                    currentOnSave(values)
                }
                break
            }
        }
    }

    ModalBottomSheet(
        onDismissRequest = onSkip,
        modifier = modifier,
        containerColor = BochoyColors.Surface,
        contentColor = BochoyColors.Ink,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .pointerInput(record.id) {
                    detectTapGestures(onPress = { resetInactivityTimer() })
                }
                .padding(horizontal = 22.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Text(
                text = stringResource(R.string.capture_title),
                style = MaterialTheme.typography.titleLarge,
                color = BochoyColors.Ink,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
            )

            Column(
                modifier = Modifier.fillMaxWidth().testTag("quickCapture.header"),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                record.drinkName?.let { drinkName ->
                    Text(
                        text = drinkName,
                        style = MaterialTheme.typography.titleLarge.copy(fontSize = 19.sp),
                        color = BochoyColors.Ink,
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = RecordTimeFormat.monthDayTime(record.startedAt),
                        style = MaterialTheme.typography.bodyMedium.copy(fontSize = 13.sp),
                        color = BochoyColors.Muted,
                    )
                    Spacer(Modifier.weight(1f))
                    if (record.plannedStepCount > 1) {
                        SoftBadge(
                            text = if (record.runStatus == RunStatus.incomplete) {
                                stringResource(R.string.record_incomplete)
                            } else {
                                stringResource(R.string.record_complete)
                            },
                            warm = record.runStatus == RunStatus.incomplete,
                        )
                    }
                    if (record.pending) {
                        SoftBadge(text = stringResource(R.string.record_pending), warm = true)
                    }
                }
                if (record.plannedStepCount > 1) {
                    Text(
                        text = stringResource(
                            R.string.record_executed_steps,
                            record.stepSnapshots.size,
                            record.plannedStepCount,
                        ),
                        style = MaterialTheme.typography.bodyMedium.copy(
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                        ),
                        color = if (record.runStatus == RunStatus.incomplete) BochoyColors.Warm else BochoyColors.Muted,
                    )
                }
                if (record.manuallyStopped) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Icon(
                            Icons.Outlined.BackHand,
                            contentDescription = null,
                            tint = BochoyColors.Muted,
                            modifier = Modifier.size(14.dp),
                        )
                        Text(
                            text = stringResource(R.string.record_manual_stop),
                            style = MaterialTheme.typography.labelSmall,
                            color = BochoyColors.Muted,
                        )
                    }
                }
            }

            QuickCaptureGrid(
                draft = draft,
                onDraftChange = { updated ->
                    draft = updated
                    resetInactivityTimer()
                },
                containerColor = BochoyColors.Background,
                testTagPrefix = "quickCapture",
            )

            Text(
                text = stringResource(R.string.capture_autosave, remainingSeconds),
                style = MaterialTheme.typography.bodyMedium.copy(fontSize = 12.sp),
                color = BochoyColors.Muted,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth().testTag("quickCapture.autosave"),
            )

            PrimaryButton(
                text = stringResource(R.string.capture_save),
                enabled = draft.isValid && !completed,
                onClick = {
                    val values = draft.valuesOrNull() ?: return@PrimaryButton
                    if (!completed) {
                        completed = true
                        onSave(values)
                    }
                },
                modifier = Modifier.testTag("quickCapture.save"),
            )
            SecondaryButton(
                text = stringResource(R.string.action_skip),
                onClick = onSkip,
                modifier = Modifier.testTag("quickCapture.skip"),
            )
        }
    }
}
