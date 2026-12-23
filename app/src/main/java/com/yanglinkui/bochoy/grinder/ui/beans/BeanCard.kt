package com.yanglinkui.bochoy.grinder.ui.beans

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.onLongClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.yanglinkui.bochoy.grinder.R
import com.yanglinkui.bochoy.grinder.data.photo.PhotoStore
import com.yanglinkui.bochoy.grinder.domain.Bean
import com.yanglinkui.bochoy.grinder.ui.components.PrototypeCard
import com.yanglinkui.bochoy.grinder.ui.theme.BochoyColors

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun BeanBagCard(
    item: BeanCardItem,
    photoStore: PhotoStore?,
    onClick: () -> Unit,
    onLongPress: () -> Unit,
    onManageAction: (BeanCardAction) -> Unit,
    modifier: Modifier = Modifier,
) {
    val bean = item.bean
    val editLabel = stringResource(R.string.action_edit)
    val finishLabel = stringResource(
        if (bean.isFinished) R.string.action_reactivate else R.string.action_finish,
    )
    val favoriteLabel = stringResource(
        if (bean.isFavorite) R.string.beans_unfavorite else R.string.beans_favorite,
    )
    val deleteLabel = stringResource(R.string.beans_delete_named, bean.name)

    PrototypeCard(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .combinedClickable(
                onClick = onClick,
                onLongClick = onLongPress,
            )
            .semantics {
                role = Role.Button
                customActions = listOf(
                    CustomAccessibilityAction(editLabel) {
                        onManageAction(BeanCardAction.Edit)
                        true
                    },
                    CustomAccessibilityAction(finishLabel) {
                        onManageAction(BeanCardAction.ToggleFinished)
                        true
                    },
                    CustomAccessibilityAction(favoriteLabel) {
                        onManageAction(BeanCardAction.ToggleFavorite)
                        true
                    },
                    CustomAccessibilityAction(deleteLabel) {
                        onManageAction(BeanCardAction.Delete)
                        true
                    },
                )
            }
            .testTag("bean.card.${bean.id}"),
    ) {
        val finishedPaint = remember(bean.isFinished) {
            if (bean.isFinished) {
                Paint().apply {
                    colorFilter = ColorFilter.colorMatrix(ColorMatrix().apply { setToSaturation(0f) })
                    alpha = 0.42f
                }
            } else {
                null
            }
        }
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(item.photoAspectRatio)
                .clip(RoundedCornerShape(topStart = 16.dp, topEnd = 16.dp))
                .background(Color(parseBeanColorArgb(bean.color)))
                .testTag("bean.photo.${bean.id}"),
        ) {
            BeanBagArt(
                bean = bean,
                bagLabel = item.bagLabel,
                photoStore = photoStore,
                modifier = Modifier
                    .fillMaxSize()
                    .drawWithContent {
                        val paint = finishedPaint
                        if (paint != null) {
                            drawContext.canvas.saveLayer(
                                Rect(0f, 0f, size.width, size.height),
                                paint,
                            )
                            drawContent()
                            drawContext.canvas.restore()
                        } else {
                            drawContent()
                        }
                    },
            )
            if (bean.isFinished) {
                Text(
                    text = stringResource(R.string.beans_finished),
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(8.dp)
                        .background(Color.Black.copy(alpha = 0.45f), RoundedCornerShape(7.dp))
                        .padding(horizontal = 7.dp, vertical = 4.dp),
                    color = Color.White,
                    style = MaterialTheme.typography.labelSmall,
                )
            }
        }

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .alpha(if (bean.isFinished) 0.58f else 1f)
                .padding(start = 12.dp, end = 12.dp, top = 12.dp, bottom = 13.dp),
        ) {
            Text(
                text = bean.name,
                style = MaterialTheme.typography.titleMedium,
                color = BochoyColors.Ink,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = bean.roaster.ifEmpty { stringResource(R.string.beans_no_roaster) },
                style = MaterialTheme.typography.bodyMedium.copy(fontSize = 12.sp),
                color = BochoyColors.Muted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(9.dp))
            Row(
                modifier = Modifier.fillMaxWidth().heightIn(min = 22.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp),
            ) {
                Text(
                    text = stringResource(R.string.beans_profile_count, item.profileCount),
                    style = MaterialTheme.typography.labelSmall,
                    color = BochoyColors.Muted,
                )
                Spacer(Modifier.weight(1f))
                bean.rating?.let { rating ->
                    Icon(
                        Icons.Filled.Star,
                        contentDescription = stringResource(R.string.beans_overall),
                        tint = BochoyColors.Star,
                        modifier = Modifier.size(14.dp),
                    )
                    Text(
                        text = rating.toString(),
                        style = MaterialTheme.typography.labelSmall,
                        color = BochoyColors.Star,
                    )
                }
                if (bean.isFavorite) {
                    Icon(
                        Icons.Filled.Favorite,
                        contentDescription = stringResource(R.string.beans_unfavorite),
                        tint = BochoyColors.Danger,
                        modifier = Modifier.size(14.dp),
                    )
                }
            }
        }
    }
}

