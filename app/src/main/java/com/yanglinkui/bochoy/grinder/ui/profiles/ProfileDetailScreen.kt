package com.yanglinkui.bochoy.grinder.ui.profiles

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material.icons.outlined.KeyboardArrowDown
import androidx.compose.material.icons.outlined.Wifi
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.yanglinkui.bochoy.grinder.R
import com.yanglinkui.bochoy.grinder.data.LibraryRepository
import com.yanglinkui.bochoy.grinder.domain.Bean
import com.yanglinkui.bochoy.grinder.domain.Drink
import com.yanglinkui.bochoy.grinder.domain.GrindProfile
import com.yanglinkui.bochoy.grinder.domain.GrindStep
import com.yanglinkui.bochoy.grinder.domain.GrindStepPlan
import com.yanglinkui.bochoy.grinder.domain.Grinder
import com.yanglinkui.bochoy.grinder.ui.components.PrimaryButton
import com.yanglinkui.bochoy.grinder.ui.components.PrototypeTopBar
import com.yanglinkui.bochoy.grinder.ui.theme.BochoyColors
import java.util.UUID
import kotlinx.coroutines.launch

/** Compose-observable adapter around the pure [ProfileEditorController]. */
@Stable
class ObservableProfileEditor private constructor(
    private val controller: ProfileEditorController,
) {
    constructor(profile: GrindProfile) : this(ProfileEditorController(profile))

    val profileId: UUID get() = controller.profileId

    var savedPlan by mutableStateOf(controller.savedStepPlan)
        private set
    var editingPlan by mutableStateOf(controller.editingStepPlan)
        private set
    var savedGrinderId by mutableStateOf(controller.savedGrinderId)
        private set
    var editingGrinderId by mutableStateOf(controller.editingGrinderId)
        private set

    val isDirty: Boolean get() = controller.isDirty
    val canAppendStep: Boolean get() = controller.canAppendStep

    fun updateStep(index: Int, step: GrindStep) {
        controller.updateStep(index, step)
        editingPlan = controller.editingStepPlan
    }

    fun appendStep() {
        controller.appendStep()
        editingPlan = controller.editingStepPlan
    }

    fun removeStep(index: Int) {
        controller.removeStep(index)
        editingPlan = controller.editingStepPlan
    }

    fun captureForSend(): GrindStepPlan = controller.captureForSend()

    fun updateGrinder(grinderId: UUID?) {
        controller.updateGrinder(grinderId)
        editingGrinderId = controller.editingGrinderId
    }

    fun commitSave(): GrindStepPlan {
        val plan = controller.commitSave()
        savedPlan = plan
        editingPlan = plan
        savedGrinderId = controller.savedGrinderId
        editingGrinderId = controller.editingGrinderId
        return plan
    }

    fun syncFromProfile(profile: GrindProfile) {
        controller.syncFromProfile(profile)
        savedPlan = controller.savedStepPlan
        editingPlan = controller.editingStepPlan
        savedGrinderId = controller.savedGrinderId
        editingGrinderId = controller.editingGrinderId
    }

    companion object {
        /** Rebuilds an editor from a saved snapshot, preserving an unsaved [editingPlan]. */
        fun restored(
            profileId: UUID,
            savedPlan: GrindStepPlan,
            editingPlan: GrindStepPlan,
            savedGrinderId: UUID? = null,
            editingGrinderId: UUID? = savedGrinderId,
        ): ObservableProfileEditor {
            val controller = ProfileEditorController(
                GrindProfile(
                    id = profileId,
                    name = "draft",
                    grinderId = savedGrinderId,
                    steps = savedPlan.steps,
                ),
            )
            controller.editState.editingStepPlan = editingPlan
            controller.editState.editingGrinderId = editingGrinderId
            return ObservableProfileEditor(controller)
        }
    }
}

private val ObservableProfileEditorSaver = androidx.compose.runtime.saveable.listSaver<ObservableProfileEditor, String>(
    save = { editor ->
        listOf(
            editor.profileId.toString(),
            encodeGrindStepPlan(editor.savedPlan),
            encodeGrindStepPlan(editor.editingPlan),
            editor.savedGrinderId?.toString().orEmpty(),
            editor.editingGrinderId?.toString().orEmpty(),
        )
    },
    restore = { saved ->
        val profileId = saved.getOrNull(0)?.let { raw ->
            runCatching { java.util.UUID.fromString(raw) }.getOrNull()
        }
        val savedPlan = saved.getOrNull(1)?.let(::decodeGrindStepPlan)
        val editingPlan = saved.getOrNull(2)?.let(::decodeGrindStepPlan)
        val savedGrinderId = saved.getOrNull(3)?.takeIf { it.isNotEmpty() }?.let { raw ->
            runCatching { UUID.fromString(raw) }.getOrNull()
        }
        val editingGrinderId = if (saved.size > 4) {
            saved[4].takeIf { it.isNotEmpty() }?.let { raw ->
                runCatching { UUID.fromString(raw) }.getOrNull()
            }
        } else {
            savedGrinderId
        }
        if (profileId != null && savedPlan != null && editingPlan != null) {
            ObservableProfileEditor.restored(
                profileId = profileId,
                savedPlan = savedPlan,
                editingPlan = editingPlan,
                savedGrinderId = savedGrinderId,
                editingGrinderId = editingGrinderId,
            )
        } else {
            null
        }
    },
)

