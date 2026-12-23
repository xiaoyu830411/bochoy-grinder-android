package com.yanglinkui.bochoy.grinder.ui.drinks

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Coffee
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.invisibleToUser
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.yanglinkui.bochoy.grinder.R
import com.yanglinkui.bochoy.grinder.data.LibraryRepository
import com.yanglinkui.bochoy.grinder.data.photo.PhotoStore
import com.yanglinkui.bochoy.grinder.domain.Bean
import com.yanglinkui.bochoy.grinder.domain.Drink
import com.yanglinkui.bochoy.grinder.domain.DrinkIcon
import com.yanglinkui.bochoy.grinder.domain.DrinkRules
import com.yanglinkui.bochoy.grinder.domain.GrindProfile
import com.yanglinkui.bochoy.grinder.domain.drinkFallbackIcon
import com.yanglinkui.bochoy.grinder.ui.components.BrandHeader
import com.yanglinkui.bochoy.grinder.ui.components.PrototypeConfirmationSheet
import com.yanglinkui.bochoy.grinder.ui.components.PrototypeEmptyState
import com.yanglinkui.bochoy.grinder.ui.components.PrototypeTopBar
import com.yanglinkui.bochoy.grinder.ui.components.ToastView
import com.yanglinkui.bochoy.grinder.ui.profiles.GrindProfileCard
import com.yanglinkui.bochoy.grinder.ui.profiles.NewProfileWizardScreen
import com.yanglinkui.bochoy.grinder.ui.profiles.ProfileDetailScreen
import com.yanglinkui.bochoy.grinder.ui.profiles.ProfileListAddAction
import com.yanglinkui.bochoy.grinder.ui.profiles.ProfileSessionCallbacks
import com.yanglinkui.bochoy.grinder.ui.profiles.ProfileSessionUiState
import com.yanglinkui.bochoy.grinder.ui.profiles.profileBeanNames
import com.yanglinkui.bochoy.grinder.ui.theme.BochoyColors
import java.util.UUID
import kotlin.math.roundToInt
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

sealed interface DrinksRoute {
    data object Home : DrinksRoute
    data object NewDrink : DrinksRoute
    data class EditDrink(val drinkId: UUID) : DrinksRoute
    data class DrinkDetail(val drinkId: UUID) : DrinksRoute
    data class NewProfile(val drinkId: UUID) : DrinksRoute
    data class ProfileDetail(
        val drinkId: UUID,
        val profileId: UUID,
        val allowsStepStructureEditing: Boolean,
    ) : DrinksRoute
}

internal fun encodeDrinksRoute(route: DrinksRoute): String = when (route) {
    DrinksRoute.Home -> "home"
    DrinksRoute.NewDrink -> "new_drink"
    is DrinksRoute.EditDrink -> "edit_drink|${route.drinkId}"
    is DrinksRoute.DrinkDetail -> "drink_detail|${route.drinkId}"
    is DrinksRoute.NewProfile -> "new_profile|${route.drinkId}"
    is DrinksRoute.ProfileDetail -> "profile_detail|${route.drinkId}|${route.profileId}|${route.allowsStepStructureEditing}"
}

internal fun decodeDrinksRoute(encoded: String): DrinksRoute? {
    val parts = encoded.split("|")
    fun uuid(index: Int): UUID? = parts.getOrNull(index)?.let { runCatching { UUID.fromString(it) }.getOrNull() }
    return when (parts.firstOrNull()) {
        "home" -> DrinksRoute.Home
        "new_drink" -> DrinksRoute.NewDrink
        "edit_drink" -> uuid(1)?.let { DrinksRoute.EditDrink(it) }
        "drink_detail" -> uuid(1)?.let { DrinksRoute.DrinkDetail(it) }
        "new_profile" -> uuid(1)?.let { DrinksRoute.NewProfile(it) }
        "profile_detail" -> {
            val drinkId = uuid(1)
            val profileId = uuid(2)
            val structural = parts.getOrNull(3)?.toBooleanStrictOrNull()
            if (drinkId != null && profileId != null && structural != null) {
                DrinksRoute.ProfileDetail(drinkId, profileId, structural)
            } else null
        }
        else -> null
    }
}

