package com.yanglinkui.bochoy.grinder.ui.beans

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.yanglinkui.bochoy.grinder.R
import com.yanglinkui.bochoy.grinder.data.photo.PhotoStore
import com.yanglinkui.bochoy.grinder.domain.Bean
import com.yanglinkui.bochoy.grinder.domain.BeanPalette
import com.yanglinkui.bochoy.grinder.ui.components.PrimaryButton
import com.yanglinkui.bochoy.grinder.ui.components.PrototypeTextField
import com.yanglinkui.bochoy.grinder.ui.theme.BochoyColors

/** New Bean sheet (iOS `BeanFormView`). Save is disabled until a non-blank trimmed name is entered. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BeanFormSheet(
    photoStore: PhotoStore?,
    onDismiss: () -> Unit,
    onSave: (BeanFormDraft) -> Unit,
    modifier: Modifier = Modifier,
) {
    var draft by remember { mutableStateOf(BeanFormDraft(color = BeanPalette.randomColor())) }
    BeanFormSheetContent(
        title = stringResource(R.string.beans_new),
        saveLabel = stringResource(R.string.beans_save),
        draft = draft,
        onDraftChange = { draft = it },
        existingPhotoPath = null,
        photoStore = photoStore,
        isEdit = false,
        onDismiss = onDismiss,
        onSave = { onSave(draft) },
        modifier = modifier,
        testTagPrefix = "bean.new",
    )
}

/** Edit Bean sheet (iOS `BeanEditorSheet`) with name, roaster, photo replace/clear, and finished toggle. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BeanEditSheet(
    bean: Bean,
    photoStore: PhotoStore?,
    onDismiss: () -> Unit,
    onSave: (BeanFormDraft) -> Unit,
    modifier: Modifier = Modifier,
) {
    var draft by remember(bean.id) { mutableStateOf(BeanFormDraft.from(bean)) }
    BeanFormSheetContent(
        title = stringResource(R.string.beans_edit),
        saveLabel = stringResource(R.string.beans_save_changes),
        draft = draft,
        onDraftChange = { draft = it },
        existingPhotoPath = bean.photoPath,
        photoStore = photoStore,
        isEdit = true,
        onDismiss = onDismiss,
        onSave = { onSave(draft) },
        modifier = modifier,
        testTagPrefix = "bean.edit",
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun BeanFormSheetContent(
    title: String,
    saveLabel: String,
    draft: BeanFormDraft,
    onDraftChange: (BeanFormDraft) -> Unit,
    existingPhotoPath: String?,
    photoStore: PhotoStore?,
    isEdit: Boolean,
    onDismiss: () -> Unit,
    onSave: () -> Unit,
    testTagPrefix: String,
    modifier: Modifier = Modifier,
) {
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
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleLarge,
                modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                textAlign = TextAlign.Center,
            )
            Text(
                text = stringResource(R.string.beans_form_description),
                style = MaterialTheme.typography.bodyMedium.copy(fontSize = 12.sp),
                color = BochoyColors.Muted,
                modifier = Modifier.fillMaxWidth(),
                textAlign = TextAlign.Center,
            )
            BeanPhotoField(
                photoBytes = draft.photoBytes,
                existingPhotoPath = existingPhotoPath.takeUnless { draft.clearExistingPhoto },
                photoStore = photoStore,
                onPhotoCropped = { onDraftChange(draft.withPickedPhoto(it)) },
                onClearPhoto = { onDraftChange(draft.withClearedPhoto()) },
            )
            Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
                Text(
                    text = stringResource(R.string.beans_name_field),
                    style = MaterialTheme.typography.titleMedium.copy(fontSize = 13.sp),
                )
                PrototypeTextField(
                    value = draft.name,
                    onValueChange = { onDraftChange(draft.copy(name = it)) },
                    label = stringResource(R.string.beans_name_placeholder),
                    modifier = Modifier.testTag("$testTagPrefix.name"),
                )
            }
            Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
                Text(
                    text = stringResource(R.string.beans_roaster_field),
                    style = MaterialTheme.typography.titleMedium.copy(fontSize = 13.sp),
                )
                PrototypeTextField(
                    value = draft.roaster,
                    onValueChange = { onDraftChange(draft.copy(roaster = it)) },
                    label = stringResource(R.string.beans_roaster_placeholder),
                    modifier = Modifier.testTag("$testTagPrefix.roaster"),
                )
            }
            if (isEdit) {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    color = BochoyColors.Background,
                    shape = RoundedCornerShape(13.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                            Text(
                                text = stringResource(R.string.beans_used_label),
                                style = MaterialTheme.typography.bodyLarge,
                                color = BochoyColors.Ink,
                            )
                            Text(
                                text = stringResource(R.string.beans_used_hint),
                                style = MaterialTheme.typography.bodyMedium.copy(fontSize = 11.sp),
                                color = BochoyColors.Muted,
                            )
                        }
                        Switch(
                            checked = draft.isFinished,
                            onCheckedChange = { onDraftChange(draft.copy(isFinished = it)) },
                            modifier = Modifier.testTag("$testTagPrefix.finished"),
                            colors = SwitchDefaults.colors(
                                checkedThumbColor = BochoyColors.Background,
                                checkedTrackColor = BochoyColors.Accent,
                                uncheckedThumbColor = BochoyColors.Muted,
                                uncheckedTrackColor = BochoyColors.SliderTrack,
                                uncheckedBorderColor = BochoyColors.Line,
                            ),
                        )
                    }
                }
            }
            Spacer(Modifier.height(2.dp))
            PrimaryButton(
                text = saveLabel,
                enabled = draft.canSave,
                onClick = onSave,
                modifier = Modifier.testTag("$testTagPrefix.save"),
            )
        }
    }
}
