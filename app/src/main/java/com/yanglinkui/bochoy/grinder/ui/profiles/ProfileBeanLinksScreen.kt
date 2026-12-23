package com.yanglinkui.bochoy.grinder.ui.profiles

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Eco
import androidx.compose.material.icons.outlined.LinkOff
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.material3.rememberSwipeToDismissBoxState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.yanglinkui.bochoy.grinder.R
import com.yanglinkui.bochoy.grinder.data.LibraryRepository
import com.yanglinkui.bochoy.grinder.domain.Bean
import com.yanglinkui.bochoy.grinder.domain.GrindProfile
import com.yanglinkui.bochoy.grinder.ui.components.PrimaryButton
import com.yanglinkui.bochoy.grinder.ui.components.PrototypeConfirmationSheet
import com.yanglinkui.bochoy.grinder.ui.components.PrototypeEmptyState
import com.yanglinkui.bochoy.grinder.ui.components.PrototypeTopBar
import com.yanglinkui.bochoy.grinder.ui.components.SoftBadge
import com.yanglinkui.bochoy.grinder.ui.theme.BochoyColors
import java.util.UUID
import kotlinx.coroutines.launch

/** Linked beans sub-page: swipe (or TalkBack / icon button) to unlink with confirmation. */
@Composable
fun ProfileBeanLinksScreen(
    profile: GrindProfile,
    allBeans: List<Bean>,
    repository: LibraryRepository,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var showPicker by remember { mutableStateOf(false) }
    var unlinking by remember { mutableStateOf<Bean?>(null) }
    val scope = rememberCoroutineScope()

    val linkedBeans = remember(profile.beanIds, allBeans) {
        profile.beanIds.mapNotNull { id -> allBeans.firstOrNull { it.id == id } }
    }

    Surface(
        modifier = modifier.fillMaxSize().testTag("screen.profileBeans"),
        color = BochoyColors.Background,
        contentColor = BochoyColors.Ink,
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            PrototypeTopBar(
                title = stringResource(R.string.profiles_linked_beans),
                onBack = onBack,
                backContentDescription = stringResource(R.string.action_back),
                modifier = Modifier.padding(horizontal = 22.dp),
            )

            Box(modifier = Modifier.fillMaxSize()) {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(horizontal = 22.dp, vertical = 8.dp),
                ) {
                    items(linkedBeans, key = { it.id }) { bean ->
                        LinkedBeanRow(
                            bean = bean,
                            onRequestUnlink = { unlinking = bean },
                        )
                        HorizontalDivider(color = BochoyColors.Line, thickness = 1.dp)
                    }
                    item(key = "add-bean") {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .clickable { showPicker = true }
                                .padding(vertical = 14.dp)
                                .testTag("profiles.addBean"),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Icon(Icons.Outlined.Add, contentDescription = null, tint = BochoyColors.AccentDark)
                            Text(
                                text = stringResource(R.string.profiles_add_bean),
                                fontSize = 15.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = BochoyColors.AccentDark,
                            )
                        }
                    }
                }

                if (linkedBeans.isEmpty()) {
                    PrototypeEmptyState(
                        icon = Icons.Outlined.Eco,
                        title = stringResource(R.string.profiles_no_beans),
                        description = stringResource(R.string.profiles_add_bean_hint),
                        modifier = Modifier.align(Alignment.Center),
                    )
                }
            }
        }
    }

    if (showPicker) {
        BeanPickerSheet(
            availableBeans = allBeans.filterNot { it.id in profile.beanIds },
            onSelect = { bean ->
                scope.launch { repository.linkBean(profile.id, bean.id) }
            },
            onDone = { showPicker = false },
        )
    }

    unlinking?.let { bean ->
        PrototypeConfirmationSheet(
            title = stringResource(R.string.profiles_unlink_title),
            message = stringResource(R.string.profiles_unlink_message),
            confirmText = stringResource(R.string.action_unlink),
            cancelText = stringResource(R.string.action_cancel),
            onConfirm = {
                scope.launch { repository.unlinkBean(profile.id, bean.id) }
                unlinking = null
            },
            onDismiss = { unlinking = null },
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun LinkedBeanRow(
    bean: Bean,
    onRequestUnlink: () -> Unit,
) {
    val unlinkLabel = stringResource(R.string.action_unlink)
    val dismissState = rememberSwipeToDismissBoxState(
        confirmValueChange = { value ->
            if (value == SwipeToDismissBoxValue.EndToStart) onRequestUnlink()
            false
        },
    )

    SwipeToDismissBox(
        state = dismissState,
        enableDismissFromStartToEnd = false,
        enableDismissFromEndToStart = true,
        backgroundContent = {
            val isSettled = dismissState.currentValue == SwipeToDismissBoxValue.Settled &&
                dismissState.targetValue == SwipeToDismissBoxValue.Settled
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(vertical = 4.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(BochoyColors.Danger)
                    .padding(horizontal = 20.dp)
                    .then(if (isSettled) Modifier.clearAndSetSemantics {} else Modifier),
                contentAlignment = Alignment.CenterEnd,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Icon(Icons.Outlined.LinkOff, contentDescription = null, tint = BochoyColors.Ink)
                    Text(unlinkLabel, color = BochoyColors.Ink, fontWeight = FontWeight.SemiBold)
                }
            }
        },
        modifier = Modifier.semantics {
            customActions = listOf(
                CustomAccessibilityAction(unlinkLabel) {
                    onRequestUnlink()
                    true
                },
            )
        },
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(BochoyColors.Background)
                .heightIn(min = 56.dp)
                .padding(vertical = 8.dp)
                .testTag("profile.bean.${bean.id}"),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Icon(Icons.Outlined.Eco, contentDescription = null, tint = BochoyColors.AccentDark)
            Text(
                text = bean.name,
                fontSize = 16.sp,
                fontWeight = FontWeight.SemiBold,
                color = BochoyColors.Ink,
            )
            if (bean.isFinished) {
                SoftBadge(text = stringResource(R.string.beans_finished), warm = true)
            }
            Spacer(Modifier.weight(1f))
            IconButton(
                onClick = onRequestUnlink,
                modifier = Modifier.testTag("profile.bean.unlink.${bean.id}"),
            ) {
                Icon(
                    imageVector = Icons.Outlined.LinkOff,
                    contentDescription = unlinkLabel,
                    tint = BochoyColors.Muted,
                    modifier = Modifier.size(19.dp),
                )
            }
        }
    }
}

