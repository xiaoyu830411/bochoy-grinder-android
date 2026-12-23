package com.yanglinkui.bochoy.grinder.ui.profiles

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.Eco
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.yanglinkui.bochoy.grinder.R
import com.yanglinkui.bochoy.grinder.domain.Bean
import com.yanglinkui.bochoy.grinder.domain.Drink
import com.yanglinkui.bochoy.grinder.domain.GrindProfile
import com.yanglinkui.bochoy.grinder.domain.GrindStepPlan
import com.yanglinkui.bochoy.grinder.domain.Grinder
import com.yanglinkui.bochoy.grinder.domain.NewProfileDraft
import com.yanglinkui.bochoy.grinder.domain.NewProfileFlowState
import com.yanglinkui.bochoy.grinder.ui.components.PrimaryButton
import com.yanglinkui.bochoy.grinder.ui.components.PrototypeTextField
import com.yanglinkui.bochoy.grinder.ui.components.PrototypeTopBar
import com.yanglinkui.bochoy.grinder.ui.components.SoftBadge
import com.yanglinkui.bochoy.grinder.ui.theme.BochoyColors
import java.util.UUID
import kotlinx.coroutines.launch

/** Compose-observable wrapper around [NewProfileFlowState] so wizard mutations recompose immediately. */
@Stable
class NewProfileWizardUiState private constructor(
    initialStepIndex: Int,
    beans: List<Bean>,
    grinders: List<Grinder>,
) {
    constructor(beans: List<Bean>, grinders: List<Grinder>) : this(0, beans, grinders)

    private val flow = NewProfileFlowState(beans = beans, grinders = grinders)
    private var catalogBeans by mutableStateOf(beans)

    var name by mutableStateOf(flow.name)
    var selectedBeanIds by mutableStateOf(flow.selectedBeanIds)
        private set
    var selectedGrinderId by mutableStateOf(flow.selectedGrinderId)
        private set
    var showsFinishedBeans by mutableStateOf(flow.showsFinishedBeans)
    var stepPlan by mutableStateOf(flow.stepPlan)
    var stepIndex by mutableIntStateOf(initialStepIndex.coerceAtLeast(0))
        private set

    val steps: List<NewProfileFlowState.Step>
        get() = buildList {
            add(NewProfileFlowState.Step.Name)
            if (catalogBeans.isNotEmpty()) add(NewProfileFlowState.Step.Beans)
            add(NewProfileFlowState.Step.Parameters)
        }
    val currentStep: NewProfileFlowState.Step get() = steps[stepIndex.coerceIn(0, steps.lastIndex)]

    val canAdvance: Boolean
        get() = when (currentStep) {
            NewProfileFlowState.Step.Name -> name.trim().isNotEmpty()
            NewProfileFlowState.Step.Beans, NewProfileFlowState.Step.Parameters -> true
        }

    val availableBeans: List<Bean>
        get() = catalogBeans.filter { bean ->
            showsFinishedBeans || !bean.isFinished || bean.id in selectedBeanIds
        }

    val draft: NewProfileDraft
        get() = NewProfileDraft(
            name = name.trim(),
            beanIds = com.yanglinkui.bochoy.grinder.domain.BeanLinks.dedupe(selectedBeanIds),
            grinderId = selectedGrinderId,
            stepPlan = stepPlan.normalizedDoses(),
        )

    /** Bean catalog updates never rewrite the grinder captured when this draft was created. */
    fun syncCatalog(beans: List<Bean>) {
        catalogBeans = beans
    }

    fun toggleBean(bean: Bean) {
        selectedBeanIds = if (bean.id in selectedBeanIds) {
            selectedBeanIds.filterNot { it == bean.id }
        } else {
            selectedBeanIds + bean.id
        }
    }

    fun updateStep(index: Int, step: com.yanglinkui.bochoy.grinder.domain.GrindStep) {
        stepPlan = stepPlan.updateStep(index, step)
    }

    fun appendStep() {
        stepPlan = stepPlan.appendStep()
    }

    fun removeStep(index: Int) {
        stepPlan = stepPlan.removeStep(index)
    }

    fun advance() {
        if (canAdvance) stepIndex = (stepIndex + 1).coerceAtMost(steps.lastIndex)
    }

    fun goBack() {
        stepIndex = (stepIndex - 1).coerceAtLeast(0)
    }

    companion object {
        fun restored(
            name: String,
            beanIds: List<UUID>,
            grinderId: UUID?,
            showsFinishedBeans: Boolean,
            stepPlan: GrindStepPlan,
            stepIndex: Int,
        ): NewProfileWizardUiState = NewProfileWizardUiState(
            initialStepIndex = stepIndex,
            beans = emptyList(),
            grinders = emptyList(),
        ).apply {
            this.name = name
            this.selectedBeanIds = beanIds
            this.selectedGrinderId = grinderId
            this.showsFinishedBeans = showsFinishedBeans
            this.stepPlan = stepPlan
        }
    }
}

