package com.yanglinkui.bochoy.grinder.ui.profiles

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Remove
import androidx.compose.material.icons.outlined.Scale
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.yanglinkui.bochoy.grinder.R
import com.yanglinkui.bochoy.grinder.domain.GrindParameters
import com.yanglinkui.bochoy.grinder.domain.GrindStep
import com.yanglinkui.bochoy.grinder.ui.components.PrototypeCard
import com.yanglinkui.bochoy.grinder.ui.theme.BochoyColors

fun parameterFieldTag(index: Int, parameter: String): String =
    if (index == 0) "parameter.$parameter.value" else "parameter.step.${index + 1}.$parameter.value"

/** Shared step editor used by both the new-profile wizard and profile parameter editor. */
@Composable
fun GrindStepFields(
    step: GrindStep,
    index: Int,
    totalCount: Int,
    onStepChange: (GrindStep) -> Unit,
    modifier: Modifier = Modifier,
    onDelete: (() -> Unit)? = null,
    enabled: Boolean = true,
) {
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        if (totalCount > 1) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = stringResource(R.string.params_step, index + 1),
                    fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = BochoyColors.AccentDark,
                )
                Spacer(Modifier.weight(1f))
                if (onDelete != null) {
                    IconButton(
                        onClick = onDelete,
                        enabled = enabled && totalCount > 1,
                        modifier = Modifier
                            .size(width = 44.dp, height = 40.dp)
                            .testTag("parameter.step.${index + 1}.delete"),
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Delete,
                            contentDescription = stringResource(R.string.params_delete_step),
                            tint = BochoyColors.Danger,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                }
            }
        }

        ParameterRow(
            title = stringResource(R.string.params_grind),
            identifier = parameterFieldTag(index, "grind"),
            value = step.grind,
            range = GrindParameters.GRIND_RANGE,
            enabled = enabled,
            onValueChange = { onStepChange(step.copy(grind = it)) },
        )
        ParameterRow(
            title = stringResource(R.string.params_motor),
            identifier = parameterFieldTag(index, "motor"),
            value = step.motor,
            range = GrindParameters.MOTOR_RANGE,
            enabled = enabled,
            onValueChange = { onStepChange(step.copy(motor = it)) },
        )
        ParameterRow(
            title = stringResource(R.string.params_feed),
            identifier = parameterFieldTag(index, "feed"),
            value = step.feed,
            range = GrindParameters.FEED_RANGE,
            enabled = enabled,
            onValueChange = { onStepChange(step.copy(feed = it)) },
        )
        StepDoseRow(
            dose = step.doseGrams,
            identifier = parameterFieldTag(index, "dose"),
            enabled = enabled,
            onDoseChange = { onStepChange(step.copy(doseGrams = it)) },
            modifier = Modifier.padding(top = 8.dp),
        )
    }
}