internal val DrinksRouteStackSaver = androidx.compose.runtime.saveable.Saver<
    androidx.compose.runtime.MutableState<List<DrinksRoute>>,
    Any,
>(
    save = { state -> state.value.map(::encodeDrinksRoute) },
    restore = { saved ->
        val raw = saved as? List<*> ?: return@Saver null
        val decoded = raw.filterIsInstance<String>().mapNotNull(::decodeDrinksRoute)
        mutableStateOf(
            when {
                decoded.isEmpty() -> listOf(DrinksRoute.Home)
                decoded.first() != DrinksRoute.Home -> listOf(DrinksRoute.Home) + decoded
                else -> decoded
            },
        )
    },
)

/**
 * Top-level Drinks tab matching frozen iOS `DrinksView`:
 * brand + home heading, 12 bundled/fallback/custom icons, profile counts, swipe edit/delete,
 * direct long-press drag reorder (committed once on drop), accessible move up/down, delete cascade,
 * drink add/edit, dynamic new-profile wizard, and profile parameter / Ready navigation.
 */
@Composable
fun DrinksTab(
    repository: LibraryRepository,
    modifier: Modifier = Modifier,
    isConnected: Boolean = false,
    connectionStatus: String? = null,
    session: ProfileSessionUiState = ProfileSessionUiState.Disconnected,
    canPrepareProfile: (GrindProfile) -> Boolean = { it.grinderId != null },
    sessionCallbacks: ProfileSessionCallbacks = ProfileSessionCallbacks(),
    photoStore: PhotoStore? = null,
    customImageModel: ((String) -> Any?)? = null,
    onShowRecords: () -> Unit = {},
    onDrinkDeleted: () -> Unit = {},
    onProfileDeleted: () -> Unit = {},
    initialDrinkId: UUID? = null,
    /**
     * Mirrors iOS `PrototypeBottomNavVisibilityKey`: emits `true` when `route != DrinksRoute.Home`
     * (detail/edit/wizard routes, where the bottom nav is hidden) and `false` at `DrinksRoute.Home`
     * (where the bottom nav is visible).
     */
    onBottomNavVisibilityChange: (Boolean) -> Unit = {},
) {
    val drinks by repository.drinks.collectAsStateWithLifecycle(initialValue = emptyList())
    val profiles by repository.profiles.collectAsStateWithLifecycle(initialValue = emptyList())
    val beans by repository.beans.collectAsStateWithLifecycle(initialValue = emptyList())
    val grinders by repository.grinders.collectAsStateWithLifecycle(initialValue = emptyList())

    var stack by androidx.compose.runtime.saveable.rememberSaveable(saver = DrinksRouteStackSaver) {
        mutableStateOf(
            listOf<DrinksRoute>(
                if (initialDrinkId != null) DrinksRoute.DrinkDetail(initialDrinkId) else DrinksRoute.Home,
            ),
        )
    }
    val route = stack.last()
    fun push(next: DrinksRoute) { stack = stack + next }
    fun pop() { if (stack.size > 1) stack = stack.dropLast(1) }

    LaunchedEffect(initialDrinkId) {
        if (initialDrinkId != null && stack.lastOrNull() != DrinksRoute.DrinkDetail(initialDrinkId)) {
            stack = stack + DrinksRoute.DrinkDetail(initialDrinkId)
        }
    }

    val currentOnBottomNavVisibilityChange by rememberUpdatedState(onBottomNavVisibilityChange)
    val hidesBottomNav = route != DrinksRoute.Home
    LaunchedEffect(hidesBottomNav) {
        currentOnBottomNavVisibilityChange(hidesBottomNav)
    }

    var deletingDrink by remember { mutableStateOf<Drink?>(null) }
    var deletingProfile by remember { mutableStateOf<GrindProfile?>(null) }
    var openRowId by remember { mutableStateOf<UUID?>(null) }
    var toastText by remember { mutableStateOf<String?>(null) }

    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    val reorderState = remember { DrinkListReorderState(rowHeight = with(density) { 86.dp.toPx() }) }
    var reorderRevision by remember { mutableIntStateOf(0) }
    val visibleDrinks = remember(reorderRevision, drinks) { reorderState.sorted(drinks) }
    val persistedIds = drinks.map { it.id }

    LaunchedEffect(toastText) {
        if (toastText != null) {
            delay(2200L)
            toastText = null
        }
    }

    BackHandler(enabled = stack.size > 1) { pop() }

    val savedToast = stringResource(R.string.toast_saved)
    val drinkSavedToast = stringResource(R.string.toast_drink_saved)
    val drinkUpdatedToast = stringResource(R.string.toast_drink_updated)
    val drinkDuplicateToast = stringResource(R.string.drinks_name_exists)
    val drinkDeletedToast = stringResource(R.string.toast_drink_deleted)

    Box(modifier = modifier.fillMaxSize().background(BochoyColors.Background)) {
        when (val current = route) {
            DrinksRoute.Home -> DrinksHomeScreen(
                drinks = visibleDrinks,
                persistedIds = persistedIds,
                profiles = profiles,
                openRowId = openRowId,
                reorderState = reorderState,
                reorderRevision = reorderRevision,
                connectionStatus = connectionStatus ?: stringResource(
                    if (isConnected) R.string.brand_connected else R.string.brand_disconnected,
                ),
                isConnected = isConnected,
                customImageModel = customImageModel,
                photoStore = photoStore,
                onAdd = { openRowId = null; push(DrinksRoute.NewDrink) },
                onOpen = { drink ->
                    openRowId = null
                    push(DrinksRoute.DrinkDetail(drink.id))
                },
                onOpenActions = { openRowId = it },
                onCloseActions = { if (openRowId == it) openRowId = null },
                onEdit = { drink -> openRowId = null; push(DrinksRoute.EditDrink(drink.id)) },
                onDelete = { drink -> openRowId = null; deletingDrink = drink },
                onDragStart = { drink ->
                    openRowId = null
                    if (reorderState.beginDrag(drink.id, persistedIds)) {
                        reorderRevision++
                    }
                },
                onDrag = { translationY ->
                    reorderState.updateDrag(translationY)
                    reorderRevision++
                },
                onDragEnd = {
                    val finalIds = reorderState.endDrag()
                    reorderRevision++
                    if (finalIds.isNotEmpty() && finalIds != persistedIds) {
                        scope.launch { repository.applyDrinkOrder(finalIds) }
                    }
                },
                onDragCancel = {
                    reorderState.cancelDrag()
                    reorderRevision++
                },
                onMove = { drink, delta ->
                    val next = DrinkListReorderState.movedIds(persistedIds, drink.id, delta)
                    if (next != persistedIds) {
                        scope.launch { repository.applyDrinkOrder(next) }
                    }
                },
            )

            DrinksRoute.NewDrink -> DrinkEditScreen(
                drink = null,
                existingDrinks = drinks,
                onBack = { pop() },
                onSaved = { saved ->
                    stack = listOf(DrinksRoute.Home, DrinksRoute.DrinkDetail(saved.id))
                    toastText = drinkSavedToast
                },
                onSave = { name, iconDraft -> repository.addDrink(name, iconDraft) },
                photoStore = photoStore,
                customImageModel = customImageModel,
                onDuplicate = { toastText = drinkDuplicateToast },
                onError = { if (it.isNotBlank()) toastText = it },
            )

            is DrinksRoute.EditDrink -> {
                val drink = drinks.firstOrNull { it.id == current.drinkId }
                if (drink != null) {
                    DrinkEditScreen(
                        drink = drink,
                        existingDrinks = drinks,
                        onBack = { pop() },
                        onSaved = { saved ->
                            stack = listOf(DrinksRoute.Home, DrinksRoute.DrinkDetail(saved.id))
                            toastText = drinkUpdatedToast
                        },
                        onSave = { name, iconDraft -> repository.updateDrink(drink.id, name, iconDraft) },
                        photoStore = photoStore,
                        customImageModel = customImageModel,
                        onDuplicate = { toastText = drinkDuplicateToast },
                        onError = { if (it.isNotBlank()) toastText = it },
                    )
                }
            }

            is DrinksRoute.DrinkDetail -> {
                val drink = drinks.firstOrNull { it.id == current.drinkId }
                if (drink != null) {
                    DrinkDetailScreen(
                        drink = drink,
                        profiles = profiles.filter { it.drinkId == drink.id },
                        beans = beans,
                        customImageModel = customImageModel,
                        customImageModelResolver = { path -> resolveDrinkCustomModel(path, photoStore, customImageModel) },
                        onBack = { pop() },
                        onShowRecords = onShowRecords,
                        onNewProfile = { push(DrinksRoute.NewProfile(drink.id)) },
                        onOpenProfile = { profile, structural ->
                            sessionCallbacks.onSelectProfile(profile, drink)
                            push(DrinksRoute.ProfileDetail(drink.id, profile.id, structural))
                        },
                        onDeleteProfile = { deletingProfile = it },
                    )
                }
            }

            is DrinksRoute.NewProfile -> {
                val drink = drinks.firstOrNull { it.id == current.drinkId }
                if (drink != null) {
                    NewProfileWizardScreen(
                        drink = drink,
                        beans = beans,
                        grinders = grinders,
                        onBack = { pop() },
                        onSaved = {
                            pop()
                            toastText = savedToast
                        },
                        onSave = { draft, drinkId -> repository.addProfile(draft, drinkId) },
                        onError = { if (it.isNotBlank()) toastText = it },
                    )
                }
            }

            is DrinksRoute.ProfileDetail -> {
                val drink = drinks.firstOrNull { it.id == current.drinkId }
                val profile = profiles.firstOrNull { it.id == current.profileId }
                if (drink != null && profile != null) {
                    ProfileDetailScreen(
                        profile = profile,
                        drink = drink,
                        allBeans = beans,
                        grinders = grinders,
                        repository = repository,
                        allowsStepStructureEditing = current.allowsStepStructureEditing,
                        onBack = { pop() },
                        onShowRecords = onShowRecords,
                        onReadyExit = { pop() },
                        session = session,
                        canPrepare = canPrepareProfile(profile),
                        sessionCallbacks = sessionCallbacks,
                        onToast = { toastText = it },
                        onError = { if (it.isNotBlank()) toastText = it },
                    )
                }
            }
        }

        AnimatedVisibility(
            visible = toastText != null,
            enter = fadeIn() + slideInVertically { it / 2 },
            exit = fadeOut() + slideOutVertically { it / 2 },
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(horizontal = 24.dp, vertical = 28.dp),
        ) {
            ToastView(text = toastText.orEmpty(), modifier = Modifier.testTag("drinks.toast"))
        }
    }

    deletingDrink?.let { drink ->
        val count = profiles.count { it.drinkId == drink.id }
        PrototypeConfirmationSheet(
            title = stringResource(R.string.drinks_delete_title),
            message = stringResource(R.string.drinks_delete_message, count),
            confirmText = if (count > 0) {
                stringResource(R.string.drinks_delete_confirm, count)
            } else {
                stringResource(R.string.drinks_delete_confirm_zero)
            },
            cancelText = stringResource(R.string.action_cancel),
            onConfirm = {
                scope.launch {
                    repository.deleteDrink(drink.id)
                    onDrinkDeleted()
                    if (stack.lastOrNull() is DrinksRoute.DrinkDetail || stack.lastOrNull() is DrinksRoute.EditDrink) {
                        stack = listOf(DrinksRoute.Home)
                    }
                    toastText = drinkDeletedToast
                }
                deletingDrink = null
            },
            onDismiss = { deletingDrink = null },
        )
    }

    deletingProfile?.let { profile ->
        PrototypeConfirmationSheet(
            title = stringResource(R.string.profiles_delete_title),
            message = stringResource(R.string.profiles_delete_message),
            confirmText = stringResource(R.string.action_delete),
            cancelText = stringResource(R.string.action_cancel),
            onConfirm = {
                scope.launch {
                    repository.deleteProfile(profile.id)
                    onProfileDeleted()
                    if (stack.lastOrNull() is DrinksRoute.ProfileDetail) pop()
                }
                deletingProfile = null
            },
            onDismiss = { deletingProfile = null },
        )
    }
}

