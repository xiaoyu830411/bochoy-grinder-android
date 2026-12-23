package com.yanglinkui.bochoy.grinder.ui.beans

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import android.net.Uri
import android.provider.MediaStore
import android.util.Log
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.rememberTransformableState
import androidx.compose.foundation.gestures.transformable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AddPhotoAlternate
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.PhotoCamera
import androidx.compose.material.icons.outlined.PhotoLibrary
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import coil.compose.AsyncImage
import com.yanglinkui.bochoy.grinder.R
import com.yanglinkui.bochoy.grinder.data.photo.PhotoGeometry
import com.yanglinkui.bochoy.grinder.data.photo.PhotoStore
import com.yanglinkui.bochoy.grinder.data.photo.SquareCrop
import com.yanglinkui.bochoy.grinder.ui.components.PrimaryButton
import com.yanglinkui.bochoy.grinder.ui.components.SecondaryButton
import com.yanglinkui.bochoy.grinder.ui.theme.BochoyColors
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.UUID
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Bean photo field with Android Photo Picker, camera capture via FileProvider,
 * EXIF-aware decode/downsample, optional square crop, and clear-photo support.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BeanPhotoField(
    photoBytes: ByteArray?,
    existingPhotoPath: String?,
    photoStore: PhotoStore?,
    onPhotoCropped: (ByteArray) -> Unit,
    onClearPhoto: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var showSources by remember { mutableStateOf(false) }
    var cropSource by remember { mutableStateOf<Bitmap?>(null) }
    var pendingCameraFile by remember { mutableStateOf<File?>(null) }

    fun processBytes(bytes: ByteArray) {
        scope.launch {
            val decoded = withContext(Dispatchers.IO) {
                runCatching { PhotoStore.decodeResizeAndCompress(bytes, MAX_SOURCE_DIMENSION) }
                    .onFailure { Log.w("BeanPhotoField", "Unable to decode selected photo", it) }
                    .getOrNull()
            }
            if (decoded != null) {
                cropSource = decoded
            }
        }
    }

    val pickMedia = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia(),
    ) { uri: Uri? ->
        if (uri != null) {
            scope.launch {
                val bytes = withContext(Dispatchers.IO) {
                    runCatching {
                        context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
                    }.getOrNull()
                }
                if (bytes != null) processBytes(bytes)
            }
        }
    }

    val takePicture = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.TakePicture(),
    ) { success ->
        val file = pendingCameraFile
        pendingCameraFile = null
        if (success && file != null && file.isFile) {
            scope.launch {
                val bytes = withContext(Dispatchers.IO) {
                    runCatching { file.readBytes() }.getOrNull()
                }
                file.delete()
                if (bytes != null) processBytes(bytes)
            }
        } else {
            file?.delete()
        }
    }

    fun launchCamera() {
        val file = File(context.cacheDir, "bean_camera_${UUID.randomUUID()}.jpg")
        val uri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            file,
        )
        pendingCameraFile = file
        takePicture.launch(uri)
    }

    val cameraPermission = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) { granted ->
        if (granted) launchCamera()
    }

    val cameraAvailable = remember {
        context.packageManager.hasSystemFeature(PackageManager.FEATURE_CAMERA_ANY) ||
            context.packageManager.queryIntentActivities(
                Intent(MediaStore.ACTION_IMAGE_CAPTURE),
                PackageManager.MATCH_DEFAULT_ONLY,
            ).isNotEmpty()
    }

    val hasPhoto = photoBytes != null || (!existingPhotoPath.isNullOrEmpty() && photoStore != null)

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(13.dp))
            .clickable(role = Role.Button) { showSources = true }
            .testTag("bean.photo.field"),
        color = BochoyColors.Background,
        shape = RoundedCornerShape(13.dp),
    ) {
        when {
            photoBytes != null -> {
                val bitmap by produceState<Bitmap?>(initialValue = null, photoBytes) {
                    value = withContext(Dispatchers.IO) {
                        runCatching { PhotoStore.decodeResizeAndCompress(photoBytes, PREVIEW_DIMENSION) }
                            .getOrNull()
                    }
                }
                val preview = bitmap
                if (preview != null) {
                    Image(
                        bitmap = preview.asImageBitmap(),
                        contentDescription = stringResource(R.string.beans_photo_preview),
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxWidth().height(160.dp),
                    )
                } else {
                    Box(Modifier.fillMaxWidth().height(120.dp), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator(color = BochoyColors.Accent)
                    }
                }
            }
            !existingPhotoPath.isNullOrEmpty() && photoStore != null -> {
                val file = remember(existingPhotoPath) {
                    photoStore.fileFor(PhotoStore.PhotoKind.Bean, existingPhotoPath)
                }
                if (file != null && file.isFile) {
                    AsyncImage(
                        model = file,
                        contentDescription = stringResource(R.string.beans_photo_preview),
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxWidth().height(160.dp),
                    )
                } else {
                    PhotoPlaceholder()
                }
            }
            else -> PhotoPlaceholder()
        }
    }

    if (showSources) {
        ModalBottomSheet(
            onDismissRequest = { showSources = false },
            containerColor = BochoyColors.Surface,
            contentColor = BochoyColors.Ink,
        ) {
            Column(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 22.dp).padding(bottom = 28.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = stringResource(R.string.beans_photo_add),
                    style = MaterialTheme.typography.titleLarge,
                    modifier = Modifier.padding(bottom = 8.dp),
                )
                PhotoSourceRow(
                    icon = Icons.Outlined.PhotoCamera,
                    label = stringResource(R.string.beans_photo_camera),
                    enabled = cameraAvailable,
                    onClick = {
                        showSources = false
                        if (ContextCompat.checkSelfPermission(
                                context,
                                Manifest.permission.CAMERA,
                            ) == PackageManager.PERMISSION_GRANTED
                        ) {
                            launchCamera()
                        } else {
                            cameraPermission.launch(Manifest.permission.CAMERA)
                        }
                    },
                    modifier = Modifier.testTag("bean.photo.camera"),
                )
                PhotoSourceRow(
                    icon = Icons.Outlined.PhotoLibrary,
                    label = stringResource(R.string.beans_photo_library),
                    onClick = {
                        showSources = false
                        pickMedia.launch(
                            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly),
                        )
                    },
                    modifier = Modifier.testTag("bean.photo.library"),
                )
                if (hasPhoto) {
                    PhotoSourceRow(
                        icon = Icons.Outlined.DeleteOutline,
                        label = stringResource(R.string.action_delete),
                        tint = BochoyColors.Danger,
                        onClick = {
                            showSources = false
                            onClearPhoto()
                        },
                        modifier = Modifier.testTag("bean.photo.clear"),
                    )
                }
                Spacer(Modifier.height(4.dp))
                TextButton(
                    onClick = { showSources = false },
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                ) {
                    Text(
                        text = stringResource(R.string.action_cancel),
                        color = BochoyColors.Muted,
                        textAlign = TextAlign.Center,
                    )
                }
            }
        }
    }

    cropSource?.let { bitmap ->
        BeanSquareCropDialog(
            bitmap = bitmap,
            onDismiss = {
                bitmap.recycle()
                cropSource = null
            },
            onConfirm = { cropped ->
                bitmap.recycle()
                cropSource = null
                onPhotoCropped(cropped)
            },
        )
    }
}