@Composable
fun BeanBagArt(
    bean: Bean,
    bagLabel: String,
    photoStore: PhotoStore?,
    modifier: Modifier = Modifier,
    contentDescription: String? = null,
) {
    val photoFile = remember(photoStore, bean.photoPath) {
        photoStore?.fileFor(PhotoStore.PhotoKind.Bean, bean.photoPath)
    }
    if (photoFile != null && photoFile.isFile) {
        val context = LocalContext.current
        val request = remember(photoFile.absolutePath, photoFile.lastModified()) {
            val cacheKey = "${photoFile.absolutePath}:${photoFile.lastModified()}"
            ImageRequest.Builder(context)
                .data(photoFile)
                .memoryCacheKey(cacheKey)
                .diskCacheKey(cacheKey)
                .crossfade(true)
                .build()
        }
        AsyncImage(
            model = request,
            contentDescription = contentDescription ?: stringResource(R.string.beans_photo_preview),
            contentScale = ContentScale.Crop,
            modifier = modifier,
        )
    } else {
        BeanBagIllustration(
            bagLabel = bagLabel,
            color = Color(parseBeanColorArgb(bean.color)),
            modifier = modifier,
        )
    }
}

/** Illustrated coffee bag fallback matching iOS `BeanBagArt` when no photo is stored. */
@Composable
fun BeanBagIllustration(
    bagLabel: String,
    color: Color,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier.background(color),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            modifier = Modifier
                .padding(horizontal = 16.dp)
                .fillMaxWidth()
                .background(Color(0xFFF0E6CC), RoundedCornerShape(2.dp))
                .padding(vertical = 12.dp, horizontal = 6.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            Text(
                text = "COFFEE",
                color = color,
                fontSize = 7.sp,
                fontWeight = FontWeight.SemiBold,
                letterSpacing = 2.sp,
            )
            Text(
                text = bagLabel,
                color = color,
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Box(
                modifier = Modifier
                    .size(width = 15.dp, height = 10.dp)
                    .graphicsLayer { rotationZ = 28f }
                    .border(1.5.dp, color, RoundedCornerShape(8.dp)),
            )
        }
    }
}

/** Long-press card overlay matching iOS `BeanCardActions`, with full TalkBack button semantics. */
@Composable
fun BeanCardActionsOverlay(
    bean: Bean,
    onEdit: () -> Unit,
    onToggleFinished: () -> Unit,
    onToggleFavorite: () -> Unit,
    onDelete: () -> Unit,
    onCancel: () -> Unit,
    modifier: Modifier = Modifier,
) {
    BackHandler(onBack = onCancel)
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(16.dp))
            .background(BochoyColors.BeanActionsBackground)
            .testTag("bean.card.actions.${bean.id}"),
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(top = 44.dp, start = 8.dp, end = 8.dp),
            verticalArrangement = Arrangement.SpaceBetween,
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Spacer(Modifier.weight(1f))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                BeanCardActionButton(
                    title = stringResource(R.string.action_edit),
                    icon = Icons.Outlined.Edit,
                    onClick = onEdit,
                    modifier = Modifier.weight(1f).testTag("bean.action.edit.${bean.id}"),
                )
                BeanCardActionButton(
                    title = stringResource(
                        if (bean.isFinished) R.string.action_reactivate else R.string.action_finish,
                    ),
                    icon = Icons.Outlined.Check,
                    onClick = onToggleFinished,
                    modifier = Modifier.weight(1f).testTag("bean.action.finish.${bean.id}"),
                )
                BeanCardActionButton(
                    title = stringResource(
                        if (bean.isFavorite) R.string.beans_unfavorite else R.string.beans_favorite,
                    ),
                    icon = if (bean.isFavorite) Icons.Filled.Favorite else Icons.Outlined.FavoriteBorder,
                    tint = if (bean.isFavorite) BochoyColors.AccentDark else BochoyColors.Ink,
                    onClick = onToggleFavorite,
                    modifier = Modifier.weight(1f).testTag("bean.action.favorite.${bean.id}"),
                )
            }
            Spacer(Modifier.weight(1f))
            Text(
                text = stringResource(R.string.action_cancel),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 44.dp)
                    .clickable(role = Role.Button, onClick = onCancel)
                    .padding(vertical = 12.dp),
                color = BochoyColors.Muted,
                fontSize = 12.sp,
                textAlign = androidx.compose.ui.text.style.TextAlign.Center,
            )
        }
        IconButton(
            onClick = onDelete,
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(3.dp)
                .testTag("bean.action.delete.${bean.id}"),
        ) {
            Icon(
                Icons.Outlined.DeleteOutline,
                contentDescription = stringResource(R.string.beans_delete_named, bean.name),
                tint = BochoyColors.Danger,
            )
        }
    }
}

@Composable
private fun BeanCardActionButton(
    title: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    tint: Color = BochoyColors.Ink,
) {
    Column(
        modifier = modifier
            .heightIn(min = 72.dp)
            .clip(RoundedCornerShape(8.dp))
            .clickable(role = Role.Button, onClick = onClick)
            .padding(vertical = 8.dp, horizontal = 2.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterVertically),
    ) {
        Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(21.dp))
        Text(
            text = title,
            color = tint,
            fontSize = 11.sp,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
        )
    }
}
