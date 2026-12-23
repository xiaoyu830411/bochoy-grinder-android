package com.yanglinkui.bochoy.grinder.ui.beans

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Cancel
import androidx.compose.material.icons.outlined.Eco
import androidx.compose.material.icons.outlined.KeyboardArrowDown
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.yanglinkui.bochoy.grinder.R
import com.yanglinkui.bochoy.grinder.data.LibraryRepository
import com.yanglinkui.bochoy.grinder.data.photo.PhotoStore
import com.yanglinkui.bochoy.grinder.domain.Bean
import com.yanglinkui.bochoy.grinder.domain.BeanMasonryLayout
import com.yanglinkui.bochoy.grinder.domain.BeanRatingState
import com.yanglinkui.bochoy.grinder.domain.GrindProfile
import com.yanglinkui.bochoy.grinder.ui.components.BrandHeader
import com.yanglinkui.bochoy.grinder.ui.components.LargeTitle
import com.yanglinkui.bochoy.grinder.ui.components.PrototypeConfirmationSheet
import com.yanglinkui.bochoy.grinder.ui.components.PrototypeEmptyState
import com.yanglinkui.bochoy.grinder.ui.components.ToastView
import com.yanglinkui.bochoy.grinder.ui.theme.BochoyColors
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Top-level Beans tab.
 *
 * Owns its internal list → bean detail → bean rating navigation and all modal sheets/dialogs.
 * No BLE or motor operations are performed here.
 *
 * @param repository Single write/query facade for beans, profiles, and drinks.
 * @param photoStore Optional shared photo store used to render saved bean photos. Pass the same
 *   [PhotoStore] instance supplied to [LibraryRepository].
 * @param isConnected Whether a grinder is currently connected (drives [BrandHeader] status text).
 * @param onOpenProfile Invoked when the user taps a linked grind profile in bean detail.
 * @param onShowToast Optional root toast callback; when `null`, an internal [ToastView] is shown.
 * @param onBottomNavVisibilityChange Emits `true` while bean detail or rating is open (matching iOS,
 *   where bottom navigation is hidden on pushed detail/rating screens), and `false` on the list.
 */
