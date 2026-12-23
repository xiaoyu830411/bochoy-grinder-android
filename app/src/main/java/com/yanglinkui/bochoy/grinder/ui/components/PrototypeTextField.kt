package com.yanglinkui.bochoy.grinder.ui.components

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import com.yanglinkui.bochoy.grinder.ui.theme.BochoyColors

@Composable
fun PrototypeTextField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    modifier: Modifier = Modifier,
    placeholder: String? = null,
    enabled: Boolean = true,
    minLines: Int = 1,
    maxLines: Int = 1,
    visualTransformation: VisualTransformation = VisualTransformation.None,
) {
    val singleLine = maxLines == 1
    val focusManager = LocalFocusManager.current
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        modifier = modifier.fillMaxWidth(),
        enabled = enabled,
        label = { Text(label) },
        placeholder = placeholder?.let { { Text(it) } },
        singleLine = singleLine,
        minLines = minLines,
        maxLines = maxLines,
        keyboardOptions = if (singleLine) {
            KeyboardOptions(imeAction = ImeAction.Done)
        } else {
            KeyboardOptions.Default
        },
        keyboardActions = if (singleLine) {
            KeyboardActions(onDone = { focusManager.clearFocus() })
        } else {
            KeyboardActions.Default
        },
        visualTransformation = visualTransformation,
        shape = RoundedCornerShape(13.dp),
        textStyle = MaterialTheme.typography.bodyLarge,
        colors = OutlinedTextFieldDefaults.colors(
            focusedTextColor = BochoyColors.Ink,
            unfocusedTextColor = BochoyColors.Ink,
            disabledTextColor = BochoyColors.Muted,
            focusedContainerColor = BochoyColors.Surface,
            unfocusedContainerColor = BochoyColors.Surface,
            disabledContainerColor = BochoyColors.SliderTrack,
            focusedBorderColor = BochoyColors.Accent,
            unfocusedBorderColor = BochoyColors.Line,
            focusedLabelColor = BochoyColors.AccentDark,
            unfocusedLabelColor = BochoyColors.Muted,
            cursorColor = BochoyColors.Accent,
        ),
    )
}
