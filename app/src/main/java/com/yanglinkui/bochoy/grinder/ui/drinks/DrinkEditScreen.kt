package com.yanglinkui.bochoy.grinder.ui.drinks

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.yanglinkui.bochoy.grinder.R
import com.yanglinkui.bochoy.grinder.data.photo.PhotoStore
import com.yanglinkui.bochoy.grinder.domain.Drink
import com.yanglinkui.bochoy.grinder.domain.DrinkDefaultImage
import com.yanglinkui.bochoy.grinder.domain.DrinkFormState
import com.yanglinkui.bochoy.grinder.domain.DrinkIconDraft
import com.yanglinkui.bochoy.grinder.domain.DomainError
import com.yanglinkui.bochoy.grinder.domain.DomainValidationException
import com.yanglinkui.bochoy.grinder.domain.DrinkRules
import com.yanglinkui.bochoy.grinder.domain.drinkFallbackIcon
import com.yanglinkui.bochoy.grinder.ui.components.PrimaryButton
import com.yanglinkui.bochoy.grinder.ui.components.PrototypeTextField
import com.yanglinkui.bochoy.grinder.ui.components.PrototypeTopBar
import com.yanglinkui.bochoy.grinder.ui.theme.BochoyColors
import kotlinx.coroutines.launch

fun initialDrinkIconDraft(drink: Drink?): DrinkIconDraft = when {
    drink?.customIconPath != null -> DrinkIconDraft.Custom(drink.customIconPath)
    drink?.bundledIcon != null -> DrinkIconDraft.Bundled(drink.bundledIcon)
    else -> DrinkIconDraft.Automatic
}

internal val DrinkIconDraftSaver = androidx.compose.runtime.saveable.Saver<
    androidx.compose.runtime.MutableState<DrinkIconDraft>,
    Any,
>(
    save = { state ->
        when (val draft = state.value) {
            DrinkIconDraft.Automatic -> listOf("auto")
            is DrinkIconDraft.Bundled -> listOf("bundled", draft.image.rawId)
            is DrinkIconDraft.Custom -> listOf("custom", draft.path)
            is DrinkIconDraft.PendingCustom -> listOf("pending", draft.bytes)
        }
    },
    restore = { saved ->
        val list = saved as? List<*> ?: return@Saver null
        val draft = when (list.firstOrNull()) {
            "auto" -> DrinkIconDraft.Automatic
            "bundled" -> (list.getOrNull(1) as? String)?.let { raw ->
                DrinkDefaultImage.entries.firstOrNull { it.rawId == raw }?.let { DrinkIconDraft.Bundled(it) }
            }
            "custom" -> (list.getOrNull(1) as? String)?.let { DrinkIconDraft.Custom(it) }
            "pending" -> (list.getOrNull(1) as? ByteArray)?.let { DrinkIconDraft.PendingCustom(it) }
            else -> null
        }
        draft?.let { mutableStateOf(it) }
    },
)

fun resolveDrinkCustomModel(
    path: String?,
    photoStore: PhotoStore?,
    customImageModel: ((String) -> Any?)?,
): Any? = when {
    path == null -> null
    customImageModel != null -> customImageModel(path)
    photoStore != null -> photoStore.fileFor(PhotoStore.PhotoKind.Drink, path)
    else -> null
}

/**
 * New/edit drink form: name and icon draft are saved together only on explicit Save.
 * - Automatic bundled icon re-evaluates from the exact alias table as the name changes.
 * - Duplicate names are checked with exact case-sensitive trimmed matching and enforced again
 *   by [com.yanglinkui.bochoy.grinder.data.LibraryRepository].
 */