@Composable
private fun DrinksHomeScreen(
    drinks: List<Drink>,
    persistedIds: List<UUID>,
    profiles: List<GrindProfile>,
    openRowId: UUID?,
    reorderState: DrinkListReorderState,
    reorderRevision: Int,
    connectionStatus: String,
    isConnected: Boolean,
    photoStore: PhotoStore?,
    customImageModel: ((String) -> Any?)?,
    onAdd: () -> Unit,
    onOpen: (Drink) -> Unit,
    onOpenActions: (UUID) -> Unit,
    onCloseActions: (UUID) -> Unit,
    onEdit: (Drink) -> Unit,
    onDelete: (Drink) -> Unit,
    onDragStart: (Drink) -> Unit,
    onDrag: (Float) -> Unit,
    onDragEnd: () -> Unit,
    onDragCancel: () -> Unit,
    onMove: (Drink, Int) -> Unit,
) {
    Surface(
        modifier = Modifier.fillMaxSize().testTag("screen.drinks"),
        color = BochoyColors.Background,
        contentColor = BochoyColors.Ink,
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            BrandHeader(
                brand = stringResource(R.string.app_brand),
                status = connectionStatus,
                connected = isConnected,
                modifier = Modifier.padding(horizontal = 22.dp),
            )

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 22.dp)
                    .padding(top = 36.dp, bottom = 28.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(R.string.home_heading),
                        fontSize = 34.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = (-1.36).sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Spacer(Modifier.height(9.dp))
                    Text(
                        text = stringResource(R.string.home_hint),
                        fontSize = 14.sp,
                        color = BochoyColors.Muted,
                    )
                }
                IconButton(
                    onClick = onAdd,
                    modifier = Modifier.size(52.dp).testTag("drinks.add"),
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Add,
                        contentDescription = stringResource(R.string.drinks_new),
                        tint = BochoyColors.Accent,
                        modifier = Modifier.size(30.dp),
                    )
                }
            }

            LazyColumn(
                modifier = Modifier.fillMaxWidth().weight(1f),
                contentPadding = PaddingValues(horizontal = 22.dp, vertical = 0.dp),
            ) {
                item(key = "top-divider") {
                    HorizontalDivider(color = BochoyColors.Line, thickness = 1.dp)
                }
                itemsIndexed(drinks, key = { _, drink -> drink.id }) { index, drink ->
                    val customPath = (drink.icon as? DrinkIcon.Custom)?.path
                    DrinkRow(
                        drink = drink,
                        profileCount = profiles.count { it.drinkId == drink.id },
                        index = index,
                        isOpen = openRowId == drink.id,
                        isReordering = reorderState.isReordering,
                        isDragging = reorderState.draggingId == drink.id,
                        canMoveUp = persistedIds.indexOf(drink.id) > 0,
                        canMoveDown = persistedIds.indexOf(drink.id) in 0 until persistedIds.lastIndex,
                        customImageModel = resolveDrinkCustomModel(customPath, photoStore, customImageModel),
                        hasReordered = { reorderState.orderedIds != persistedIds },
                        onOpen = { onOpen(drink) },
                        onOpenActions = { onOpenActions(drink.id) },
                        onCloseActions = { onCloseActions(drink.id) },
                        onEdit = { onEdit(drink) },
                        onDelete = { onDelete(drink) },
                        onDragStart = { onDragStart(drink) },
                        onDrag = { onDrag(it) },
                        onDragEnd = onDragEnd,
                        onDragCancel = onDragCancel,
                        onMove = { delta -> onMove(drink, delta) },
                    )
                }
                if (drinks.isEmpty()) {
                    item(key = "empty") {
                        Text(
                            text = stringResource(R.string.drinks_empty),
                            fontSize = 13.sp,
                            color = BochoyColors.Muted,
                            textAlign = TextAlign.Center,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 20.dp, vertical = 12.dp),
                        )
                    }
                }
            }
        }
    }
}