@Composable
fun BeansTab(
    repository: LibraryRepository,
    modifier: Modifier = Modifier,
    photoStore: PhotoStore? = null,
    isConnected: Boolean = false,
    onOpenProfile: ((GrindProfile) -> Unit)? = null,
    onShowToast: ((String) -> Unit)? = null,
    onBottomNavVisibilityChange: (Boolean) -> Unit = {},
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val haptics = LocalHapticFeedback.current

    var searchQuery by rememberSaveable { mutableStateOf("") }
    var showSearch by rememberSaveable { mutableStateOf(false) }
    var openedBeanId by rememberSaveable { mutableStateOf<String?>(null) }
    var ratingBeanId by rememberSaveable { mutableStateOf<String?>(null) }
    var managingBeanId by rememberSaveable { mutableStateOf<String?>(null) }
    var showAddSheet by rememberSaveable { mutableStateOf(false) }
    var editingBeanId by rememberSaveable { mutableStateOf<String?>(null) }
    var deletingBeanId by rememberSaveable { mutableStateOf<String?>(null) }
    var internalToast by remember { mutableStateOf<String?>(null) }

    val allBeans by repository.beans.collectAsStateWithLifecycle(initialValue = emptyList())
    val searchedBeans by produceState<List<Bean>>(initialValue = emptyList(), repository, searchQuery) {
        repository.searchBeans(searchQuery).collect { value = it }
    }
    val profiles by repository.profiles.collectAsStateWithLifecycle(initialValue = emptyList())
    val drinks by repository.drinks.collectAsStateWithLifecycle(initialValue = emptyList())

    val profileCounts = remember(profiles) {
        profiles.flatMap { it.beanIds.distinct() }.groupingBy { it }.eachCount()
    }
    val cardItems = remember(searchedBeans, profileCounts) {
        searchedBeans.mapIndexed { index, bean ->
            BeanCardItem(
                bean = bean,
                index = index,
                profileCount = profileCounts[bean.id] ?: 0,
                photoAspectRatio = BeanMasonryLayout.photoAspectRatio(index).toFloat(),
                bagLabel = beanBagLabel(bean.name),
            )
        }
    }

    val openedBean = remember(allBeans, openedBeanId) {
        openedBeanId?.let { id -> allBeans.firstOrNull { it.id.toString() == id } }
    }
    val ratingBean = remember(allBeans, ratingBeanId) {
        ratingBeanId?.let { id -> allBeans.firstOrNull { it.id.toString() == id } }
    }
    val editingBean = remember(allBeans, editingBeanId) {
        editingBeanId?.let { id -> allBeans.firstOrNull { it.id.toString() == id } }
    }
    val deletingBean = remember(allBeans, deletingBeanId) {
        deletingBeanId?.let { id -> allBeans.firstOrNull { it.id.toString() == id } }
    }

    // If the currently opened bean is deleted elsewhere, return to the list.
    LaunchedEffect(openedBeanId, allBeans) {
        if (openedBeanId != null && openedBean == null) {
            openedBeanId = null
            ratingBeanId = null
        }
    }

    val currentOnBottomNavVisibilityChange by rememberUpdatedState(onBottomNavVisibilityChange)
    LaunchedEffect(openedBeanId) {
        currentOnBottomNavVisibilityChange(openedBeanId != null)
    }

    fun notifyToast(message: String) {
        val callback = onShowToast
        if (callback != null) {
            callback(message)
        } else {
            internalToast = message
        }
    }

    LaunchedEffect(internalToast) {
        if (internalToast != null) {
            delay(2500)
            internalToast = null
        }
    }

    fun toggleFinished(bean: Bean) {
        scope.launch {
            val updated = repository.toggleFinished(bean.id)
            notifyToast(
                context.getString(
                    if (updated.isFinished) R.string.toast_bean_finished else R.string.toast_bean_reactivated,
                ),
            )
            managingBeanId = null
        }
    }

    fun handleManageAction(bean: Bean, action: BeanCardAction) {
        when (action) {
            BeanCardAction.Edit -> {
                managingBeanId = null
                editingBeanId = bean.id.toString()
            }
            BeanCardAction.ToggleFinished -> toggleFinished(bean)
            BeanCardAction.ToggleFavorite -> {
                scope.launch { repository.toggleFavorite(bean.id) }
            }
            BeanCardAction.Delete -> {
                managingBeanId = null
                deletingBeanId = bean.id.toString()
            }
        }
    }

    val inDetailOrRating = openedBeanId != null
    BackHandler(enabled = inDetailOrRating) {
        if (ratingBeanId != null) {
            ratingBeanId = null
        } else {
            openedBeanId = null
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(BochoyColors.Background)
            .testTag("screen.beans"),
    ) {
        when {
            ratingBean != null -> {
                BeanRatingScreen(
                    bean = ratingBean,
                    onBack = { ratingBeanId = null },
                    onSave = { state: BeanRatingState ->
                        scope.launch {
                            repository.rateBean(ratingBean.id, state)
                            ratingBeanId = null
                        }
                    },
                )
            }
            openedBean != null -> {
                BeanDetailScreen(
                    bean = openedBean,
                    profiles = profiles,
                    drinks = drinks,
                    photoStore = photoStore,
                    onBack = { openedBeanId = null },
                    onRate = { ratingBeanId = openedBean.id.toString() },
                    onManageAction = { action -> handleManageAction(openedBean, action) },
                    onOpenProfile = onOpenProfile,
                    onLinkProfile = { profile ->
                        scope.launch { repository.linkBean(profile.id, openedBean.id) }
                    },
                    onUnlinkProfile = { profile ->
                        scope.launch { repository.unlinkBean(profile.id, openedBean.id) }
                    },
                )
            }
            else -> {
                BeansListContent(
                    isConnected = isConnected,
                    showSearch = showSearch,
                    onShowSearchChange = { showSearch = it },
                    query = searchQuery,
                    onQueryChange = { searchQuery = it },
                    items = cardItems,
                    photoStore = photoStore,
                    managingBeanId = managingBeanId,
                    onManagingBeanIdChange = { managingBeanId = it },
                    onAddClick = { showAddSheet = true },
                    onOpenBean = { bean -> openedBeanId = bean.id.toString() },
                    onManageAction = { bean, action -> handleManageAction(bean, action) },
                )
            }
        }

        internalToast?.let { message ->
            ToastView(
                text = message,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 24.dp),
            )
        }
    }

    if (showAddSheet) {
        BeanFormSheet(
            photoStore = photoStore,
            onDismiss = { showAddSheet = false },
            onSave = { draft ->
                scope.launch {
                    runCatching {
                        repository.addBean(
                            name = draft.trimmedName,
                            roaster = draft.trimmedRoaster,
                            color = draft.color,
                            photoBytes = draft.photoBytes,
                        )
                    }.onSuccess {
                        showAddSheet = false
                        notifyToast(context.getString(R.string.toast_bean_saved))
                    }
                }
            },
        )
    }

    editingBean?.let { bean ->
        BeanEditSheet(
            bean = bean,
            photoStore = photoStore,
            onDismiss = { editingBeanId = null },
            onSave = { draft ->
                scope.launch {
                    runCatching {
                        repository.updateBean(
                            id = bean.id,
                            name = draft.trimmedName,
                            roaster = draft.trimmedRoaster,
                            isFinished = draft.isFinished,
                        )
                        when {
                            draft.photoBytes != null -> repository.updateBeanPhoto(bean.id, draft.photoBytes)
                            draft.clearExistingPhoto && bean.photoPath != null ->
                                repository.clearBeanPhoto(bean.id)
                        }
                    }.onSuccess {
                        editingBeanId = null
                        notifyToast(context.getString(R.string.toast_saved))
                    }
                }
            },
        )
    }

    deletingBean?.let { bean ->
        PrototypeConfirmationSheet(
            title = stringResource(R.string.beans_delete_title),
            message = stringResource(R.string.beans_delete_message),
            confirmText = stringResource(R.string.action_delete),
            cancelText = stringResource(R.string.action_cancel),
            onConfirm = {
                deletingBeanId = null
                scope.launch {
                    repository.deleteBean(bean.id)
                    if (openedBeanId == bean.id.toString()) {
                        ratingBeanId = null
                        openedBeanId = null
                    }
                }
            },
            onDismiss = { deletingBeanId = null },
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun BeansListContent(
    isConnected: Boolean,
    showSearch: Boolean,
    onShowSearchChange: (Boolean) -> Unit,
    query: String,
    onQueryChange: (String) -> Unit,
    items: List<BeanCardItem>,
    photoStore: PhotoStore?,
    managingBeanId: String?,
    onManagingBeanIdChange: (String?) -> Unit,
    onAddClick: () -> Unit,
    onOpenBean: (Bean) -> Unit,
    onManageAction: (Bean, BeanCardAction) -> Unit,
) {
    val haptics = LocalHapticFeedback.current
    val searchFocusRequester = remember { FocusRequester() }

    LaunchedEffect(showSearch) {
        if (showSearch) {
            searchFocusRequester.requestFocus()
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .pointerInput(managingBeanId) {
                if (managingBeanId != null) {
                    detectTapGestures { onManagingBeanIdChange(null) }
                }
            },
    ) {
        BrandHeader(
            brand = stringResource(R.string.app_brand),
            status = stringResource(
                if (isConnected) R.string.brand_connected else R.string.brand_disconnected,
            ),
            connected = isConnected,
            modifier = Modifier.padding(horizontal = 22.dp),
        )
        LargeTitle(
            title = stringResource(R.string.beans_heading),
            subtitle = stringResource(R.string.beans_hint),
            modifier = Modifier.padding(horizontal = 22.dp),
            trailing = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(
                        onClick = { onShowSearchChange(!showSearch) },
                        modifier = Modifier.testTag("beans.search.toggle"),
                    ) {
                        Icon(
                            Icons.Outlined.Search,
                            contentDescription = stringResource(R.string.beans_search_placeholder),
                            tint = BochoyColors.Accent,
                            modifier = Modifier.size(26.dp),
                        )
                    }
                    IconButton(
                        onClick = onAddClick,
                        modifier = Modifier.size(52.dp).testTag("beans.add"),
                    ) {
                        Icon(
                            Icons.Outlined.Add,
                            contentDescription = stringResource(R.string.beans_new),
                            tint = BochoyColors.Accent,
                            modifier = Modifier.size(30.dp),
                        )
                    }
                }
            },
        )

        PullToRefreshBox(
            isRefreshing = false,
            onRefresh = { onShowSearchChange(true) },
            modifier = Modifier.fillMaxSize(),
            indicator = {},
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 22.dp),
            ) {
                AnimatedVisibility(visible = showSearch) {
                    BeanSearchBar(
                        query = query,
                        onQueryChange = onQueryChange,
                        onClose = {
                            onShowSearchChange(false)
                            onQueryChange("")
                        },
                        focusRequester = searchFocusRequester,
                        modifier = Modifier.padding(bottom = 14.dp),
                    )
                }

                if (items.isEmpty()) {
                    PrototypeEmptyState(
                        icon = Icons.Outlined.Eco,
                        title = stringResource(
                            if (query.isEmpty()) R.string.beans_empty_title else R.string.beans_no_results_title,
                        ),
                        description = stringResource(
                            if (query.isEmpty()) R.string.beans_empty else R.string.beans_no_results,
                        ),
                        modifier = Modifier.padding(top = 50.dp),
                    )
                } else {
                    val columns = BeanMasonryLayout.columnIndices(items.size)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.Top,
                    ) {
                        columns.forEach { columnIndices ->
                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                columnIndices.forEach { index ->
                                    val item = items[index]
                                    Box(modifier = Modifier.fillMaxWidth()) {
                                        BeanBagCard(
                                            item = item,
                                            photoStore = photoStore,
                                            onClick = {
                                                if (managingBeanId == null) {
                                                    onOpenBean(item.bean)
                                                } else {
                                                    onManagingBeanIdChange(null)
                                                }
                                            },
                                            onLongPress = {
                                                haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                                onManagingBeanIdChange(item.id.toString())
                                            },
                                            onManageAction = { action ->
                                                onManageAction(item.bean, action)
                                            },
                                        )
                                        if (managingBeanId == item.id.toString()) {
                                            BeanCardActionsOverlay(
                                                bean = item.bean,
                                                onEdit = {
                                                    onManagingBeanIdChange(null)
                                                    onManageAction(item.bean, BeanCardAction.Edit)
                                                },
                                                onToggleFinished = {
                                                    onManageAction(item.bean, BeanCardAction.ToggleFinished)
                                                },
                                                onToggleFavorite = {
                                                    onManageAction(item.bean, BeanCardAction.ToggleFavorite)
                                                },
                                                onDelete = {
                                                    onManagingBeanIdChange(null)
                                                    onManageAction(item.bean, BeanCardAction.Delete)
                                                },
                                                onCancel = { onManagingBeanIdChange(null) },
                                                modifier = Modifier.matchParentSize(),
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
                Spacer(Modifier.height(24.dp))
            }
        }
    }
}

@Composable
private fun BeanSearchBar(
    query: String,
    onQueryChange: (String) -> Unit,
    onClose: () -> Unit,
    focusRequester: FocusRequester,
    modifier: Modifier = Modifier,
) {
    val focusManager = LocalFocusManager.current
    Surface(
        modifier = modifier.fillMaxWidth().testTag("beans.search.bar"),
        color = BochoyColors.Surface,
        shape = RoundedCornerShape(13.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 13.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(9.dp),
        ) {
            Icon(
                Icons.Outlined.Search,
                contentDescription = null,
                tint = BochoyColors.Muted,
                modifier = Modifier.size(20.dp),
            )
            val placeholder = stringResource(R.string.beans_search_placeholder)
            BasicTextField(
                value = query,
                onValueChange = onQueryChange,
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = 40.dp)
                    .focusRequester(focusRequester)
                    .semantics { contentDescription = placeholder }
                    .testTag("beans.search.input"),
                singleLine = true,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { focusManager.clearFocus() }),
                textStyle = TextStyle(
                    color = BochoyColors.Ink,
                    fontSize = 15.sp,
                ),
                cursorBrush = SolidColor(BochoyColors.Accent),
                decorationBox = { innerTextField ->
                    Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.CenterStart) {
                        if (query.isEmpty()) {
                            Text(
                                text = placeholder,
                                style = MaterialTheme.typography.bodyMedium.copy(fontSize = 15.sp),
                                color = BochoyColors.Muted,
                            )
                        }
                        innerTextField()
                    }
                },
            )
            if (query.isNotEmpty()) {
                IconButton(
                    onClick = { onQueryChange("") },
                    modifier = Modifier.size(36.dp).testTag("beans.search.clear"),
                ) {
                    Icon(
                        Icons.Outlined.Cancel,
                        contentDescription = stringResource(R.string.action_delete),
                        tint = BochoyColors.Muted,
                        modifier = Modifier.size(20.dp),
                    )
                }
            }
            IconButton(
                onClick = onClose,
                modifier = Modifier.size(36.dp).testTag("beans.search.close"),
            ) {
                Icon(
                    Icons.Outlined.KeyboardArrowDown,
                    contentDescription = stringResource(R.string.beans_search_close),
                    tint = BochoyColors.Muted,
                )
            }
        }
    }
}