/**
 * Profile parameter screen (`ConfigParamsView` parity).
 * - Ordinary entry (`allowsStepStructureEditing = false`): header Save + Send of the current
 *   unsaved draft (`stepsToPush`), with no structural add/remove controls.
 * - Structural entry (`allowsStepStructureEditing = true`): step add/remove and bottom Save only;
 *   no header Save and no Send button.
 */
@Composable
fun ProfileDetailScreen(
    profile: GrindProfile,
    drink: Drink,
    allBeans: List<Bean>,
    grinders: List<Grinder> = emptyList(),
    repository: LibraryRepository,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    allowsStepStructureEditing: Boolean = false,
    onShowRecords: (() -> Unit)? = null,
    session: ProfileSessionUiState = ProfileSessionUiState.Disconnected,
    canPrepare: Boolean = profile.grinderId != null,
    sessionCallbacks: ProfileSessionCallbacks = ProfileSessionCallbacks(),
    onToast: (String) -> Unit = {},
    onError: (String) -> Unit = {},
    onReadyExit: () -> Unit = onBack,
) {
    val scope = rememberCoroutineScope()
    val editor = rememberSaveable(profile.id, saver = ObservableProfileEditorSaver) {
        ObservableProfileEditor(profile)
    }
    var showBeanLinks by rememberSaveable(profile.id) { mutableStateOf(false) }
    var showReady by rememberSaveable(profile.id) { mutableStateOf(false) }
    var isSaving by remember(profile.id) { mutableStateOf(false) }
    val savedToast = stringResource(R.string.toast_saved)

    LaunchedEffect(profile) {
        editor.syncFromProfile(profile)
    }

    LaunchedEffect(session.phase, session.multiStepRun?.hasStarted, session.isPreparationActive) {
        val started = session.multiStepRun?.hasStarted == true
        when (session.phase) {
            ReadyPhase.Syncing,
            ReadyPhase.AwaitingSync,
            ReadyPhase.Sending,
            ReadyPhase.ReadyToStart,
            ReadyPhase.Starting,
            ReadyPhase.Failure,
            -> showReady = !started
            ReadyPhase.Grinding,
            ReadyPhase.CompletedWithoutRecord,
            ReadyPhase.Idle,
            -> if (session.multiStepRun?.awaitingContinuation != true) {
                showReady = false
            }
        }
    }

    fun requestCloseReady() {
        when (session.backAction) {
            ReadyBackAction.CancelPreparation -> {
                sessionCallbacks.onCancelPreparation()
                showReady = false
                onReadyExit()
            }
            ReadyBackAction.Hidden, ReadyBackAction.AbandonRemaining -> Unit
        }
    }

    fun performSave() {
        if (isSaving || session.isSending) return
        isSaving = true
        val plan = editor.commitSave()
        scope.launch {
            try {
                repository.saveProfile(
                    id = profile.id,
                    stepPlan = plan,
                    grinderId = editor.savedGrinderId,
                    updateGrinderAssociation = true,
                )
                isSaving = false
                onToast(savedToast)
            } catch (e: Exception) {
                isSaving = false
                onError(e.message.orEmpty())
            }
        }
    }

    val recordsTrailing: (@Composable () -> Unit)? = onShowRecords?.let { action ->
        {
            Box(
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .width(56.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .clickable(onClick = action)
                    .testTag("profile.recordsAction"),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = stringResource(R.string.tab_records),
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = BochoyColors.Accent,
                )
            }
        }
    }

    Surface(
        modifier = modifier.fillMaxSize().testTag("screen.profileDetail"),
        color = BochoyColors.Background,
        contentColor = BochoyColors.Ink,
    ) {
        Column(modifier = Modifier.fillMaxSize().imePadding()) {
            PrototypeTopBar(
                title = profile.name,
                onBack = onBack,
                backContentDescription = stringResource(R.string.action_back),
                modifier = Modifier.padding(horizontal = 22.dp),
                trailing = recordsTrailing,
            )

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 22.dp)
                    .padding(bottom = 30.dp),
                verticalArrangement = Arrangement.spacedBy(18.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Text(
                        text = stringResource(R.string.params_title),
                        fontSize = 28.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = (-0.6).sp,
                    )
                    if (!allowsStepStructureEditing) {
                        IconButton(
                            onClick = { performSave() },
                            enabled = !session.isSending && !isSaving,
                            modifier = Modifier
                                .size(48.dp)
                                .testTag("parameter.save.header"),
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Check,
                                contentDescription = stringResource(R.string.action_save),
                                tint = BochoyColors.Accent,
                                modifier = Modifier.size(22.dp),
                            )
                        }
                    }
                }
                Text(
                    text = stringResource(R.string.params_hint),
                    fontSize = 12.sp,
                    color = BochoyColors.Muted,
                )

                editor.editingPlan.steps.forEachIndexed { index, step ->
                    GrindStepFields(
                        step = step,
                        index = index,
                        totalCount = editor.editingPlan.steps.size,
                        enabled = !session.isSending && !isSaving,
                        onStepChange = { updated -> editor.updateStep(index, updated) },
                        onDelete = if (allowsStepStructureEditing) {
                            { editor.removeStep(index) }
                        } else null,
                        modifier = if (index > 0) Modifier.padding(top = 4.dp) else Modifier,
                    )
                }

                if (allowsStepStructureEditing) {
                    val canAddStep = editor.canAppendStep && !session.isSending && !isSaving
                    val addStepColor = if (canAddStep) BochoyColors.AccentDark else BochoyColors.Muted
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(13.dp))
                            .background(BochoyColors.Surface)
                            .border(1.dp, BochoyColors.Line, RoundedCornerShape(13.dp))
                            .clickable(enabled = canAddStep) {
                                editor.appendStep()
                            }
                            .padding(vertical = 14.dp)
                            .testTag("parameter.step.add"),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(Icons.Outlined.Add, contentDescription = null, tint = addStepColor)
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = stringResource(R.string.params_add_step),
                            fontSize = 15.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = addStepColor,
                        )
                    }
                }

                if (allowsStepStructureEditing) {
                    ProfileGrinderPicker(
                        grinders = grinders.sortedBy { it.createdAt },
                        selectedId = editor.editingGrinderId,
                        enabled = !session.isSending && !isSaving,
                        onSelect = editor::updateGrinder,
                    )
                }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 54.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .clickable { showBeanLinks = true }
                        .testTag("profile.linkedBeans"),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            text = stringResource(R.string.profiles_linked_beans),
                            fontSize = 15.sp,
                            fontWeight = FontWeight.SemiBold,
                        )
                        Text(
                            text = stringResource(R.string.profiles_linked_count, profile.beanIds.size),
                            fontSize = 12.sp,
                            color = BochoyColors.Muted,
                        )
                    }
                    Spacer(Modifier.weight(1f))
                    Icon(
                        imageVector = Icons.Outlined.ChevronRight,
                        contentDescription = null,
                        tint = BochoyColors.Muted,
                    )
                }

                if (allowsStepStructureEditing) {
                    Box {
                        PrimaryButton(
                            text = stringResource(R.string.action_save),
                            onClick = { performSave() },
                            enabled = !session.isSending && !isSaving,
                            modifier = Modifier.testTag("parameter.save"),
                        )
                        if (isSaving) {
                            CircularProgressIndicator(
                                color = BochoyColors.Background,
                                modifier = Modifier.align(Alignment.Center).size(24.dp),
                            )
                        }
                    }
                } else {
                    Column(
                        modifier = Modifier.padding(top = 4.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Box {
                            PrimaryButton(
                                text = stringResource(if (session.isSending) R.string.params_sending else R.string.action_send),
                                onClick = {
                                    if (canPrepare) {
                                        sessionCallbacks.onSelectProfile(profile, drink)
                                        sessionCallbacks.onPrepare(editor.captureForSend())
                                        showReady = true
                                    }
                                },
                                enabled = canPrepare && !session.isSending,
                                modifier = Modifier.testTag("parameter.send"),
                            )
                            if (session.isSending) {
                                CircularProgressIndicator(
                                    color = BochoyColors.Background,
                                    modifier = Modifier.align(Alignment.Center).size(24.dp),
                                )
                            }
                        }
                        Text(
                            text = stringResource(
                                if (canPrepare) R.string.params_send_notice
                                else R.string.params_grinder_required
                            ),
                            fontSize = 12.sp,
                            color = BochoyColors.Muted,
                        )
                    }
                }
            }
        }
    }

    // Mirrors iOS `readyNavigation`: only present once preparation has actually begun and no
    // grinding run has started; never trap the user in an Idle dialog with a hidden Back action.
    val isReadyPresented = showReady &&
        (session.pushedParameters != null || session.isPreparationActive) &&
        session.multiStepRun?.hasStarted != true &&
        (session.phase != ReadyPhase.Idle || session.multiStepRun?.awaitingContinuation == true) &&
        session.phase != ReadyPhase.Grinding &&
        session.phase != ReadyPhase.CompletedWithoutRecord

    if (isReadyPresented) {
        BackHandler {
            if (session.backAction != ReadyBackAction.Hidden) requestCloseReady()
        }
        androidx.compose.ui.window.Dialog(
            onDismissRequest = { requestCloseReady() },
            properties = androidx.compose.ui.window.DialogProperties(
                usePlatformDefaultWidth = false,
                dismissOnBackPress = true,
                dismissOnClickOutside = false,
            ),
        ) {
            ReadyScreen(
                session = session,
                drinkName = drink.name,
                onCancel = if (session.backAction == ReadyBackAction.Hidden) null else {
                    { requestCloseReady() }
                },
                onStart = { sessionCallbacks.onStart() },
                onRetryPreparation = { sessionCallbacks.onRetryPreparation() },
                onRecheckParameters = { sessionCallbacks.onRecheckParameters() },
                onAbandonRemaining = {
                    sessionCallbacks.onAbandonRemaining()
                    showReady = false
                },
                onAcknowledgeStartError = { sessionCallbacks.onAcknowledgeStartError() },
                onCompletedWithoutRecord = {
                    sessionCallbacks.onCompletedWithoutRecord()
                    showReady = false
                    onReadyExit()
                },
                initialBackAction = session.backAction,
            )
        }
    }

    if (showBeanLinks) {
        androidx.compose.ui.window.Dialog(
            onDismissRequest = { showBeanLinks = false },
            properties = androidx.compose.ui.window.DialogProperties(
                usePlatformDefaultWidth = false,
                dismissOnBackPress = true,
                dismissOnClickOutside = false,
            ),
        ) {
            BackHandler { showBeanLinks = false }
            ProfileBeanLinksScreen(
                profile = profile,
                allBeans = allBeans,
                repository = repository,
                onBack = { showBeanLinks = false },
            )
        }
    }
}

