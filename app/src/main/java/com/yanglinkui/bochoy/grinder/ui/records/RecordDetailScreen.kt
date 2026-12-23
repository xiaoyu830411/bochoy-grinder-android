package com.yanglinkui.bochoy.grinder.ui.records

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowRightAlt
import androidx.compose.material.icons.outlined.BackHand
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.yanglinkui.bochoy.grinder.R
import com.yanglinkui.bochoy.grinder.domain.GrindRecord
import com.yanglinkui.bochoy.grinder.domain.RunStatus
import com.yanglinkui.bochoy.grinder.domain.RunStepSnapshot
import com.yanglinkui.bochoy.grinder.domain.SessionOrigin
import com.yanglinkui.bochoy.grinder.ui.components.PrimaryButton
import com.yanglinkui.bochoy.grinder.ui.components.PrototypeConfirmationSheet
import com.yanglinkui.bochoy.grinder.ui.components.PrototypeTopBar
import com.yanglinkui.bochoy.grinder.ui.components.RatingStars
import com.yanglinkui.bochoy.grinder.ui.components.SoftBadge
import com.yanglinkui.bochoy.grinder.ui.theme.BochoyColors

/**
 * Record detail screen (iOS `RecordDetailView`).
 *
 * Shows read-only source snapshots (surviving deleted entities), single/multi-step parameters,
 * editable field data and post-drink annotations. Per Android porting decision #4 there is NO
 * pending badge in record detail.
 */
@Composable
fun RecordDetailScreen(
    record: GrindRecord,
    allRecords: List<GrindRecord>,
    onBack: () -> Unit,
    onSave: (GrindRecord) -> Unit,
    onDelete: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var draft by remember(record.id) { mutableStateOf(RecordEditDraft.from(record)) }
    var confirmingDelete by remember(record.id) { mutableStateOf(false) }
    var notesFocused by remember(record.id) { mutableStateOf(false) }
    val focusManager = LocalFocusManager.current
    val presentation = remember(record, allRecords) { presentRecordDetail(record, allRecords) }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(BochoyColors.Background)
            .testTag("screen.record.detail"),
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            PrototypeTopBar(
                title = stringResource(R.string.record_detail),
                onBack = onBack,
                backContentDescription = stringResource(R.string.action_back),
                modifier = Modifier.padding(horizontal = 22.dp),
                trailing = {
                    IconButton(
                        onClick = { confirmingDelete = true },
                        modifier = Modifier.testTag("record.detail.delete"),
                    ) {
                        Icon(
                            Icons.Outlined.DeleteOutline,
                            contentDescription = stringResource(R.string.action_delete),
                            tint = BochoyColors.Danger,
                        )
                    }
                },
            )

            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 22.dp)
                    .padding(bottom = 30.dp),
                verticalArrangement = Arrangement.spacedBy(22.dp),
            ) {
                RecordSnapshotHeader(
                    record = record,
                    presentation = presentation,
                )

                when {
                    record.plannedStepCount > 1 -> RecordRunStepsView(
                        snapshots = record.stepSnapshots,
                        modifier = Modifier.testTag("record.multiStepProgress"),
                    )
                    presentation.showSingleStepParams -> SnapshotParamsRow(
                        grind = requireNotNull(record.grind),
                        motor = requireNotNull(record.motor),
                        feed = requireNotNull(record.feed),
                    )
                }

                RecordSection(
                    title = stringResource(R.string.capture_section),
                    subtitle = stringResource(R.string.capture_editable),
                ) {
                    QuickCaptureGrid(
                        draft = draft.fieldData,
                        onDraftChange = { draft = draft.copy(fieldData = it) },
                        containerColor = BochoyColors.Surface,
                        testTagPrefix = "record.capture",
                    )
                }

                RecordSection(
                    title = stringResource(R.string.record_after),
                    subtitle = stringResource(R.string.record_after_hint),
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(17.dp)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            val ratingLabel = stringResource(R.string.record_rating)
                            RatingStars(
                                rating = draft.rating,
                                onRatingChange = { star ->
                                    draft = draft.copy(rating = if (draft.rating == star) null else star)
                                },
                                contentDescription = { star -> "$ratingLabel $star / 5" },
                                modifier = Modifier.testTag("record.rating.stars"),
                            )
                            draft.rating?.let { rating ->
                                Text(
                                    text = "$rating.0",
                                    style = MaterialTheme.typography.headlineMedium.copy(fontSize = 24.sp),
                                    color = BochoyColors.Ink,
                                    modifier = Modifier.padding(start = 6.dp).testTag("record.rating.value"),
                                )
                            }
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            OptionalNumberField(
                                label = stringResource(R.string.record_liquid_weight),
                                unit = "g",
                                value = draft.liquidWeight,
                                onValueChange = { draft = draft.copy(liquidWeight = it) },
                                isError = draft.parsedLiquidWeight is OptionalNumber.Invalid,
                                placeholder = "—",
                                testTag = "record.liquidWeight",
                                modifier = Modifier.weight(1f),
                            )
                            OptionalNumberField(
                                label = stringResource(R.string.record_brew_time),
                                unit = "s",
                                value = draft.brewTime,
                                onValueChange = { draft = draft.copy(brewTime = it) },
                                isError = draft.parsedBrewTime is OptionalNumber.Invalid,
                                placeholder = "—",
                                testTag = "record.brewTime",
                                modifier = Modifier.weight(1f),
                            )
                        }
                        RecordNotesField(
                            value = draft.notes,
                            onValueChange = { draft = draft.copy(notes = it) },
                            onFocusChanged = { notesFocused = it },
                        )
                    }
                }

                PrimaryButton(
                    text = stringResource(R.string.record_save),
                    enabled = draft.isValid,
                    onClick = {
                        draft.applyTo(record)?.let(onSave)
                    },
                    modifier = Modifier.testTag("record.detail.save"),
                )
            }
        }

        if (notesFocused) {
            // Keep Return as a newline; this explicit Done action only dismisses the keyboard
            // and never saves the record.
            Surface(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .imePadding()
                    .testTag("record.notes.keyboardAccessory"),
                color = BochoyColors.Surface,
                shadowElevation = 8.dp,
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp),
                    horizontalArrangement = Arrangement.End,
                ) {
                    TextButton(
                        onClick = { focusManager.clearFocus() },
                        modifier = Modifier.testTag("record.notes.done"),
                    ) {
                        Text(stringResource(R.string.action_done))
                    }
                }
            }
        }
    }

    if (confirmingDelete) {
        PrototypeConfirmationSheet(
            title = stringResource(R.string.record_delete_title),
            message = stringResource(R.string.record_delete_message),
            confirmText = stringResource(R.string.action_delete),
            cancelText = stringResource(R.string.action_cancel),
            onConfirm = {
                confirmingDelete = false
                onDelete()
            },
            onDismiss = { confirmingDelete = false },
        )
    }
}

