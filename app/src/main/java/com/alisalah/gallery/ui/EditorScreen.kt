package com.alisalah.gallery.ui

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.media.MediaScannerConnection
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Crop
import androidx.compose.material.icons.filled.Flip
import androidx.compose.material.icons.filled.RotateLeft
import androidx.compose.material.icons.filled.RotateRight
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.alisalah.gallery.data.EditAdjustments
import com.alisalah.gallery.data.EditFilter
import com.alisalah.gallery.data.PhotoEditLogic
import com.alisalah.gallery.data.PhotoItem
import com.alisalah.gallery.image.FullImageLoader
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.math.roundToInt

private enum class EditTool(val labelAr: String, val icon: ImageVector) {
    ADJUST("ضبط", Icons.Default.Tune),
    FILTER("فلاتر", Icons.Default.AutoAwesome),
    CROP("قص", Icons.Default.Crop)
}

private enum class CropHandle { NONE, TL, TR, BL, BR, MOVE }

@Composable
fun EditorScreen(
    photo: PhotoItem,
    onClose: () -> Unit,
    onSaved: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var source by remember(photo.id) { mutableStateOf<Bitmap?>(FullImageLoader.peek(photo.id)) }
    var loadFailed by remember(photo.id) { mutableStateOf(false) }
    var adjustments by remember(photo.id) { mutableStateOf(EditAdjustments()) }
    var tool by remember(photo.id) { mutableStateOf(EditTool.ADJUST) }
    var saving by remember(photo.id) { mutableStateOf(false) }

    LaunchedEffect(photo.id) {
        if (source == null) {
            val loaded = FullImageLoader.load(context, photo)
            if (loaded != null) {
                source = loaded
                loadFailed = false
            } else {
                loadFailed = true
            }
        }
    }

    BackHandler(enabled = !saving) { onClose() }

    val oriented = remember(source, adjustments.rotation, adjustments.flipH, adjustments.flipV) {
        val src = source
        if (src == null) null
        else transformBitmap(src, adjustments.rotation, adjustments.flipH, adjustments.flipV)
    }
    val colorMatrix = remember(
        adjustments.filter,
        adjustments.brightness,
        adjustments.contrast,
        adjustments.saturation,
        adjustments.warmth
    ) {
        PhotoEditLogic.colorMatrix(adjustments)
    }

    val save: () -> Unit = save@{
        val src = oriented ?: return@save
        if (saving) return@save
        saving = true
        val snapshot = adjustments
        scope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching { saveEditedImage(context, src, snapshot) }
            }
            saving = false
            result.onSuccess {
                Toast.makeText(context, "تم حفظ الصورة في المعرض", Toast.LENGTH_LONG).show()
                onSaved()
                onClose()
            }.onFailure {
                Toast.makeText(context, "تعذر حفظ الصورة", Toast.LENGTH_SHORT).show()
            }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .statusBarsPadding()
                .padding(horizontal = 8.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            OneUiIconButton(
                icon = Icons.Default.Close,
                contentDescription = "إلغاء",
                onClick = { if (!saving) onClose() },
                background = Color.Transparent
            )
            Spacer(Modifier.width(6.dp))
            Text(
                "تعديل الصورة",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.weight(1f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Button(
                onClick = save,
                enabled = source != null && !saving,
                shape = RoundedCornerShape(50),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp)
            ) {
                if (saving) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(16.dp),
                        strokeWidth = 2.dp,
                        color = MaterialTheme.colorScheme.onPrimary
                    )
                    Spacer(Modifier.width(6.dp))
                } else {
                    Icon(Icons.Default.Check, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                }
                Text(if (saving) "جارٍ الحفظ" else "حفظ", fontWeight = FontWeight.Bold)
            }
        }

        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .background(Color.Black)
        ) {
            when {
                loadFailed -> {
                    Column(
                        modifier = Modifier.align(Alignment.Center),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text("تعذر تحميل الصورة", color = Color.White, fontWeight = FontWeight.Bold)
                        Spacer(Modifier.height(8.dp))
                        Text(
                            photo.displayName,
                            color = Color.White.copy(alpha = 0.7f),
                            fontSize = 12.sp,
                            textAlign = TextAlign.Center
                        )
                    }
                }
                oriented == null -> {
                    CircularProgressIndicator(
                        modifier = Modifier.align(Alignment.Center),
                        color = Color.White
                    )
                }
                else -> {
                    EditorCanvas(
                        bitmap = oriented,
                        cropMode = tool == EditTool.CROP,
                        cropLeft = adjustments.cropLeft,
                        cropTop = adjustments.cropTop,
                        cropRight = adjustments.cropRight,
                        cropBottom = adjustments.cropBottom,
                        matrix = colorMatrix,
                        onCropChange = { l, t, r, b ->
                            adjustments = adjustments.copy(
                                cropLeft = l,
                                cropTop = t,
                                cropRight = r,
                                cropBottom = b
                            )
                        }
                    )
                }
            }
        }

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(MaterialTheme.colorScheme.surface)
                .navigationBarsPadding()
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 8.dp)
            ) {
                when (tool) {
                    EditTool.ADJUST -> AdjustPanel(
                        adjustments = adjustments,
                        onChange = { adjustments = it }
                    )
                    EditTool.FILTER -> FilterPanel(
                        adjustments = adjustments,
                        onChange = { adjustments = it }
                    )
                    EditTool.CROP -> CropPanel(
                        adjustments = adjustments,
                        onChange = { adjustments = it }
                    )
                }
            }
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 6.dp)
            ) {
                EditTool.entries.forEach { item ->
                    val active = item == tool
                    val tint = if (active) MaterialTheme.colorScheme.primary
                    else MaterialTheme.colorScheme.onSurfaceVariant
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(16.dp))
                            .clickable { tool = item }
                            .padding(vertical = 6.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Box(
                            modifier = Modifier
                                .width(52.dp)
                                .height(28.dp)
                                .clip(RoundedCornerShape(50))
                                .background(
                                    if (active) MaterialTheme.colorScheme.primary.copy(alpha = 0.14f)
                                    else Color.Transparent
                                ),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                item.icon,
                                contentDescription = null,
                                tint = tint,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                        Spacer(Modifier.height(2.dp))
                        Text(
                            item.labelAr,
                            color = tint,
                            fontSize = 11.sp,
                            fontWeight = if (active) FontWeight.Bold else FontWeight.Medium
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun EditorCanvas(
    bitmap: Bitmap,
    cropMode: Boolean,
    cropLeft: Float,
    cropTop: Float,
    cropRight: Float,
    cropBottom: Float,
    matrix: FloatArray,
    onCropChange: (Float, Float, Float, Float) -> Unit
) {
    var boxSize by remember { mutableStateOf(IntSize.Zero) }
    val imageBitmap = remember(bitmap) { bitmap.asImageBitmap() }
    val colorFilter = remember(matrix) { ColorFilter.colorMatrix(ColorMatrix(matrix)) }
    val display = remember(boxSize, bitmap.width, bitmap.height) {
        computeFitRect(boxSize, bitmap.width, bitmap.height)
    }
    val displayState = rememberUpdatedState(display)
    val cropState = rememberUpdatedState(
        floatArrayOf(cropLeft.coerceIn(0f, 1f), cropTop.coerceIn(0f, 1f), cropRight.coerceIn(0f, 1f), cropBottom.coerceIn(0f, 1f))
    )
    val onCropChangeState = rememberUpdatedState(onCropChange)
    val handleTouchPx = with(LocalDensity.current) { 56.dp.toPx() }
    var activeHandle by remember { mutableStateOf(CropHandle.NONE) }

    Canvas(
        modifier = Modifier
            .fillMaxSize()
            .onSizeChanged { boxSize = it }
            .pointerInput(cropMode) {
                if (!cropMode) return@pointerInput
                detectDragGestures(
                    onDragStart = { pos ->
                        activeHandle = hitHandle(displayState.value, cropState.value, pos, handleTouchPx)
                    },
                    onDragEnd = { activeHandle = CropHandle.NONE },
                    onDragCancel = { activeHandle = CropHandle.NONE },
                    onDrag = { change, dragAmount ->
                        change.consume()
                        val handle = activeHandle
                        val d = displayState.value
                        if (handle == CropHandle.NONE || d.width <= 0f || d.height <= 0f) {
                            return@detectDragGestures
                        }
                        val c = cropState.value
                        var l = c[0]
                        var t = c[1]
                        var r = c[2]
                        var b = c[3]
                        val dx = dragAmount.x / d.width
                        val dy = dragAmount.y / d.height
                        val minSize = 0.08f
                        when (handle) {
                            CropHandle.TL -> {
                                l = (l + dx).coerceIn(0f, r - minSize)
                                t = (t + dy).coerceIn(0f, b - minSize)
                            }
                            CropHandle.TR -> {
                                r = (r + dx).coerceIn(l + minSize, 1f)
                                t = (t + dy).coerceIn(0f, b - minSize)
                            }
                            CropHandle.BL -> {
                                l = (l + dx).coerceIn(0f, r - minSize)
                                b = (b + dy).coerceIn(t + minSize, 1f)
                            }
                            CropHandle.BR -> {
                                r = (r + dx).coerceIn(l + minSize, 1f)
                                b = (b + dy).coerceIn(t + minSize, 1f)
                            }
                            CropHandle.MOVE -> {
                                val w = r - l
                                val h = b - t
                                val nl = (l + dx).coerceIn(0f, 1f - w)
                                val nt = (t + dy).coerceIn(0f, 1f - h)
                                l = nl
                                t = nt
                                r = nl + w
                                b = nt + h
                            }
                            CropHandle.NONE -> Unit
                        }
                        onCropChangeState.value(l, t, r, b)
                    }
                )
            }
    ) {
        val d = display
        if (d.width <= 0f || d.height <= 0f) return@Canvas
        drawImage(
            image = imageBitmap,
            dstOffset = IntOffset(d.left.roundToInt(), d.top.roundToInt()),
            dstSize = IntSize(d.width.roundToInt(), d.height.roundToInt()),
            colorFilter = colorFilter
        )
        if (cropMode) {
            val cl = d.left + cropLeft.coerceIn(0f, 1f) * d.width
            val ct = d.top + cropTop.coerceIn(0f, 1f) * d.height
            val cr = d.left + cropRight.coerceIn(0f, 1f) * d.width
            val cb = d.top + cropBottom.coerceIn(0f, 1f) * d.height
            val dim = Color.Black.copy(alpha = 0.58f)
            val fullW = size.width
            val fullH = size.height
            drawRect(dim, Offset(0f, 0f), Size(fullW, ct.coerceAtLeast(0f)))
            drawRect(dim, Offset(0f, cb), Size(fullW, (fullH - cb).coerceAtLeast(0f)))
            drawRect(dim, Offset(0f, ct), Size(cl.coerceAtLeast(0f), (cb - ct).coerceAtLeast(0f)))
            drawRect(dim, Offset(cr, ct), Size((fullW - cr).coerceAtLeast(0f), (cb - ct).coerceAtLeast(0f)))
            drawRect(
                color = Color.White,
                topLeft = Offset(cl, ct),
                size = Size((cr - cl).coerceAtLeast(0f), (cb - ct).coerceAtLeast(0f)),
                style = Stroke(width = 2.dp.toPx())
            )
            val grid = Color.White.copy(alpha = 0.35f)
            val hair = 1.dp.toPx()
            for (i in 1..2) {
                val gx = cl + (cr - cl) * i / 3f
                drawLine(grid, Offset(gx, ct), Offset(gx, cb), strokeWidth = hair)
                val gy = ct + (cb - ct) * i / 3f
                drawLine(grid, Offset(cl, gy), Offset(cr, gy), strokeWidth = hair)
            }
            val radius = 8.dp.toPx()
            listOf(Offset(cl, ct), Offset(cr, ct), Offset(cl, cb), Offset(cr, cb)).forEach { point ->
                drawCircle(Color.Black.copy(alpha = 0.35f), radius = radius + 2.dp.toPx(), center = point)
                drawCircle(Color.White, radius = radius, center = point)
            }
        }
    }
}

private fun computeFitRect(box: IntSize, imageW: Int, imageH: Int): Rect {
    if (box.width <= 0 || box.height <= 0 || imageW <= 0 || imageH <= 0) return Rect.Zero
    val scale = minOf(box.width.toFloat() / imageW, box.height.toFloat() / imageH)
    val drawW = imageW * scale
    val drawH = imageH * scale
    val left = (box.width - drawW) / 2f
    val top = (box.height - drawH) / 2f
    return Rect(left, top, left + drawW, top + drawH)
}

private fun hitHandle(display: Rect, crop: FloatArray, pos: Offset, touch: Float): CropHandle {
    if (display.width <= 0f || display.height <= 0f) return CropHandle.NONE
    val x1 = display.left + crop[0] * display.width
    val y1 = display.top + crop[1] * display.height
    val x2 = display.left + crop[2] * display.width
    val y2 = display.top + crop[3] * display.height
    val handles = listOf(
        CropHandle.TL to Offset(x1, y1),
        CropHandle.TR to Offset(x2, y1),
        CropHandle.BL to Offset(x1, y2),
        CropHandle.BR to Offset(x2, y2)
    )
    val nearest = handles.minByOrNull { (it.second - pos).getDistance() } ?: return CropHandle.NONE
    if ((nearest.second - pos).getDistance() <= touch) return nearest.first
    if (pos.x in x1..x2 && pos.y in y1..y2) return CropHandle.MOVE
    return CropHandle.NONE
}

@Composable
private fun AdjustPanel(adjustments: EditAdjustments, onChange: (EditAdjustments) -> Unit) {
    Column {
        AdjustSliderRow("السطوع", adjustments.brightness) {
            onChange(adjustments.copy(brightness = it))
        }
        AdjustSliderRow("التباين", adjustments.contrast) {
            onChange(adjustments.copy(contrast = it))
        }
        AdjustSliderRow("التشبع", adjustments.saturation) {
            onChange(adjustments.copy(saturation = it))
        }
        AdjustSliderRow("الدفء", adjustments.warmth) {
            onChange(adjustments.copy(warmth = it))
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.End
        ) {
            TextButton(onClick = {
                onChange(
                    adjustments.copy(
                        brightness = 0f,
                        contrast = 0f,
                        saturation = 0f,
                        warmth = 0f
                    )
                )
            }) {
                Text("إعادة ضبط", fontSize = 12.sp)
            }
        }
    }
}

@Composable
private fun AdjustSliderRow(label: String, value: Float, onChange: (Float) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(
            label,
            fontSize = 12.sp,
            fontWeight = FontWeight.Medium,
            modifier = Modifier.width(58.dp)
        )
        Slider(
            value = value,
            onValueChange = onChange,
            valueRange = -1f..1f,
            modifier = Modifier
                .weight(1f)
                .height(38.dp)
        )
        Text(
            "${(value * 100).roundToInt()}",
            fontSize = 11.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.End,
            modifier = Modifier.width(34.dp)
        )
    }
}

@Composable
private fun FilterPanel(adjustments: EditAdjustments, onChange: (EditAdjustments) -> Unit) {
    LazyRow(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        contentPadding = PaddingValues(vertical = 4.dp)
    ) {
        items(EditFilter.entries) { filter ->
            val active = adjustments.filter == filter
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(50))
                    .background(
                        if (active) MaterialTheme.colorScheme.primary
                        else MaterialTheme.colorScheme.surfaceVariant
                    )
                    .clickable { onChange(adjustments.copy(filter = filter)) }
                    .padding(horizontal = 14.dp, vertical = 9.dp)
            ) {
                Text(
                    filter.labelAr,
                    color = if (active) MaterialTheme.colorScheme.onPrimary
                    else MaterialTheme.colorScheme.onSurfaceVariant,
                    fontSize = 13.sp,
                    fontWeight = if (active) FontWeight.Bold else FontWeight.Medium
                )
            }
        }
    }
}

@Composable
private fun CropPanel(adjustments: EditAdjustments, onChange: (EditAdjustments) -> Unit) {
    val resetCrop = adjustments.copy(
        cropLeft = 0f,
        cropTop = 0f,
        cropRight = 1f,
        cropBottom = 1f
    )
    Column {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            CropAction("تدوير لليسار", Icons.Default.RotateLeft, Modifier.weight(1f)) {
                onChange(
                    resetCrop.copy(rotation = PhotoEditLogic.rotate(adjustments.rotation, false))
                )
            }
            CropAction("تدوير لليمين", Icons.Default.RotateRight, Modifier.weight(1f)) {
                onChange(
                    resetCrop.copy(rotation = PhotoEditLogic.rotate(adjustments.rotation, true))
                )
            }
            CropAction("قلب أفقي", Icons.Default.Flip, Modifier.weight(1f)) {
                onChange(resetCrop.copy(flipH = !adjustments.flipH))
            }
            CropAction("قلب رأسي", Icons.Default.Flip, Modifier.weight(1f), rotateIcon = true) {
                onChange(resetCrop.copy(flipV = !adjustments.flipV))
            }
        }
        Spacer(Modifier.height(4.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                "اسحب زوايا الإطار أو حرّكه لقص الصورة",
                fontSize = 11.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.weight(1f)
            )
            TextButton(onClick = {
                onChange(adjustments.copy(
                    rotation = 0,
                    flipH = false,
                    flipV = false,
                    cropLeft = 0f,
                    cropTop = 0f,
                    cropRight = 1f,
                    cropBottom = 1f
                ))
            }) {
                Text("إعادة ضبط", fontSize = 12.sp)
            }
        }
    }
}