private val NewProfileWizardSaver = androidx.compose.runtime.saveable.listSaver<NewProfileWizardUiState, String>(
    save = { wizard ->
        listOf(
            wizard.name,
            wizard.selectedBeanIds.joinToString(","),
            wizard.selectedGrinderId?.toString().orEmpty(),
            wizard.showsFinishedBeans.toString(),
            wizard.stepIndex.toString(),
            encodeGrindStepPlan(wizard.stepPlan),
        )
    },
    restore = { saved ->
        val plan = saved.getOrNull(5)?.let(::decodeGrindStepPlan) ?: return@listSaver null
        NewProfileWizardUiState.restored(
            name = saved.getOrNull(0).orEmpty(),
            beanIds = saved.getOrNull(1).orEmpty().split(",").mapNotNull { raw ->
                raw.takeIf { it.isNotBlank() }?.let { runCatching { UUID.fromString(it) }.getOrNull() }
            },
            grinderId = saved.getOrNull(2)?.takeIf { it.isNotBlank() }?.let {
                runCatching { UUID.fromString(it) }.getOrNull()
            },
            showsFinishedBeans = saved.getOrNull(3)?.toBooleanStrictOrNull() ?: false,
            stepPlan = plan,
            stepIndex = saved.getOrNull(4)?.toIntOrNull() ?: 0,
        )
    },
)

/**
 * New profile wizard: Name -> Beans (when any) -> Parameters (1..5 steps).
 * The default grinder is captured at creation and is not an editable wizard step.
 * Nothing is persisted until the final explicit Save.
 */
