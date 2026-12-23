package com.yanglinkui.bochoy.grinder.ui.records

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.History
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.yanglinkui.bochoy.grinder.R
import com.yanglinkui.bochoy.grinder.data.LibraryRepository
import com.yanglinkui.bochoy.grinder.domain.GrindParameters
import com.yanglinkui.bochoy.grinder.domain.GrindProfile
import com.yanglinkui.bochoy.grinder.domain.GrindRecord
import com.yanglinkui.bochoy.grinder.domain.RecordListFilter
import com.yanglinkui.bochoy.grinder.ui.components.LargeTitle
import com.yanglinkui.bochoy.grinder.ui.components.PrototypeEmptyState
import com.yanglinkui.bochoy.grinder.ui.components.ToastView
import com.yanglinkui.bochoy.grinder.ui.theme.BochoyColors
import java.util.UUID
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Records tab (iOS `RecordsView`).
 *
 * - Collects [LibraryRepository.records] (already sorted `startedAt DESC`) and [LibraryRepository.currentRecordIds].
 * - Supports All / Pending segmented filtering with live counts and iOS card badges.
 * - When [recordingEnabled] is `false`, hides the Add Record button, shows [R.string.records_disabled],
 *   suppresses the empty-state prompt, and keeps existing records viewable/editable/deletable.
 * - Manual reconciliation only creates records through [LibraryRepository.addManualRecordForProfile].
 * - [quickCaptureRecordId] opens the given record and presents [QuickCaptureSheet] (matching iOS
 *   root `tab = .records` + `openedRecord` + quick-capture sheet presentation).
 *
 * @param repository The single library query/write facade.
 * @param recordingEnabled Whether grind recording is enabled in settings.
 * @param quickCaptureRecordId Optional pending record id that should open in quick capture.
 * @param onQuickCaptureHandled Called once [quickCaptureRecordId] has been consumed.
 * @param onShowToast Optional root toast callback; when `null`, an internal [ToastView] is shown.
 * @param onBottomNavVisibilityChange Emits `true` while record detail is open (matching iOS, where
 *   bottom navigation is hidden on pushed detail screens), and `false` on the list. Manual
 *   reconciliation is a modal sheet and does not hide navigation. Quick capture opens its record
 *   detail behind the sheet, matching iOS, so navigation is hidden until that detail is closed.
 */
