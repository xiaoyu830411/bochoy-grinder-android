package com.yanglinkui.bochoy.grinder.data

import androidx.room.withTransaction
import com.yanglinkui.bochoy.grinder.connection.GrinderConnectionRepository
import com.yanglinkui.bochoy.grinder.data.local.BochoyDatabase
import com.yanglinkui.bochoy.grinder.data.local.toDomain
import com.yanglinkui.bochoy.grinder.data.local.toEntity
import com.yanglinkui.bochoy.grinder.data.photo.PhotoStore
import com.yanglinkui.bochoy.grinder.domain.Bean
import com.yanglinkui.bochoy.grinder.domain.BeanLinks
import com.yanglinkui.bochoy.grinder.domain.BeanPalette
import com.yanglinkui.bochoy.grinder.domain.BeanRatingState
import com.yanglinkui.bochoy.grinder.domain.BeanRules
import com.yanglinkui.bochoy.grinder.domain.DomainError
import com.yanglinkui.bochoy.grinder.domain.DomainValidationException
import com.yanglinkui.bochoy.grinder.domain.Drink
import com.yanglinkui.bochoy.grinder.domain.DrinkIconDraft
import com.yanglinkui.bochoy.grinder.domain.DrinkRules
import com.yanglinkui.bochoy.grinder.domain.GrindParameters
import com.yanglinkui.bochoy.grinder.domain.GrindProfile
import com.yanglinkui.bochoy.grinder.domain.GrindRecord
import com.yanglinkui.bochoy.grinder.domain.GrindStep
import com.yanglinkui.bochoy.grinder.domain.GrindStepPlan
import com.yanglinkui.bochoy.grinder.domain.Grinder
import com.yanglinkui.bochoy.grinder.domain.GrinderRules
import com.yanglinkui.bochoy.grinder.domain.NameRules
import com.yanglinkui.bochoy.grinder.domain.NewProfileDraft
import com.yanglinkui.bochoy.grinder.domain.RecordCurrency
import com.yanglinkui.bochoy.grinder.domain.RecordFactory
import com.yanglinkui.bochoy.grinder.domain.RunStatus
import com.yanglinkui.bochoy.grinder.domain.RunStepSnapshot
import com.yanglinkui.bochoy.grinder.domain.SessionSummary
import java.util.UUID
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext

/**
 * Single write facade and Flow query surface for the local library.
 *
 * - All writes run off the main thread on [ioDispatcher].
 * - Multi-entity writes (drink cascade delete, bean unlink + delete, grinder unbind,
 *   drink reorder) run inside Room transactions.
 * - History [GrindRecord]s are snapshot-only and are never deleted or rewritten when
 *   drinks, beans, profiles, or grinders are removed.
 */