@Composable
fun NewProfileWizardScreen(
    drink: Drink,
    beans: List<Bean>,
    grinders: List<Grinder>,
    onBack: () -> Unit,
    onSaved: (GrindProfile) -> Unit,
    onSave: suspend (draft: NewProfileDraft, drinkId: UUID) -> GrindProfile,
    modifier: Modifier = Modifier,
    onError: (String) -> Unit = {},
) {
    val scope = rememberCoroutineScope()
    val wizard = androidx.compose.runtime.saveable.rememberSaveable(drink.id, saver = NewProfileWizardSaver) {
        NewProfileWizardUiState(beans = beans, grinders = grinders)
    }
    var isSaving by remember { mutableStateOf(false) }
    val nameFocusRequester = remember { FocusRequester() }

    LaunchedEffect(beans) {
        wizard.syncCatalog(beans)
    }

    val currentStep = wizard.currentStep
    BackHandler(enabled = !isSaving) {
        if (currentStep == NewProfileFlowState.Step.Name) onBack() else wizard.goBack()
    }

    LaunchedEffect(currentStep) {
        if (currentStep == NewProfileFlowState.Step.Name) {
            runCatching { nameFocusRequester.requestFocus() }
        }
    }

    Surface(
        modifier = modifier.fillMaxSize().testTag("screen.newProfile"),
        color = BochoyColors.Background,
        contentColor = BochoyColors.Ink,
    ) {
        Column(modifier = Modifier.fillMaxSize().imePadding()) {
            PrototypeTopBar(
                title = stringResource(R.string.profiles_new),
                onBack = {
                    if (currentStep == NewProfileFlowState.Step.Name) onBack() else wizard.goBack()
                },
                backContentDescription = stringResource(R.string.action_back),
                modifier = Modifier.padding(horizontal = 22.dp),
            )

            when (currentStep) {
                NewProfileFlowState.Step.Name -> Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .verticalScroll(rememberScrollState())
                        .padding(22.dp),
                    verticalArrangement = Arrangement.spacedBy(22.dp),
                ) {
                    FlowIntro(
                        title = stringResource(R.string.profiles_name_heading),
                        subtitle = stringResource(R.string.profiles_name_hint),
                    )
                    PrototypeTextField(
                        value = wizard.name,
                        onValueChange = { wizard.name = it },
                        label = stringResource(R.string.profiles_name_placeholder),
                        modifier = Modifier
                            .focusRequester(nameFocusRequester)
                            .testTag("profiles.name.input"),
                    )
                    PrimaryButton(
                        text = stringResource(R.string.action_continue),
                        onClick = { wizard.advance() },
                        enabled = wizard.canAdvance,
                        modifier = Modifier.testTag("profiles.name.continue"),
                    )
                }

                NewProfileFlowState.Step.Beans -> Column(
                    modifier = Modifier.fillMaxSize(),
                ) {
                    Column(modifier = Modifier.padding(horizontal = 22.dp)) {
                        FlowIntro(
                            title = stringResource(R.string.profiles_linked_beans),
                            subtitle = stringResource(R.string.profiles_beans_hint),
                        )
                        Spacer(Modifier.height(18.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = stringResource(R.string.profiles_show_finished),
                                fontSize = 14.sp,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.weight(1f),
                            )
                            Switch(
                                checked = wizard.showsFinishedBeans,
                                onCheckedChange = { wizard.showsFinishedBeans = it },
                                colors = SwitchDefaults.colors(
                                    checkedThumbColor = BochoyColors.Background,
                                    checkedTrackColor = BochoyColors.Accent,
                                    uncheckedThumbColor = BochoyColors.Muted,
                                    uncheckedTrackColor = BochoyColors.SliderTrack,
                                ),
                                modifier = Modifier.testTag("profiles.showFinished"),
                            )
                        }
                    }
                    LazyColumn(
                        modifier = Modifier.fillMaxWidth().weight(1f),
                        contentPadding = PaddingValues(horizontal = 22.dp, vertical = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        items(wizard.availableBeans, key = { it.id }) { bean ->
                            val selected = bean.id in wizard.selectedBeanIds
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(if (selected) BochoyColors.BlueSoft else BochoyColors.Surface)
                                    .border(
                                        width = 1.dp,
                                        color = if (selected) BochoyColors.Accent else BochoyColors.Line,
                                        shape = RoundedCornerShape(14.dp),
                                    )
                                    .clickable { wizard.toggleBean(bean) }
                                    .padding(12.dp)
                                    .testTag("profiles.bean.option.${bean.id}"),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(13.dp),
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(width = 48.dp, height = 58.dp)
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(BochoyColors.BlueSoft),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Icon(Icons.Outlined.Eco, contentDescription = null, tint = BochoyColors.Accent)
                                }
                                Column(
                                    modifier = Modifier.weight(1f),
                                    verticalArrangement = Arrangement.spacedBy(4.dp),
                                ) {
                                    Text(bean.name, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                                    Text(
                                        text = bean.roaster.ifEmpty { stringResource(R.string.beans_no_roaster) },
                                        fontSize = 12.sp,
                                        color = BochoyColors.Muted,
                                    )
                                }
                                if (selected) {
                                    Icon(Icons.Outlined.Check, contentDescription = null, tint = BochoyColors.AccentDark)
                                }
                            }
                        }
                    }
                    Box(modifier = Modifier.padding(horizontal = 22.dp, vertical = 12.dp)) {
                        PrimaryButton(
                            text = buildString {
                                append(stringResource(R.string.action_continue))
                                if (wizard.selectedBeanIds.isNotEmpty()) {
                                    append(" ")
                                    append(stringResource(R.string.profiles_selected_count, wizard.selectedBeanIds.size))
                                }
                            },
                            onClick = { wizard.advance() },
                            modifier = Modifier.testTag("profiles.beans.continue"),
                        )
                    }
                }

                NewProfileFlowState.Step.Parameters -> Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 22.dp)
                        .padding(bottom = 30.dp),
                    verticalArrangement = Arrangement.spacedBy(18.dp),
                ) {
                    Spacer(Modifier.height(4.dp))
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Text(
                            text = wizard.name.trim(),
                            fontSize = 28.sp,
                            fontWeight = FontWeight.Bold,
                        )
                        SoftBadge(text = stringResource(R.string.profiles_badge_new))
                    }
                    Text(
                        text = stringResource(R.string.params_hint),
                        fontSize = 12.sp,
                        color = BochoyColors.Muted,
                    )
                    wizard.stepPlan.steps.forEachIndexed { index, step ->
                        GrindStepFields(
                            step = step,
                            index = index,
                            totalCount = wizard.stepPlan.steps.size,
                            enabled = !isSaving,
                            onStepChange = { updated -> wizard.updateStep(index, updated) },
                            onDelete = if (wizard.stepPlan.steps.size > 1) {
                                { wizard.removeStep(index) }
                            } else null,
                        )
                    }
                    val canAddStep = wizard.stepPlan.canAppendStep && !isSaving
                    val addStepColor = if (canAddStep) BochoyColors.AccentDark else BochoyColors.Muted
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(13.dp))
                            .background(BochoyColors.Surface)
                            .border(1.dp, BochoyColors.Line, RoundedCornerShape(13.dp))
                            .clickable(enabled = canAddStep) {
                                wizard.appendStep()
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
                    Box {
                        PrimaryButton(
                            text = stringResource(R.string.profiles_save),
                            onClick = {
                                if (isSaving) return@PrimaryButton
                                isSaving = true
                                val draft = wizard.draft
                                scope.launch {
                                    try {
                                        val saved = onSave(draft, drink.id)
                                        isSaving = false
                                        onSaved(saved)
                                    } catch (e: Exception) {
                                        isSaving = false
                                        onError(e.message.orEmpty())
                                    }
                                }
                            },
                            enabled = !isSaving,
                            modifier = Modifier.testTag("profiles.save"),
                        )
                        if (isSaving) {
                            CircularProgressIndicator(
                                color = BochoyColors.Background,
                                modifier = Modifier.align(Alignment.Center).size(24.dp),
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun FlowIntro(title: String, subtitle: String) {
    Column(verticalArrangement = Arrangement.spacedBy(9.dp)) {
        Text(
            text = title,
            fontSize = 28.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = (-0.6).sp,
            color = BochoyColors.Ink,
        )
        Text(text = subtitle, fontSize = 13.sp, color = BochoyColors.Muted)
    }
}
