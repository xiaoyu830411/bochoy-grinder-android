package com.yanglinkui.bochoy.grinder.ui.beans

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Coffee
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.outlined.LinkOff
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.yanglinkui.bochoy.grinder.R
import com.yanglinkui.bochoy.grinder.data.photo.PhotoStore
import com.yanglinkui.bochoy.grinder.domain.Bean
import com.yanglinkui.bochoy.grinder.domain.Drink
import com.yanglinkui.bochoy.grinder.domain.GrindProfile
import com.yanglinkui.bochoy.grinder.ui.components.PrototypeConfirmationSheet
import com.yanglinkui.bochoy.grinder.ui.components.PrototypeEmptyState
import com.yanglinkui.bochoy.grinder.ui.components.PrototypeTopBar
import com.yanglinkui.bochoy.grinder.ui.components.SoftBadge
import com.yanglinkui.bochoy.grinder.ui.profiles.ProfileListAddAction
import com.yanglinkui.bochoy.grinder.ui.theme.BochoyColors

/** Bean detail screen showing linked grind profiles/drinks, profile linking/unlinking, and rating entry. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BeanDetailScreen(
    bean: Bean,
    profiles: List<GrindProfile>,
    drinks: List<Drink>,
    photoStore: PhotoStore?,
    onBack: () -> Unit,
    onRate: () -> Unit,
    onManageAction: (BeanCardAction) -> Unit,
    onLinkProfile: (GrindProfile) -> Unit,
    onUnlinkProfile: (GrindProfile) -> Unit,
    modifier: Modifier = Modifier,
    onOpenProfile: ((GrindProfile) -> Unit)? = null,
) {
    val linked = remember(profiles, bean.id) { profiles.filter { bean.id in it.beanIds } }
    val available = remember(profiles, bean.id) { profiles.filter { bean.id !in it.beanIds } }
    val drinksById = remember(drinks) { drinks.associateBy { it.id } }
    val unnamedDrink = stringResource(R.string.drinks_unnamed)
    var showLinkPicker by remember { mutableStateOf(false) }
    var unlinking by remember { mutableStateOf<GrindProfile?>(null) }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(BochoyColors.Background)
            .testTag("screen.bean.detail"),
    ) {
        PrototypeTopBar(
            title = bean.name,
            onBack = onBack,
            backContentDescription = stringResource(R.string.action_back),
            modifier = Modifier.padding(horizontal = 22.dp),
            trailing = {
                TextButton(
                    onClick = onRate,
                    modifier = Modifier.testTag("bean.detail.rate"),
                ) {
                    Text(
                        text = stringResource(R.string.beans_rate),
                        color = BochoyColors.AccentDark,
                        style = MaterialTheme.typography.titleMedium.copy(fontSize = 15.sp),
                    )
                }
            },
        )

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(horizontal = 22.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            item(key = "bean-summary") {
                BeanDetailSummary(
                    bean = bean,
                    photoStore = photoStore,
                    onManageAction = onManageAction,
                )
            }
            item(key = "profiles-header") {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(top = 10.dp, bottom = 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = stringResource(R.string.beans_profiles),
                        style = MaterialTheme.typography.titleLarge.copy(fontSize = 18.sp),
                        color = BochoyColors.Ink,
                    )
                    Spacer(Modifier.weight(1f))
                    Text(
                        text = stringResource(R.string.beans_profile_count, linked.size),
                        style = MaterialTheme.typography.bodyMedium.copy(fontSize = 13.sp),
                        color = BochoyColors.Muted,
                    )
                }
            }

            if (linked.isEmpty()) {
                item(key = "empty-profiles") {
                    PrototypeEmptyState(
                        icon = Icons.Outlined.Coffee,
                        title = stringResource(R.string.beans_no_profiles_title),
                        description = stringResource(R.string.beans_no_profiles),
                        modifier = Modifier.padding(top = 16.dp),
                    )
                }
            } else {
                items(linked, key = { it.id }) { profile ->
                    GrindProfileSummaryCard(
                        title = profile.name,
                        subtitle = drinksById[profile.drinkId]?.name ?: unnamedDrink,
                        profile = profile,
                        onClick = onOpenProfile?.let { callback -> { callback(profile) } },
                        onUnlink = { unlinking = profile },
                    )
                }
            }

            item(key = "link-profile") {
                ProfileListAddAction(
                    text = stringResource(R.string.beans_link_profile),
                    onClick = { showLinkPicker = true },
                    modifier = Modifier.testTag("bean.detail.linkProfile"),
                )
            }
            item(key = "bottom-space") { Spacer(Modifier.height(24.dp)) }
        }
    }

    if (showLinkPicker) {
        ProfileLinkPickerSheet(
            profiles = available,
            drinks = drinks,
            onSelect = { profile ->
                showLinkPicker = false
                onLinkProfile(profile)
            },
            onDismiss = { showLinkPicker = false },
        )
    }

    unlinking?.let { profile ->
        PrototypeConfirmationSheet(
            title = stringResource(R.string.profiles_unlink_title),
            message = stringResource(R.string.profiles_unlink_message),
            confirmText = stringResource(R.string.action_unlink),
            cancelText = stringResource(R.string.action_cancel),
            onConfirm = {
                unlinking = null
                onUnlinkProfile(profile)
            },
            onDismiss = { unlinking = null },
        )
    }
}

@Composable
private fun BeanDetailSummary(
    bean: Bean,
    photoStore: PhotoStore?,
    onManageAction: (BeanCardAction) -> Unit,
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        color = BochoyColors.Surface,
        shape = RoundedCornerShape(16.dp),
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(64.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(androidx.compose.ui.graphics.Color(parseBeanColorArgb(bean.color))),
                ) {
                    BeanBagArt(
                        bean = bean,
                        bagLabel = beanBagLabel(bean.name),
                        photoStore = photoStore,
                        modifier = Modifier.fillMaxSize(),
                    )
                }
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text = bean.name,
                        style = MaterialTheme.typography.titleMedium,
                        color = BochoyColors.Ink,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = bean.roaster.ifEmpty { stringResource(R.string.beans_no_roaster) },
                        style = MaterialTheme.typography.bodyMedium.copy(fontSize = 12.sp),
                        color = BochoyColors.Muted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        if (bean.isFavorite) {
                            SoftBadge(text = stringResource(R.string.beans_unfavorite), warm = true)
                        }
                        if (bean.isFinished) {
                            SoftBadge(text = stringResource(R.string.beans_finished), warm = true)
                        }
                    }
                }
            }
            Spacer(Modifier.height(8.dp))
            // Accessible visible equivalents of the long-press card actions.
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceEvenly,
            ) {
                SummaryAction(
                    icon = Icons.Outlined.Edit,
                    label = stringResource(R.string.action_edit),
                    onClick = { onManageAction(BeanCardAction.Edit) },
                    modifier = Modifier.testTag("bean.detail.edit"),
                )
                SummaryAction(
                    icon = Icons.Outlined.Check,
                    label = stringResource(
                        if (bean.isFinished) R.string.action_reactivate else R.string.action_finish,
                    ),
                    onClick = { onManageAction(BeanCardAction.ToggleFinished) },
                    modifier = Modifier.testTag("bean.detail.finish"),
                )
                SummaryAction(
                    icon = if (bean.isFavorite) Icons.Filled.Favorite else Icons.Outlined.FavoriteBorder,
                    label = stringResource(
                        if (bean.isFavorite) R.string.beans_unfavorite else R.string.beans_favorite,
                    ),
                    tint = if (bean.isFavorite) BochoyColors.AccentDark else BochoyColors.Ink,
                    onClick = { onManageAction(BeanCardAction.ToggleFavorite) },
                    modifier = Modifier.testTag("bean.detail.favorite"),
                )
                SummaryAction(
                    icon = Icons.Outlined.DeleteOutline,
                    label = stringResource(R.string.action_delete),
                    tint = BochoyColors.Danger,
                    onClick = { onManageAction(BeanCardAction.Delete) },
                    modifier = Modifier.testTag("bean.detail.delete"),
                )
            }
        }
    }
}

@Composable
private fun SummaryAction(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    tint: androidx.compose.ui.graphics.Color = BochoyColors.Ink,
) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(8.dp))
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(20.dp))
        Text(text = label, style = MaterialTheme.typography.labelSmall, color = tint)
    }
}

@Composable
fun GrindProfileSummaryCard(
    title: String,
    subtitle: String,
    profile: GrindProfile,
    onClick: (() -> Unit)?,
    onUnlink: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val unlinkLabel = stringResource(R.string.action_unlink)
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .testTag("bean.profile.${profile.id}")
            .semantics {
                customActions = listOf(
                    CustomAccessibilityAction(unlinkLabel) {
                        onUnlink()
                        true
                    },
                )
            },
        color = BochoyColors.Surface,
        shape = RoundedCornerShape(16.dp),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .then(
                    if (onClick != null) {
                        Modifier.clip(RoundedCornerShape(16.dp)).clickable(role = Role.Button, onClick = onClick)
                    } else {
                        Modifier
                    },
                )
                .padding(start = 16.dp, top = 12.dp, bottom = 12.dp, end = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(7.dp)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleMedium.copy(fontSize = 17.sp),
                        color = BochoyColors.Ink,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (profile.steps.size > 1) {
                        SoftBadge(text = stringResource(R.string.profiles_step_count, profile.steps.size))
                    }
                }
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodyMedium.copy(fontSize = 12.sp),
                    color = BochoyColors.Muted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = "${profile.grind} · ${profile.motor} · ${profile.feed}",
                    style = MaterialTheme.typography.bodyMedium.copy(fontSize = 12.sp),
                    color = BochoyColors.Muted,
                )
            }
            IconButton(
                onClick = onUnlink,
                modifier = Modifier.testTag("bean.profile.unlink.${profile.id}"),
            ) {
                Icon(
                    Icons.Outlined.LinkOff,
                    contentDescription = unlinkLabel,
                    tint = BochoyColors.Muted,
                )
            }
            if (onClick != null) {
                Icon(
                    Icons.AutoMirrored.Outlined.KeyboardArrowRight,
                    contentDescription = null,
                    tint = BochoyColors.Muted,
                    modifier = Modifier.padding(end = 6.dp),
                )
            }
        }
    }
}

/** Sheet listing existing unlinked profiles; never creates new profiles (iOS `ProfileLinkPicker`). */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ProfileLinkPickerSheet(
    profiles: List<GrindProfile>,
    drinks: List<Drink>,
    onSelect: (GrindProfile) -> Unit,
    onDismiss: () -> Unit,
) {
    val drinksById = remember(drinks) { drinks.associateBy { it.id } }
    val unnamedDrink = stringResource(R.string.drinks_unnamed)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = BochoyColors.Surface,
        contentColor = BochoyColors.Ink,
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(bottom = 24.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 22.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = stringResource(R.string.beans_link_profile),
                    style = MaterialTheme.typography.titleLarge,
                    color = BochoyColors.Ink,
                )
                Spacer(Modifier.weight(1f))
                TextButton(onClick = onDismiss) {
                    Text(
                        text = stringResource(R.string.action_done),
                        color = BochoyColors.AccentDark,
                    )
                }
            }
            if (profiles.isEmpty()) {
                PrototypeEmptyState(
                    icon = Icons.Outlined.CheckCircle,
                    title = stringResource(R.string.profiles_all_linked_title),
                    description = stringResource(R.string.profiles_all_linked),
                    modifier = Modifier.padding(top = 24.dp),
                )
            } else {
                LazyColumn(
                    modifier = Modifier.fillMaxWidth().heightIn(max = 420.dp),
                    contentPadding = PaddingValues(horizontal = 22.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    items(profiles, key = { it.id }) { profile ->
                        val drinkName = drinksById[profile.drinkId]?.name ?: unnamedDrink
                        Surface(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .clickable(role = Role.Button) { onSelect(profile) }
                                .testTag("bean.linkPicker.${profile.id}"),
                            color = BochoyColors.Background,
                            shape = RoundedCornerShape(12.dp),
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth().heightIn(min = 60.dp).padding(14.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    Text(
                                        text = "$drinkName: ${profile.name}",
                                        style = MaterialTheme.typography.titleMedium,
                                        color = BochoyColors.Ink,
                                    )
                                    Text(
                                        text = "${profile.grind} · ${profile.motor} · ${profile.feed}",
                                        style = MaterialTheme.typography.bodyMedium.copy(fontSize = 12.sp),
                                        color = BochoyColors.Muted,
                                    )
                                }
                                Icon(
                                    Icons.Outlined.Add,
                                    contentDescription = stringResource(R.string.beans_link_profile),
                                    tint = BochoyColors.AccentDark,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