@Composable
private fun PhotoPlaceholder() {
    Row(
        modifier = Modifier.fillMaxWidth().heightIn(min = 76.dp).padding(16.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            Icons.Outlined.AddPhotoAlternate,
            contentDescription = null,
            tint = BochoyColors.Muted,
        )
        Spacer(Modifier.width(8.dp))
        Text(
            text = stringResource(R.string.beans_photo_add),
            style = MaterialTheme.typography.bodyMedium,
            color = BochoyColors.Muted,
        )
    }
}

@Composable
private fun PhotoSourceRow(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    tint: androidx.compose.ui.graphics.Color = BochoyColors.Ink,
) {
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick),
        color = BochoyColors.Background,
        shape = RoundedCornerShape(12.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Icon(icon, contentDescription = null, tint = if (enabled) tint else BochoyColors.Muted)
            Text(
                text = label,
                style = MaterialTheme.typography.bodyLarge,
                color = if (enabled) tint else BochoyColors.Muted,
            )
        }
    }
}

/**
 * Square crop dialog using the shared [SquareCrop] geometry (iOS `SquareCropView`: zoom 1..5,
 * clamped pan, 1024×1024 JPEG at quality 90).
 */
@Composable
fun BeanSquareCropDialog(
    bitmap: Bitmap,
    onConfirm: (ByteArray) -> Unit,
    onDismiss: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    var zoom by remember { mutableFloatStateOf(1f) }
    var offset by remember { mutableStateOf(SquareCrop.Offset.Zero) }
    var viewportPx by remember { mutableFloatStateOf(0f) }
    var rendering by remember { mutableStateOf(false) }
    val imageSize = remember(bitmap) { PhotoGeometry.ImageSize(bitmap.width, bitmap.height) }
    val aspectBitmap = remember(bitmap) { bitmap.asImageBitmap() }

    androidx.compose.ui.window.Dialog(
        onDismissRequest = onDismiss,
        properties = androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(BochoyColors.Background)
                .padding(22.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Spacer(Modifier.height(12.dp))
            Text(
                text = stringResource(R.string.beans_photo_preview),
                style = MaterialTheme.typography.headlineMedium,
                color = BochoyColors.Ink,
            )
            Text(
                text = stringResource(R.string.drinks_crop_hint),
                style = MaterialTheme.typography.bodyMedium,
                color = BochoyColors.Muted,
                textAlign = TextAlign.Center,
            )

            BoxWithConstraints(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                contentAlignment = Alignment.Center,
            ) {
                val side = minOf(maxWidth, maxHeight)
                val density = LocalDensity.current
                viewportPx = with(density) { side.toPx() }
                val transformState = rememberTransformableState { zoomChange, panChange, _ ->
                    zoom = (zoom * zoomChange).coerceIn(1f, 5f)
                    offset = SquareCrop.clampedOffset(
                        SquareCrop.Offset(offset.x + panChange.x, offset.y + panChange.y),
                        imageSize,
                        viewportPx,
                        zoom,
                    )
                }
                val scale = remember(imageSize, viewportPx, zoom) {
                    SquareCrop.scale(imageSize, viewportPx, zoom)
                }
                val scaledWidth = with(density) { (bitmap.width * scale).toDp() }
                val scaledHeight = with(density) { (bitmap.height * scale).toDp() }

                Box(
                    modifier = Modifier
                        .size(side)
                        .clipToBounds()
                        .background(BochoyColors.Surface)
                        .transformable(transformState)
                        .testTag("bean.crop.preview"),
                    contentAlignment = Alignment.Center,
                ) {
                    Image(
                        bitmap = aspectBitmap,
                        contentDescription = stringResource(R.string.beans_photo_preview),
                        modifier = Modifier
                            .offset { IntOffset(offset.x.roundToInt(), offset.y.roundToInt()) }
                            .requiredSize(scaledWidth, scaledHeight),
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Slider(
                    value = zoom,
                    onValueChange = { newZoom ->
                        zoom = newZoom.coerceIn(1f, 5f)
                        if (viewportPx > 0f) {
                            offset = SquareCrop.clampedOffset(offset, imageSize, viewportPx, zoom)
                        }
                    },
                    valueRange = 1f..5f,
                    modifier = Modifier.weight(1f).testTag("bean.crop.zoom"),
                    colors = SliderDefaults.colors(
                        thumbColor = BochoyColors.Accent,
                        activeTrackColor = BochoyColors.Accent,
                        inactiveTrackColor = BochoyColors.SliderTrack,
                    ),
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                SecondaryButton(
                    text = stringResource(R.string.action_cancel),
                    onClick = onDismiss,
                    modifier = Modifier.weight(1f),
                )
                PrimaryButton(
                    text = if (rendering) {
                        stringResource(R.string.state_starting)
                    } else {
                        stringResource(R.string.drinks_crop_confirm)
                    },
                    enabled = !rendering && viewportPx > 0f,
                    onClick = {
                        rendering = true
                        scope.launch {
                            val bytes = withContext(Dispatchers.IO) {
                                renderBeanSquareCrop(bitmap, viewportPx, zoom, offset)
                            }
                            onConfirm(bytes)
                        }
                    },
                    modifier = Modifier.weight(1f).testTag("bean.crop.confirm"),
                )
            }
        }
    }
}

/** Renders the clamped square crop to 1024×1024 JPEG (quality 90), matching iOS `SquareCrop.render`. */
fun renderBeanSquareCrop(
    bitmap: Bitmap,
    viewport: Float,
    zoom: Float,
    offset: SquareCrop.Offset,
    outputSize: Int = 1024,
): ByteArray {
    val safeViewport = if (viewport > 0f) viewport else bitmap.width.toFloat()
    val crop = SquareCrop.clampedCropRect(
        PhotoGeometry.ImageSize(bitmap.width, bitmap.height),
        safeViewport,
        zoom,
        offset,
    )
    val left = crop.x.roundToInt().coerceIn(0, bitmap.width - 1)
    val top = crop.y.roundToInt().coerceIn(0, bitmap.height - 1)
    val right = crop.right.roundToInt().coerceIn(left + 1, bitmap.width)
    val bottom = crop.bottom.roundToInt().coerceIn(top + 1, bitmap.height)
    val source = Rect(left, top, right, bottom)
    val output = Bitmap.createBitmap(outputSize, outputSize, Bitmap.Config.ARGB_8888)
    try {
        val canvas = Canvas(output)
        canvas.drawBitmap(
            bitmap,
            source,
            Rect(0, 0, outputSize, outputSize),
            Paint(Paint.FILTER_BITMAP_FLAG),
        )
        val stream = ByteArrayOutputStream()
        output.compress(Bitmap.CompressFormat.JPEG, CROP_JPEG_QUALITY, stream)
        return stream.toByteArray()
    } finally {
        output.recycle()
    }
}

private const val MAX_SOURCE_DIMENSION = 1600
private const val PREVIEW_DIMENSION = 800
private const val CROP_JPEG_QUALITY = 90