@Composable
fun RecordsTab(
    repository: LibraryRepository,
    recordingEnabled: Boolean = true,
    modifier: Modifier = Modifier,
    quickCaptureRecordId: UUID? = null,
    onQuickCaptureHandled: () -> Unit = {},
    onShowToast: ((String) -> Unit)? = null,
    onBottomNavVisibilityChange: (Boolean) -> Unit = {},
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var filter by rememberSaveable { mutableStateOf(RecordListFilter.all) }
    var openedRecordId by rememberSaveable { mutableStateOf<String?>(null) }
    var quickCaptureId by rememberSaveable { mutableStateOf<String?>(null) }
    var showReconcile by rememberSaveable { mutableStateOf(false) }
    var internalToast by remember { mutableStateOf<String?>(null) }

    val allRecords by repository.records.collectAsStateWithLifecycle<List<GrindRecord>?>(initialValue = null)
    val currentIds by repository.currentRecordIds.collectAsStateWithLifecycle(initialValue = emptySet())
    val drinks by repository.drinks.collectAsStateWithLifecycle(initialValue = emptyList())
    val profiles by repository.profiles.collectAsStateWithLifecycle(initialValue = emptyList())

    val records = allRecords.orEmpty()
    val counts = remember(records) { recordFilterCounts(records) }
    val visibleRecords = remember(records, filter) { visibleRecordsForFilter(records, filter) }

    val openedRecord = remember(records, openedRecordId) {
        openedRecordId?.let { id -> records.firstOrNull { it.id.toString() == id } }
    }
    val quickCaptureRecord = remember(records, quickCaptureId) {
        quickCaptureId?.let { id -> records.firstOrNull { it.id.toString() == id } }
    }
    var openedRecordWasPresent by rememberSaveable(openedRecordId) { mutableStateOf(false) }
    var quickCaptureWasPresent by rememberSaveable(quickCaptureId) { mutableStateOf(false) }

    LaunchedEffect(quickCaptureRecordId) {
        if (quickCaptureRecordId != null) {
            openedRecordId = quickCaptureRecordId.toString()
            quickCaptureId = quickCaptureRecordId.toString()
            onQuickCaptureHandled()
        }
    }

    val currentOnBottomNavVisibilityChange by rememberUpdatedState(onBottomNavVisibilityChange)
    LaunchedEffect(openedRecordId) {
        currentOnBottomNavVisibilityChange(openedRecordId != null)
    }

    // A newly requested record can arrive here before Room emits the list containing it. Clear
    // for deletion only after that record has actually appeared, not while its first emission is pending.
    LaunchedEffect(allRecords, openedRecordId, openedRecord) {
        if (openedRecord != null) {
            openedRecordWasPresent = true
        } else if (allRecords != null && openedRecordId != null && openedRecordWasPresent) {
            openedRecordId = null
        }
    }
    LaunchedEffect(allRecords, quickCaptureId, quickCaptureRecord) {
        if (quickCaptureRecord != null) {
            quickCaptureWasPresent = true
        } else if (allRecords != null && quickCaptureId != null && quickCaptureWasPresent) {
            quickCaptureId = null
        }
    }

    fun notifyToast(message: String) {
        val callback = onShowToast
        if (callback != null) {
            callback(message)
        } else {
            internalToast = message
        }
    }

    LaunchedEffect(internalToast) {
        if (internalToast != null) {
            delay(2500)
            internalToast = null
        }
    }

    BackHandler(enabled = openedRecordId != null) {
        if (quickCaptureId != null) {
            quickCaptureId = null
        } else {
            openedRecordId = null
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(BochoyColors.Background)
            .testTag("screen.records"),
    ) {
        if (openedRecordId != null) {
            if (openedRecord != null) {
                RecordDetailScreen(
                    record = openedRecord,
                    allRecords = records,
                    onBack = { openedRecordId = null },
                    onSave = { updated ->
                        scope.launch {
                            runCatching { repository.updateRecord(updated) }
                                .onSuccess {
                                    openedRecordId = null
                                    notifyToast(context.getString(R.string.toast_saved))
                                }
                        }
                    },
                    onDelete = {
                        scope.launch {
                            runCatching { repository.deleteRecord(openedRecord.id) }
                                .onSuccess { openedRecordId = null }
                        }
                    },
                )
            } else {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(color = BochoyColors.Accent)
                }
            }
        } else {
            Column(modifier = Modifier.fillMaxSize()) {
                LargeTitle(
                    title = stringResource(R.string.tab_records),
                    modifier = Modifier.padding(horizontal = 22.dp),
                    trailing = {
                        if (recordingEnabled) {
                            TextButton(
                                onClick = { showReconcile = true },
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .testTag("records.add"),
                            ) {
                                Text(
                                    text = stringResource(R.string.record_add),
                                    style = MaterialTheme.typography.titleMedium.copy(
                                        fontSize = 16.sp,
                                        fontWeight = FontWeight.SemiBold,
                                    ),
                                    color = BochoyColors.AccentDark,
                                )
                            }
                        }
                    },
                )

                if (!recordingEnabled) {
                    Text(
                        text = stringResource(R.string.records_disabled),
                        style = MaterialTheme.typography.bodyMedium.copy(fontSize = 13.sp),
                        color = BochoyColors.Muted,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 22.dp)
                            .padding(bottom = 12.dp)
                            .testTag("records.disabled.notice"),
                    )
                }

                RecordFilterBar(
                    filter = filter,
                    counts = counts,
                    onFilterChange = { filter = it },
                )

                Box(modifier = Modifier.fillMaxSize()) {
                    LazyColumn(
                        modifier = Modifier.fillMaxSize().testTag("records.list"),
                        contentPadding = PaddingValues(horizontal = 22.dp, vertical = 5.dp),
                        verticalArrangement = Arrangement.spacedBy(11.dp),
                    ) {
                        items(items = visibleRecords, key = { it.id }) { record ->
                            RecordCard(
                                record = record,
                                isCurrent = record.id in currentIds,
                                onClick = { openedRecordId = record.id.toString() },
                            )
                        }
                    }

                    if (visibleRecords.isEmpty() && allRecords != null && recordingEnabled) {
                        PrototypeEmptyState(
                            icon = Icons.Outlined.History,
                            title = stringResource(
                                if (filter == RecordListFilter.all) {
                                    R.string.record_empty_title
                                } else {
                                    R.string.records_no_pending_title
                                },
                            ),
                            description = stringResource(
                                if (filter == RecordListFilter.all) {
                                    R.string.record_empty
                                } else {
                                    R.string.records_no_pending
                                },
                            ),
                            modifier = Modifier
                                .align(Alignment.Center)
                                .testTag("records.empty"),
                        )
                    }
                }
            }
        }

        if (showReconcile) {
            ReconcileSheet(
                drinks = drinks,
                profiles = profiles,
                recordingEnabled = recordingEnabled,
                onDismiss = { showReconcile = false },
                onSave = { profile: GrindProfile, params: GrindParameters, start: Long, end: Long ->
                    scope.launch {
                        runCatching {
                            repository.addManualRecordForProfile(
                                profile = profile,
                                parameters = params,
                                startedAt = start,
                                endedAt = end,
                                recordingEnabled = recordingEnabled,
                            )
                        }.onSuccess { created ->
                            if (created != null) {
                                showReconcile = false
                                notifyToast(context.getString(R.string.toast_saved))
                            }
                        }
                    }
                },
            )
        }

        if (quickCaptureRecord != null) {
            QuickCaptureSheet(
                record = quickCaptureRecord,
                onSave = { values ->
                    scope.launch {
                        runCatching {
                            repository.saveQuickCapture(
                                id = quickCaptureRecord.id,
                                beanWeight = values.beanWeight,
                                groundWeight = values.groundWeight,
                                temperature = values.temperature,
                                humidity = values.humidity,
                            )
                        }.onSuccess {
                            quickCaptureId = null
                            notifyToast(context.getString(R.string.toast_saved))
                        }
                    }
                },
                onSkip = { quickCaptureId = null },
            )
        }

        internalToast?.let { message ->
            ToastView(
                text = message,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 24.dp)
                    .testTag("records.toast"),
            )
        }
    }
}
