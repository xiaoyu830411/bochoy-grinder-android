package com.yanglinkui.bochoy.grinder.domain

import java.util.UUID
import kotlin.random.Random

/**
 * Coffee bean metadata and Dial-in ratings.
 *
 * @param id Local entity identity ([UUID]).
 * @param color One of the seven fixed soft palette colors in [BeanPalette.colors].
 * @param photoPath Safe relative filename inside app-private bean photo storage.
 * @param rating Optional overall 1..5 star rating; `null` means unrated.
 * @param acidity Optional taste score 0..5 (0 = unselected).
 * @param sweetness Optional taste score 0..5 (0 = unselected).
 * @param bitterness Optional taste score 0..5 (0 = unselected).
 * @param astringency Optional taste score 0..5 (0 = unselected).
 * @param createdAt Creation timestamp in UTC epoch milliseconds.
 */
data class Bean(
    val id: UUID = UUID.randomUUID(),
    val name: String,
    val roaster: String = "",
    val color: String,
    val photoPath: String? = null,
    val isFinished: Boolean = false,
    val isFavorite: Boolean = false,
    val rating: Int? = null,
    val acidity: Int? = null,
    val sweetness: Int? = null,
    val bitterness: Int? = null,
    val astringency: Int? = null,
    val createdAt: Long = System.currentTimeMillis(),
) {
    init {
        require(name.isNotBlank()) { "Bean name must not be blank" }
    }
}

/** Fixed 7-color soft palette for beans without a photo. Existing bean colors never migrate. */
object BeanPalette {
    val colors: List<String> = listOf(
        "#4a6fa5",
        "#a6533f",
        "#687a2f",
        "#835a96",
        "#337b77",
        "#9a6b1f",
        "#b5526b",
    )

    fun randomColor(random: Random = Random.Default): String = colors[random.nextInt(colors.size)]
}

/** Draft/display state for bean overall + 4 taste dimensions (0 = unselected). */
data class BeanRatingState(
    val overall: Int = 0,
    val acidity: Int = 0,
    val sweetness: Int = 0,
    val bitterness: Int = 0,
    val astringency: Int = 0,
) {
    constructor(bean: Bean) : this(
        overall = bean.rating ?: 0,
        acidity = bean.acidity ?: 0,
        sweetness = bean.sweetness ?: 0,
        bitterness = bean.bitterness ?: 0,
        astringency = bean.astringency ?: 0,
    )

    val canSave: Boolean get() = overall in 1..5
}

object BeanRules {
    /**
     * Active beans before finished beans, and [Bean.createdAt] ascending within each group.
     * Kotlin's `sortedWith` is stable, preserving input order for identical timestamps.
     */
    fun sorted(beans: List<Bean>): List<Bean> =
        beans.sortedWith(compareBy<Bean> { it.isFinished }.thenBy { it.createdAt })

    /**
     * Case-insensitive substring search across bean name, roaster, and names of drinks
     * linked to the bean through any grind profile. Blank/whitespace queries return [beans].
     */
    fun search(
        beans: List<Bean>,
        query: String,
        profiles: List<GrindProfile> = emptyList(),
        drinks: List<Drink> = emptyList(),
    ): List<Bean> {
        val needle = query.trim()
        if (needle.isEmpty()) return beans
        val drinksById = drinks.associateBy { it.id }
        val drinkNamesByBeanId = HashMap<UUID, MutableList<String>>()
        for (profile in profiles) {
            val drinkName = profile.drinkId?.let { drinksById[it]?.name } ?: continue
            for (beanId in profile.beanIds) {
                drinkNamesByBeanId.getOrPut(beanId) { mutableListOf() }.add(drinkName)
            }
        }
        return beans.filter { bean ->
            bean.name.contains(needle, ignoreCase = true) ||
                bean.roaster.contains(needle, ignoreCase = true) ||
                drinkNamesByBeanId[bean.id]?.any { it.contains(needle, ignoreCase = true) } == true
        }
    }

    fun requireValidOverall(rating: Int?) {
        if (rating != null && rating !in 1..5) {
            throw DomainValidationException(DomainError.InvalidRating, "rating must be in 1..5")
        }
    }

    fun requireValidTasteScore(score: Int?) {
        if (score != null && score !in 0..5) {
            throw DomainValidationException(DomainError.InvalidRating, "taste score must be in 0..5")
        }
    }
}

/** Stable two-column masonry geometry ported from the prototype. */
object BeanMasonryLayout {
    private val prototypePhotoRatios = doubleArrayOf(0.82, 1.08, 0.72, 0.96, 0.78, 1.16)
    private const val PHOTO_HEIGHT_SCALE = 0.92

    fun photoAspectRatio(at: Int): Double {
        require(at >= 0) { "index must be >= 0" }
        return prototypePhotoRatios[at % prototypePhotoRatios.size] * PHOTO_HEIGHT_SCALE
    }

    /** Returns `[[0, 2, 4, ...], [1, 3, 5, ...]]` capped at [count] items. */
    fun columnIndices(count: Int): List<List<Int>> {
        val columns = listOf(mutableListOf<Int>(), mutableListOf<Int>())
        for (index in 0 until count.coerceAtLeast(0)) {
            columns[index % 2].add(index)
        }
        return columns
    }

    fun <T> distribute(items: List<T>): List<List<T>> =
        columnIndices(items.size).map { indices -> indices.map { items[it] } }
}
