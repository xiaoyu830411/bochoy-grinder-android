package com.yanglinkui.bochoy.grinder.ui.drinks

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Coffee
import androidx.compose.material.icons.outlined.LocalCafe
import androidx.compose.material.icons.outlined.WineBar
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.yanglinkui.bochoy.grinder.R
import com.yanglinkui.bochoy.grinder.domain.DrinkDefaultImage
import com.yanglinkui.bochoy.grinder.domain.DrinkFallbackIcon
import com.yanglinkui.bochoy.grinder.domain.DrinkIcon
import com.yanglinkui.bochoy.grinder.domain.DrinkIconDraft
import com.yanglinkui.bochoy.grinder.ui.theme.BochoyColors

@DrawableRes
fun drinkDrawableRes(image: DrinkDefaultImage): Int = when (image) {
    DrinkDefaultImage.icedAmericano -> R.drawable.drink_iced_americano
    DrinkDefaultImage.icedLatte -> R.drawable.drink_iced_latte
    DrinkDefaultImage.icedLemonTea -> R.drawable.drink_iced_lemon_tea
    DrinkDefaultImage.flatWhite -> R.drawable.drink_flat_white
    DrinkDefaultImage.caramelMacchiato -> R.drawable.drink_caramel_macchiato
    DrinkDefaultImage.cappuccino -> R.drawable.drink_cappuccino
    DrinkDefaultImage.coldBrew -> R.drawable.drink_cold_brew
    DrinkDefaultImage.mocha -> R.drawable.drink_mocha
    DrinkDefaultImage.latte -> R.drawable.drink_latte
    DrinkDefaultImage.hotAmericano -> R.drawable.drink_hot_americano
    DrinkDefaultImage.espresso -> R.drawable.drink_espresso
    DrinkDefaultImage.bubbleMilkTea -> R.drawable.drink_bubble_milk_tea
}

@StringRes
fun drinkLabelRes(image: DrinkDefaultImage): Int = when (image) {
    DrinkDefaultImage.icedAmericano -> R.string.iced_americano
    DrinkDefaultImage.icedLatte -> R.string.iced_latte
    DrinkDefaultImage.icedLemonTea -> R.string.iced_lemon_tea
    DrinkDefaultImage.flatWhite -> R.string.flat_white
    DrinkDefaultImage.caramelMacchiato -> R.string.caramel_macchiato
    DrinkDefaultImage.cappuccino -> R.string.cappuccino
    DrinkDefaultImage.coldBrew -> R.string.cold_brew
    DrinkDefaultImage.mocha -> R.string.mocha
    DrinkDefaultImage.latte -> R.string.latte
    DrinkDefaultImage.hotAmericano -> R.string.hot_americano
    DrinkDefaultImage.espresso -> R.string.espresso
    DrinkDefaultImage.bubbleMilkTea -> R.string.bubble_milk_tea
}

fun drinkFallbackImageVector(fallback: DrinkFallbackIcon): ImageVector = when (fallback) {
    DrinkFallbackIcon.coffee -> Icons.Outlined.Coffee
    DrinkFallbackIcon.cupSoda -> Icons.Outlined.LocalCafe
    DrinkFallbackIcon.glassWater -> Icons.Outlined.WineBar
}

fun drinkFallbackTag(fallback: DrinkFallbackIcon): String = when (fallback) {
    DrinkFallbackIcon.coffee -> "home.icon.coffee"
    DrinkFallbackIcon.cupSoda -> "home.icon.cupSoda"
    DrinkFallbackIcon.glassWater -> "home.icon.glassWater"
}

@Composable
fun DrinkFallbackIconView(
    fallback: DrinkFallbackIcon,
    modifier: Modifier = Modifier,
    iconFraction: Float = 0.58f,
    contentDescription: String? = null,
) {
    androidx.compose.foundation.layout.BoxWithConstraints(
        modifier = modifier,
        contentAlignment = Alignment.Center,
    ) {
        val fraction = iconFraction.coerceIn(0.1f, 1f)
        val side = minOf(maxWidth, maxHeight)
        val padding = side * ((1f - fraction) / 2f)
        Icon(
            imageVector = drinkFallbackImageVector(fallback),
            contentDescription = contentDescription,
            tint = BochoyColors.Accent,
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .testTag(drinkFallbackTag(fallback)),
        )
    }
}

/** Unified drink image: bundled asset, persisted custom model, or prototype fallback icon. */
@Composable
fun DrinkIconView(
    icon: DrinkIcon?,
    fallback: DrinkFallbackIcon,
    modifier: Modifier = Modifier,
    size: Dp = 46.dp,
    cornerRadius: Dp = 12.dp,
    customImageModel: Any? = null,
    contentDescription: String? = null,
) {
    var loadFailed by remember(icon, customImageModel) { mutableStateOf(false) }
    val shape = RoundedCornerShape(cornerRadius)
    Box(
        modifier = modifier
            .size(size)
            .clip(shape),
        contentAlignment = Alignment.Center,
    ) {
        when {
            icon is DrinkIcon.Bundled && !loadFailed -> {
                AsyncImage(
                    model = drinkDrawableRes(icon.image),
                    contentDescription = contentDescription,
                    contentScale = ContentScale.Crop,
                    onError = { loadFailed = true },
                    modifier = Modifier
                        .fillMaxSize()
                        .testTag("drink.icon.${icon.image.rawId}"),
                )
            }
            icon is DrinkIcon.Custom && customImageModel != null && !loadFailed -> {
                AsyncImage(
                    model = customImageModel,
                    contentDescription = contentDescription,
                    contentScale = ContentScale.Crop,
                    onError = { loadFailed = true },
                    modifier = Modifier
                        .fillMaxSize()
                        .testTag("drink.icon.custom"),
                )
            }
            else -> {
                DrinkFallbackIconView(
                    fallback = fallback,
                    modifier = Modifier.fillMaxSize(),
                    contentDescription = contentDescription,
                )
            }
        }
    }
}

/** Form preview: pending cropped bytes take precedence over the resolved persisted reference. */
@Composable
fun DrinkDraftIconView(
    draft: DrinkIconDraft,
    resolvedIcon: DrinkIcon?,
    fallback: DrinkFallbackIcon,
    modifier: Modifier = Modifier,
    size: Dp = 88.dp,
    cornerRadius: Dp = 22.dp,
    customImageModel: Any? = null,
    contentDescription: String? = null,
) {
    if (draft is DrinkIconDraft.PendingCustom) {
        var loadFailed by remember(draft) { mutableStateOf(false) }
        Box(
            modifier = modifier
                .size(size)
                .clip(RoundedCornerShape(cornerRadius)),
            contentAlignment = Alignment.Center,
        ) {
            if (!loadFailed) {
                AsyncImage(
                    model = draft.bytes,
                    contentDescription = contentDescription,
                    contentScale = ContentScale.Crop,
                    onError = { loadFailed = true },
                    modifier = Modifier
                        .fillMaxSize()
                        .testTag("drink.icon.pendingCustom"),
                )
            } else {
                DrinkFallbackIconView(
                    fallback = fallback,
                    modifier = Modifier.fillMaxSize(),
                    contentDescription = contentDescription,
                )
            }
        }
    } else {
        DrinkIconView(
            icon = resolvedIcon,
            fallback = fallback,
            modifier = modifier,
            size = size,
            cornerRadius = cornerRadius,
            customImageModel = customImageModel,
            contentDescription = contentDescription,
        )
    }
}