@Composable
private fun ProfileGrinderPicker(
    grinders: List<Grinder>,
    selectedId: UUID?,
    enabled: Boolean,
    onSelect: (UUID?) -> Unit,
) {
    var expanded by remember { mutableStateOf(false) }
    val unassigned = stringResource(R.string.params_grinder_unassigned)
    val selectedName = grinders.firstOrNull { it.id == selectedId }?.name ?: unassigned
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(13.dp))
            .background(BochoyColors.Surface)
            .border(1.dp, BochoyColors.Line, RoundedCornerShape(13.dp))
            .padding(16.dp)
            .testTag("parameter.grinder.card"),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            text = stringResource(R.string.params_grinder_label),
            fontSize = 14.sp,
            fontWeight = FontWeight.SemiBold,
        )
        Box(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 44.dp)
                    .clickable(enabled = enabled) { expanded = true }
                    .testTag("parameter.grinder.picker"),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = selectedName,
                    fontSize = 16.sp,
                    color = if (enabled) BochoyColors.Ink else BochoyColors.Muted,
                    modifier = Modifier.weight(1f),
                )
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
                DropdownMenuItem(
                    text = { Text(unassigned, color = BochoyColors.Ink) },
                    leadingIcon = {
                        if (selectedId == null) {
                            Icon(Icons.Outlined.Check, contentDescription = null, tint = BochoyColors.Accent)
                        }
                    },
                    onClick = {
                        expanded = false
                        onSelect(null)
                    },
                    modifier = Modifier.testTag("parameter.grinder.option.unassigned"),
                )
                grinders.forEach { grinder ->
                    DropdownMenuItem(
                        text = { Text(grinder.name, color = BochoyColors.Ink) },
                        leadingIcon = {
                            if (selectedId == grinder.id) {
                                Icon(
                                    Icons.Outlined.Check,
                                    contentDescription = null,
                                    tint = BochoyColors.Accent,
                                )
                            }
                        },
                        onClick = {
                            expanded = false
                            onSelect(grinder.id)
                        },
                        modifier = Modifier.testTag("parameter.grinder.option.${grinder.id}"),
                    )
                }
            }
        }
    }
}
