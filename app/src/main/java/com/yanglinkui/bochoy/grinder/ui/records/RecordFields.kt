package com.yanglinkui.bochoy.grinder.ui.records

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.yanglinkui.bochoy.grinder.R
import com.yanglinkui.bochoy.grinder.ui.theme.BochoyColors

/** Section header used in record detail (iOS `RecordSection`). */
@Composable
fun RecordSection(
    title: String,
    subtitle: String,
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(13.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.Bottom,
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleLarge.copy(fontSize = 17.sp),
                color = BochoyColors.Ink,
            )
            Spacer(Modifier.weight(1f))
            Text(
                text = subtitle,
                style = MaterialTheme.typography.labelSmall,
                color = BochoyColors.Muted,
            )
        }
        content()
    }
}

/** Optional decimal input: blank stays `null` (never prefilled or guessed), with unit suffix. */
@Composable
fun OptionalNumberField(
    label: String,
    unit: String,
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    isError: Boolean = false,
    containerColor: androidx.compose.ui.graphics.Color = BochoyColors.Surface,
    placeholder: String = "",
    testTag: String? = null,
) {
    val focusManager = LocalFocusManager.current
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(7.dp)) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium.copy(fontSize = 12.sp),
            color = BochoyColors.Muted,
        )
        Surface(
            modifier = Modifier.fillMaxWidth(),
            color = containerColor,
            shape = RoundedCornerShape(12.dp),
            border = BorderStroke(1.dp, if (isError) BochoyColors.Danger else BochoyColors.Line),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 46.dp)
                    .padding(horizontal = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                BasicTextField(
                    value = value,
                    onValueChange = onValueChange,
                    modifier = Modifier
                        .weight(1f)
                        .then(if (testTag != null) Modifier.testTag(testTag) else Modifier)
                        .semantics { contentDescription = label },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(
                        keyboardType = KeyboardType.Decimal,
                        imeAction = ImeAction.Done,
                    ),
                    keyboardActions = KeyboardActions(onDone = { focusManager.clearFocus() }),
                    textStyle = TextStyle(
                        color = BochoyColors.Ink,
                        fontSize = 18.sp,
                        fontWeight = FontWeight.SemiBold,
                    ),
                    cursorBrush = SolidColor(BochoyColors.Accent),
                    decorationBox = { innerTextField ->
                        Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.CenterStart) {
                            if (value.isEmpty() && placeholder.isNotEmpty()) {
                                Text(
                                    text = placeholder,
                                    style = MaterialTheme.typography.bodyLarge,
                                    color = BochoyColors.Muted,
                                )
                            }
                            innerTextField()
                        }
                    },
                )
                Text(
                    text = unit,
                    style = MaterialTheme.typography.bodyMedium.copy(fontSize = 12.sp),
                    color = BochoyColors.Muted,
                )
            }
        }
    }
}

/** 2×2 grid of quick-capture field data (Dose, Grounds, Temp, Humidity). */
@Composable
fun QuickCaptureGrid(
    draft: QuickCaptureDraft,
    onDraftChange: (QuickCaptureDraft) -> Unit,
    modifier: Modifier = Modifier,
    containerColor: androidx.compose.ui.graphics.Color = BochoyColors.Surface,
    testTagPrefix: String = "capture",
) {
    Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            OptionalNumberField(
                label = stringResource(R.string.capture_bean_weight),
                unit = "g",
                value = draft.beanWeight,
                onValueChange = { onDraftChange(draft.copy(beanWeight = it)) },
                isError = draft.parsedBeanWeight is OptionalNumber.Invalid,
                containerColor = containerColor,
                placeholder = "—",
                testTag = "$testTagPrefix.beanWeight",
                modifier = Modifier.weight(1f),
            )
            OptionalNumberField(
                label = stringResource(R.string.capture_ground_weight),
                unit = "g",
                value = draft.groundWeight,
                onValueChange = { onDraftChange(draft.copy(groundWeight = it)) },
                isError = draft.parsedGroundWeight is OptionalNumber.Invalid,
                containerColor = containerColor,
                placeholder = "—",
                testTag = "$testTagPrefix.groundWeight",
                modifier = Modifier.weight(1f),
            )
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            OptionalNumberField(
                label = stringResource(R.string.capture_temperature),
                unit = "°C",
                value = draft.temperature,
                onValueChange = { onDraftChange(draft.copy(temperature = it)) },
                isError = draft.parsedTemperature is OptionalNumber.Invalid,
                containerColor = containerColor,
                placeholder = "—",
                testTag = "$testTagPrefix.temperature",
                modifier = Modifier.weight(1f),
            )
            OptionalNumberField(
                label = stringResource(R.string.capture_humidity),
                unit = "%",
                value = draft.humidity,
                onValueChange = { onDraftChange(draft.copy(humidity = it)) },
                isError = draft.parsedHumidity is OptionalNumber.Invalid,
                containerColor = containerColor,
                placeholder = "—",
                testTag = "$testTagPrefix.humidity",
                modifier = Modifier.weight(1f),
            )
        }
    }
}

/** Three-column Grind / Motor / Feed snapshot row with vertical hairline separators (iOS `SnapshotParam`). */
@Composable
fun SnapshotParamsRow(
    grind: Int,
    motor: Int,
    feed: Int,
    modifier: Modifier = Modifier,
    showOuterBorders: Boolean = true,
    testTagPrefix: String = "record",
) {
    val rowContent: @Composable () -> Unit = {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 17.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            SnapshotParam(
                title = stringResource(R.string.params_grind),
                value = grind.toString(),
                modifier = Modifier.weight(1f).testTag("$testTagPrefix.grind"),
            )
            SnapshotSeparator()
            SnapshotParam(
                title = stringResource(R.string.params_motor),
                value = motor.toString(),
                modifier = Modifier.weight(1f).testTag("$testTagPrefix.motor"),
            )
            SnapshotSeparator()
            SnapshotParam(
                title = stringResource(R.string.params_feed),
                value = feed.toString(),
                modifier = Modifier.weight(1f).testTag("$testTagPrefix.feed"),
            )
        }
    }
    if (showOuterBorders) {
        Column(modifier = modifier.fillMaxWidth()) {
            Box(Modifier.fillMaxWidth().height(1.dp).background(BochoyColors.Line))
            rowContent()
            Box(Modifier.fillMaxWidth().height(1.dp).background(BochoyColors.Line))
        }
    } else {
        Box(modifier = modifier.fillMaxWidth()) { rowContent() }
    }
}

@Composable
private fun SnapshotSeparator() {
    Box(
        modifier = Modifier
            .width(1.dp)
            .height(44.dp)
            .background(BochoyColors.Line)
            .testTag("record.param.separator"),
    )
}

@Composable
private fun SnapshotParam(
    title: String,
    value: String,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.labelSmall,
            color = BochoyColors.Muted,
        )
        Text(
            text = value,
            style = MaterialTheme.typography.headlineMedium.copy(fontSize = 25.sp),
            color = BochoyColors.Ink,
        )
    }
}
