package com.yanglinkui.bochoy.grinder.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.outlined.StarOutline
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.yanglinkui.bochoy.grinder.ui.theme.BochoyColors

@Composable
fun RatingStars(
    rating: Int?,
    modifier: Modifier = Modifier,
    onRatingChange: ((Int) -> Unit)? = null,
    contentDescription: (Int) -> String = { it.toString() },
) {
    Row(modifier = modifier, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        (1..5).forEach { star ->
            val filled = rating != null && star <= rating
            if (onRatingChange == null) {
                Icon(
                    if (filled) Icons.Filled.Star else Icons.Outlined.StarOutline,
                    contentDescription = null,
                    tint = if (filled) BochoyColors.Star else BochoyColors.Muted,
                )
            } else {
                IconButton(onClick = { onRatingChange(star) }) {
                    Icon(
                        if (filled) Icons.Filled.Star else Icons.Outlined.StarOutline,
                        contentDescription = contentDescription(star),
                        tint = if (filled) BochoyColors.Star else BochoyColors.Muted,
                    )
                }
            }
        }
    }
}
