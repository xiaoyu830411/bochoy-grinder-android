package com.yanglinkui.bochoy.grinder.ui.session

import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import com.yanglinkui.bochoy.grinder.data.LibraryRepository
import com.yanglinkui.bochoy.grinder.domain.GrindRecord
import com.yanglinkui.bochoy.grinder.ui.records.QuickCaptureSheet
import com.yanglinkui.bochoy.grinder.ui.records.QuickCaptureValues
import kotlinx.coroutines.launch

/**
 * Session quick-capture sheet matching iOS `QuickCaptureView` (ADR 0012).
 *
 * Captures the 4 quick fields (bean weight, ground weight, temperature, humidity); deferred fields
 * (rating, liquid weight, brew time, notes) remain for record detail. Saving quick-capture values
 * never clears [GrindRecord.pending] on its own.
 *
 * The 2x2 grid and 10-second inactivity auto-save are shared with Records UI via
 * [QuickCaptureSheet] so there is a single implementation. Use [onOpenQuickCapture] in
 * [GrindSessionScreen] if the host prefers to route into the Records tab instead.
 */
@Composable
fun SessionQuickCaptureSheet(
    record: GrindRecord,
    onSave: (QuickCaptureValues) -> Unit,
    onSkip: () -> Unit,
    modifier: Modifier = Modifier,
) {
    QuickCaptureSheet(
        record = record,
        onSave = onSave,
        onSkip = onSkip,
        modifier = modifier,
    )
}

/**
 * Repository-backed overload that persists via [LibraryRepository.saveQuickCapture].
 */
@Composable
fun SessionQuickCaptureSheet(
    record: GrindRecord,
    repository: LibraryRepository,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    onSaved: (GrindRecord) -> Unit = {},
) {
    val scope = rememberCoroutineScope()
    SessionQuickCaptureSheet(
        record = record,
        onSave = { values ->
            scope.launch {
                val saved = repository.saveQuickCapture(
                    id = record.id,
                    beanWeight = values.beanWeight,
                    groundWeight = values.groundWeight,
                    temperature = values.temperature,
                    humidity = values.humidity,
                )
                onSaved(saved)
                onDismiss()
            }
        },
        onSkip = onDismiss,
        modifier = modifier,
    )
}