/** iOS .parameter-control: 44dp minus / 82dp 32sp centered value / 44dp plus. */
@Composable
fun ParameterRow(
    title: String,
    identifier: String,
    value: Int,
    range: IntRange,
    onValueChange: (Int) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    val focusManager = LocalFocusManager.current
    val haptics = LocalHapticFeedback.current
    var text by remember(identifier) { mutableStateOf(ProfileParameterInput.formatDeviceParameter(value)) }
    var focused by remember(identifier) { mutableStateOf(false) }

    LaunchedEffect(value, focused) {
        if (!focused) text = ProfileParameterInput.formatDeviceParameter(value)
    }

    fun commit() {
        val committed = ProfileParameterInput.commitDeviceParameter(text, value, range)
        text = ProfileParameterInput.formatDeviceParameter(committed)
        if (committed != value) onValueChange(committed)
    }

    Row(
        modifier = modifier.fillMaxWidth().heightIn(min = 56.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(text = title, fontSize = 14.sp, color = BochoyColors.Muted)
        Spacer(Modifier.weight(1f))
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(
                onClick = {
                    focusManager.clearFocus()
                    val next = ProfileParameterInput.stepDeviceParameter(value, -1, range)
                    text = ProfileParameterInput.formatDeviceParameter(next)
                    onValueChange(next)
                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                },
                enabled = enabled && value > range.first,
                modifier = Modifier
                    .size(width = 44.dp, height = 48.dp)
                    .testTag("$identifier.minus"),
            ) {
                Icon(
                    imageVector = Icons.Outlined.Remove,
                    contentDescription = "− $title",
                    tint = if (enabled && value > range.first) BochoyColors.AccentDark else BochoyColors.Muted,
                    modifier = Modifier.size(18.dp),
                )
            }
            BasicTextField(
                value = text,
                onValueChange = { raw ->
                    val filtered = ProfileParameterInput.filterDeviceParameterInput(raw)
                    text = filtered
                    val parsed = ProfileParameterInput.parseDeviceParameter(filtered, range)
                    if (parsed != null && parsed != value) onValueChange(parsed)
                },
                modifier = Modifier
                    .width(82.dp)
                    .onFocusChanged { state ->
                        if (focused && !state.isFocused) commit()
                        focused = state.isFocused
                    }
                    .testTag(identifier),
                enabled = enabled,
                singleLine = true,
                textStyle = TextStyle(
                    fontSize = 32.sp,
                    fontWeight = FontWeight.SemiBold,
                    fontFamily = FontFamily.Monospace,
                    letterSpacing = (-1).sp,
                    color = if (enabled) BochoyColors.Ink else BochoyColors.Muted,
                    textAlign = TextAlign.Center,
                ),
                keyboardOptions = KeyboardOptions(
                    keyboardType = KeyboardType.Number,
                    imeAction = ImeAction.Done,
                ),
                keyboardActions = KeyboardActions(
                    onDone = {
                        commit()
                        focusManager.clearFocus()
                    },
                ),
                cursorBrush = SolidColor(BochoyColors.Accent),
            )
            IconButton(
                onClick = {
                    focusManager.clearFocus()
                    val next = ProfileParameterInput.stepDeviceParameter(value, 1, range)
                    text = ProfileParameterInput.formatDeviceParameter(next)
                    onValueChange(next)
                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                },
                enabled = enabled && value < range.last,
                modifier = Modifier
                    .size(width = 44.dp, height = 48.dp)
                    .testTag("$identifier.plus"),
            ) {
                Icon(
                    imageVector = Icons.Outlined.Add,
                    contentDescription = "+ $title",
                    tint = if (enabled && value < range.last) BochoyColors.AccentDark else BochoyColors.Muted,
                    modifier = Modifier.size(18.dp),
                )
            }
        }
    }
}

@Composable
fun StepDoseRow(
    dose: Double?,
    identifier: String,
    onDoseChange: (Double?) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    val focusManager = LocalFocusManager.current
    var text by remember(identifier) { mutableStateOf(ProfileParameterInput.formatDose(dose)) }
    var focused by remember(identifier) { mutableStateOf(false) }

    LaunchedEffect(dose, focused) {
        if (!focused) text = ProfileParameterInput.formatDose(dose)
    }

    PrototypeCard(modifier = modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Icon(
                imageVector = Icons.Outlined.Scale,
                contentDescription = null,
                tint = BochoyColors.Accent,
                modifier = Modifier.size(22.dp),
            )
            Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(
                    text = stringResource(R.string.params_dose),
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = BochoyColors.Ink,
                )
                Text(
                    text = stringResource(R.string.params_dose_saved),
                    fontSize = 11.sp,
                    color = BochoyColors.Muted,
                )
            }
            Spacer(Modifier.weight(1f))
            BasicTextField(
                value = text,
                onValueChange = { raw ->
                    val filtered = ProfileParameterInput.filterDoseInput(raw)
                    text = filtered
                    onDoseChange(ProfileParameterInput.parseDoseOrNull(filtered))
                },
                modifier = Modifier
                    .width(76.dp)
                    .height(36.dp)
                    .onFocusChanged { state ->
                        if (focused && !state.isFocused) {
                            text = ProfileParameterInput.formatDose(dose)
                        }
                        focused = state.isFocused
                    }
                    .testTag(identifier),
                enabled = enabled,
                singleLine = true,
                textStyle = TextStyle(
                    fontSize = 24.sp,
                    fontWeight = FontWeight.Bold,
                    color = if (enabled) BochoyColors.Ink else BochoyColors.Muted,
                    textAlign = TextAlign.End,
                ),
                keyboardOptions = KeyboardOptions(
                    keyboardType = KeyboardType.Decimal,
                    imeAction = ImeAction.Done,
                ),
                keyboardActions = KeyboardActions(
                    onDone = {
                        text = ProfileParameterInput.formatDose(dose)
                        focusManager.clearFocus()
                    },
                ),
                cursorBrush = SolidColor(BochoyColors.Accent),
            )
            Text(text = "g", color = BochoyColors.Muted)
        }
    }
}