class LibraryRepository(
    private val db: BochoyDatabase,
    private val photoStore: PhotoStore,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) : GrinderConnectionRepository {
    private val drinkDao get() = db.drinkDao()
    private val beanDao get() = db.beanDao()
    private val profileDao get() = db.grindProfileDao()
    private val grinderDao get() = db.grinderDao()
    private val recordDao get() = db.grindRecordDao()

    // region Flow queries

    val drinks: Flow<List<Drink>> =
        drinkDao.observeAll().map { rows -> rows.map { it.toDomain() } }.flowOn(ioDispatcher)

    val beans: Flow<List<Bean>> =
        beanDao.observeAll().map { rows -> BeanRules.sorted(rows.map { it.toDomain() }) }
            .flowOn(ioDispatcher)

    val profiles: Flow<List<GrindProfile>> =
        profileDao.observeAll().map { rows -> rows.map { it.toDomain() } }.flowOn(ioDispatcher)

    override val grinders: Flow<List<Grinder>> =
        grinderDao.observeAll().map { rows -> rows.map { it.toDomain() } }.flowOn(ioDispatcher)

    val records: Flow<List<GrindRecord>> =
        recordDao.observeAll().map { rows -> rows.map { it.toDomain() } }.flowOn(ioDispatcher)

    val pendingRecords: Flow<List<GrindRecord>> =
        recordDao.observePending().map { rows -> rows.map { it.toDomain() } }.flowOn(ioDispatcher)

    val currentRecordIds: Flow<Set<UUID>> =
        records.map { RecordCurrency.currentIds(it) }.flowOn(ioDispatcher)

    fun profilesForDrink(drinkId: UUID): Flow<List<GrindProfile>> =
        profileDao.observeForDrink(drinkId.toString())
            .map { rows -> rows.map { it.toDomain() } }
            .flowOn(ioDispatcher)

    fun searchBeans(query: String): Flow<List<Bean>> =
        combine(beans, profiles, drinks) { beanList, profileList, drinkList ->
            BeanRules.search(beanList, query, profileList, drinkList)
        }.flowOn(ioDispatcher)

    // endregion

    // region One-shot reads

    suspend fun getDrinks(): List<Drink> = withContext(ioDispatcher) {
        drinkDao.getAll().map { it.toDomain() }
    }

    suspend fun getDrink(id: UUID): Drink? = withContext(ioDispatcher) {
        drinkDao.getById(id.toString())?.toDomain()
    }

    suspend fun getBeans(): List<Bean> = withContext(ioDispatcher) {
        BeanRules.sorted(beanDao.getAll().map { it.toDomain() })
    }

    suspend fun getBean(id: UUID): Bean? = withContext(ioDispatcher) {
        beanDao.getById(id.toString())?.toDomain()
    }

    suspend fun getProfiles(): List<GrindProfile> = withContext(ioDispatcher) {
        profileDao.getAll().map { it.toDomain() }
    }

    suspend fun getProfilesForDrink(drinkId: UUID): List<GrindProfile> = withContext(ioDispatcher) {
        profileDao.getForDrink(drinkId.toString()).map { it.toDomain() }
    }

    suspend fun getProfile(id: UUID): GrindProfile? = withContext(ioDispatcher) {
        profileDao.getById(id.toString())?.toDomain()
    }

    suspend fun getGrinders(): List<Grinder> = withContext(ioDispatcher) {
        grinderDao.getAll().map { it.toDomain() }
    }

    override suspend fun getGrinder(id: UUID): Grinder? = withContext(ioDispatcher) {
        grinderDao.getById(id.toString())?.toDomain()
    }

    override suspend fun getDefaultGrinder(): Grinder? = withContext(ioDispatcher) {
        grinderDao.getDefault()?.toDomain()
    }

    override suspend fun getGrinderByTransportAddress(address: String): Grinder? = withContext(ioDispatcher) {
        grinderDao.getByTransportAddress(address.trim())?.toDomain()
    }

    suspend fun getRecords(): List<GrindRecord> = withContext(ioDispatcher) {
        recordDao.getAll().map { it.toDomain() }
    }

    suspend fun getRecord(id: UUID): GrindRecord? = withContext(ioDispatcher) {
        recordDao.getById(id.toString())?.toDomain()
    }

    suspend fun drinkNameExists(name: String, excludingId: UUID? = null): Boolean =
        withContext(ioDispatcher) {
            DrinkRules.isNameTaken(getDrinks(), name, excludingId)
        }

    /** Builds a snapshot context from current library rows (bean names follow link order). */
    override suspend fun buildConfigContext(
        profile: GrindProfile,
        grinderName: String?,
    ): RecordFactory.ConfigContext = withContext(ioDispatcher) {
        val drinkName = profile.drinkId?.let { drinkDao.getById(it.toString())?.name }
        val beansById = beanDao.getAll().associateBy { it.id }
        val resolvedGrinderName = grinderName ?: profile.grinderId?.let {
            grinderDao.getById(it.toString())?.name
        }
        RecordFactory.ConfigContext(
            configId = profile.id,
            configName = profile.name,
            drinkName = drinkName,
            beanIds = profile.beanIds,
            beanNames = profile.beanIds.mapNotNull { beansById[it.toString()]?.name },
            grinderName = resolvedGrinderName,
            referenceDoseGrams = profile.doseGrams,
        )
    }

    // endregion

    // region Drink writes

    suspend fun addDrink(
        name: String,
        iconDraft: DrinkIconDraft = DrinkIconDraft.Automatic,
    ): Drink = withContext(ioDispatcher) {
        val trimmed = DrinkRules.normalizeName(name)
        var savedPhotoPath: String? = null
        try {
            db.withTransaction {
                if (DrinkRules.isNameTaken(getDrinks(), trimmed)) {
                    throw DomainValidationException(
                        DomainError.DuplicateDrinkName,
                        "Drink '$trimmed' already exists",
                    )
                }
                val draft = Drink(
                    name = trimmed,
                    sortOrder = drinkDao.maxSortOrder() + 1,
                )
                val withIcon = applyDrinkIconDraft(draft, iconDraft)
                savedPhotoPath = withIcon.customIconPath.takeIf { iconDraft is DrinkIconDraft.PendingCustom }
                drinkDao.insert(withIcon.toEntity())
                withIcon
            }
        } catch (e: Exception) {
            savedPhotoPath?.let { photoStore.deleteDrinkPhoto(it) }
            throw e
        }
    }

    suspend fun updateDrink(
        id: UUID,
        name: String,
        iconDraft: DrinkIconDraft,
    ): Drink = withContext(ioDispatcher) {
        val trimmed = DrinkRules.normalizeName(name)
        var unusedCustomPath: String? = null
        var previousCustomPath: String? = null
        var savedPhotoPath: String? = null
        val updated = try {
            db.withTransaction {
                val existing = drinkDao.getById(id.toString())?.toDomain()
                    ?: throw DomainValidationException(DomainError.MissingReference, "Drink $id not found")
                if (DrinkRules.isNameTaken(getDrinks(), trimmed, excludingId = id)) {
                    throw DomainValidationException(
                        DomainError.DuplicateDrinkName,
                        "Drink '$trimmed' already exists",
                    )
                }
                val previousCustom = existing.customIconPath
                previousCustomPath = previousCustom
                val next = applyDrinkIconDraft(existing.copy(name = trimmed), iconDraft)
                savedPhotoPath = next.customIconPath.takeIf {
                    iconDraft is DrinkIconDraft.PendingCustom && previousCustom == null
                }
                unusedCustomPath = when (iconDraft) {
                    is DrinkIconDraft.Custom -> null
                    is DrinkIconDraft.PendingCustom ->
                        previousCustom?.takeIf { it != next.customIconPath }
                    DrinkIconDraft.Automatic, is DrinkIconDraft.Bundled -> previousCustom
                }
                drinkDao.update(next.toEntity())
                next
            }
        } catch (e: Exception) {
            if (savedPhotoPath != null && previousCustomPath == null) {
                photoStore.deleteDrinkPhoto(savedPhotoPath)
            }
            throw e
        }
        if (unusedCustomPath != null) {
            photoStore.deleteDrinkPhoto(unusedCustomPath)
        }
        updated
    }

    suspend fun renameDrink(id: UUID, newName: String): Drink = withContext(ioDispatcher) {
        val existing = getDrink(id)
            ?: throw DomainValidationException(DomainError.MissingReference, "Drink $id not found")
        val draft = when {
            existing.customIconPath != null -> DrinkIconDraft.Custom(existing.customIconPath)
            existing.bundledIcon != null -> DrinkIconDraft.Bundled(existing.bundledIcon)
            else -> DrinkIconDraft.Automatic
        }
        updateDrink(id, newName, draft)
    }

    suspend fun applyDrinkOrder(orderedIds: List<UUID>): Unit = withContext(ioDispatcher) {
        db.withTransaction {
            val existingIds = drinkDao.getAll().mapTo(HashSet()) { it.id }
            orderedIds.forEachIndexed { index, id ->
                if (id.toString() in existingIds) {
                    drinkDao.updateSortOrder(id.toString(), index)
                }
            }
        }
    }

    suspend fun moveDrink(id: UUID, toIndex: Int): Unit = withContext(ioDispatcher) {
        db.withTransaction {
            val current = drinkDao.getAll()
            val fromIndex = current.indexOfFirst { it.id == id.toString() }
            if (fromIndex < 0) return@withTransaction
            val reordered = DrinkRules.reorderedIds(
                current.map { UUID.fromString(it.id) },
                fromIndex,
                toIndex,
            )
            reordered.forEachIndexed { index, rowId ->
                drinkDao.updateSortOrder(rowId.toString(), index)
            }
        }
    }

    /** Deletes a drink and cascades its profiles; preserves history records and removes custom image. */
    suspend fun deleteDrink(id: UUID): Unit = withContext(ioDispatcher) {
        val customPath = db.withTransaction {
            val existing = drinkDao.getById(id.toString())?.toDomain() ?: return@withTransaction null
            profileDao.deleteForDrink(id.toString())
            drinkDao.deleteById(id.toString())
            existing.customIconPath
        }
        photoStore.deleteDrinkPhoto(customPath)
    }

    private suspend fun applyDrinkIconDraft(drink: Drink, draft: DrinkIconDraft): Drink =
        when (draft) {
            DrinkIconDraft.Automatic -> drink.copy(bundledIcon = null, customIconPath = null)
            is DrinkIconDraft.Bundled -> drink.copy(bundledIcon = draft.image, customIconPath = null)
            is DrinkIconDraft.Custom -> drink.copy(bundledIcon = null, customIconPath = draft.path)
            is DrinkIconDraft.PendingCustom -> {
                val filename = photoStore.saveDrinkPhoto(drink.id, draft.bytes)
                drink.copy(bundledIcon = null, customIconPath = filename)
            }
        }

    // endregion

    // region Bean writes

    suspend fun addBean(
        name: String,
        roaster: String = "",
        color: String? = null,
        photoBytes: ByteArray? = null,
    ): Bean = withContext(ioDispatcher) {
        val trimmed = NameRules.requireTrimmedName(name)
        val bean = Bean(
            name = trimmed,
            roaster = roaster.trim(),
            color = color ?: BeanPalette.randomColor(),
        )
        beanDao.insert(bean.toEntity())
        if (photoBytes != null) {
            try {
                return@withContext updateBeanPhoto(bean.id, photoBytes)
            } catch (e: Exception) {
                beanDao.deleteById(bean.id.toString())
                throw e
            }
        }
        bean
    }

    suspend fun updateBean(
        id: UUID,
        name: String,
        roaster: String,
        isFinished: Boolean,
    ): Bean = withContext(ioDispatcher) {
        val existing = requireBean(id)
        val updated = existing.copy(
            name = NameRules.requireTrimmedName(name),
            roaster = roaster.trim(),
            isFinished = isFinished,
        )
        beanDao.update(updated.toEntity())
        updated
    }

    /** Atomically replaces the bean's JPEG file and updates its photo path. */
    suspend fun updateBeanPhoto(id: UUID, data: ByteArray): Bean = withContext(ioDispatcher) {
        val existing = requireBean(id)
        val filename = photoStore.saveBeanPhoto(id, data)
        val updated = existing.copy(photoPath = filename)
        beanDao.update(updated.toEntity())
        updated
    }

    suspend fun clearBeanPhoto(id: UUID): Bean = withContext(ioDispatcher) {
        val existing = requireBean(id)
        val updated = existing.copy(photoPath = null)
        beanDao.update(updated.toEntity())
        photoStore.deleteBeanPhoto(existing.photoPath)
        photoStore.deleteBeanPhoto(PhotoStore.filenameFor(id))
        updated
    }

    suspend fun toggleFavorite(id: UUID): Bean = withContext(ioDispatcher) {
        val existing = requireBean(id)
        val updated = existing.copy(isFavorite = !existing.isFavorite)
        beanDao.update(updated.toEntity())
        updated
    }

    suspend fun toggleFinished(id: UUID): Bean = withContext(ioDispatcher) {
        val existing = requireBean(id)
        val updated = existing.copy(isFinished = !existing.isFinished)
        beanDao.update(updated.toEntity())
        updated
    }

    suspend fun rateBean(
        id: UUID,
        overall: Int?,
        acidity: Int?,
        sweetness: Int?,
        bitterness: Int?,
        astringency: Int?,
    ): Bean = withContext(ioDispatcher) {
        BeanRules.requireValidOverall(overall)
        BeanRules.requireValidTasteScore(acidity)
        BeanRules.requireValidTasteScore(sweetness)
        BeanRules.requireValidTasteScore(bitterness)
        BeanRules.requireValidTasteScore(astringency)
        val existing = requireBean(id)
        val updated = existing.copy(
            rating = overall,
            acidity = acidity,
            sweetness = sweetness,
            bitterness = bitterness,
            astringency = astringency,
        )
        beanDao.update(updated.toEntity())
        updated
    }

    suspend fun rateBean(id: UUID, state: BeanRatingState): Bean {
        require(state.canSave) { "Overall bean rating must be in 1..5" }
        return rateBean(id, state.overall, state.acidity, state.sweetness, state.bitterness, state.astringency)
    }

    /**
     * Deletes a bean, unlinks it from every profile in one transaction, and deletes its photo
     * file (intentional Android fix over the frozen iOS build).
     */
    suspend fun deleteBean(id: UUID): Unit = withContext(ioDispatcher) {
        val photoPath = db.withTransaction {
            val existing = beanDao.getById(id.toString())?.toDomain() ?: return@withTransaction null
            for (profile in profileDao.getAll()) {
                if (id in profile.beanIds) {
                    profileDao.updateBeanIds(profile.id, profile.beanIds.filterNot { it == id })
                }
            }
            beanDao.deleteById(id.toString())
            existing.photoPath
        }
        photoStore.deleteBeanPhoto(photoPath)
        photoStore.deleteBeanPhoto(PhotoStore.filenameFor(id))
    }

    private suspend fun requireBean(id: UUID): Bean =
        beanDao.getById(id.toString())?.toDomain()
            ?: throw DomainValidationException(DomainError.MissingReference, "Bean $id not found")

    // endregion

    // region Grind profile writes

    suspend fun addProfile(
        name: String,
        drinkId: UUID,
        beanIds: List<UUID> = emptyList(),
        grinderId: UUID? = null,
        stepPlan: GrindStepPlan = GrindStepPlan.of(GrindStep.DEFAULT),
    ): GrindProfile = withContext(ioDispatcher) {
        requireDrink(drinkId)
        requireGrinderIfPresent(grinderId)
        val normalized = stepPlan.normalizedDoses()
        val profile = GrindProfile(
            name = DrinkRules.normalizeName(name),
            drinkId = drinkId,
            beanIds = BeanLinks.dedupe(beanIds),
            grinderId = grinderId,
            steps = normalized.steps,
        )
        profileDao.upsert(profile.toEntity())
        profile
    }

    suspend fun addProfile(draft: NewProfileDraft, drinkId: UUID): GrindProfile =
        addProfile(
            name = draft.name,
            drinkId = drinkId,
            beanIds = draft.beanIds,
            grinderId = draft.grinderId,
            stepPlan = draft.stepPlan,
        )

    /** Atomically saves the full ordered step plan, name, bean links, and target grinder. */
    /** Saves [grinderId] when non-null; pass [updateGrinderAssociation] to explicitly clear it. */
    suspend fun saveProfile(
        id: UUID,
        stepPlan: GrindStepPlan,
        name: String? = null,
        beanIds: List<UUID>? = null,
        grinderId: UUID? = null,
        updateGrinderAssociation: Boolean = grinderId != null,
    ): GrindProfile = withContext(ioDispatcher) {
        val existing = profileDao.getById(id.toString())?.toDomain()
            ?: throw DomainValidationException(DomainError.MissingReference, "Profile $id not found")
        if (updateGrinderAssociation) requireGrinderIfPresent(grinderId)
        val normalized = stepPlan.normalizedDoses()
        val updated = existing.copy(
            name = name?.let { DrinkRules.normalizeName(it) } ?: existing.name,
            beanIds = beanIds?.let { BeanLinks.dedupe(it) } ?: existing.beanIds,
            grinderId = if (updateGrinderAssociation) grinderId else existing.grinderId,
            steps = normalized.steps,
        )
        profileDao.upsert(updated.toEntity())
        updated
    }

    suspend fun linkBean(profileId: UUID, beanId: UUID): GrindProfile = withContext(ioDispatcher) {
        requireBean(beanId)
        val profile = profileDao.getById(profileId.toString())?.toDomain()
            ?: throw DomainValidationException(DomainError.MissingReference, "Profile $profileId not found")
        val updated = profile.copy(beanIds = BeanLinks.link(profile.beanIds, beanId))
        profileDao.upsert(updated.toEntity())
        updated
    }

    suspend fun unlinkBean(profileId: UUID, beanId: UUID): GrindProfile = withContext(ioDispatcher) {
        val profile = profileDao.getById(profileId.toString())?.toDomain()
            ?: throw DomainValidationException(DomainError.MissingReference, "Profile $profileId not found")
        val updated = profile.copy(beanIds = BeanLinks.unlink(profile.beanIds, beanId))
        profileDao.upsert(updated.toEntity())
        updated
    }

    suspend fun setProfileBeans(profileId: UUID, beanIds: List<UUID>): GrindProfile =
        withContext(ioDispatcher) {
            val profile = profileDao.getById(profileId.toString())?.toDomain()
                ?: throw DomainValidationException(DomainError.MissingReference, "Profile $profileId not found")
            val updated = profile.copy(beanIds = BeanLinks.dedupe(beanIds))
            profileDao.upsert(updated.toEntity())
            updated
        }

    /** Deletes a profile; history records keep their snapshots. */
    suspend fun deleteProfile(id: UUID): Unit = withContext(ioDispatcher) {
        profileDao.deleteById(id.toString())
    }

    // endregion

    // region Grinder writes

    suspend fun addGrinder(
        transportAddress: String,
        name: String,
        id: UUID = UUID.randomUUID(),
    ): Grinder = withContext(ioDispatcher) {
        val address = GrinderRules.normalizeTransportAddress(transportAddress)
        val trimmedName = GrinderRules.normalizeName(name)
        if (grinderDao.getByTransportAddress(address) != null) {
            throw DomainValidationException(
                DomainError.DuplicateGrinderAddress,
                "Grinder $address is already registered",
            )
        }
        val grinder = db.withTransaction {
            val isFirst = grinderDao.count() == 0
            val created = Grinder(
                id = id,
                transportAddress = address,
                name = trimmedName,
                isDefault = isFirst,
            )
            grinderDao.insert(created.toEntity())
            created
        }
        grinder
    }

    /** Pairing helper: returns the existing registration when the address is already paired. */
    override suspend fun registerGrinder(
        transportAddress: String,
        name: String,
        id: UUID,
    ): Grinder = withContext(ioDispatcher) {
        val address = GrinderRules.normalizeTransportAddress(transportAddress)
        grinderDao.getByTransportAddress(address)?.toDomain()
            ?: addGrinder(address, name, id)
    }

    override suspend fun renameGrinder(id: UUID, newName: String): Grinder = withContext(ioDispatcher) {
        val existing = grinderDao.getById(id.toString())?.toDomain()
            ?: throw DomainValidationException(DomainError.MissingReference, "Grinder $id not found")
        val updated = existing.copy(name = GrinderRules.normalizeName(newName))
        grinderDao.update(updated.toEntity())
        updated
    }

    /** Sets the one global default without changing any existing profile association. */
    suspend fun setDefaultGrinder(id: UUID): Grinder = withContext(ioDispatcher) {
        db.withTransaction {
            val target = grinderDao.getById(id.toString())?.toDomain()
                ?: throw DomainValidationException(DomainError.MissingReference, "Grinder $id not found")
            grinderDao.clearDefault()
            grinderDao.setDefault(id.toString())
            target.copy(isDefault = true)
        }
    }

    /** Associates only profiles that are still unassigned when the user accepts the offer. */
    suspend fun linkUnassignedProfiles(grinderId: UUID): Unit = withContext(ioDispatcher) {
        requireGrinderIfPresent(grinderId)
        profileDao.linkUnassignedProfiles(grinderId.toString())
    }

    suspend fun profileCountForGrinder(grinderId: UUID): Int = withContext(ioDispatcher) {
        profileDao.countForGrinder(grinderId.toString())
    }

    /**
     * Deletes a registration without sending BLE commands. Profile transfer is explicit, history
     * snapshots remain untouched, and deleting the default never silently picks among many peers.
     */
    override suspend fun deleteGrinder(
        id: UUID,
        transferProfilesTo: UUID?,
        replacementDefault: UUID?,
    ): Unit = withContext(ioDispatcher) {
        db.withTransaction {
            val target = grinderDao.getById(id.toString())?.toDomain() ?: return@withTransaction
            val remaining = grinderDao.getAll()
                .map { it.toDomain() }
                .filterNot { it.id == id }
            val remainingIds = remaining.mapTo(HashSet()) { it.id }

            if (transferProfilesTo != null && transferProfilesTo !in remainingIds) {
                throw DomainValidationException(
                    DomainError.MissingReference,
                    "Transfer grinder $transferProfilesTo is not available after deletion",
                )
            }
            val promotedDefault = when {
                !target.isDefault -> {
                    if (replacementDefault != null) {
                        throw DomainValidationException(
                            DomainError.InvalidDefaultReplacement,
                            "A replacement default is only valid when deleting the default grinder",
                        )
                    }
                    null
                }
                remaining.isEmpty() -> {
                    if (replacementDefault != null) {
                        throw DomainValidationException(
                            DomainError.InvalidDefaultReplacement,
                            "No default grinder can remain after deleting the last registration",
                        )
                    }
                    null
                }
                remaining.size == 1 -> {
                    val only = remaining.single().id
                    if (replacementDefault != null && replacementDefault != only) {
                        throw DomainValidationException(
                            DomainError.InvalidDefaultReplacement,
                            "The sole remaining grinder must become default",
                        )
                    }
                    only
                }
                else -> replacementDefault?.takeIf { it in remainingIds }
                    ?: throw DomainValidationException(
                        DomainError.InvalidDefaultReplacement,
                        "Choose one of the remaining grinders as the new default",
                    )
            }

            if (transferProfilesTo == null) {
                profileDao.clearGrinderReference(id.toString())
            } else {
                profileDao.transferGrinderReference(id.toString(), transferProfilesTo.toString())
            }
            grinderDao.deleteById(id.toString())
            promotedDefault?.let { grinderDao.setDefault(it.toString()) }
        }
    }

    // endregion

    // region Record writes

    override suspend fun insertRecord(record: GrindRecord): GrindRecord = withContext(ioDispatcher) {
        val normalized = record.copy(beanIds = BeanLinks.dedupe(record.beanIds)).recomputePending()
        recordDao.insert(normalized.toEntity())
        normalized
    }

    suspend fun recordAutoSession(
        summary: SessionSummary,
        sentStep: GrindStep,
        context: RecordFactory.ConfigContext,
        recordingEnabledAtStart: Boolean = true,
    ): GrindRecord? {
        val record = RecordFactory.makeAutoRecord(
            summary, sentStep, context, recordingEnabledAtStart,
        ) ?: return null
        return insertRecord(record)
    }

    suspend fun recordMultiStepSession(
        snapshots: List<RunStepSnapshot>,
        plannedStepCount: Int,
        status: RunStatus,
        context: RecordFactory.ConfigContext,
        recordingEnabledAtFirstAppStart: Boolean = true,
    ): GrindRecord? {
        val record = RecordFactory.makeMultiStepRecord(
            snapshots, plannedStepCount, status, context, recordingEnabledAtFirstAppStart,
        ) ?: return null
        return insertRecord(record)
    }

    suspend fun addManualRecord(
        context: RecordFactory.ConfigContext,
        parameters: GrindParameters,
        startedAt: Long,
        endedAt: Long,
        plannedStepCount: Int = 1,
        recordingEnabled: Boolean = true,
    ): GrindRecord? {
        val record = RecordFactory.makeManualRecord(
            context, parameters, startedAt, endedAt, plannedStepCount, recordingEnabled,
        ) ?: return null
        return insertRecord(record)
    }

    /** Rejects multi-step profiles at the model boundary even if UI is bypassed. */
    suspend fun addManualRecordForProfile(
        profile: GrindProfile,
        parameters: GrindParameters,
        startedAt: Long,
        endedAt: Long,
        recordingEnabled: Boolean = true,
    ): GrindRecord? {
        if (!RecordFactory.canReconcileManually(profile, recordingEnabled)) return null
        val context = buildConfigContext(profile, grinderName = null)
        return addManualRecord(
            context = context,
            parameters = parameters,
            startedAt = startedAt,
            endedAt = endedAt,
            plannedStepCount = profile.steps.size,
            recordingEnabled = recordingEnabled,
        )
    }

    /** Persists edits to an existing record, recomputing [GrindRecord.pending]. */
    suspend fun updateRecord(record: GrindRecord): GrindRecord = withContext(ioDispatcher) {
        val normalized = record.recomputePending()
        recordDao.update(normalized.toEntity())
        normalized
    }

    /** Quick-capture field data never clears pending on its own. */
    suspend fun saveQuickCapture(
        id: UUID,
        beanWeight: Double?,
        groundWeight: Double?,
        temperature: Double?,
        humidity: Double?,
    ): GrindRecord = withContext(ioDispatcher) {
        val existing = recordDao.getById(id.toString())?.toDomain()
            ?: throw DomainValidationException(DomainError.MissingReference, "Record $id not found")
        val updated = existing.copy(
            beanWeight = beanWeight,
            groundWeight = groundWeight,
            temperature = temperature,
            humidity = humidity,
        ).recomputePending()
        recordDao.update(updated.toEntity())
        updated
    }

    suspend fun saveRecordAnnotations(
        id: UUID,
        rating: Int?,
        liquidWeight: Double?,
        brewTime: Double?,
        notes: String?,
    ): GrindRecord = withContext(ioDispatcher) {
        BeanRules.requireValidOverall(rating)
        val existing = recordDao.getById(id.toString())?.toDomain()
            ?: throw DomainValidationException(DomainError.MissingReference, "Record $id not found")
        val updated = existing.copy(
            rating = rating,
            liquidWeight = liquidWeight,
            brewTime = brewTime,
            notes = notes,
        ).recomputePending()
        recordDao.update(updated.toEntity())
        updated
    }

    suspend fun deleteRecord(id: UUID): Unit = withContext(ioDispatcher) {
        recordDao.deleteById(id.toString())
    }

    // endregion

    private suspend fun requireGrinderIfPresent(id: UUID?) {
        if (id != null && grinderDao.getById(id.toString()) == null) {
            throw DomainValidationException(DomainError.MissingReference, "Grinder $id not found")
        }
    }

    private suspend fun requireDrink(id: UUID) {
        if (drinkDao.getById(id.toString()) == null) {
            throw DomainValidationException(DomainError.MissingReference, "Drink $id not found")
        }
    }
}
