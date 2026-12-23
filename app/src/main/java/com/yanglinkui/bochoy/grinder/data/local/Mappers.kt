package com.yanglinkui.bochoy.grinder.data.local

import com.yanglinkui.bochoy.grinder.data.local.entity.BeanEntity
import com.yanglinkui.bochoy.grinder.data.local.entity.DrinkEntity
import com.yanglinkui.bochoy.grinder.data.local.entity.GrindProfileEntity
import com.yanglinkui.bochoy.grinder.data.local.entity.GrindRecordEntity
import com.yanglinkui.bochoy.grinder.data.local.entity.GrinderEntity
import com.yanglinkui.bochoy.grinder.domain.Bean
import com.yanglinkui.bochoy.grinder.domain.BeanLinks
import com.yanglinkui.bochoy.grinder.domain.Drink
import com.yanglinkui.bochoy.grinder.domain.DrinkDefaultImage
import com.yanglinkui.bochoy.grinder.domain.GrindProfile
import com.yanglinkui.bochoy.grinder.domain.GrindRecord
import com.yanglinkui.bochoy.grinder.domain.GrindStepPlan
import com.yanglinkui.bochoy.grinder.domain.Grinder
import java.util.UUID

fun DrinkEntity.toDomain(): Drink = Drink(
    id = UUID.fromString(id),
    name = name,
    sortOrder = sortOrder,
    bundledIcon = DrinkDefaultImage.fromRawId(bundledIconId),
    customIconPath = customIconPath,
)

fun Drink.toEntity(): DrinkEntity = DrinkEntity(
    id = id.toString(),
    name = name,
    sortOrder = sortOrder,
    bundledIconId = bundledIcon?.rawId,
    customIconPath = customIconPath,
)

fun BeanEntity.toDomain(): Bean = Bean(
    id = UUID.fromString(id),
    name = name,
    roaster = roaster,
    color = color,
    photoPath = photoPath,
    isFinished = isFinished,
    isFavorite = isFavorite,
    rating = rating,
    acidity = acidity,
    sweetness = sweetness,
    bitterness = bitterness,
    astringency = astringency,
    createdAt = createdAt,
)

fun Bean.toEntity(): BeanEntity = BeanEntity(
    id = id.toString(),
    name = name,
    roaster = roaster,
    color = color,
    photoPath = photoPath,
    isFinished = isFinished,
    isFavorite = isFavorite,
    rating = rating,
    acidity = acidity,
    sweetness = sweetness,
    bitterness = bitterness,
    astringency = astringency,
    createdAt = createdAt,
)

fun GrindProfileEntity.toDomain(): GrindProfile = GrindProfile(
    id = UUID.fromString(id),
    name = name,
    drinkId = drinkId?.let { UUID.fromString(it) },
    beanIds = BeanLinks.dedupe(beanIds),
    grinderId = grinderId?.let { UUID.fromString(it) },
    steps = steps,
    createdAt = createdAt,
)

fun GrindProfile.toEntity(): GrindProfileEntity {
    val plan = GrindStepPlan.of(steps)
    return GrindProfileEntity(
        id = id.toString(),
        name = name,
        drinkId = drinkId?.toString(),
        beanIds = BeanLinks.dedupe(beanIds),
        grinderId = grinderId?.toString(),
        steps = plan.steps,
        createdAt = createdAt,
    )
}

fun GrinderEntity.toDomain(): Grinder = Grinder(
    id = UUID.fromString(id),
    transportAddress = transportAddress,
    name = name,
    createdAt = createdAt,
    isDefault = isDefault,
)

fun Grinder.toEntity(): GrinderEntity = GrinderEntity(
    id = id.toString(),
    transportAddress = transportAddress,
    name = name,
    createdAt = createdAt,
    isDefault = isDefault,
)

fun GrindRecordEntity.toDomain(): GrindRecord = GrindRecord(
    id = UUID.fromString(id),
    origin = origin,
    manuallyStopped = manuallyStopped,
    startedAt = startedAt,
    endedAt = endedAt,
    runStatus = runStatus,
    plannedStepCount = plannedStepCount,
    stepSnapshots = stepSnapshots,
    configId = configId?.let { UUID.fromString(it) },
    configName = configName,
    drinkName = drinkName,
    beanIds = beanIds,
    beanNames = beanNames,
    grinderName = grinderName,
    grind = grind,
    motor = motor,
    feed = feed,
    beanWeight = beanWeight,
    groundWeight = groundWeight,
    temperature = temperature,
    humidity = humidity,
    liquidWeight = liquidWeight,
    brewTime = brewTime,
    rating = rating,
    notes = notes,
    pending = pending,
)

fun GrindRecord.toEntity(): GrindRecordEntity = GrindRecordEntity(
    id = id.toString(),
    origin = origin,
    manuallyStopped = manuallyStopped,
    startedAt = startedAt,
    endedAt = endedAt,
    runStatus = runStatus,
    plannedStepCount = plannedStepCount,
    stepSnapshots = stepSnapshots,
    configId = configId?.toString(),
    configName = configName,
    drinkName = drinkName,
    beanIds = BeanLinks.dedupe(beanIds),
    beanNames = beanNames,
    grinderName = grinderName,
    grind = grind,
    motor = motor,
    feed = feed,
    beanWeight = beanWeight,
    groundWeight = groundWeight,
    temperature = temperature,
    humidity = humidity,
    liquidWeight = liquidWeight,
    brewTime = brewTime,
    rating = rating,
    notes = notes,
    pending = pending,
)
