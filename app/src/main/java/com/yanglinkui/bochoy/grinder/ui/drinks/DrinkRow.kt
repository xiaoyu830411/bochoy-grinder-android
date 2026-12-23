package com.yanglinkui.bochoy.grinder.ui.drinks

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.AwaitPointerEventScope
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerId
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalViewConfiguration
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.yanglinkui.bochoy.grinder.R
import com.yanglinkui.bochoy.grinder.domain.Drink
import com.yanglinkui.bochoy.grinder.domain.drinkFallbackIcon
import com.yanglinkui.bochoy.grinder.ui.theme.BochoyColors
import kotlin.math.roundToInt
import kotlinx.coroutines.withTimeoutOrNull

/** Shared resource IDs keep accessibility actions and their tests in sync across locales. */
object DrinkReorderLabels {
    val MOVE_UP = R.string.drinks_move_up
    val MOVE_DOWN = R.string.drinks_move_down
}

private sealed interface SlopOutcome {
    data class Released(val width: Float, val height: Float) : SlopOutcome
    data class Detected(val width: Float, val height: Float, val pointer: PointerId) : SlopOutcome
    data class TimedOut(val pointer: PointerId, val y: Float) : SlopOutcome
}

/**
 * Single-touch-stream drink row: tap to open, horizontal swipe for Edit/Delete,
 * vertical scroll passthrough, and long-press direct drag reorder with wiggle.
 * TalkBack custom actions and Ctrl+Up/Down provide accessible reorder alternatives.
 */
