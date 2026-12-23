package com.yanglinkui.bochoy.grinder.ui.records

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.KeyboardArrowDown
import androidx.compose.material.icons.outlined.Remove
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.yanglinkui.bochoy.grinder.R
import com.yanglinkui.bochoy.grinder.domain.Drink
import com.yanglinkui.bochoy.grinder.domain.GrindParameters
import com.yanglinkui.bochoy.grinder.domain.GrindProfile
import com.yanglinkui.bochoy.grinder.domain.GrindStepPlan
import com.yanglinkui.bochoy.grinder.ui.components.PrimaryButton
import com.yanglinkui.bochoy.grinder.ui.components.PrototypeCard
import com.yanglinkui.bochoy.grinder.ui.components.SoftBadge
import com.yanglinkui.bochoy.grinder.ui.theme.BochoyColors
import java.time.Instant
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.ZonedDateTime
import android.text.format.DateFormat

/**
 * Manual reconciliation sheet (iOS `ReconcileFormView`).
 *
 * Single-step profiles can be selected only when recording is enabled. Multi-step profiles remain
 * visible in the picker but disabled, with [R.string.record_multi_step_manual_hint] explaining why.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ReconcileSheet(
    drinks: List<Drink>,
    profiles: List<GrindProfile>,
    recordingEnabled: Boolean,
    onDismiss: () -> Unit,
    onSave: (GrindProfile, GrindParameters, Long, Long) -> Unit,
    modifier: Modifier = Modifier,
) {
    var draft by remember { mutableStateOf(ReconcileDraft()) }
    var drinkMenuExpanded by remember { mutableStateOf(false) }
    var profileMenuExpanded by remember { mutableStateOf(false) }
    var editingParam by remember { mutableStateOf<ReconcileParamKind?>(null) }
    var pickingStart by remember { mutableStateOf(false) }
    var pickingEnd by remember { mutableStateOf(false) }

    val selectedDrink = drinks.firstOrNull { it.id == draft.selectedDrinkId }
    val profilesForDrink = remember(profiles, draft.selectedDrinkId) {
        reconcileProfilesForDrink(profiles, draft.selectedDrinkId)
    }
    val hasMultiStep = hasMultiStepProfile(profilesForDrink)

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        modifier = modifier,
        containerColor = BochoyColors.Surface,
        contentColor = BochoyColors.Ink,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 22.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(20.dp),
        ) {
            Text(
                text = stringResource(R.string.record_reconcile_new),
                style = MaterialTheme.typography.headlineMedium.copy(fontSize = 21.sp),
                color = BochoyColors.Ink,
                modifier = Modifier.padding(top = 10.dp),
            )

            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Box(modifier = Modifier.fillMaxWidth()) {
                    ReconcilePickerRow(
                        label = stringResource(R.string.record_drink),
                        value = selectedDrink?.name,
                        enabled = recordingEnabled && drinks.isNotEmpty(),
                        onClick = { drinkMenuExpanded = true },
                        modifier = Modifier.testTag("record.drink.picker"),
                    )
                    DropdownMenu(
                        expanded = drinkMenuExpanded,
                        onDismissRequest = { drinkMenuExpanded = false },
                        modifier = Modifier.background(BochoyColors.Surface),
                    ) {
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.record_select), color = BochoyColors.Muted) },
                            onClick = {
                                draft = draft.selectDrink(null)
                                drinkMenuExpanded = false
                            },
                        )
                        drinks.forEach { drink ->
                            DropdownMenuItem(
                                text = { Text(drink.name, color = BochoyColors.Ink) },
                                onClick = {
                                    draft = draft.selectDrink(drink.id)
                                    drinkMenuExpanded = false
                                },
                                modifier = Modifier.testTag("record.drink.option.${drink.id}"),
                            )
                        }
                    }
                }

                Box(modifier = Modifier.fillMaxWidth()) {
                    ReconcilePickerRow(
                        label = stringResource(R.string.record_config),
                        value = draft.selectedProfile?.name,
                        enabled = recordingEnabled && draft.selectedDrinkId != null,
                        onClick = { profileMenuExpanded = true },
                        modifier = Modifier.testTag("record.config.picker"),
                    )
                    DropdownMenu(
                        expanded = profileMenuExpanded,
                        onDismissRequest = { profileMenuExpanded = false },
                        modifier = Modifier.background(BochoyColors.Surface),
                    ) {
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.record_select), color = BochoyColors.Muted) },
                            onClick = {
                                draft = draft.selectProfile(null, recordingEnabled)
                                profileMenuExpanded = false
                            },
                        )
                        profilesForDrink.forEach { profile ->
                            val isMultiStep = profile.steps.size > GrindStepPlan.MIN_STEPS
                            DropdownMenuItem(
                                text = {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    ) {
                                        Text(
                                            text = profile.name,
                                            color = if (isMultiStep || !recordingEnabled) {
                                                BochoyColors.Muted
                                            } else {
                                                BochoyColors.Ink
                                            },
                                        )
                                        if (isMultiStep) {
                                            SoftBadge(
                                                text = stringResource(
                                                    R.string.record_step_count,
                                                    profile.steps.size,
                                                ),
                                            )
                                        }
                                    }
                                },
                                enabled = !isMultiStep && recordingEnabled,
                                onClick = {
                                    draft = draft.selectProfile(profile, recordingEnabled)
                                    profileMenuExpanded = false
                                },
                                modifier = Modifier.testTag("record.config.option.${profile.id}"),
                            )
                        }
                    }
                }

                if (hasMultiStep) {
                    Text(
                        text = stringResource(R.string.record_multi_step_manual_hint),
                        style = MaterialTheme.typography.bodyMedium.copy(fontSize = 12.sp),
                        color = BochoyColors.Muted,
                        modifier = Modifier.testTag("record.multiStepManualHint"),
                    )
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = stringResource(R.string.params_section),
                    style = MaterialTheme.typography.titleLarge.copy(fontSize = 17.sp),
                    color = BochoyColors.Ink,
                    modifier = Modifier.padding(bottom = 4.dp),
                )
                ReconcileParamRow(
                    title = stringResource(R.string.params_grind),
                    value = draft.grindText,
                    isValid = draft.parsedGrind != null,
                    enabled = recordingEnabled && draft.selectedProfile != null,
                    onDecrease = { draft = draft.stepGrind(-1) },
                    onIncrease = { draft = draft.stepGrind(1) },
                    onType = { editingParam = ReconcileParamKind.Grind },
                    testTagPrefix = "record.param.grind",
                )
                ReconcileParamRow(
                    title = stringResource(R.string.params_motor),
                    value = draft.motorText,
                    isValid = draft.parsedMotor != null,
                    enabled = recordingEnabled && draft.selectedProfile != null,
                    onDecrease = { draft = draft.stepMotor(-1) },
                    onIncrease = { draft = draft.stepMotor(1) },
                    onType = { editingParam = ReconcileParamKind.Motor },
                    testTagPrefix = "record.param.motor",
                )
                ReconcileParamRow(
                    title = stringResource(R.string.params_feed),
                    value = draft.feedText,
                    isValid = draft.parsedFeed != null,
                    enabled = recordingEnabled && draft.selectedProfile != null,
                    onDecrease = { draft = draft.stepFeed(-1) },
                    onIncrease = { draft = draft.stepFeed(1) },
                    onType = { editingParam = ReconcileParamKind.Feed },
                    testTagPrefix = "record.param.feed",
                )
                Text(
                    text = stringResource(R.string.params_hint),
                    style = MaterialTheme.typography.bodyMedium.copy(fontSize = 12.sp),
                    color = BochoyColors.Muted,
                    modifier = Modifier.padding(top = 4.dp),
                )
            }

            PrototypeCard(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(horizontal = 15.dp, vertical = 4.dp)) {
                    ReconcileTimeRow(
                        label = stringResource(R.string.record_started_at),
                        epochMs = draft.startedAt,
                        onClick = { pickingStart = true },
                        modifier = Modifier.testTag("record.startedAt"),
                    )
                    HorizontalDivider(color = BochoyColors.Line)
                    ReconcileTimeRow(
                        label = stringResource(R.string.record_ended_at),
                        epochMs = draft.endedAt,
                        onClick = { pickingEnd = true },
                        modifier = Modifier.testTag("record.endedAt"),
                    )
                    HorizontalDivider(color = BochoyColors.Line)
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(vertical = 13.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = stringResource(R.string.record_duration),
                            style = MaterialTheme.typography.bodyMedium,
                            color = BochoyColors.Muted,
                        )
                        Spacer(Modifier.weight(1f))
                        Text(
                            text = if (draft.isTimestampValid) {
                                stringResource(R.string.record_duration, draft.durationSeconds)
                            } else {
                                "—"
                            },
                            style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                            color = if (draft.isTimestampValid) BochoyColors.Ink else BochoyColors.Danger,
                            modifier = Modifier.testTag("record.duration.value"),
                        )
                    }
                }
            }

            PrimaryButton(
                text = stringResource(R.string.action_save),
                enabled = draft.canSave(recordingEnabled),
                onClick = {
                    val profile = draft.selectedProfile ?: return@PrimaryButton
                    val params = draft.parametersOrNull ?: return@PrimaryButton
                    if (draft.canSave(recordingEnabled)) {
                        onSave(profile, params, draft.startedAt, draft.endedAt)
                    }
                },
                modifier = Modifier.testTag("record.reconcile.save"),
            )
        }
    }

    editingParam?.let { kind ->
        ReconcileParamInputDialog(
            kind = kind,
            initialValue = draft.textFor(kind),
            range = kind.range,
            onDismiss = { editingParam = null },
            onConfirm = { value ->
                draft = draft.withParam(kind, value)
                editingParam = null
            },
        )
    }

    if (pickingStart) {
        RecordDateTimePickerDialog(
            initialEpochMs = draft.startedAt,
            onDismiss = { pickingStart = false },
            onConfirm = { epochMs ->
                draft = draft.copy(startedAt = epochMs)
                pickingStart = false
            },
        )
    }
    if (pickingEnd) {
        RecordDateTimePickerDialog(
            initialEpochMs = draft.endedAt,
            onDismiss = { pickingEnd = false },
            onConfirm = { epochMs ->
                draft = draft.copy(endedAt = epochMs)
                pickingEnd = false
            },
        )
    }
}

private enum class ReconcileParamKind(val range: IntRange) {
    Grind(GrindParameters.GRIND_RANGE),
    Motor(GrindParameters.MOTOR_RANGE),
    Feed(GrindParameters.FEED_RANGE),
}

private fun ReconcileDraft.textFor(kind: ReconcileParamKind): String = when (kind) {
    ReconcileParamKind.Grind -> grindText
    ReconcileParamKind.Motor -> motorText
    ReconcileParamKind.Feed -> feedText
}

private fun ReconcileDraft.withParam(kind: ReconcileParamKind, raw: String): ReconcileDraft = when (kind) {
    ReconcileParamKind.Grind -> copy(grindText = raw)
    ReconcileParamKind.Motor -> copy(motorText = raw)
    ReconcileParamKind.Feed -> copy(feedText = raw)
}

@Composable
private fun ReconcilePickerRow(
    label: String,
    value: String?,
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    PrototypeCard(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(15.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelSmall,
                    color = BochoyColors.Muted,
                )
                Text(
                    text = value ?: stringResource(R.string.record_select),
                    style = MaterialTheme.typography.bodyLarge,
                    color = when {
                        !enabled -> BochoyColors.Muted
                        value != null -> BochoyColors.Ink
                        else -> BochoyColors.Muted
                    },
                )
            }
            Icon(
                Icons.Outlined.KeyboardArrowDown,
                contentDescription = null,
                tint = if (enabled) BochoyColors.Muted else BochoyColors.Line,
            )
        }
    }
}

@Composable
private fun ReconcileParamRow(
    title: String,
    value: String,
    isValid: Boolean,
    enabled: Boolean,
    onDecrease: () -> Unit,
    onIncrease: () -> Unit,
    onType: () -> Unit,
    testTagPrefix: String,
) {
    Row(
        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.bodyMedium.copy(fontSize = 14.sp),
            color = BochoyColors.Muted,
            modifier = Modifier.weight(1f),
        )
        IconButton(
            onClick = onDecrease,
            enabled = enabled && value.trim().toIntOrNull() != 0,
            modifier = Modifier.size(44.dp).testTag("$testTagPrefix.minus"),
        ) {
            Icon(
                Icons.Outlined.Remove,
                contentDescription = "$title −",
                tint = if (enabled) BochoyColors.AccentDark else BochoyColors.Muted,
            )
        }
        Text(
            text = value,
            style = MaterialTheme.typography.headlineMedium.copy(fontSize = 24.sp, fontWeight = FontWeight.SemiBold),
            color = when {
                !enabled -> BochoyColors.Muted
                !isValid -> BochoyColors.Danger
                else -> BochoyColors.AccentDark
            },
            textAlign = TextAlign.Center,
            modifier = Modifier
                .widthIn(min = 76.dp)
                .clip(RoundedCornerShape(8.dp))
                .clickable(enabled = enabled, role = Role.Button, onClick = onType)
                .padding(horizontal = 8.dp, vertical = 8.dp)
                .testTag("$testTagPrefix.value"),
        )
        IconButton(
            onClick = onIncrease,
            enabled = enabled,
            modifier = Modifier.size(44.dp).testTag("$testTagPrefix.plus"),
        ) {
            Icon(
                Icons.Outlined.Add,
                contentDescription = "$title +",
                tint = if (enabled) BochoyColors.AccentDark else BochoyColors.Muted,
            )
        }
    }
}

@Composable
private fun ReconcileParamInputDialog(
    kind: ReconcileParamKind,
    initialValue: String,
    range: IntRange,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit,
) {
    var text by remember { mutableStateOf(initialValue) }
    val parsed = text.trim().toIntOrNull()
    val isValid = parsed != null && parsed in range

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = BochoyColors.Surface,
        titleContentColor = BochoyColors.Ink,
        textContentColor = BochoyColors.Muted,
        title = { Text(stringResource(R.string.params_section)) },
        text = {
            // AlertDialog owns a separate focus tree from the hosting screen.
            val focusManager = LocalFocusManager.current
            OutlinedTextField(
                value = text,
                onValueChange = { text = it },
                singleLine = true,
                isError = !isValid && text.isNotBlank(),
                supportingText = { Text("${range.first} – ${range.last}") },
                keyboardOptions = KeyboardOptions(
                    keyboardType = KeyboardType.Number,
                    imeAction = ImeAction.Done,
                ),
                keyboardActions = KeyboardActions(onDone = { focusManager.clearFocus() }),
                modifier = Modifier.fillMaxWidth().testTag("record.param.input"),
            )
        },
        confirmButton = {
            TextButton(
                onClick = { if (isValid) onConfirm(text.trim()) },
                enabled = isValid,
                modifier = Modifier.testTag("record.param.input.confirm"),
            ) {
                Text(stringResource(R.string.action_ok))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.action_cancel))
            }
        },
    )
}

@Composable
private fun ReconcileTimeRow(
    label: String,
    epochMs: Long,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .clickable(role = Role.Button, onClick = onClick)
            .heightIn(min = 48.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            color = BochoyColors.Ink,
            modifier = Modifier.weight(1f),
        )
        Text(
            text = RecordTimeFormat.fullDateTime(epochMs),
            style = MaterialTheme.typography.bodyMedium.copy(fontSize = 13.sp),
            color = BochoyColors.AccentDark,
        )
        Spacer(Modifier.width(4.dp))
        Icon(
            Icons.Outlined.CalendarMonth,
            contentDescription = null,
            tint = BochoyColors.Muted,
            modifier = Modifier.size(18.dp),
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun RecordDateTimePickerDialog(
    initialEpochMs: Long,
    onConfirm: (Long) -> Unit,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val zone = remember { ZoneId.systemDefault() }
    val initial = remember(initialEpochMs) { Instant.ofEpochMilli(initialEpochMs).atZone(zone) }
    val is24Hour = remember { DateFormat.is24HourFormat(context) }
    var pickingTime by rememberSaveable { mutableStateOf(false) }
    val dateState = rememberDatePickerState(
        initialSelectedDateMillis = initial.toLocalDate()
            .atStartOfDay(ZoneOffset.UTC)
            .toInstant()
            .toEpochMilli(),
    )
    val timeState = rememberTimePickerState(
        initialHour = initial.hour,
        initialMinute = initial.minute,
        is24Hour = is24Hour,
    )

    DatePickerDialog(
        onDismissRequest = onDismiss,
        confirmButton = {
            TextButton(
                onClick = {
                    val dateMillis = dateState.selectedDateMillis
                    if (dateMillis == null) return@TextButton
                    val date = Instant.ofEpochMilli(dateMillis).atZone(ZoneOffset.UTC).toLocalDate()
                    val zoned = ZonedDateTime.of(
                        date,
                        LocalTime.of(timeState.hour, timeState.minute),
                        zone,
                    )
                    onConfirm(zoned.toInstant().toEpochMilli())
                },
                modifier = Modifier.testTag("record.datetime.confirm"),
            ) {
                Text(stringResource(R.string.action_ok))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.action_cancel))
            }
        },
    ) {
        if (pickingTime) {
            TimePicker(
                state = timeState,
                modifier = Modifier.testTag("record.datetime.timePicker"),
            )
            TextButton(
                onClick = { pickingTime = false },
                modifier = Modifier.align(Alignment.CenterHorizontally),
            ) {
                Text(stringResource(R.string.action_back))
            }
        } else {
            DatePicker(
                state = dateState,
                modifier = Modifier.testTag("record.datetime.datePicker"),
            )
            TextButton(
                onClick = { pickingTime = true },
                modifier = Modifier.align(Alignment.CenterHorizontally).testTag("record.datetime.editTime"),
            ) {
                Text(
                    text = "%02d:%02d".format(LocalTime.of(timeState.hour, timeState.minute)),
                    color = BochoyColors.AccentDark,
                )
            }
        }
    }
}
