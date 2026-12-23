package com.yanglinkui.bochoy.grinder.ui.session

import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.yanglinkui.bochoy.grinder.R
import com.yanglinkui.bochoy.grinder.session.SessionElapsed
import com.yanglinkui.bochoy.grinder.ui.theme.BochoyColors
import java.time.Instant
import kotlinx.coroutines.delay

/** Min-height 52.dp primary button that grows with font scale instead of clipping. */
@Composable
internal fun SessionPrimaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    Button(
        onClick = onClick,
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 52.dp)
            .graphicsLayer {
                val scale = if (pressed) 0.98f else 1f
                scaleX = scale
                scaleY = scale
            },
        enabled = enabled,
        interactionSource = interactionSource,
        shape = MaterialTheme.shapes.medium,
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
        colors = ButtonDefaults.buttonColors(
            containerColor = BochoyColors.Accent,
            contentColor = BochoyColors.Background,
            disabledContainerColor = BochoyColors.SliderTrack,
            disabledContentColor = BochoyColors.Muted,
        ),
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.titleMedium,
            textAlign = TextAlign.Center,
        )
    }
}

/** Min-height 52.dp secondary button that grows with font scale instead of clipping. */
@Composable
internal fun SessionSecondaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    Button(
        onClick = onClick,
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 52.dp),
        enabled = enabled,
        shape = MaterialTheme.shapes.medium,
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
        colors = ButtonDefaults.buttonColors(
            containerColor = BochoyColors.SecondaryButton,
            contentColor = BochoyColors.Ink,
            disabledContainerColor = BochoyColors.SliderTrack,
            disabledContentColor = BochoyColors.Muted,
        ),
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.titleMedium,
            textAlign = TextAlign.Center,
        )
    }
}

/** Min-height 52.dp danger button that grows with font scale instead of clipping. */
@Composable
internal fun SessionDangerButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    Button(
        onClick = onClick,
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 52.dp),
        enabled = enabled,
        shape = MaterialTheme.shapes.medium,
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
        colors = ButtonDefaults.buttonColors(
            containerColor = BochoyColors.Danger,
            contentColor = Color.White,
        ),
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.titleMedium,
            textAlign = TextAlign.Center,
        )
    }
}

/** Font-scale-friendly equivalent of iOS `PrototypeTopBar` (min height 54.dp). */
@Composable
internal fun SessionTopBar(
    title: String,
    onBack: (() -> Unit)?,
    modifier: Modifier = Modifier,
    backTestTag: String = "prototype.back",
) {
    val backDescription = stringResource(R.string.action_back)
    Box(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 54.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier.size(48.dp),
                contentAlignment = Alignment.Center,
            ) {
                if (onBack != null) {
                    IconButton(
                        onClick = onBack,
                        modifier = Modifier.testTag(backTestTag),
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Outlined.ArrowBack,
                            contentDescription = backDescription,
                            tint = BochoyColors.Ink,
                        )
                    }
                }
            }
            Spacer(Modifier.weight(1f))
            Spacer(Modifier.size(48.dp))
        }
        Text(
            text = title,
            modifier = Modifier
                .align(Alignment.Center)
                .padding(horizontal = 56.dp),
            style = MaterialTheme.typography.titleMedium,
            color = BochoyColors.Ink,
            textAlign = TextAlign.Center,
        )
    }
}

internal data class ParameterDisplayItem(
    val title: String,
    val value: String,
    val valueTestTag: String? = null,
)

/** Hairline-bordered parameter strip matching iOS `ReadyView` / `SessionView` 3- or 4-column row. */
@Composable
internal fun ParameterStrip(
    items: List<ParameterDisplayItem>,
    modifier: Modifier = Modifier,
    valueFirst: Boolean = false,
    valueFontSize: androidx.compose.ui.unit.TextUnit = 21.sp,
    valueFontWeight: FontWeight = FontWeight.SemiBold,
) {
    Column(modifier = modifier.fillMaxWidth()) {
        Box(Modifier.fillMaxWidth().height(1.dp).background(BochoyColors.Line))
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 17.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            items.forEach { item ->
                Column(
                    modifier = Modifier.weight(1f),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    val titleComposable: @Composable () -> Unit = {
                        Text(
                            text = item.title,
                            fontSize = 12.sp,
                            color = BochoyColors.Muted,
                            textAlign = TextAlign.Center,
                        )
                    }
                    val valueComposable: @Composable () -> Unit = {
                        Text(
                            text = item.value,
                            modifier = Modifier.then(
                                if (item.valueTestTag != null) Modifier.testTag(item.valueTestTag) else Modifier,
                            ),
                            style = androidx.compose.material3.LocalTextStyle.current.copy(
                                fontFeatureSettings = "tnum",
                            ),
                            fontSize = valueFontSize,
                            fontWeight = valueFontWeight,
                            color = BochoyColors.Ink,
                            textAlign = TextAlign.Center,
                        )
                    }
                    if (valueFirst) {
                        valueComposable()
                        titleComposable()
                    } else {
                        titleComposable()
                        valueComposable()
                    }
                }
            }
        }
        Box(Modifier.fillMaxWidth().height(1.dp).background(BochoyColors.Line))
    }
}

@Composable
internal fun StatusPillDot(
    active: Boolean,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier.size(19.dp),
        contentAlignment = Alignment.Center,
    ) {
        if (active) {
            Box(
                modifier = Modifier
                    .size(19.dp)
                    .clip(RoundedCornerShape(50))
                    .background(BochoyColors.BlueSoft),
            )
        }
        Box(
            modifier = Modifier
                .size(9.dp)
                .clip(RoundedCornerShape(50))
                .background(if (active) BochoyColors.Accent else BochoyColors.Muted),
        )
    }
}

/**
 * Wall-clock whole-second count-up from the real device grinding [startedAt].
 * Never a countdown and never auto-stops; aligns ticks to wall-clock second boundaries.
 */
@Composable
internal fun rememberSessionElapsedSeconds(
    startedAt: Instant,
    now: () -> Instant = { Instant.now() },
): Long {
    val elapsed by produceState(
        initialValue = SessionElapsed.seconds(startedAt, now()),
        key1 = startedAt,
        key2 = now,
    ) {
        while (true) {
            val current = now()
            value = SessionElapsed.seconds(startedAt, current)
            val millisIntoSecond = current.toEpochMilli().mod(1_000L)
            delay((1_000L - millisIntoSecond).coerceIn(50L, 1_000L))
        }
    }
    return elapsed
}

@Composable
internal fun elapsedAccessibilityLabel(elapsedSeconds: Long): String =
    "$elapsedSeconds ${stringResource(R.string.session_elapsed)}"