/** Drink detail (`DrinkDetailView` parity): header, swipeable profile cards, and new-profile entry. */
@Composable
fun DrinkDetailScreen(
    drink: Drink,
    profiles: List<GrindProfile>,
    beans: List<Bean>,
    onBack: () -> Unit,
    onNewProfile: () -> Unit,
    onOpenProfile: (profile: GrindProfile, allowsStepStructureEditing: Boolean) -> Unit,
    onDeleteProfile: (GrindProfile) -> Unit,
    modifier: Modifier = Modifier,
    onShowRecords: (() -> Unit)? = null,
    customImageModel: Any? = null,
    customImageModelResolver: ((String) -> Any?)? = null,
) {
    Surface(
        modifier = modifier.fillMaxSize().testTag("screen.drinkDetail"),
        color = BochoyColors.Background,
        contentColor = BochoyColors.Ink,
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            PrototypeTopBar(
                title = drink.name,
                onBack = onBack,
                backContentDescription = stringResource(R.string.action_back),
                modifier = Modifier.padding(horizontal = 22.dp),
                trailing = onShowRecords?.let { action ->
                    {
                        Box(
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .width(56.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .clickable(onClick = action),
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
                },
            )

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 22.dp)
                    .padding(top = 12.dp, bottom = 20.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                DrinkIconView(
                    icon = drink.icon,
                    fallback = drinkFallbackIcon(drink.name, 0),
                    size = 68.dp,
                    cornerRadius = 17.dp,
                    customImageModel = customImageModel
                        ?: (drink.icon as? DrinkIcon.Custom)?.path?.let { customImageModelResolver?.invoke(it) },
                    contentDescription = drink.name,
                )
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = stringResource(R.string.profiles_heading),
                        fontSize = 29.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = (-0.6).sp,
                    )
                    Text(
                        text = stringResource(R.string.profiles_subtitle),
                        fontSize = 12.sp,
                        color = BochoyColors.Muted,
                    )
                }
            }

            Box(modifier = Modifier.fillMaxSize()) {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(horizontal = 22.dp, vertical = 6.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    itemsIndexed(profiles, key = { _, profile -> profile.id }) { _, profile ->
                        val names = profileBeanNames(profile.beanIds, beans)
                        val subtitle = if (names.isEmpty()) {
                            stringResource(R.string.profiles_unlinked)
                        } else {
                            names.joinToString("、")
                        }
                        DrinkProfileRow(
                            profile = profile,
                            subtitle = subtitle,
                            onOpen = { onOpenProfile(profile, false) },
                            onEditStructure = { onOpenProfile(profile, true) },
                            onDelete = { onDeleteProfile(profile) },
                        )
                    }
                    item(key = "new-profile") {
                        ProfileListAddAction(
                            text = stringResource(R.string.profiles_new_long),
                            onClick = onNewProfile,
                            modifier = Modifier.testTag("profiles.new"),
                        )
                    }
                }

                if (profiles.isEmpty()) {
                    PrototypeEmptyState(
                        icon = Icons.Outlined.Coffee,
                        title = stringResource(R.string.profiles_empty_title),
                        description = stringResource(R.string.profiles_empty),
                        modifier = Modifier.align(Alignment.Center),
                    )
                }
            }
        }
    }
}