@Composable
private fun RecordSnapshotHeader(
    record: GrindRecord,
    presentation: RecordDetailPresentation,
) {
    Column(
        modifier = Modifier.fillMaxWidth().testTag("record.snapshot.header"),
        verticalArrangement = Arrangement.spacedBy(7.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = RecordTimeFormat.monthDayTime(record.startedAt),
                style = MaterialTheme.typography.bodyMedium.copy(fontSize = 13.sp),
                color = BochoyColors.Muted,
            )
            Spacer(Modifier.weight(1f))
            presentation.badges.forEach { badge ->
                when (badge) {
                    RecordBadge.Incomplete -> SoftBadge(
                        text = stringResource(R.string.record_incomplete),
                        warm = true,
                        modifier = Modifier.testTag("record.detail.incomplete"),
                    )
                    RecordBadge.Complete -> SoftBadge(
                        text = stringResource(R.string.record_complete),
                        modifier = Modifier.testTag("record.detail.complete"),
                    )
                    RecordBadge.Current -> SoftBadge(
                        text = stringResource(R.string.record_current),
                        modifier = Modifier.testTag("record.detail.current"),
                    )
                    RecordBadge.Pending -> Unit // Explicit Android decision #4: never show pending badge in detail.
                }
                Spacer(Modifier.width(4.dp))
            }
        }
        Text(
            text = presentation.drinkTitle ?: stringResource(R.string.record_reconcile),
            style = MaterialTheme.typography.headlineLarge.copy(fontSize = 28.sp),
            color = BochoyColors.Ink,
            modifier = Modifier.testTag("record.detail.drinkName"),
        )
        presentation.beanNamesLine?.let { beans ->
            Text(
                text = beans,
                style = MaterialTheme.typography.bodyLarge.copy(fontSize = 15.sp),
                color = BochoyColors.Ink,
                modifier = Modifier.testTag("record.detail.beans"),
            )
        }
        presentation.configAndGrinderLine?.let { config ->
            Text(
                text = config,
                style = MaterialTheme.typography.bodyMedium.copy(fontSize = 13.sp),
                color = BochoyColors.Muted,
                modifier = Modifier.testTag("record.detail.config"),
            )
        }
        if (presentation.executedSteps != null && presentation.plannedSteps != null) {
            Text(
                text = stringResource(
                    R.string.record_executed_steps,
                    presentation.executedSteps,
                    presentation.plannedSteps,
                ),
                style = MaterialTheme.typography.bodyMedium.copy(
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                ),
                color = if (record.runStatus == RunStatus.incomplete) BochoyColors.Warm else BochoyColors.Muted,
                modifier = Modifier.testTag("record.detail.stepProgress"),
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
}

@Composable
private fun RecordRunStepsView(
    snapshots: List<RunStepSnapshot>,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        snapshots.forEachIndexed { index, snapshot ->
            RecordStepCard(
                index = index,
                snapshot = snapshot,
                modifier = Modifier.testTag("record.step.${index + 1}"),
            )
        }
    }
}

@Composable
private fun RecordStepCard(
    index: Int,
    snapshot: RunStepSnapshot,
    modifier: Modifier = Modifier,
) {
    val originText = if (snapshot.origin == SessionOrigin.physicalButton) {
        stringResource(R.string.record_origin_physical)
    } else {
        stringResource(R.string.record_origin_app)
    }
    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(BochoyColors.Surface, RoundedCornerShape(16.dp))
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = stringResource(R.string.params_step, index + 1),
                style = MaterialTheme.typography.titleMedium.copy(fontSize = 16.sp),
                color = BochoyColors.Ink,
            )
            Spacer(Modifier.weight(1f))
            Text(
                text = originText,
                style = MaterialTheme.typography.labelSmall,
                color = BochoyColors.Muted,
            )
        }
        SnapshotParamsRow(
            grind = snapshot.step.grind,
            motor = snapshot.step.motor,
            feed = snapshot.step.feed,
            showOuterBorders = false,
            testTagPrefix = "record.step.${index + 1}",
        )
        snapshot.step.doseGrams?.let { dose ->
            Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = stringResource(R.string.params_dose),
                    style = MaterialTheme.typography.labelSmall,
                    color = BochoyColors.Muted,
                )
                Spacer(Modifier.weight(1f))
                Text(
                    text = formatDoseGrams(dose),
                    style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                    color = BochoyColors.Ink,
                    modifier = Modifier.testTag("record.step.${index + 1}.dose.value"),
                )
            }
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Text(
                text = RecordTimeFormat.hourMinuteSecond(snapshot.startedAt),
                style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp),
                color = BochoyColors.Muted,
            )
            Icon(
                Icons.AutoMirrored.Outlined.ArrowRightAlt,
                contentDescription = null,
                tint = BochoyColors.Muted,
                modifier = Modifier.size(14.dp),
            )
            Text(
                text = RecordTimeFormat.hourMinuteSecond(snapshot.endedAt),
                style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp),
                color = BochoyColors.Muted,
            )
            Spacer(Modifier.weight(1f))
            Text(
                text = stringResource(
                    R.string.record_duration,
                    elapsedSeconds(snapshot.startedAt, snapshot.endedAt),
                ),
                style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp),
                color = BochoyColors.Muted,
            )
        }
        if (snapshot.manuallyStopped) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Icon(
                    Icons.Outlined.BackHand,
                    contentDescription = null,
                    tint = BochoyColors.Muted,
                    modifier = Modifier.size(13.dp),
                )
                Text(
                    text = stringResource(R.string.record_manual_stop),
                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp),
                    color = BochoyColors.Muted,
                )
            }
        }
    }
}

@Composable
private fun RecordNotesField(
    value: String,
    onValueChange: (String) -> Unit,
    onFocusChanged: (Boolean) -> Unit,
) {
    val label = stringResource(R.string.record_notes)
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium.copy(fontSize = 12.sp),
            color = BochoyColors.Muted,
        )
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 100.dp)
                .background(BochoyColors.Surface, RoundedCornerShape(12.dp))
                .border(1.dp, BochoyColors.Line, RoundedCornerShape(12.dp))
                .clip(RoundedCornerShape(12.dp))
                .padding(10.dp),
        ) {
            BasicTextField(
                value = value,
                onValueChange = onValueChange,
                modifier = Modifier
                    .fillMaxWidth()
                    .onFocusChanged { onFocusChanged(it.isFocused) }
                    .semantics { contentDescription = label }
                    .testTag("record.notes"),
                textStyle = TextStyle(
                    color = BochoyColors.Ink,
                    fontSize = 15.sp,
                    lineHeight = 22.sp,
                ),
                cursorBrush = SolidColor(BochoyColors.Accent),
            )
        }
    }
}