@Composable
fun DrinkEditScreen(
    drink: Drink?,
    existingDrinks: List<Drink>,
    onBack: () -> Unit,
    onSaved: (Drink) -> Unit,
    onSave: suspend (name: String, iconDraft: DrinkIconDraft) -> Drink,
    modifier: Modifier = Modifier,
    photoStore: PhotoStore? = null,
    customImageModel: ((String) -> Any?)? = null,
    onDuplicate: () -> Unit = {},
    onError: (String) -> Unit = {},
) {
    val scope = rememberCoroutineScope()
    val focusManager = LocalFocusManager.current
    val keyboardController = LocalSoftwareKeyboardController.current
    val focusRequester = remember { FocusRequester() }

    var name by rememberSaveable(drink?.id) { mutableStateOf(drink?.name.orEmpty()) }
    var iconDraft by rememberSaveable(drink?.id, saver = DrinkIconDraftSaver) {
        mutableStateOf(initialDrinkIconDraft(drink))
    }
    var duplicateError by rememberSaveable(drink?.id) { mutableStateOf(false) }
    var isSaving by remember(drink?.id) { mutableStateOf(false) }
    var showIconPicker by remember { mutableStateOf(false) }
    var cropSourceBytes by remember { mutableStateOf<ByteArray?>(null) }

    val form = remember(name, iconDraft, drink?.id) {
        DrinkFormState(drink).apply {
            this.name = name
            this.iconDraft = iconDraft
        }
    }
    val resolvedIcon = form.resolvedIcon()
    val fallback = drinkFallbackIcon(form.trimmedName, 0)
    val customModel = when (val draft = iconDraft) {
        is DrinkIconDraft.Custom -> resolveDrinkCustomModel(draft.path, photoStore, customImageModel)
        else -> resolveDrinkCustomModel(resolvedIcon?.let { (it as? com.yanglinkui.bochoy.grinder.domain.DrinkIcon.Custom)?.path }, photoStore, customImageModel)
    }

    LaunchedEffect(Unit) {
        runCatching { focusRequester.requestFocus() }
    }

    fun performSave() {
        if (!form.canSave || isSaving) return
        if (DrinkRules.isNameTaken(existingDrinks, form.trimmedName, excludingId = drink?.id)) {
            duplicateError = true
            onDuplicate()
            return
        }
        isSaving = true
        focusManager.clearFocus()
        keyboardController?.hide()
        scope.launch {
            try {
                val saved = onSave(form.trimmedName, iconDraft)
                isSaving = false
                onSaved(saved)
            } catch (e: DomainValidationException) {
                isSaving = false
                if (e.error == DomainError.DuplicateDrinkName) {
                    duplicateError = true
                    onDuplicate()
                } else {
                    onError(e.message.orEmpty())
                }
            } catch (e: Exception) {
                isSaving = false
                onError(e.message.orEmpty())
            }
        }
    }

    Surface(
        modifier = modifier.fillMaxSize().testTag("screen.drinkEdit"),
        color = BochoyColors.Background,
        contentColor = BochoyColors.Ink,
    ) {
        Column(modifier = Modifier.fillMaxSize().imePadding()) {
            PrototypeTopBar(
                title = stringResource(if (drink == null) R.string.drinks_new else R.string.drinks_edit),
                onBack = onBack,
                backContentDescription = stringResource(R.string.action_back),
                modifier = Modifier.padding(horizontal = 22.dp),
            )

            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 22.dp)
                    .padding(bottom = 24.dp),
            ) {
                Spacer(Modifier.height(22.dp))
                Text(
                    text = stringResource(if (drink == null) R.string.drinks_name_heading else R.string.drinks_edit_heading),
                    fontSize = 29.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = (-0.87).sp,
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    text = stringResource(R.string.drinks_form_description),
                    fontSize = 14.sp,
                    color = BochoyColors.Muted,
                    lineHeight = 21.sp,
                )
                Spacer(Modifier.height(20.dp))

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(22.dp))
                        .clickable { showIconPicker = true }
                        .padding(vertical = 4.dp)
                        .testTag("drinks.icon.change"),
                    contentAlignment = Alignment.Center,
                ) {
                    DrinkDraftIconView(
                        draft = iconDraft,
                        resolvedIcon = resolvedIcon,
                        fallback = fallback,
                        size = 88.dp,
                        cornerRadius = 22.dp,
                        customImageModel = customModel,
                        contentDescription = stringResource(R.string.drinks_icon_change),
                    )
                }
                Spacer(Modifier.height(20.dp))

                Text(
                    text = stringResource(R.string.drinks_name_label),
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = BochoyColors.Ink,
                )
                Spacer(Modifier.height(7.dp))
                PrototypeTextField(
                    value = name,
                    onValueChange = {
                        name = it
                        duplicateError = false
                    },
                    label = stringResource(R.string.drinks_name_placeholder),
                    modifier = Modifier
                        .focusRequester(focusRequester)
                        .testTag("drinks.name.input"),
                    enabled = !isSaving,
                )
                if (duplicateError) {
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = stringResource(R.string.drinks_name_exists),
                        fontSize = 13.sp,
                        color = BochoyColors.Danger,
                        modifier = Modifier.testTag("drinks.name.duplicate"),
                    )
                }
                Spacer(Modifier.height(24.dp))
                Box {
                    PrimaryButton(
                        text = stringResource(R.string.drinks_save),
                        onClick = { performSave() },
                        enabled = form.canSave && !isSaving,
                        modifier = Modifier.testTag("drinks.save"),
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

    if (showIconPicker) {
        DrinkIconPickerSheet(
            onDismiss = { showIconPicker = false },
            onRestore = { iconDraft = DrinkIconDraft.Automatic },
            onSelect = { image -> iconDraft = DrinkIconDraft.Bundled(image) },
            onCustomImageBytes = { bytes ->
                showIconPicker = false
                cropSourceBytes = bytes
            },
        )
    }

    cropSourceBytes?.let { bytes ->
        DrinkCropScreen(
            sourceBytes = bytes,
            onCancel = { cropSourceBytes = null },
            onConfirm = { cropped ->
                iconDraft = DrinkIconDraft.PendingCustom(cropped)
                cropSourceBytes = null
            },
        )
    }
}