@Composable
fun DrinkRow(
    drink: Drink,
    profileCount: Int,
    index: Int,
    isOpen: Boolean,
    isReordering: Boolean,
    isDragging: Boolean,
    canMoveUp: Boolean,
    canMoveDown: Boolean,
    onOpen: () -> Unit,
    onOpenActions: () -> Unit,
    onCloseActions: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
    onDragStart: () -> Unit,
    onDrag: (translationY: Float) -> Unit,
    onDragEnd: () -> Unit,
    onDragCancel: () -> Unit,
    onMove: (delta: Int) -> Unit,
    modifier: Modifier = Modifier,
    customImageModel: Any? = null,
    hasReordered: () -> Boolean = { false },
) {
    val density = LocalDensity.current
    val haptics = LocalHapticFeedback.current
    val viewConfiguration = LocalViewConfiguration.current
    val actionWidthPx = with(density) { 144.dp.toPx() }
    val settleThresholdPx = with(density) { 56.dp.toPx() }
    val rowHeightPx = with(density) { 86.dp.toPx() }

    val interaction = remember(drink.id, actionWidthPx, settleThresholdPx) {
        DrinkRowInteractionState(actionWidth = actionWidthPx, settleThreshold = settleThresholdPx)
    }
    var revealedPx by remember(drink.id, actionWidthPx) {
        mutableFloatStateOf(if (isOpen) actionWidthPx else 0f)
    }
    val focusRequester = remember { FocusRequester() }

    val currentOnOpen by rememberUpdatedState(onOpen)
    val currentOnOpenActions by rememberUpdatedState(onOpenActions)
    val currentOnCloseActions by rememberUpdatedState(onCloseActions)
    val currentOnDragStart by rememberUpdatedState(onDragStart)
    val currentOnDrag by rememberUpdatedState(onDrag)
    val currentOnDragEnd by rememberUpdatedState(onDragEnd)
    val currentOnDragCancel by rememberUpdatedState(onDragCancel)
    val currentHasReordered by rememberUpdatedState(hasReordered)
    val currentIsReordering by rememberUpdatedState(isReordering)
    val currentIsOpen by rememberUpdatedState(isOpen)

    LaunchedEffect(isOpen, isDragging) {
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
        label = "drinkRowReveal",
    )

    val wiggleTransition = rememberInfiniteTransition(label = "drinkWiggle")
    val reverse = index % 2 == 1
    val wiggleAngle by wiggleTransition.animateFloat(
        initialValue = if (reverse) 0.35f else -0.35f,
        targetValue = if (reverse) -0.35f else 0.35f,
        animationSpec = infiniteRepeatable(animation = tween(durationMillis = 200)),
        label = "drinkWiggleAngle",
    )
    val activeWiggle = isReordering && !isDragging

    fun handleTap() {
        if (currentIsReordering) return
        if (currentIsOpen) currentOnCloseActions() else currentOnOpen()
    }

    fun applyMovement(movement: DrinkRowMovement) {
        when (movement) {
            is DrinkRowMovement.Drag -> currentOnDrag(movement.translationY)
            DrinkRowMovement.CancelDrag -> currentOnDragCancel()
            DrinkRowMovement.None -> Unit
        }
    }

    fun handleRelease(width: Float, height: Float) {
        when (val release = interaction.end(width, height)) {
            DrinkRowRelease.Tap -> handleTap()
            DrinkRowRelease.CommitDrag -> currentOnDragEnd()
            is DrinkRowRelease.SetActionsOpen -> {
                revealedPx = if (release.open) actionWidthPx else 0f
                if (release.open) currentOnOpenActions() else currentOnCloseActions()
            }
            DrinkRowRelease.None -> Unit
        }
    }

    val editLabel = stringResource(R.string.action_edit)
    val deleteLabel = stringResource(R.string.action_delete)
    val moveUpLabel = stringResource(DrinkReorderLabels.MOVE_UP)
    val moveDownLabel = stringResource(DrinkReorderLabels.MOVE_DOWN)
    val rowDescription = drink.name

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(86.dp)
            .clipToBounds()
            .focusRequester(focusRequester)
            .focusable()
            .onKeyEvent { event ->
                if (event.type != KeyEventType.KeyDown) return@onKeyEvent false
                when (event.key) {
                    Key.Enter, Key.NumPadEnter, Key.Spacebar -> {
                        handleTap()
                        true
                    }
                    Key.DirectionUp -> if (event.isCtrlPressed && canMoveUp) {
                        onMove(-1)
                        true
                    } else false
                    Key.DirectionDown -> if (event.isCtrlPressed && canMoveDown) {
                        onMove(1)
                        true
                    } else false
                    Key.DirectionLeft, Key.Escape -> if (isOpen) {
                        onCloseActions()
                        true
                    } else false
                    else -> false
                }
            }
            .semantics {
                role = Role.Button
                contentDescription = rowDescription
                onClick {
                    handleTap()
                    true
                }
                customActions = buildList {
                    add(CustomAccessibilityAction(editLabel) { onCloseActions(); onEdit(); true })
                    add(CustomAccessibilityAction(deleteLabel) { onCloseActions(); onDelete(); true })
                    if (canMoveUp) {
                        add(CustomAccessibilityAction(moveUpLabel) { onMove(-1); true })
                    }
                    if (canMoveDown) {
                        add(CustomAccessibilityAction(moveDownLabel) { onMove(1); true })
                    }
                }
            }
            .testTag("drink.row.${drink.id}"),
    ) {
        Row(
            modifier = Modifier
                .align(Alignment.CenterEnd)
                .width(144.dp)
                .fillMaxHeight()
                .semantics {
                    if (!isOpen && interaction.mode != DrinkRowGestureMode.Swiping) {
                        invisibleToUser()
                    }
                },
        ) {
            Box(
                modifier = Modifier
                    .width(72.dp)
                    .fillMaxHeight()
                    .background(BochoyColors.BlueSoft)
                    .clickable {
                        onCloseActions()
                        onEdit()
                    }
                    .testTag("drink.action.edit.${drink.id}"),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = editLabel,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = BochoyColors.AccentDark,
                )
            }
            Box(
                modifier = Modifier
                    .width(72.dp)
                    .fillMaxHeight()
                    .background(BochoyColors.Danger)
                    .clickable {
                        onCloseActions()
                        onDelete()
                    }
                    .testTag("drink.action.delete.${drink.id}"),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = deleteLabel,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = BochoyColors.Ink,
                )
            }
        }

        Row(
            modifier = Modifier
                .fillMaxSize()
                .offset { IntOffset(-animatedReveal.roundToInt(), 0) }
                .graphicsLayer {
                    if (activeWiggle) {
                        rotationZ = wiggleAngle
                        translationX = (wiggleAngle / 0.35f) * density.density
                    } else {
                        rotationZ = 0f
                        translationX = 0f
                    }
                }
                .shadow(
                    elevation = if (isDragging) 12.dp else 0.dp,
                    spotColor = BochoyColors.Background,
                )
                .background(if (isDragging) BochoyColors.BlueSoft else BochoyColors.Background)
                .pointerInput(drink.id, rowHeightPx, actionWidthPx, settleThresholdPx) {
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        if (currentIsReordering) return@awaitEachGesture
                        val downX = down.position.x
                        val downY = down.position.y
                        interaction.begin(currentIsOpen)
                        revealedPx = interaction.revealedWidth

                        val timeout = viewConfiguration.longPressTimeoutMillis.coerceAtLeast(480L)
                        val outcome = withTimeoutOrNull(timeout) {
                            awaitSlopOrRelease(
                                pointer = down.id,
                                downX = downX,
                                downY = downY,
                                interaction = interaction,
                                onUpdate = { width, height ->
                                    val movement = interaction.update(width, height, currentHasReordered())
                                    revealedPx = interaction.revealedWidth
                                    applyMovement(movement)
                                },
                            )
                        }

                        when (outcome) {
                            is SlopOutcome.Released -> {
                                handleRelease(outcome.width, outcome.height)
                            }
                            is SlopOutcome.TimedOut -> {
                                if (interaction.longPress()) {
                                    currentOnCloseActions()
                                    revealedPx = 0f
                                    haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                    currentOnDragStart()
                                    val dragResult = trackLongPressDrag(
                                        pointer = outcome.pointer,
                                        downX = downX,
                                        startY = outcome.y,
                                        interaction = interaction,
                                        hasReordered = { currentHasReordered() },
                                        onUpdate = { width, height, movement ->
                                            revealedPx = interaction.revealedWidth
                                            applyMovement(movement)
                                        },
                                    )
                                    if (dragResult != null) {
                                        handleRelease(dragResult.first, dragResult.second)
                                    } else {
                                        interaction.end(0f, 0f)
                                    }
                                }
                            }
                            is SlopOutcome.Detected -> {
                                var width = outcome.width
                                var height = outcome.height
                                if (interaction.mode == DrinkRowGestureMode.Swiping) {
                                    awaitPointerUp(outcome.pointer) { change ->
                                        width = change.position.x - downX
                                        height = change.position.y - downY
                                        interaction.update(width, height, currentHasReordered())
                                        revealedPx = interaction.revealedWidth
                                    }
                                } else {
                                    awaitPointerUp(outcome.pointer) { }
                                }
                                handleRelease(width, height)
                            }
                            null -> Unit
                        }
                    }
                }
                .padding(end = 12.dp)
                .testTag("drink.row.content.${drink.id}"),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(17.dp),
        ) {
            DrinkIconView(
                icon = drink.icon,
                fallback = drinkFallbackIcon(drink.name, index),
                size = 46.dp,
                cornerRadius = 12.dp,
                customImageModel = customImageModel,
                contentDescription = null,
            )
            Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                Text(
                    text = drink.name,
                    fontSize = 21.sp,
                    fontWeight = FontWeight.SemiBold,
                    letterSpacing = (-0.315).sp,
                    color = BochoyColors.Ink,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = pluralStringResource(
                        R.plurals.drinks_profile_count,
                        profileCount,
                        profileCount,
                    ),
                    fontSize = 12.sp,
                    color = BochoyColors.Muted,
                )
            }
            Spacer(Modifier.weight(1f))
        }

        HorizontalDivider(
            modifier = Modifier.align(Alignment.BottomCenter),
            thickness = 1.dp,
            color = BochoyColors.Line,
        )
    }
}

