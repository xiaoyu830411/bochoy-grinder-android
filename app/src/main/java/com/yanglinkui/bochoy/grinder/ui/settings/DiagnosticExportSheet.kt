package com.yanglinkui.bochoy.grinder.ui.settings

import android.content.Intent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.yanglinkui.bochoy.grinder.R
import com.yanglinkui.bochoy.grinder.ui.components.PrimaryButton
import com.yanglinkui.bochoy.grinder.ui.theme.BochoyColors
import com.yanglinkui.bochoy.grinder.ui.theme.BochoyGrinderTheme

/**
 * Diagnostic export sheet (frozen iOS `DiagnosticExport` `.medium` sheet).
 *
 * Tapping Share invokes [onShare] when supplied by the parent, otherwise opens the Android system
 * share chooser with the exported plain text. Only local diagnostic logs are shared, never domain data.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DiagnosticExportSheet(
    text: String,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    onShare: (() -> Unit)? = null,
) {
    val context = LocalContext.current
    val shareDescription = stringResource(R.string.diagnostics_share)
    val shareSubject = stringResource(R.string.diagnostics_export)
    val shareAction: () -> Unit = onShare ?: {
        val sendIntent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_TEXT, text)
            putExtra(Intent.EXTRA_SUBJECT, shareSubject)
        }
        context.startActivity(Intent.createChooser(sendIntent, shareDescription))
    }
    val sheetHeight = (LocalConfiguration.current.screenHeightDp * 0.5f).dp

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        modifier = modifier,
        containerColor = BochoyColors.Surface,
        contentColor = BochoyColors.Ink,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .height(sheetHeight)
                .navigationBarsPadding()
                .padding(horizontal = 22.dp)
                .testTag("diagnostics.sheet"),
            verticalArrangement = Arrangement.spacedBy(18.dp),
        ) {
            Text(
                text = stringResource(R.string.diagnostics_description),
                fontSize = 14.sp,
                lineHeight = 20.sp,
                color = BochoyColors.Muted,
            )
            PrimaryButton(
                text = stringResource(R.string.diagnostics_share),
                onClick = shareAction,
                modifier = Modifier.testTag("diagnostics.share"),
            )
            Spacer(Modifier.weight(1f))
        }
    }
}

@Preview(showBackground = true, backgroundColor = 0xFF12181F)
@Composable
private fun DiagnosticExportSheetPreview() {
    BochoyGrinderTheme {
        DiagnosticExportSheet(text = "", onDismiss = {})
    }
}
