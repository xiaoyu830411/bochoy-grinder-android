package com.yanglinkui.bochoy.grinder.domain

import java.util.Locale
import java.util.UUID
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * The 12 bundled default drink images.
 *
 * [rawId] matches the frozen iOS `DrinkDefaultImage.rawValue` and maps 1:1 to the Android
 * drawable asset named `drink_<rawId with '-' replaced by '_'>`. Resource lookup (`R.drawable`)
 * is intentionally left to the UI layer.
 */
@Serializable
enum class DrinkDefaultImage(@SerialName("rawId") val rawId: String) {
    @SerialName("iced-americano") icedAmericano("iced-americano"),
    @SerialName("iced-latte") icedLatte("iced-latte"),
    @SerialName("iced-lemon-tea") icedLemonTea("iced-lemon-tea"),
    @SerialName("flat-white") flatWhite("flat-white"),
    @SerialName("caramel-macchiato") caramelMacchiato("caramel-macchiato"),
    @SerialName("cappuccino") cappuccino("cappuccino"),
    @SerialName("cold-brew") coldBrew("cold-brew"),
    @SerialName("mocha") mocha("mocha"),
    @SerialName("latte") latte("latte"),
    @SerialName("hot-americano") hotAmericano("hot-americano"),
    @SerialName("espresso") espresso("espresso"),
    @SerialName("bubble-milk-tea") bubbleMilkTea("bubble-milk-tea"),
    ;

    /** Android drawable resource name (without extension) for UI lookup. */
    val drawableName: String get() = "drink_" + rawId.replace('-', '_')

    companion object {
        private val aliasTable: Map<String, DrinkDefaultImage> by lazy {
            buildMap {
                putAll(
                    icedAmericano,
                    "冰美式咖啡", "冰美式", "iced americano",
                )
                putAll(icedLatte, "冰拿铁", "iced latte")
                putAll(icedLemonTea, "冰柠红茶", "iced lemon tea")
                putAll(flatWhite, "馥芮白", "flat white")
                putAll(caramelMacchiato, "焦糖玛奇朵", "caramel macchiato")
                putAll(cappuccino, "卡布奇诺", "cappuccino")
                putAll(coldBrew, "冷萃咖啡", "冷萃", "cold brew")
                putAll(mocha, "摩卡咖啡", "摩卡", "mocha")
                putAll(latte, "拿铁咖啡", "拿铁", "latte")
                putAll(hotAmericano, "热美式咖啡", "热美式", "hot americano")
                putAll(espresso, "意式浓缩咖啡", "意式浓缩", "espresso")
                putAll(bubbleMilkTea, "珍珠奶茶", "bubble milk tea")
            }
        }

        private fun MutableMap<String, DrinkDefaultImage>.putAll(
            image: DrinkDefaultImage,
            vararg aliases: String,
        ) {
            aliases.forEach { alias -> put(alias, image) }
        }

        fun fromRawId(rawId: String?): DrinkDefaultImage? =
            rawId?.let { id -> entries.firstOrNull { it.rawId == id } }

        /**
         * Exact alias match after trimming surrounding whitespace.
         * English matching ignores letter case; partial or decorated names never match.
         */
        fun matching(name: String): DrinkDefaultImage? =
            aliasTable[name.trim().lowercase(Locale.ROOT)]
    }
}

/** Resolved drink image; `null` means the UI should render its fallback icon. */
@Serializable
sealed interface DrinkIcon {
    @Serializable
    @SerialName("bundled")
    data class Bundled(val image: DrinkDefaultImage) : DrinkIcon

    @Serializable
    @SerialName("custom")
    data class Custom(val path: String) : DrinkIcon
}

/**
 * Form-level image draft. Only an explicit save of the drink persists [PendingCustom] bytes
 * to [PhotoStore]-managed app-private storage or updates the drink row.
 */
sealed interface DrinkIconDraft {
    data object Automatic : DrinkIconDraft
    data class Bundled(val image: DrinkDefaultImage) : DrinkIconDraft
    data class Custom(val path: String) : DrinkIconDraft
    class PendingCustom(val bytes: ByteArray) : DrinkIconDraft {
        override fun equals(other: Any?): Boolean =
            other is PendingCustom && bytes.contentEquals(other.bytes)

