package com.yanglinkui.bochoy.grinder.ui.drinks

import android.Manifest
import android.content.ContentResolver
import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import com.yanglinkui.bochoy.grinder.R
import com.yanglinkui.bochoy.grinder.data.photo.PhotoStoreException
import com.yanglinkui.bochoy.grinder.domain.DrinkDefaultImage
import com.yanglinkui.bochoy.grinder.ui.components.SecondaryButton
import com.yanglinkui.bochoy.grinder.ui.theme.BochoyColors
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStream
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private const val MAX_SOURCE_IMAGE_BYTES = 40 * 1024 * 1024

/** Reads a content URI with a hard byte cap so malformed or huge streams cannot OOM the app. */
fun readImageBytesSafely(
    resolver: ContentResolver,
    uri: Uri,
    maxBytes: Int = MAX_SOURCE_IMAGE_BYTES,
): ByteArray? = runCatching {
    resolver.openInputStream(uri)?.use { input -> readBoundedBytes(input, maxBytes) }
}.getOrNull()

internal fun readBoundedBytes(input: InputStream, maxBytes: Int): ByteArray {
    val output = ByteArrayOutputStream(minOf(maxBytes, 64 * 1024))
    val buffer = ByteArray(16 * 1024)
    var total = 0
    while (true) {
        val read = input.read(buffer)
        if (read < 0) break
        total += read
        if (total > maxBytes) throw PhotoStoreException("Selected image exceeds $maxBytes bytes")
        output.write(buffer, 0, read)
    }
    if (total == 0) throw PhotoStoreException("Selected image is empty")
    return output.toByteArray()
}

/** Creates a cache file exposed through the app's existing `${applicationId}.fileprovider`. */
fun createDrinkCameraCaptureFile(context: Context): File {
    val directory = File(context.cacheDir, "drink_camera").apply { mkdirs() }
    return File(directory, "capture_${UUID.randomUUID()}.jpg")
}

fun drinkCameraCaptureUri(context: Context, file: File): Uri =
    FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)

fun hasCameraHardware(context: Context): Boolean =
    context.packageManager.hasSystemFeature(PackageManager.FEATURE_CAMERA_ANY)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DrinkIconPickerSheet(
    onDismiss: () -> Unit,
    onRestore: () -> Unit,
    onSelect: (DrinkDefaultImage) -> Unit,
    onCustomImageBytes: (ByteArray) -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var pendingCameraFile by remember { mutableStateOf<File?>(null) }
    val cameraAvailable = remember { hasCameraHardware(context) }

    fun cleanupCameraCapture() {
        pendingCameraFile?.let { file -> runCatching { file.delete() } }
        pendingCameraFile = null
    }

    val takePictureLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.TakePicture(),
    ) { success ->
        val file = pendingCameraFile
        if (success && file != null) {
            scope.launch {
                val bytes = withContext(Dispatchers.IO) {
                    readImageBytesSafely(context.contentResolver, Uri.fromFile(file))
                }
                if (bytes != null) onCustomImageBytes(bytes)
            }
        }
        cleanupCameraCapture()
    }

    fun launchCameraCapture() {
        runCatching {
            val file = createDrinkCameraCaptureFile(context)
            pendingCameraFile = file
            takePictureLauncher.launch(drinkCameraCaptureUri(context, file))
        }.onFailure {
            cleanupCameraCapture()
        }
    }

    val cameraPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) { granted ->
        if (granted) launchCameraCapture()
    }

    val photoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia(),
    ) { uri ->
        if (uri != null) {
            scope.launch {
                val bytes = withContext(Dispatchers.IO) {
                    readImageBytesSafely(context.contentResolver, uri)
                }
                if (bytes != null) onCustomImageBytes(bytes)
            }
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        modifier = modifier,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = BochoyColors.Surface,
        contentColor = BochoyColors.Ink,
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Box(modifier = Modifier.fillMaxWidth().height(54.dp)) {
                TextButton(
                    onClick = onDismiss,
                    modifier = Modifier.align(Alignment.CenterStart).padding(start = 8.dp),
                ) {
                    Text(
                        text = stringResource(R.string.action_cancel),
                        color = BochoyColors.Accent,
                    )
                }
                Text(
                    text = stringResource(R.string.drinks_icon_library),
                    style = androidx.compose.material3.MaterialTheme.typography.titleMedium,
                    color = BochoyColors.Ink,
                    modifier = Modifier.align(Alignment.Center),
                )
                Spacer(Modifier.width(48.dp).align(Alignment.CenterEnd))
            }

            LazyVerticalGrid(
                columns = GridCells.Fixed(3),
                modifier = Modifier.fillMaxWidth().weight(1f, fill = false).heightIn(max = 460.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalArrangement = Arrangement.spacedBy(18.dp),
                contentPadding = PaddingValues(20.dp),
            ) {
                items(DrinkDefaultImage.entries, key = { it.rawId }) { image ->
                    val label = stringResource(drinkLabelRes(image))
                    Column(
                        modifier = Modifier
                            .clip(RoundedCornerShape(17.dp))
                            .background(BochoyColors.SecondaryButton)
                            .clickable {
                                onSelect(image)
                                onDismiss()
                            }
                            .padding(7.dp)
                            .testTag("drink.icon.option.${image.rawId}")
                            .semantics(mergeDescendants = true) {
                                contentDescription = label
                            },
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Image(
                            painter = painterResource(drinkDrawableRes(image)),
                            contentDescription = null,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .fillMaxWidth()
                                .aspectRatio(1f)
                                .clip(RoundedCornerShape(14.dp)),
                        )
                        Text(
                            text = label,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium,
                            color = BochoyColors.Ink,
                            maxLines = 2,
                            minLines = 1,
                            textAlign = TextAlign.Center,
                        )
                    }
                }
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(BochoyColors.Background)
                    .padding(horizontal = 20.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    SecondaryButton(
                        text = stringResource(R.string.drinks_icon_photo_library),
                        onClick = {
                            photoPickerLauncher.launch(
                                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly),
                            )
                        },
                        modifier = Modifier.weight(1f).testTag("drinks.icon.library"),
                    )
                    SecondaryButton(
                        text = stringResource(R.string.drinks_icon_camera),
                        onClick = {
                            val granted = ContextCompat.checkSelfPermission(
                                context,
                                Manifest.permission.CAMERA,
                            ) == PackageManager.PERMISSION_GRANTED
                            if (granted) {
                                launchCameraCapture()
                            } else {
                                cameraPermissionLauncher.launch(Manifest.permission.CAMERA)
                            }
                        },
                        modifier = Modifier.weight(1f).testTag("drinks.icon.camera"),
                        enabled = cameraAvailable,
                    )
                }
                SecondaryButton(
                    text = stringResource(R.string.drinks_icon_restore),
                    onClick = {
                        onRestore()
                        onDismiss()
                    },
                    modifier = Modifier.testTag("drinks.icon.restore"),
                )
            }
        }
    }
}
