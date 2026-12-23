package com.yanglinkui.bochoy.grinder.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.yanglinkui.bochoy.grinder.R
import com.yanglinkui.bochoy.grinder.domain.Grinder
import com.yanglinkui.bochoy.grinder.ui.components.PrimaryButton
import com.yanglinkui.bochoy.grinder.ui.components.SecondaryButton
import com.yanglinkui.bochoy.grinder.ui.theme.BochoyColors

/** Deferred ADR 0015 offer shown only after the pairing sheet has closed. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ProfileAssociationSheet(
    grinder: Grinder,
    unassignedProfileCount: Int,
    onAccept: () -> Unit,
    onDismiss: () -> Unit,
) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = BochoyColors.Surface,
        contentColor = BochoyColors.Ink,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding()
                .padding(horizontal = 22.dp)
                .padding(bottom = 22.dp)
                .testTag("profiles.associate.sheet"),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Text(
                text = stringResource(R.string.profiles_associate_new_title),
                fontSize = 21.sp,
                fontWeight = FontWeight.Bold,
                color = BochoyColors.Ink,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth().padding(top = 10.dp),
            )
            Text(
                text = grinder.name,
                fontSize = 16.sp,
                fontWeight = FontWeight.SemiBold,
                color = BochoyColors.Ink,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth(),
            )
            Text(
                text = stringResource(
                    R.string.profiles_associate_new_count,
                    unassignedProfileCount,
                ),
                fontSize = 14.sp,
                color = BochoyColors.Ink,
            )
            Text(
                text = stringResource(R.string.profiles_associate_new_note),
                fontSize = 13.sp,
                lineHeight = 18.sp,
                color = BochoyColors.Muted,
            )
            PrimaryButton(
                text = stringResource(R.string.profiles_associate_new_accept),
                onClick = onAccept,
                modifier = Modifier.testTag("profiles.associate.accept"),
            )
            SecondaryButton(
                text = stringResource(R.string.profiles_associate_new_dismiss),
                onClick = onDismiss,
                modifier = Modifier.testTag("profiles.associate.dismiss"),
            )
        }
    }
}
