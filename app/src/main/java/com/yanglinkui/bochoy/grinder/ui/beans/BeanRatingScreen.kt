package com.yanglinkui.bochoy.grinder.ui.beans

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.yanglinkui.bochoy.grinder.R
import com.yanglinkui.bochoy.grinder.domain.Bean
import com.yanglinkui.bochoy.grinder.domain.BeanRatingState
import com.yanglinkui.bochoy.grinder.ui.components.PrimaryButton
import com.yanglinkui.bochoy.grinder.ui.components.PrototypeTopBar
import com.yanglinkui.bochoy.grinder.ui.components.RatingStars
import com.yanglinkui.bochoy.grinder.ui.theme.BochoyColors

/** Bean Dial-in rating screen (iOS `BeanRatingView`): 1..5 overall stars + 4 taste scales. */
@Composable
fun BeanRatingScreen(
    bean: Bean,
    onBack: () -> Unit,
    onSave: (BeanRatingState) -> Unit,
    modifier: Modifier = Modifier,
) {
    var draft by remember(bean.id) { mutableStateOf(BeanRatingDraft.from(bean)) }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(BochoyColors.Background)
            .testTag("screen.bean.rating"),
    ) {
        PrototypeTopBar(
            title = stringResource(R.string.beans_rating),
            onBack = onBack,
            backContentDescription = stringResource(R.string.action_back),
            modifier = Modifier.padding(horizontal = 22.dp),
        )
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(22.dp),
            verticalArrangement = Arrangement.spacedBy(26.dp),
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = bean.name,
                    style = MaterialTheme.typography.headlineMedium.copy(fontSize = 26.sp),
                    color = BochoyColors.Ink,
                )
                Text(
                    text = bean.roaster.ifEmpty { stringResource(R.string.beans_no_roaster) },
                    style = MaterialTheme.typography.bodyMedium,
                    color = BochoyColors.Muted,
                )
            }

            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text(
                    text = stringResource(R.string.beans_overall),
                    style = MaterialTheme.typography.titleLarge.copy(fontSize = 17.sp),
                    color = BochoyColors.Ink,
                )
                Text(
                    text = stringResource(R.string.beans_overall_hint),
                    style = MaterialTheme.typography.bodyMedium.copy(fontSize = 12.sp),
                    color = BochoyColors.Muted,
                )
                val overallLabel = stringResource(R.string.beans_overall)
                RatingStars(
                    rating = draft.overall.takeIf { it in 1..5 },
                    onRatingChange = { star -> draft = draft.selectOverall(star) },
                    contentDescription = { star -> "$overallLabel $star / 5" },
                    modifier = Modifier.testTag("bean.overall.stars"),
                )
                Text(
                    text = "${draft.overall} / 5",
                    style = MaterialTheme.typography.headlineLarge.copy(fontSize = 42.sp),
                    color = BochoyColors.Ink,
                    modifier = Modifier.testTag("bean.overall.value"),
                )
            }

            Column(verticalArrangement = Arrangement.spacedBy(18.dp)) {
                Text(
                    text = stringResource(R.string.beans_taste),
                    style = MaterialTheme.typography.titleLarge.copy(fontSize = 17.sp),
                    color = BochoyColors.Ink,
                )
                Text(
                    text = stringResource(R.string.beans_taste_hint),
                    style = MaterialTheme.typography.bodyMedium.copy(fontSize = 12.sp),
                    color = BochoyColors.Muted,
                )
                TasteScaleRow(
                    id = "taste.acidity",
                    title = stringResource(R.string.taste_acidity),
                    note = stringResource(R.string.taste_acidity_note),
                    value = draft.acidity,
                    onSelect = { draft = draft.selectTaste(BeanTasteDimension.Acidity, it) },
                )
                TasteScaleRow(
                    id = "taste.sweetness",
                    title = stringResource(R.string.taste_sweetness),
                    note = stringResource(R.string.taste_sweetness_note),
                    value = draft.sweetness,
                    onSelect = { draft = draft.selectTaste(BeanTasteDimension.Sweetness, it) },
                )
                TasteScaleRow(
                    id = "taste.bitterness",
                    title = stringResource(R.string.taste_bitterness),
                    note = stringResource(R.string.taste_bitterness_note),
                    value = draft.bitterness,
                    onSelect = { draft = draft.selectTaste(BeanTasteDimension.Bitterness, it) },
                )
                TasteScaleRow(
                    id = "taste.astringency",
                    title = stringResource(R.string.taste_astringency),
                    note = stringResource(R.string.taste_astringency_note),
                    value = draft.astringency,
                    onSelect = { draft = draft.selectTaste(BeanTasteDimension.Astringency, it) },
                )
            }

            PrimaryButton(
                text = stringResource(R.string.beans_rating_save),
                enabled = draft.canSave,
                onClick = { draft.toRatingState()?.let(onSave) },
                modifier = Modifier.testTag("bean.rating.save"),
            )
            Spacer(Modifier.heightIn(min = 8.dp))
        }
    }
}

@Composable
private fun TasteScaleRow(
    id: String,
    title: String,
    note: String,
    value: Int,
    onSelect: (Int) -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth().testTag("$id.row"),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(
            modifier = Modifier.width(92.dp),
            verticalArrangement = Arrangement.spacedBy(3.dp),
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyMedium,
                color = BochoyColors.Ink,
            )
            Text(
                text = note,
                style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp, fontWeight = FontWeight.Normal),
                color = BochoyColors.Muted,
            )
        }
        Spacer(Modifier.weight(1f))
        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            (1..5).forEach { number ->
                val isSelected = number == value
                Box(
                    modifier = Modifier
                        .size(34.dp)
                        .clip(CircleShape)
                        .background(if (isSelected) BochoyColors.Accent else BochoyColors.Surface)
                        .semantics {
                            this.selected = isSelected
                            role = Role.Button
                            contentDescription = "$title $number / 5"
                        }
                        .clickable(role = Role.Button) { onSelect(number) }
                        .testTag("$id.$number"),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = number.toString(),
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = if (isSelected) BochoyColors.Background else BochoyColors.Muted,
                        textAlign = TextAlign.Center,
                    )
                }
            }
        }
    }
}
