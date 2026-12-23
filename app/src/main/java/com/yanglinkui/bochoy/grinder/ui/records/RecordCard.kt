package com.yanglinkui.bochoy.grinder.ui.records

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.outlined.StarOutline
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.yanglinkui.bochoy.grinder.R
import com.yanglinkui.bochoy.grinder.domain.GrindRecord
import com.yanglinkui.bochoy.grinder.domain.RecordListFilter
import com.yanglinkui.bochoy.grinder.ui.components.PrototypeCard
import com.yanglinkui.bochoy.grinder.ui.components.SoftBadge
import com.yanglinkui.bochoy.grinder.ui.theme.BochoyColors

@Composable
fun RecordFilterBar(
    filter: RecordListFilter,
    counts: RecordFilterCounts,
    onFilterChange: (RecordListFilter) -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 22.dp)
            .padding(bottom = 19.dp)
            .background(BochoyColors.SegmentedBackground, RoundedCornerShape(12.dp))
            .padding(4.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        RecordFilterButton(
            title = stringResource(R.string.records_filter_all),
            count = counts.all,
            isSelected = filter == RecordListFilter.all,
            onClick = { onFilterChange(RecordListFilter.all) },
            modifier = Modifier.weight(1f).testTag("records.filter.all"),
        )
        RecordFilterButton(
            title = stringResource(R.string.record_pending),
            count = counts.pending,
            isSelected = filter == RecordListFilter.pending,
            onClick = { onFilterChange(RecordListFilter.pending) },
            modifier = Modifier.weight(1f).testTag("records.filter.pending"),
        )
    }
}

@Composable
private fun RecordFilterButton(
    title: String,
    count: Int,
    isSelected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .heightIn(min = 44.dp)
            .clip(RoundedCornerShape(9.dp))
            .background(if (isSelected) BochoyColors.Surface else Color.Transparent)
            .selectable(selected = isSelected, role = Role.Tab, onClick = onClick),
        horizontalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.bodyMedium,
            color = if (isSelected) BochoyColors.Ink else BochoyColors.Muted,
        )
        Text(
            text = count.toString(),
            style = MaterialTheme.typography.labelSmall,
            color = if (isSelected) BochoyColors.Ink else BochoyColors.Muted,
        )
    }
}

/** Chronological record card matching iOS `RecordCard` (badges, snapshots, params, stars). */
@Composable
fun RecordCard(
    record: GrindRecord,
    isCurrent: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val manuallyStoppedLabel = stringResource(R.string.record_manual_stop)
    val presentation = remember(record, isCurrent, manuallyStoppedLabel) {
        presentRecordCard(record, isCurrent, manuallyStoppedLabel)
    }
    val title = presentation.drinkTitle ?: stringResource(R.string.record_reconcile)

    PrototypeCard(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .clickable(role = Role.Button, onClick = onClick)
            .testTag("record.card.${record.id}"),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 133.dp)
                .padding(horizontal = 16.dp, vertical = 15.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth().heightIn(min = 24.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = RecordTimeFormat.monthDayTime(record.startedAt),
                    style = MaterialTheme.typography.bodyMedium.copy(fontSize = 12.sp),
                    color = BochoyColors.Muted,
                )
                Spacer(Modifier.weight(1f))
                presentation.badges.forEach { badge ->
                    when (badge) {
                        RecordBadge.Incomplete -> SoftBadge(
                            text = stringResource(R.string.record_incomplete),
                            warm = true,
                            modifier = Modifier.testTag("record.incomplete.badge.${record.id}"),
                        )
                        RecordBadge.Pending -> SoftBadge(
                            text = stringResource(R.string.record_pending),
                            warm = true,
                            modifier = Modifier.testTag("record.pending.badge.${record.id}"),
                        )
                        RecordBadge.Current -> SoftBadge(
                            text = stringResource(R.string.record_current),
                            modifier = Modifier.testTag("record.current.badge.${record.id}"),
                        )
                        RecordBadge.Complete -> Unit
                    }
                    Spacer(Modifier.width(4.dp))
                }
            }

            Text(
                text = title,
                style = MaterialTheme.typography.titleLarge.copy(fontSize = 19.sp),
                color = BochoyColors.Ink,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = 9.dp),
            )
            if (presentation.subtitle.isNotEmpty()) {
                Text(
                    text = presentation.subtitle,
                    style = MaterialTheme.typography.bodyMedium.copy(fontSize = 13.sp),
                    color = BochoyColors.Muted,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(top = 4.dp),
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth().padding(top = 13.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                if (presentation.primaryGrind != null && presentation.secondaryParams != null) {
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            text = presentation.primaryGrind,
                            style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.Bold),
                            color = BochoyColors.Ink,
                        )
                        Text(
                            text = presentation.secondaryParams,
                            style = MaterialTheme.typography.bodyMedium.copy(fontSize = 12.sp),
                            color = BochoyColors.Muted,
                        )
                    }
                }
                presentation.plannedStepCount?.let { planned ->
                    SoftBadge(
                        text = stringResource(
                            R.string.record_executed_steps,
                            presentation.executedStepCount,
                            planned,
                        ),
                        modifier = Modifier.testTag("record.stepCount.badge.${record.id}"),
                    )
                }
                Spacer(Modifier.weight(1f))
                if (presentation.ratingStars != null) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(3.dp),
                        modifier = Modifier.testTag("record.card.rating.${record.id}"),
                    ) {
                        presentation.ratingStars.forEachIndexed { index, filled ->
                            Icon(
                                imageVector = if (filled) Icons.Filled.Star else Icons.Outlined.StarOutline,
                                contentDescription = null,
                                tint = if (filled) BochoyColors.Star else BochoyColors.Muted,
                                modifier = Modifier.size(12.dp).testTag("record.card.rating.${record.id}.${index + 1}"),
                            )
                        }
                    }
                } else {
                    Icon(
                        Icons.AutoMirrored.Outlined.KeyboardArrowRight,
                        contentDescription = null,
                        tint = BochoyColors.Muted,
                        modifier = Modifier.size(16.dp),
                    )
                }
            }
        }
    }
}