@Composable
private fun DrinkProfileRow(
    profile: GrindProfile,
    subtitle: String,
    onOpen: () -> Unit,
    onEditStructure: () -> Unit,
    onDelete: () -> Unit,
) {
    val editLabel = stringResource(R.string.action_edit)
    val deleteLabel = stringResource(R.string.action_delete)
    val density = LocalDensity.current
    val actionWidthPx = with(density) { 152.dp.toPx() }
    val settleThresholdPx = with(density) { 56.dp.toPx() }

    val interaction = remember(profile.id, actionWidthPx, settleThresholdPx) {
        DrinkRowInteractionState(actionWidth = actionWidthPx, settleThreshold = settleThresholdPx)
    }
    var isOpen by remember(profile.id) { mutableStateOf(false) }
    var revealedPx by remember(profile.id, actionWidthPx) { mutableFloatStateOf(0f) }

    val currentOnOpen by rememberUpdatedState(onOpen)
    val currentOnEdit by rememberUpdatedState(onEditStructure)
    val currentOnDelete by rememberUpdatedState(onDelete)

    LaunchedEffect(isOpen) {
        if (interaction.mode == DrinkRowGestureMode.Idle) {
            revealedPx = if (isOpen) actionWidthPx else 0f
        }
    }

    val animatedReveal by animateFloatAsState(
        targetValue = revealedPx,
        animationSpec = if (interaction.mode == DrinkRowGestureMode.Swiping) {
            snap()
        } else {
            tween(durationMillis = 200, easing = FastOutSlowInEasing)
        },
        label = "profileRowReveal",
    )

    fun closeActions() {
        revealedPx = 0f
        isOpen = false
    }

    fun handleTap() {
        if (isOpen) closeActions() else currentOnOpen()
    }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clipToBounds()
            .semantics {
                role = Role.Button
                onClick {
                    handleTap()
                    true
                }
                customActions = listOf(
                    CustomAccessibilityAction(editLabel) { closeActions(); currentOnEdit(); true },
                    CustomAccessibilityAction(deleteLabel) { closeActions(); currentOnDelete(); true },
                )
            }
            .testTag("profile.row.${profile.id}"),
    ) {
        Row(
            modifier = Modifier
                .align(Alignment.CenterEnd)
                .width(152.dp)
                .fillMaxHeight()
                .padding(start = 8.dp)
                .semantics {
                    if (!isOpen && interaction.mode != DrinkRowGestureMode.Swiping) {
                        invisibleToUser()
                    }
                },
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .size(width = 68.dp, height = 64.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(BochoyColors.BlueSoft)
                    .clickable {
                        closeActions()
                        currentOnEdit()
                    }
                    .testTag("profile.action.edit.${profile.id}"),
                contentAlignment = Alignment.Center,
            ) {
                Text(editLabel, color = BochoyColors.AccentDark, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
            }
            Box(
                modifier = Modifier
                    .size(width = 68.dp, height = 64.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(BochoyColors.Danger)
                    .clickable {
                        closeActions()
                        currentOnDelete()
                    }
                    .testTag("profile.action.delete.${profile.id}"),
                contentAlignment = Alignment.Center,
            ) {
                Text(deleteLabel, color = BochoyColors.Ink, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
            }
        }

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .offset { IntOffset(-animatedReveal.roundToInt(), 0) }
                .background(BochoyColors.Background)
                .pointerInput(profile.id, actionWidthPx, settleThresholdPx) {
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        val downX = down.position.x
                        val downY = down.position.y
                        interaction.begin(isOpen)
                        revealedPx = interaction.revealedWidth

                        var width = 0f
                        var height = 0f
                        while (true) {
                            val event = awaitPointerEvent(PointerEventPass.Main)
                            val change = event.changes.firstOrNull { it.id == down.id } ?: break
                            width = change.position.x - downX
                            height = change.position.y - downY
                            interaction.update(width, height)
                            revealedPx = interaction.revealedWidth
                            if (interaction.mode == DrinkRowGestureMode.Swiping && change.positionChanged()) {
                                change.consume()
                            }
                            if (!change.pressed) break
                        }
                        when (val release = interaction.end(width, height)) {
                            DrinkRowRelease.Tap -> handleTap()
                            is DrinkRowRelease.SetActionsOpen -> {
                                revealedPx = if (release.open) actionWidthPx else 0f
                                isOpen = release.open
                            }
                            else -> Unit
                        }
                    }
                }
                .testTag("profile.card.${profile.id}"),
        ) {
            GrindProfileCard(
                title = profile.name,
                subtitle = subtitle,
                profile = profile,
            )
        }
    }
}
