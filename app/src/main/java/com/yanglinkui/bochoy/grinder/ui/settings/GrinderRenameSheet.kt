package com.yanglinkui.bochoy.grinder.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.yanglinkui.bochoy.grinder.R
import com.yanglinkui.bochoy.grinder.domain.Grinder
import com.yanglinkui.bochoy.grinder.ui.components.PrimaryButton
import com.yanglinkui.bochoy.grinder.ui.theme.BochoyColors
import com.yanglinkui.bochoy.grinder.ui.theme.BochoyGrinderTheme

/**
 * Rename sheet (frozen iOS `GrinderRenameSheet`): name only, capped at 20 code points,
 * trimmed on save, blank names rejected.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GrinderRenameSheet(
    grinder: Grinder,
    onSave: (String) -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var name by rememberSaveable(grinder.id) { mutableStateOf(grinder.name) }
    val canSave = SettingsPresentation.canSaveRename(name)

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        modifier = modifier,
        containerColor = BochoyColors.Surface,
        contentColor = BochoyColors.Ink,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
    ) {
        // Modal content has its own focus owner; the screen's FocusManager cannot clear this field.
        val focusManager = LocalFocusManager.current

        fun submit() {
            val normalized = SettingsPresentation.normalizedRenameOrNull(name) ?: return
            focusManager.clearFocus()
            onSave(normalized)
            onDismiss()
        }

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .imePadding()
                .navigationBarsPadding()
                .padding(horizontal = 22.dp)
                .testTag("settings.rename.sheet"),
            verticalArrangement = Arrangement.spacedBy(18.dp),
        ) {
            Text(
                text = stringResource(R.string.grinder_edit),
                fontSize = 21.sp,
                fontWeight = FontWeight.Bold,
                color = BochoyColors.Ink,
                modifier = Modifier.padding(top = 12.dp),
            )
            Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
                Text(
                    text = stringResource(R.string.grinder_name_field),
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = BochoyColors.Ink,
                )
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = SettingsPresentation.limitRenameInput(it) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("settings.rename.name"),
                    placeholder = {
                        Text(
                            text = stringResource(R.string.grinder_name_field),
                            color = BochoyColors.Muted,
                        )
                    },
                    singleLine = true,
                    textStyle = TextStyle(fontSize = 16.sp, color = BochoyColors.Ink),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = { focusManager.clearFocus() }),
                    shape = RoundedCornerShape(13.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedTextColor = BochoyColors.Ink,
                        unfocusedTextColor = BochoyColors.Ink,
                        focusedContainerColor = BochoyColors.Background,
                        unfocusedContainerColor = BochoyColors.Background,
                        focusedBorderColor = BochoyColors.Accent,
                        unfocusedBorderColor = BochoyColors.Line,
                        cursorColor = BochoyColors.Accent,
                    ),
                )
            }
            PrimaryButton(
                text = stringResource(R.string.grinder_save),
                onClick = { submit() },
                enabled = canSave,
                modifier = Modifier.testTag("settings.rename.save"),
            )
            Spacer(Modifier.height(18.dp))
        }
    }
}

@Preview(showBackground = true, backgroundColor = 0xFF12181F)
@Composable
private fun GrinderRenameSheetPreview() {
    BochoyGrinderTheme {
        GrinderRenameSheet(
            grinder = Grinder(transportAddress = "02:00:00:00:E5:7C", name = "Kitchen Grinder"),
            onSave = {},
            onDismiss = {},
        )
    }
}
