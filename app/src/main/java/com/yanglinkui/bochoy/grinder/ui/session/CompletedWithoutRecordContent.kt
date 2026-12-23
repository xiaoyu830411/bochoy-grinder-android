package com.yanglinkui.bochoy.grinder.ui.session

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.yanglinkui.bochoy.grinder.R
import com.yanglinkui.bochoy.grinder.ui.theme.BochoyColors

/**
 * Terminal no-record completion screen matching iOS `SessionCompletionView` (ADR 0011 / 0012).
 *
 * Shows only a top-left back action, the completion/incomplete title, and (for finished multi-step
 * runs) `Executed N / M segments`. Never offers quick capture, ratings, or a stop control.
 */
@Composable
internal fun CompletedWithoutRecordContent(
    model: SessionScreenModel.CompletedWithoutRecord,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    BackHandler(onBack = onBack)

    Surface(
        modifier = modifier
            .fillMaxSize()
            .testTag("session.completed"),
        color = BochoyColors.Background,
        contentColor = BochoyColors.Ink,
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding(),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 54.dp)
                    .padding(horizontal = 12.dp),
            ) {
                IconButton(
                    onClick = onBack,
                    modifier = Modifier
                        .align(Alignment.CenterStart)
                        .size(48.dp)
                        .testTag("session.completed.back"),
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Outlined.ArrowBack,
                        contentDescription = stringResource(R.string.action_back),
                        tint = BochoyColors.Ink,
                    )
                }
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 22.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                Text(
                    text = stringResource(
                        if (model.isIncomplete) R.string.record_incomplete else R.string.session_completed,
                    ),
                    fontSize = 28.sp,
                    lineHeight = 34.sp,
                    fontWeight = FontWeight.Bold,
                    color = BochoyColors.Ink,
                    textAlign = TextAlign.Center,
                )
                if (model.executedSteps != null && model.plannedSteps != null) {
                    Text(
                        text = stringResource(
                            R.string.record_executed_steps,
                            model.executedSteps,
                            model.plannedSteps,
                        ),
                        modifier = Modifier
                            .padding(top = 12.dp)
                            .testTag("multi.completed.progress"),
                        fontSize = 15.sp,
                        lineHeight = 21.sp,
                        color = BochoyColors.Muted,
                        textAlign = TextAlign.Center,
                    )
                }
            }

            Spacer(
                Modifier
                    .navigationBarsPadding()
                    .height(54.dp),
            )
        }
    }
}