/** Continuous multi-link picker: tapping a bean links it immediately and keeps the sheet open. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BeanPickerSheet(
    availableBeans: List<Bean>,
    onSelect: (Bean) -> Unit,
    onDone: () -> Unit,
    modifier: Modifier = Modifier,
) {
    ModalBottomSheet(
        onDismissRequest = onDone,
        modifier = modifier,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = BochoyColors.Surface,
        contentColor = BochoyColors.Ink,
    ) {
        Column(modifier = Modifier.fillMaxWidth().heightIn(max = 520.dp)) {
            Box(modifier = Modifier.fillMaxWidth().height(54.dp)) {
                TextButton(
                    onClick = onDone,
                    modifier = Modifier.align(Alignment.CenterStart).padding(start = 8.dp).testTag("profiles.beanPicker.done"),
                ) {
                    Text(stringResource(R.string.action_done), color = BochoyColors.Accent)
                }
                Text(
                    text = stringResource(R.string.profiles_add_bean),
                    style = MaterialTheme.typography.titleMedium,
                    color = BochoyColors.Ink,
                    modifier = Modifier.align(Alignment.Center),
                )
                Spacer(Modifier.width(64.dp).align(Alignment.CenterEnd))
            }

            Box(modifier = Modifier.fillMaxWidth().weight(1f)) {
                if (availableBeans.isEmpty()) {
                    PrototypeEmptyState(
                        icon = Icons.Outlined.CheckCircle,
                        title = stringResource(R.string.profiles_all_linked_title),
                        description = stringResource(R.string.profiles_all_linked),
                        modifier = Modifier.align(Alignment.Center),
                    )
                } else {
                    LazyColumn(modifier = Modifier.fillMaxSize()) {
                        items(availableBeans, key = { it.id }) { bean ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { onSelect(bean) }
                                    .padding(horizontal = 20.dp, vertical = 14.dp)
                                    .heightIn(min = 60.dp)
                                    .testTag("profiles.beanPicker.${bean.id}"),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(13.dp),
                            ) {
                                Icon(Icons.Outlined.Eco, contentDescription = null, tint = BochoyColors.AccentDark)
                                Column(
                                    modifier = Modifier.weight(1f),
                                    verticalArrangement = Arrangement.spacedBy(4.dp),
                                ) {
                                    Text(bean.name, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                                    Text(
                                        text = bean.roaster.ifEmpty { stringResource(R.string.beans_no_roaster) },
                                        fontSize = 13.sp,
                                        color = BochoyColors.Muted,
                                    )
                                }
                                Icon(Icons.Outlined.Add, contentDescription = null, tint = BochoyColors.AccentDark)
                            }
                            HorizontalDivider(color = BochoyColors.Line, thickness = 1.dp)
                        }
                    }
                }
            }
        }
    }
}