        override fun hashCode(): Int = bytes.contentHashCode()
    }

    fun resolveFor(name: String): DrinkIcon? = when (this) {
        Automatic -> DrinkDefaultImage.matching(name)?.let { DrinkIcon.Bundled(it) }
        is Bundled -> DrinkIcon.Bundled(image)
        is Custom -> DrinkIcon.Custom(path)
        is PendingCustom -> null
    }
}

/**
 * A user-defined coffee drink that groups grind profiles.
 *
 * @param id Local entity identity ([UUID]); never a BLE identifier.
 * @param name Trimmed display name. Exact case-sensitive uniqueness across drinks is enforced
 *   by the repository on create/rename, excluding the drink being edited.
 * @param sortOrder Zero-based position in the user's drink list.
 * @param bundledIcon Explicitly selected bundled image; `null` means automatic name matching.
 * @param customIconPath Safe relative filename inside app-private drink photo storage.
 */
data class Drink(
    val id: UUID = UUID.randomUUID(),
    val name: String,
    val sortOrder: Int = 0,
    val bundledIcon: DrinkDefaultImage? = null,
    val customIconPath: String? = null,
) {
    init {
        require(name.isNotBlank()) { "Drink name must not be blank" }
        require(sortOrder >= 0) { "sortOrder must be >= 0" }
    }

    /**
     * Custom image wins over an explicitly bundled image, which wins over automatic
     * name matching. Automatic matching re-evaluates whenever [name] changes.
     */
    val icon: DrinkIcon?
        get() = when {
            customIconPath != null -> DrinkIcon.Custom(customIconPath)
            bundledIcon != null -> DrinkIcon.Bundled(bundledIcon)
            else -> DrinkDefaultImage.matching(name)?.let { DrinkIcon.Bundled(it) }
        }
}

/** Mutable form draft for creating or editing a drink; nothing is persisted until save. */
class DrinkFormState(drink: Drink?) {
    var name: String = drink?.name.orEmpty()
    var iconDraft: DrinkIconDraft = when {
        drink?.customIconPath != null -> DrinkIconDraft.Custom(drink.customIconPath)
        drink?.bundledIcon != null -> DrinkIconDraft.Bundled(drink.bundledIcon)
        else -> DrinkIconDraft.Automatic
    }

    val trimmedName: String get() = name.trim()
    val canSave: Boolean get() = trimmedName.isNotEmpty()

    fun resolvedIcon(): DrinkIcon? = iconDraft.resolveFor(trimmedName)
}

/** Fallback icon categories matching the prototype when no bundled or custom image exists. */
enum class DrinkFallbackIcon { coffee, cupSoda, glassWater }

fun drinkFallbackIcon(name: String, index: Int): DrinkFallbackIcon = when {
    "手冲" in name -> DrinkFallbackIcon.glassWater
    "美式" in name -> DrinkFallbackIcon.cupSoda
    index % 2 == 0 -> DrinkFallbackIcon.coffee
    else -> DrinkFallbackIcon.cupSoda
}

object DrinkRules {
    fun normalizeName(raw: String): String = NameRules.requireTrimmedName(raw)

    /** Exact case-sensitive uniqueness check on trimmed names, excluding [excludingId]. */
    fun isNameTaken(
        drinks: List<Drink>,
        candidate: String,
        excludingId: UUID? = null,
    ): Boolean {
        val trimmed = candidate.trim()
        return drinks.any { drink -> drink.id != excludingId && drink.name.trim() == trimmed }
    }

    /** Returns a new sort-order list after moving [fromIndex] to [toIndex]. */
    fun reorderedIds(currentIds: List<UUID>, fromIndex: Int, toIndex: Int): List<UUID> {
        if (fromIndex !in currentIds.indices) return currentIds
        val destination = toIndex.coerceIn(0, currentIds.lastIndex)
        if (fromIndex == destination) return currentIds
        val mutable = currentIds.toMutableList()
        val item = mutable.removeAt(fromIndex)
        mutable.add(destination, item)
        return mutable
    }
}
