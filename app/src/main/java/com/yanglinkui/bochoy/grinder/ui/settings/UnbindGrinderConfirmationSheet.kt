package com.yanglinkui.bochoy.grinder.ui.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.KeyboardArrowDown
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.yanglinkui.bochoy.grinder.R
import com.yanglinkui.bochoy.grinder.domain.Grinder
import com.yanglinkui.bochoy.grinder.ui.components.DangerButton
import com.yanglinkui.bochoy.grinder.ui.components.SecondaryButton
import com.yanglinkui.bochoy.grinder.ui.theme.BochoyColors
import com.yanglinkui.bochoy.grinder.ui.theme.BochoyGrinderTheme
import java.util.UUID

/**
 * ADR 0015 deletion choices. Profile transfer and default replacement are explicit; historical
 * records retain their grinder-name snapshots. The caller performs the checked atomic deletion.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun UnbindGrinderConfirmationSheet(
    grinder: Grinder,
    remainingGrinders: List<Grinder>,
    affectedProfileCount: Int,
    onConfirm: (transferProfilesTo: UUID?, replacementDefault: UUID?) -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var transferProfilesTo by remember(grinder.id) { mutableStateOf<UUID?>(null) }
    var replacementDefault by remember(grinder.id) { mutableStateOf<UUID?>(null) }
    val requiresDefaultReplacement = grinder.isDefault && remainingGrinders.size > 1

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        modifier = modifier,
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
                .testTag("settings.unbind.sheet"),
            verticalArrangement = Arrangement.spacedBy(14.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(
                text = stringResource(R.string.action_delete_grinder),
                fontSize = 21.sp,
                fontWeight = FontWeight.Bold,
                color = BochoyColors.Ink,
                modifier = Modifier.padding(top = 10.dp),
            )
            Text(
                text = grinder.name,
                fontSize = 16.sp,
                fontWeight = FontWeight.SemiBold,
                color = BochoyColors.Ink,
                textAlign = TextAlign.Center,
            )
            Text(
                text = stringResource(R.string.grinder_delete_note),
                fontSize = 13.sp,
                lineHeight = 18.sp,
                color = BochoyColors.Muted,
                textAlign = TextAlign.Center,
            )
            if (affectedProfileCount > 0) {
                Text(
                    text = stringResource(R.string.grinder_delete_profiles, affectedProfileCount),
                    fontSize = 14.sp,
                    color = BochoyColors.Ink,
                    modifier = Modifier.fillMaxWidth(),
                )
                GrinderChoiceMenu(
                    label = stringResource(R.string.grinder_delete_transfer),
                    selectedName = transferProfilesTo?.let { id ->
                        remainingGrinders.firstOrNull { it.id == id }?.name
                    } ?: stringResource(R.string.grinder_delete_keep_unassigned),
                    selectedId = transferProfilesTo,
                    choices = buildList {
                        add(null to stringResource(R.string.grinder_delete_keep_unassigned))
                        remainingGrinders.forEach { add(it.id to it.name) }
                    },
                    tag = "settings.unbind.transfer",
                    onSelect = { transferProfilesTo = it },
                )
            }
            if (requiresDefaultReplacement) {
                GrinderChoiceMenu(
                    label = stringResource(R.string.grinder_delete_new_default),
                    selectedName = replacementDefault?.let { id ->
                        remainingGrinders.firstOrNull { it.id == id }?.name
                    } ?: stringResource(R.string.grinder_delete_select_default),
                    selectedId = replacementDefault,
                    choices = remainingGrinders.map { it.id to it.name },
                    tag = "settings.unbind.default",
                    onSelect = { replacementDefault = it },
                )
            }
            DangerButton(
                text = stringResource(R.string.action_delete_grinder),
                onClick = { onConfirm(transferProfilesTo, replacementDefault) },
                enabled = !requiresDefaultReplacement || replacementDefault != null,
                modifier = Modifier.testTag("settings.unbind.confirm"),
            )
            SecondaryButton(
                text = stringResource(R.string.action_cancel),
                onClick = onDismiss,
                modifier = Modifier.testTag("settings.unbind.cancel"),
            )
        }
    }
}

@Composable
private fun GrinderChoiceMenu(
    label: String,
    selectedName: String,
    selectedId: UUID?,
    choices: List<Pair<UUID?, String>>,
    tag: String,
    onSelect: (UUID?) -> Unit,
) {
    var expanded by remember { mutableStateOf(false) }
    Box(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable { expanded = true }
                .heightIn(min = 48.dp)
                .testTag("$tag.picker"),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(text = label, fontSize = 14.sp, color = BochoyColors.Muted)
            Spacer(Modifier.weight(1f))
            Text(
                text = selectedName,
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold,
                color = BochoyColors.Ink,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false),
            )
            Spacer(Modifier.width(6.dp))
            Icon(
                imageVector = Icons.Outlined.KeyboardArrowDown,
                contentDescription = null,
                tint = BochoyColors.Muted,
            )
        }
        DropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false },
            modifier = Modifier.background(BochoyColors.Surface),
        ) {
            choices.forEach { (id, name) ->
                DropdownMenuItem(
                    text = { Text(name, color = BochoyColors.Ink) },
                    leadingIcon = {
                        if (id == selectedId) {
                            Icon(
                                imageVector = Icons.Outlined.Check,
                                contentDescription = null,
                                tint = BochoyColors.AccentDark,
                            )
                        } else {
                            Spacer(Modifier.size(24.dp))
                        }
                    },
                    onClick = {
                        expanded = false
                        onSelect(id)
                    },
                    modifier = Modifier.testTag("$tag.option.${id ?: "unlinked"}"),
                )
            }
        }
    }
}

@Preview(showBackground = true, backgroundColor = 0xFF12181F)
@Composable
private fun UnbindGrinderConfirmationSheetPreview() {
    BochoyGrinderTheme {
        UnbindGrinderConfirmationSheet(
            grinder = Grinder(
                transportAddress = "02:00:00:00:E5:7C",
                name = "Kitchen Grinder",
                isDefault = true,
            ),
            remainingGrinders = listOf(
                Grinder(transportAddress = "02:00:00:00:E5:7D", name = "Office Grinder"),
            ),
            affectedProfileCount = 3,
            onConfirm = { _, _ -> },
            onDismiss = {},
        )
    }
}
