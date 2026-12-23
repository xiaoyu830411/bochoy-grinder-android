package com.yanglinkui.bochoy.grinder.ui.session

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.PanTool
import androidx.compose.material.icons.outlined.SettingsInputAntenna
import androidx.compose.material.icons.outlined.Stop
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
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
import com.yanglinkui.bochoy.grinder.ui.components.SlideActionControl
import com.yanglinkui.bochoy.grinder.ui.theme.BochoyColors
import java.time.Instant
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

/**
 * Full-screen grinding session matching iOS `SessionView`.
 *
 * - Counts up whole wall-clock seconds from the real device [SessionScreenModel.Grinding.startedAt].
 * - Static ring is decorative (never a progress bar or countdown) and never triggers STOP.
 * - No back navigation is rendered here; system-back during Grinding/Starting is owned by the parent
 *   (moves the app to background without leaving the session or writing STOP).
 * - Physical-origin steps hide App STOP when [SessionScreenModel.Grinding.canStopFromApp] is false.
 */
@Composable
internal fun GrindingSessionContent(
    model: SessionScreenModel.Grinding,
    onStop: suspend () -> Unit,
    modifier: Modifier = Modifier,
    onRecheck: () -> Unit = {},
    now: () -> Instant = { Instant.now() },
    showAccessibleStopButton: Boolean = true,
) {
    val elapsedSeconds = rememberSessionElapsedSeconds(startedAt = model.startedAt, now = now)
    val elapsedDescription = elapsedAccessibilityLabel(elapsedSeconds)
    val scope = rememberCoroutineScope()
    var stopFailed by remember(model.startedAt) { mutableStateOf(false) }

    fun stopFromApp() {
        stopFailed = false
        scope.launch {
            try {
                onStop()
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                stopFailed = true
            }
        }
    }

    Surface(
        modifier = modifier
            .fillMaxSize()
            .testTag("screen.session"),
        color = BochoyColors.Background,
        contentColor = BochoyColors.Ink,
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding(),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Row(
                modifier = Modifier.padding(top = 18.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                PulsingDot()
                Text(
                    text = stringResource(R.string.state_grinding),
                    fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = BochoyColors.Warm,
                )
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .verticalScroll(rememberScrollState()),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                model.stepProgress?.let { progress ->
                    Text(
                        text = stringResource(R.string.multi_step_progress, progress.current, progress.total),
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = BochoyColors.AccentDark,
                        modifier = Modifier
                            .padding(top = 12.dp)
                            .testTag("multi.stepProgress"),
                    )
                }
                if (model.showDoNotQuit) {
                    DoNotQuitWarning(
                        fontSize = 12.sp,
                        iconSize = 16.dp,
                        modifier = Modifier.padding(top = 4.dp),
                    )
                }

                Box(
                    modifier = Modifier
                        .padding(vertical = 24.dp)
                        .size(242.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .border(BorderStroke(8.dp, BochoyColors.Accent), CircleShape),
                    )
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Text(
                            text = "$elapsedSeconds",
                            modifier = Modifier
                                .testTag("session.elapsed.value")
                                .semantics { contentDescription = elapsedDescription },
                            style = androidx.compose.material3.LocalTextStyle.current.copy(
                                fontFeatureSettings = "tnum",
                            ),
                            fontSize = 59.sp,
                            fontWeight = FontWeight.Medium,
                            letterSpacing = (-2).sp,
                            color = BochoyColors.Ink,
                        )
                        Text(
                            text = stringResource(R.string.session_elapsed),
                            fontSize = 13.sp,
                            color = BochoyColors.Muted,
                        )
                    }
                }

                Text(
                    text = model.drinkName,
                    modifier = Modifier
                        .padding(horizontal = 22.dp)
                        .testTag("session.drinkName"),
                    fontSize = 28.sp,
                    lineHeight = 34.sp,
                    fontWeight = FontWeight.Bold,
                    color = BochoyColors.Ink,
                    textAlign = TextAlign.Center,
                )
                val subtitle = formatProfileAndBeans(model.profileName, model.beanNames)
                if (subtitle.isNotEmpty()) {
                    Text(
                        text = subtitle,
                        modifier = Modifier
                            .padding(top = 5.dp, start = 22.dp, end = 22.dp)
                            .testTag("session.subtitle"),
                        fontSize = 13.sp,
                        lineHeight = 18.sp,
                        color = BochoyColors.Muted,
                        textAlign = TextAlign.Center,
                    )
                }

                model.pushedParameters?.let { params ->
                    ParameterStrip(
                        items = listOf(
                            ParameterDisplayItem(stringResource(R.string.params_grind), "${params.grind}"),
                            ParameterDisplayItem(stringResource(R.string.params_motor), "${params.motor}"),
                            ParameterDisplayItem(stringResource(R.string.params_feed), "${params.feed}"),
                        ),
                        modifier = Modifier
                            .padding(horizontal = 22.dp)
                            .padding(top = 20.dp),
                        valueFirst = true,
                        valueFontSize = 22.sp,
                        valueFontWeight = FontWeight.Bold,
                    )
                }

                Row(
                    modifier = Modifier.padding(top = 15.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Icon(
                        imageVector = Icons.Outlined.SettingsInputAntenna,
                        contentDescription = null,
                        tint = BochoyColors.Muted,
                        modifier = Modifier.size(16.dp),
                    )
                    Text(
                        text = model.grinderName,
                        fontSize = 12.sp,
                        color = BochoyColors.Muted,
                    )
                }

                Spacer(Modifier.height(24.dp))
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(horizontal = 24.dp)
                    .padding(top = 8.dp, bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                model.sessionResultError?.let { failure ->
                    Text(
                        text = stringResource(sessionFailureMessageRes(failure)),
                        fontSize = 12.sp,
                        lineHeight = 17.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = BochoyColors.Danger,
                        textAlign = TextAlign.Center,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("session.result.error"),
                    )
                    SessionSecondaryButton(
                        text = stringResource(R.string.action_recheck),
                        onClick = onRecheck,
                        modifier = Modifier.testTag("session.recheck"),
                    )
                }
                if (stopFailed) {
                    Text(
                        text = stringResource(R.string.error_stop_failed),
                        fontSize = 12.sp,
                        lineHeight = 17.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = BochoyColors.Danger,
                        textAlign = TextAlign.Center,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("session.stop.error"),
                    )
                }
                if (model.canStopFromApp) {
                    SlideActionControl(
                        title = stringResource(R.string.action_slide_to_stop),
                        accessibilityLabel = stringResource(R.string.action_stop),
                        icon = Icons.Outlined.Stop,
                        tint = BochoyColors.Danger,
                        progressTint = BochoyColors.Danger.copy(alpha = 0.18f),
                        enabled = true,
                        onTrigger = ::stopFromApp,
                        identifier = "slide.stop",
                    )
                    Text(
                        text = stringResource(model.stopMessageRes),
                        fontSize = 11.sp,
                        lineHeight = 16.sp,
                        color = BochoyColors.Muted,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    if (showAccessibleStopButton) {
                        SessionSecondaryButton(
                            text = stringResource(R.string.action_stop),
                            onClick = ::stopFromApp,
                            modifier = Modifier.testTag("slide.stop.accessible"),
                        )
                    }
                } else {
                    Row(
                        modifier = Modifier
                            .padding(bottom = 12.dp)
                            .testTag("multi.physicalStop"),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.PanTool,
                            contentDescription = null,
                            tint = BochoyColors.Muted,
                            modifier = Modifier.size(18.dp),
                        )
                        Text(
                            text = stringResource(R.string.multi_physical_stop),
                            fontSize = 13.sp,
                            lineHeight = 18.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = BochoyColors.Muted,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun PulsingDot(modifier: Modifier = Modifier) {
    val transition = rememberInfiniteTransition(label = "grindingPulse")
    val alpha by transition.animateFloat(
        initialValue = 1f,
        targetValue = 0.35f,
        animationSpec = infiniteRepeatable(
            animation = androidx.compose.animation.core.tween(durationMillis = 900, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "grindingPulseAlpha",
    )
    Box(
        modifier = modifier
            .size(8.dp)
            .graphicsLayer { this.alpha = alpha }
            .clip(CircleShape)
            .background(BochoyColors.Accent),
    )
}
