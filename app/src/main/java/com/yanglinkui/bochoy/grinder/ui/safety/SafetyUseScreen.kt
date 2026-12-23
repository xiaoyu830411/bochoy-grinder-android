package com.yanglinkui.bochoy.grinder.ui.safety

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.MenuBook
import androidx.compose.material.icons.outlined.PanTool
import androidx.compose.material.icons.outlined.SettingsInputAntenna
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.yanglinkui.bochoy.grinder.R
import com.yanglinkui.bochoy.grinder.ui.components.LargeTitle
import com.yanglinkui.bochoy.grinder.ui.components.PrimaryButton
import com.yanglinkui.bochoy.grinder.ui.theme.BochoyColors
import com.yanglinkui.bochoy.grinder.ui.theme.BochoyGrinderTheme

private val SafetyPointKind.icon: ImageVector
    get() = when (this) {
        SafetyPointKind.Monitor -> Icons.Outlined.Visibility
        SafetyPointKind.Bluetooth -> Icons.Outlined.SettingsInputAntenna
        SafetyPointKind.Stop -> Icons.Outlined.PanTool
        SafetyPointKind.Manual -> Icons.AutoMirrored.Outlined.MenuBook
    }

/**
 * Versioned first-run safety reminder (frozen iOS `SafetyUseView`).
 *
 * Visibility is controlled by the parent using [com.yanglinkui.bochoy.grinder.data.preferences.AppPreferences.CURRENT_SAFETY_VERSION]
 * ([SafetyPresentation.shouldRequireAcknowledgment]). This screen never instantiates BLE and
 * acknowledging only records that the user read the current safety content version.
 */
@Composable
fun SafetyUseScreen(
    onAcknowledge: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier
            .fillMaxSize()
            .testTag("screen.safety"),
        color = BochoyColors.Background,
        contentColor = BochoyColors.Ink,
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding(),
        ) {
            LargeTitle(
                title = stringResource(R.string.safety_title),
                modifier = Modifier.padding(horizontal = 22.dp),
            )
            SafetyUseContent(modifier = Modifier.weight(1f))
            PrimaryButton(
                text = stringResource(R.string.safety_acknowledge),
                onClick = onAcknowledge,
                modifier = Modifier
                    .padding(horizontal = 24.dp)
                    .padding(bottom = 34.dp)
                    .navigationBarsPadding()
                    .testTag("safety.acknowledge"),
            )
        }
    }
}

/**
 * Shared scrollable safety copy used by both [SafetyUseScreen] and [SafetyUseSheet].
 */
@Composable
fun SafetyUseContent(
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 22.dp)
            .padding(bottom = 24.dp)
            .testTag("safety.content"),
        verticalArrangement = Arrangement.spacedBy(22.dp),
    ) {
        Text(
            text = stringResource(SafetyPresentation.compatibilityRes),
            fontSize = 14.sp,
            fontWeight = FontWeight.Medium,
            lineHeight = 20.sp,
            color = BochoyColors.AccentDark,
        )
        SafetyPresentation.orderedPoints.forEach { point ->
            SafetyPointRow(point = point)
        }
    }
}

@Composable
private fun SafetyPointRow(
    point: SafetyPointKind,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(13.dp),
        verticalAlignment = Alignment.Top,
    ) {
        Icon(
            imageVector = point.icon,
            contentDescription = null,
            tint = BochoyColors.AccentDark,
            modifier = Modifier
                .padding(top = 2.dp)
                .size(22.dp),
        )
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Text(
                text = stringResource(point.titleRes),
                fontSize = 16.sp,
                fontWeight = FontWeight.SemiBold,
                lineHeight = 21.sp,
                color = BochoyColors.Ink,
            )
            Text(
                text = stringResource(point.detailRes),
                fontSize = 13.sp,
                lineHeight = 18.sp,
                color = BochoyColors.Muted,
            )
        }
    }
}

/**
 * Settings "Safe Use" review sheet (frozen iOS `SettingsView` safety `.sheet`).
 * Shows the exact same [SafetyUseContent] with a Done action and no acknowledge button.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SafetyUseSheet(
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        modifier = modifier,
        containerColor = BochoyColors.Background,
        contentColor = BochoyColors.Ink,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .fillMaxHeight(0.92f)
                .navigationBarsPadding()
                .testTag("settings.safety.sheet"),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(54.dp),
            ) {
                TextButton(
                    onClick = onDismiss,
                    modifier = Modifier
                        .align(Alignment.CenterStart)
                        .padding(start = 12.dp)
                        .testTag("safety.done"),
                ) {
                    Text(
                        text = stringResource(R.string.action_done),
                        color = BochoyColors.AccentDark,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
                Text(
                    text = stringResource(R.string.safety_title),
                    modifier = Modifier.align(Alignment.Center),
                    style = MaterialTheme.typography.titleMedium,
                    color = BochoyColors.Ink,
                )
            }
            SafetyUseContent(modifier = Modifier.weight(1f))
        }
    }
}

@Preview(showBackground = true, backgroundColor = 0xFF000000)
@Composable
private fun SafetyUseScreenPreview() {
    BochoyGrinderTheme {
        SafetyUseScreen(onAcknowledge = {})
    }
}
