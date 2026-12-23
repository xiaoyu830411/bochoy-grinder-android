package com.yanglinkui.bochoy.grinder.ui.drinks

import android.graphics.Bitmap
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ZoomIn
import androidx.compose.material.icons.outlined.ZoomOut
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.yanglinkui.bochoy.grinder.R
import com.yanglinkui.bochoy.grinder.data.photo.PhotoGeometry
import com.yanglinkui.bochoy.grinder.data.photo.SquareCrop
import com.yanglinkui.bochoy.grinder.ui.components.PrimaryButton
import com.yanglinkui.bochoy.grinder.ui.components.SecondaryButton
import com.yanglinkui.bochoy.grinder.ui.theme.BochoyColors
import kotlinx.coroutines.launch

/** Full-screen square cropper (pan + pinch zoom + accessible zoom slider) for custom drink icons. */
@Composable
fun DrinkCropScreen(
    sourceBytes: ByteArray,
    onCancel: () -> Unit,
    onConfirm: (ByteArray) -> Unit,
    modifier: Modifier = Modifier,
) {
    val scope = rememberCoroutineScope()
    val decoded by produceState<Bitmap?>(initialValue = null, sourceBytes) {
        value = runCatching { DrinkImageProcessor.decodeUpright(sourceBytes) }.getOrNull()
    }
    DisposableEffect(decoded) {
        val bitmap = decoded
        onDispose {
            if (bitmap != null && !bitmap.isRecycled) bitmap.recycle()
        }
    }

    Dialog(
        onDismissRequest = onCancel,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            dismissOnBackPress = true,
            dismissOnClickOutside = false,
        ),
    ) {
        Surface(
            modifier = modifier.fillMaxSize(),
            color = BochoyColors.Background,
            contentColor = BochoyColors.Ink,
        ) {
            val bitmap = decoded
            if (bitmap == null) {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(color = BochoyColors.Accent)
                }
                return@Surface
            }

            val imageSize = remember(bitmap) { PhotoGeometry.ImageSize(bitmap.width, bitmap.height) }
            var zoom by remember(sourceBytes) { mutableFloatStateOf(DrinkCropGeometry.MIN_ZOOM) }
            var offset by remember(sourceBytes) { mutableStateOf(SquareCrop.Offset.Zero) }
            var isRendering by remember(sourceBytes) { mutableStateOf(false) }
            var viewportPx by remember(sourceBytes) { mutableFloatStateOf(0f) }
            val density = LocalDensity.current

            fun updateZoom(newZoom: Float, viewportPx: Float) {
                val clamped = DrinkCropGeometry.clampZoom(newZoom)
                zoom = clamped
                offset = SquareCrop.clampedOffset(offset, imageSize, viewportPx, clamped)
            }

            Column(
                modifier = Modifier.fillMaxSize(),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                Text(
                    text = stringResource(R.string.drinks_crop_title),
                    fontSize = 24.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier
                        .align(Alignment.CenterHorizontally)
                        .padding(top = 20.dp),
                )
                Text(
                    text = stringResource(R.string.drinks_crop_hint),
                    fontSize = 13.sp,
                    color = BochoyColors.Muted,
                    textAlign = TextAlign.Center,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 22.dp),
                )

                BoxWithConstraints(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                        .padding(horizontal = 22.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    val side = DrinkCropGeometry.viewportSide(
                        constraints.maxWidth.toFloat(),
                        constraints.maxHeight.toFloat(),
                    ).let { with(density) { it.toDp() } }
                    val sidePx = with(density) { side.toPx() }

                    Box(
                        modifier = Modifier
                            .size(side)
                            .onSizeChanged { measured ->
                                viewportPx = minOf(measured.width, measured.height).toFloat()
                            }
                            .clipToBounds()
                            .background(Color.Black)
                            .testTag("drink.crop.preview")
                            .pointerInput(bitmap, sidePx) {
                                detectTransformGestures { _, pan, gestureZoom, _ ->
                                    val nextZoom = DrinkCropGeometry.clampZoom(zoom * gestureZoom)
                                    zoom = nextZoom
                                    offset = SquareCrop.clampedOffset(
                                        SquareCrop.Offset(offset.x + pan.x, offset.y + pan.y),
                                        imageSize,
                                        sidePx,
                                        nextZoom,
                                    )
                                }
                            },
                    ) {
                        Image(
                            bitmap = bitmap.asImageBitmap(),
                            contentDescription = null,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .fillMaxSize()
                                .graphicsLayer {
                                    scaleX = zoom
                                    scaleY = zoom
                                    translationX = offset.x
                                    translationY = offset.y
                                },
                        )
                        CropGridOverlay(modifier = Modifier.fillMaxSize())
                    }
                }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 22.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    IconButton(
                        onClick = { if (viewportPx > 0f) updateZoom(zoom - 0.25f, viewportPx) },
                        enabled = zoom > DrinkCropGeometry.MIN_ZOOM && viewportPx > 0f,
                    ) {
                        Icon(
                            Icons.Outlined.ZoomOut,
                            contentDescription = stringResource(R.string.drinks_crop_hint),
                            tint = BochoyColors.AccentDark,
                        )
                    }
                    Slider(
                        value = zoom,
                        onValueChange = { newZoom ->
                            if (viewportPx > 0f) updateZoom(newZoom, viewportPx)
                        },
                        valueRange = DrinkCropGeometry.MIN_ZOOM..DrinkCropGeometry.MAX_ZOOM,
                        modifier = Modifier.weight(1f).testTag("drink.crop.zoom"),
                        colors = SliderDefaults.colors(
                            thumbColor = BochoyColors.Accent,
                            activeTrackColor = BochoyColors.Accent,
                            inactiveTrackColor = BochoyColors.SliderTrack,
                        ),
                    )
                    IconButton(
                        onClick = { if (viewportPx > 0f) updateZoom(zoom + 0.25f, viewportPx) },
                        enabled = zoom < DrinkCropGeometry.MAX_ZOOM && viewportPx > 0f,
                    ) {
                        Icon(
                            Icons.Outlined.ZoomIn,
                            contentDescription = stringResource(R.string.drinks_crop_hint),
                            tint = BochoyColors.AccentDark,
                        )
                    }
                }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 22.dp)
                        .padding(bottom = 24.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    SecondaryButton(
                        text = stringResource(R.string.action_cancel),
                        onClick = onCancel,
                        modifier = Modifier.weight(1f),
                    )
                    PrimaryButton(
                        text = stringResource(R.string.drinks_crop_confirm),
                        onClick = {
                            if (isRendering || viewportPx <= 0f) return@PrimaryButton
                            isRendering = true
                            scope.launch {
                                val bytes = runCatching {
                                    DrinkImageProcessor.renderSquareJpeg(
                                        upright = bitmap,
                                        viewportPx = viewportPx,
                                        zoom = zoom,
                                        offset = offset,
                                    )
                                }.getOrNull()
                                isRendering = false
                                if (bytes != null) onConfirm(bytes)
                            }
                        },
                        modifier = Modifier.weight(1f).testTag("drink.crop.confirm"),
                        enabled = !isRendering,
                    )
                }
            }
        }
    }
}

@Composable
private fun CropGridOverlay(modifier: Modifier = Modifier) {
    Canvas(modifier = modifier) {
        val borderColor = Color.White.copy(alpha = 0.75f)
        val gridColor = Color.White.copy(alpha = 0.25f)
        drawRect(color = borderColor, style = androidx.compose.ui.graphics.drawscope.Stroke(width = 1.dp.toPx()))
        val thirdX = size.width / 3f
        val thirdY = size.height / 3f
        drawLine(gridColor, Offset(thirdX, 0f), Offset(thirdX, size.height), strokeWidth = 1f)
        drawLine(gridColor, Offset(thirdX * 2f, 0f), Offset(thirdX * 2f, size.height), strokeWidth = 1f)
        drawLine(gridColor, Offset(0f, thirdY), Offset(size.width, thirdY), strokeWidth = 1f)
        drawLine(gridColor, Offset(0f, thirdY * 2f), Offset(size.width, thirdY * 2f), strokeWidth = 1f)
    }
}
