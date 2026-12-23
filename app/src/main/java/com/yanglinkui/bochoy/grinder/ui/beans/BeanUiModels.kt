package com.yanglinkui.bochoy.grinder.ui.beans

import com.yanglinkui.bochoy.grinder.domain.Bean
import com.yanglinkui.bochoy.grinder.domain.BeanMasonryLayout
import com.yanglinkui.bochoy.grinder.domain.BeanPalette
import com.yanglinkui.bochoy.grinder.domain.BeanRatingState
import com.yanglinkui.bochoy.grinder.domain.BeanRules
import com.yanglinkui.bochoy.grinder.domain.Drink
import com.yanglinkui.bochoy.grinder.domain.GrindProfile
import java.util.UUID

/** Long-press / accessible management actions on a bean card (iOS `BeanCardActions`). */
enum class BeanCardAction {
    Edit,
    ToggleFinished,
    ToggleFavorite,
    Delete,
}

/** Taste dimensions rated 1..5 (0 = unselected) on the bean rating screen. */
enum class BeanTasteDimension {
    Acidity,
    Sweetness,
    Bitterness,
    Astringency,
}

/**
 * Short label printed on the illustrated coffee bag when a bean has no photo.
 * Matches iOS `bean.name.components(separatedBy: " · ").first ?? bean.name`.
 */
fun beanBagLabel(name: String): String =
    name.split(" · ").firstOrNull()?.takeIf { it.isNotEmpty() } ?: name

/**
 * Parses `#RRGGBB` or `#AARRGGBB` into an ARGB color `Long` without Android framework calls,
 * so color fallback logic is unit-testable on the JVM.
 */
fun parseBeanColorArgb(hex: String, fallbackArgb: Long = 0xFF4A6FA5): Long {
    val cleaned = hex.trim().removePrefix("#")
    if (cleaned.length != 6 && cleaned.length != 8) return fallbackArgb
    if (!cleaned.all { it.isDigit() || it.lowercaseChar() in 'a'..'f' }) return fallbackArgb
    val value = cleaned.toLongOrNull(16) ?: return fallbackArgb
    return if (cleaned.length == 6) (0xFF000000L or value) else value
}

/** Immutable item model for the two-column staggered bean grid. */
data class BeanCardItem(
    val bean: Bean,
    val index: Int,
    val profileCount: Int,
    val photoAspectRatio: Float,
    val bagLabel: String,
) {
    val id: UUID get() = bean.id
}

/**
 * Applies iOS bean sorting (active first, then [Bean.createdAt] ascending) and case-insensitive
 * search across bean name, roaster, and associated drink names, then assigns staggered card art
 * aspect ratios and per-bean linked profile counts.
 */
fun buildBeanCardItems(
    beans: List<Bean>,
    profiles: List<GrindProfile>,
    drinks: List<Drink>,
    query: String,
): List<BeanCardItem> {
    val visible = BeanRules.search(BeanRules.sorted(beans), query, profiles, drinks)
    val counts = HashMap<UUID, Int>()
    for (profile in profiles) {
        for (beanId in profile.beanIds.distinct()) {
            counts[beanId] = (counts[beanId] ?: 0) + 1
        }
    }
    return visible.mapIndexed { index, bean ->
        BeanCardItem(
            bean = bean,
            index = index,
            profileCount = counts[bean.id] ?: 0,
            photoAspectRatio = BeanMasonryLayout.photoAspectRatio(index).toFloat(),
            bagLabel = beanBagLabel(bean.name),
        )
    }
}

/** Draft state for both New Bean and Edit Bean sheets; nothing persists until explicit save. */
data class BeanFormDraft(
    val name: String = "",
    val roaster: String = "",
    val color: String = BeanPalette.randomColor(),
    val isFinished: Boolean = false,
    val photoBytes: ByteArray? = null,
    val clearExistingPhoto: Boolean = false,
) {
    val trimmedName: String get() = name.trim()
    val trimmedRoaster: String get() = roaster.trim()
    val canSave: Boolean get() = trimmedName.isNotEmpty()
    val hasPendingPhoto: Boolean get() = photoBytes != null

    fun withPickedPhoto(bytes: ByteArray): BeanFormDraft =
        copy(photoBytes = bytes, clearExistingPhoto = false)

    fun withClearedPhoto(): BeanFormDraft =
        copy(photoBytes = null, clearExistingPhoto = true)

    /** Resets the draft for the next new bean with a freshly chosen palette color (iOS `BeanFormState`). */
    fun reset(newColor: String = BeanPalette.randomColor()): BeanFormDraft =
        BeanFormDraft(color = newColor)

    override fun equals(other: Any?): Boolean =
        other is BeanFormDraft &&
            name == other.name &&
            roaster == other.roaster &&
            color == other.color &&
            isFinished == other.isFinished &&
            clearExistingPhoto == other.clearExistingPhoto &&
            (photoBytes === other.photoBytes ||
                (photoBytes != null && other.photoBytes != null && photoBytes.contentEquals(other.photoBytes)))

    override fun hashCode(): Int {
        var result = name.hashCode()
        result = 31 * result + roaster.hashCode()
        result = 31 * result + color.hashCode()
        result = 31 * result + isFinished.hashCode()
        result = 31 * result + (photoBytes?.contentHashCode() ?: 0)
        result = 31 * result + clearExistingPhoto.hashCode()
        return result
    }

    companion object {
        fun from(bean: Bean): BeanFormDraft = BeanFormDraft(
            name = bean.name,
            roaster = bean.roaster,
            color = bean.color,
            isFinished = bean.isFinished,
        )
    }
}

/** Editable overall + four taste dimensions for the bean rating screen. */
data class BeanRatingDraft(
    val overall: Int = 0,
    val acidity: Int = 0,
    val sweetness: Int = 0,
    val bitterness: Int = 0,
    val astringency: Int = 0,
) {
    val canSave: Boolean get() = overall in 1..5

    fun selectOverall(star: Int): BeanRatingDraft =
        if (star in 1..5) copy(overall = star) else this

    fun selectTaste(dimension: BeanTasteDimension, score: Int): BeanRatingDraft {
        if (score !in 1..5) return this
        return when (dimension) {
            BeanTasteDimension.Acidity -> copy(acidity = score)
            BeanTasteDimension.Sweetness -> copy(sweetness = score)
            BeanTasteDimension.Bitterness -> copy(bitterness = score)
            BeanTasteDimension.Astringency -> copy(astringency = score)
        }
    }

    fun scoreOf(dimension: BeanTasteDimension): Int = when (dimension) {
        BeanTasteDimension.Acidity -> acidity
        BeanTasteDimension.Sweetness -> sweetness
        BeanTasteDimension.Bitterness -> bitterness
        BeanTasteDimension.Astringency -> astringency
    }

    fun toRatingState(): BeanRatingState? =
        if (!canSave) null
        else BeanRatingState(overall, acidity, sweetness, bitterness, astringency)

    companion object {
        fun from(bean: Bean): BeanRatingDraft {
            val state = BeanRatingState(bean)
            return BeanRatingDraft(
                overall = state.overall,
                acidity = state.acidity,
                sweetness = state.sweetness,
                bitterness = state.bitterness,
                astringency = state.astringency,
            )
        }
    }
}