@Composable
private fun CropAction(
    label: String,
    icon: ImageVector,
    modifier: Modifier = Modifier,
    rotateIcon: Boolean = false,
    onClick: () -> Unit
) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Icon(
            icon,
            contentDescription = label,
            tint = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier
                .size(22.dp)
                .then(if (rotateIcon) Modifier.graphicsLayer { rotationZ = 90f } else Modifier)
        )
        Spacer(Modifier.height(4.dp))
        Text(
            label,
            fontSize = 10.sp,
            fontWeight = FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

private fun transformBitmap(src: Bitmap, rotation: Int, flipH: Boolean, flipV: Boolean): Bitmap {
    if (rotation == 0 && !flipH && !flipV) return src
    val matrix = android.graphics.Matrix()
    if (rotation != 0) matrix.postRotate(rotation.toFloat())
    if (flipH || flipV) matrix.postScale(if (flipH) -1f else 1f, if (flipV) -1f else 1f)
    return runCatching {
        Bitmap.createBitmap(src, 0, 0, src.width, src.height, matrix, true)
    }.getOrDefault(src)
}

private fun saveEditedImage(context: Context, oriented: Bitmap, adj: EditAdjustments): String {
    val crop = PhotoEditLogic.cropRect(
        oriented.width, oriented.height,
        adj.cropLeft, adj.cropTop, adj.cropRight, adj.cropBottom
    )
    val cropped = if (crop[0] == 0 && crop[1] == 0 &&
        crop[2] == oriented.width && crop[3] == oriented.height
    ) {
        oriented
    } else {
        Bitmap.createBitmap(oriented, crop[0], crop[1], crop[2], crop[3])
    }
    val output = Bitmap.createBitmap(cropped.width, cropped.height, Bitmap.Config.ARGB_8888)
    try {
        val canvas = android.graphics.Canvas(output)
        val paint = android.graphics.Paint(
            android.graphics.Paint.ANTI_ALIAS_FLAG or android.graphics.Paint.FILTER_BITMAP_FLAG
        )
        if (adj.hasColorChanges) {
            paint.colorFilter = android.graphics.ColorMatrixColorFilter(PhotoEditLogic.colorMatrix(adj))
        }
        canvas.drawBitmap(cropped, 0f, 0f, paint)

        val name = "IMG_edit_${System.currentTimeMillis()}.jpg"
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val resolver = context.contentResolver
            val values = ContentValues().apply {
                put(MediaStore.Images.Media.DISPLAY_NAME, name)
                put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg")
                put(
                    MediaStore.Images.Media.RELATIVE_PATH,
                    "${Environment.DIRECTORY_PICTURES}/GalleryEditor"
                )
                put(MediaStore.Images.Media.IS_PENDING, 1)
            }
            val uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
                ?: error("insert failed")
            try {
                resolver.openOutputStream(uri)?.use { out ->
                    if (!output.compress(Bitmap.CompressFormat.JPEG, 95, out)) error("compress failed")
                } ?: error("open stream failed")
                values.clear()
                values.put(MediaStore.Images.Media.IS_PENDING, 0)
                resolver.update(uri, values, null, null)
            } catch (t: Throwable) {
                runCatching { resolver.delete(uri, null, null) }
                throw t
            }
        } else {
            @Suppress("DEPRECATION")
            val baseDir = context.getExternalFilesDir(Environment.DIRECTORY_PICTURES) ?: context.filesDir
            val dir = File(baseDir, "GalleryEditor").apply { mkdirs() }
            val file = File(dir, name)
            file.outputStream().use { out ->
                if (!output.compress(Bitmap.CompressFormat.JPEG, 95, out)) error("compress failed")
            }
            MediaScannerConnection.scanFile(
                context, arrayOf(file.absolutePath), arrayOf("image/jpeg"), null
            )
        }
        return name
    } finally {
        if (cropped !== oriented) runCatching { cropped.recycle() }
        runCatching { output.recycle() }
    }
}