private suspend fun AwaitPointerEventScope.awaitSlopOrRelease(
    pointer: PointerId,
    downX: Float,
    downY: Float,
    interaction: DrinkRowInteractionState,
    onUpdate: (width: Float, height: Float) -> Unit,
): SlopOutcome {
    while (true) {
        val event = awaitPointerEvent(PointerEventPass.Main)
        val change = event.changes.firstOrNull { it.id == pointer } ?: return SlopOutcome.Released(0f, 0f)
        if (!change.pressed) {
            return SlopOutcome.Released(change.position.x - downX, change.position.y - downY)
        }
        if (event.changes.any { it.id != pointer && it.pressed }) {
            // Multi-touch: do not commit row actions; wait for all pointers to lift.
            awaitPointerUp(pointer) { }
            return SlopOutcome.Released(0f, 1f)
        }
        val totalX = change.position.x - downX
        val totalY = change.position.y - downY
        onUpdate(totalX, totalY)
        if (interaction.mode == DrinkRowGestureMode.Swiping || interaction.mode == DrinkRowGestureMode.Scrolling) {
            if (interaction.mode == DrinkRowGestureMode.Swiping && change.positionChanged()) {
                change.consume()
            }
            return SlopOutcome.Detected(totalX, totalY, pointer)
        }
        if (change.positionChanged()) change.consume()
    }
}

private suspend fun AwaitPointerEventScope.awaitPointerUp(
    pointer: PointerId,
    onMove: (PointerInputChange) -> Unit,
) {
    while (true) {
        val event = awaitPointerEvent(PointerEventPass.Main)
        val change = event.changes.firstOrNull { it.id == pointer } ?: return
        if (!change.pressed) return
        onMove(change)
        if (change.positionChanged()) change.consume()
    }
}

private suspend fun AwaitPointerEventScope.trackLongPressDrag(
    pointer: PointerId,
    downX: Float,
    startY: Float,
    interaction: DrinkRowInteractionState,
    hasReordered: () -> Boolean,
    onUpdate: (width: Float, height: Float, movement: DrinkRowMovement) -> Unit,
): Pair<Float, Float>? {
    while (true) {
        val event = awaitPointerEvent(PointerEventPass.Main)
        val change = event.changes.firstOrNull { it.id == pointer } ?: return null
        val width = change.position.x - downX
        val height = change.position.y - startY
        onUpdate(width, height, interaction.update(width, height, hasReordered()))
        if (!change.pressed) return width to height
        if (change.positionChanged()) change.consume()
    }
}
