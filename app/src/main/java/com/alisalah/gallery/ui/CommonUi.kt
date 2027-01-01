package com.alisalah.gallery.ui

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerInputScope
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.alisalah.gallery.data.GalleryLogic
import com.alisalah.gallery.data.PhotoItem
import com.alisalah.gallery.image.ThumbnailLoader
import kotlinx.coroutines.withTimeoutOrNull
import java.util.TimeZone

@Composable
fun rememberPhotoThumb(item: PhotoItem, sizePx: Int): Bitmap? {
    val context = LocalContext.current
    val key = ThumbnailLoader.key(item, sizePx)
    var bitmap by remember(key) { mutableStateOf(ThumbnailLoader.peek(item, sizePx)) }
    LaunchedEffect(key) {
        if (bitmap == null) {
            bitmap = ThumbnailLoader.load(context, item, sizePx)
        }
    }
    return bitmap
}

@Composable
fun PhotoCell(
    photo: PhotoItem,
    thumbSizePx: Int,
    selected: Boolean,
    selectionMode: Boolean,
    favorite: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val bitmap = rememberPhotoThumb(photo, thumbSizePx)
    Box(
        modifier = modifier
            .aspectRatio(1f)
            .clip(RoundedCornerShape(6.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant)
            .clickable(onClick = onClick)
    ) {
        if (bitmap != null) {
            val imageBitmap = remember(bitmap) { bitmap.asImageBitmap() }
            Image(
                bitmap = imageBitmap,
                contentDescription = photo.displayName,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
        } else {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Icon(
                    Icons.Default.Image,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.35f),
                    modifier = Modifier.size(24.dp)
                )
            }
        }

        if (favorite && !selectionMode) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(5.dp)
                    .size(20.dp)
                    .clip(CircleShape)
                    .background(Color.Black.copy(alpha = 0.35f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    Icons.Default.Favorite,
                    contentDescription = "مفضلة",
                    tint = Color.White,
                    modifier = Modifier.size(11.dp)
                )
            }
        }

        if (photo.isRootFile) {
            Box(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(4.dp)
                    .clip(RoundedCornerShape(6.dp))
                    .background(Color.Black.copy(alpha = 0.55f))
                    .padding(horizontal = 4.dp, vertical = 1.dp)
            ) {
                Text(
                    "روت",
                    color = Color.White,
                    fontSize = 9.sp,
                    fontWeight = FontWeight.Bold
                )
            }
        }

        if (selectionMode) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        if (selected) MaterialTheme.colorScheme.primary.copy(alpha = 0.38f)
                        else Color.Black.copy(alpha = 0.08f)
                    )
            )
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(6.dp)
                    .size(22.dp)
                    .clip(CircleShape)
                    .background(
                        if (selected) MaterialTheme.colorScheme.primary
                        else Color.Black.copy(alpha = 0.30f)
                    )
                    .border(1.5.dp, Color.White, CircleShape),
                contentAlignment = Alignment.Center
            ) {
                if (selected) {
                    Icon(
                        Icons.Default.Check,
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(14.dp)
                    )
                }
            }
        }
    }
}

/** حالة مشتركة لتحديد مواضع خلايا الشبكة أثناء السحب. */
private class GridDragState {
    var container: LayoutCoordinates? = null
    val bounds = HashMap<Long, Rect>()
}

private const val PINCH_STEP = 1.15f

/** ضغطة مطولة على صورة ثم سحب الإصبع لتحديد بقية الصور (مثل معرض سامسونج). */
private suspend fun PointerInputScope.detectLongPressDragSelect(
    state: GridDragState,
    photoForId: (Long) -> PhotoItem?,
    onLongPress: (PhotoItem) -> Unit,
    onDragOver: (anchorId: Long, currentId: Long) -> Unit
) {
    awaitEachGesture {
        val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
        val downId = down.id
        val coords = state.container?.takeIf { it.isAttached } ?: return@awaitEachGesture
        val downRoot = coords.localToRoot(down.position)
        val hitId = state.bounds.entries.firstOrNull { it.value.contains(downRoot) }?.key
        val hitPhoto = hitId?.let(photoForId) ?: return@awaitEachGesture

        var early = false
        withTimeoutOrNull(viewConfiguration.longPressTimeoutMillis) {
            while (!early) {
                val event = awaitPointerEvent(PointerEventPass.Initial)
                val pressed = event.changes.filter { it.pressed }
                val change = event.changes.firstOrNull { it.id == downId }
                if (change == null || !change.pressed || pressed.size > 1 ||
                    (change.position - down.position).getDistance() > viewConfiguration.touchSlop
                ) {
                    early = true
                }
            }
        }
        if (early) return@awaitEachGesture

        onLongPress(hitPhoto)
        val anchorId = hitPhoto.id
        var lastId: Long? = hitPhoto.id
        while (true) {
            val event = awaitPointerEvent(PointerEventPass.Initial)
            val change = event.changes.firstOrNull { it.id == downId } ?: break
            if (!change.pressed) {
                change.consume()
                break
            }
            change.consume()
            val root = state.container?.takeIf { it.isAttached }?.localToRoot(change.position) ?: continue
            val id = state.bounds.entries.firstOrNull { it.value.contains(root) }?.key ?: continue
            if (id != lastId) {
                lastId = id
                onDragOver(anchorId, id)
            }
        }
    }
}

/** ضغط بإصبعين لتكبير/تصغير الشبكة: delta = -1 أعمدة أقل (صور أكبر)، +1 أعمدة أكثر. */
internal suspend fun PointerInputScope.detectPinchToStepColumns(
    onStep: (Int) -> Unit
) {
    awaitEachGesture {
        awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
        var pinching = false
        var zoomAccum = 1f
        while (true) {
            val event = awaitPointerEvent(PointerEventPass.Initial)
            val pressed = event.changes.filter { it.pressed }
            if (pressed.isEmpty()) {
                if (pinching) event.changes.forEach { it.consume() }
                break
            }
            if (pressed.size >= 2) {
                if (!pinching) {
                    pinching = true
                    zoomAccum = 1f
                }
                val zoom = event.calculateZoom()
                if (zoom.isFinite() && zoom > 0f) zoomAccum *= zoom
                if (zoomAccum >= PINCH_STEP) {
                    onStep(-1)
                    zoomAccum = 1f
                } else if (zoomAccum <= 1f / PINCH_STEP) {
                    onStep(1)
                    zoomAccum = 1f
                }
                event.changes.forEach { it.consume() }
            } else if (pinching) {
                event.changes.forEach { it.consume() }
            }
        }
    }
}

@Composable
private fun GridPhotoCell(
    photo: PhotoItem,
    dragState: GridDragState,
    thumbSizePx: Int,
    selected: Boolean,
    selectionMode: Boolean,
    favorite: Boolean,
    onClick: () -> Unit
) {
    DisposableEffect(photo.id, dragState) {
        onDispose { dragState.bounds.remove(photo.id) }
    }
    PhotoCell(
        photo = photo,
        thumbSizePx = thumbSizePx,
        selected = selected,
        selectionMode = selectionMode,
        favorite = favorite,
        onClick = onClick,
        modifier = Modifier.onGloballyPositioned { coords ->
            dragState.bounds[photo.id] = coords.boundsInRoot()
        }
    )
}

@Composable
fun PhotoGrid(
    photos: List<PhotoItem>,
    columns: Int,
    thumbSizePx: Int,
    selectedIds: Set<Long>,
    selectionMode: Boolean,
    favorites: Set<String>,
    groupedByDay: Boolean,
    onOpen: (Int) -> Unit,
    onToggleSelect: (PhotoItem) -> Unit,
    onLongPressSelect: (PhotoItem) -> Unit,
    onDragRange: (List<Long>) -> Unit,
    onStepColumns: (Int) -> Unit,
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(start = 2.dp, end = 2.dp, top = 2.dp, bottom = 12.dp)
) {
    val dragState = remember { GridDragState() }
    val photoById = remember(photos) { photos.associateBy { it.id } }
    val photoIds = remember(photos) { photos.map { it.id } }
    val indexById = remember(photos) {
        val map = HashMap<Long, Int>(photos.size)
        photos.forEachIndexed { index, photo -> map[photo.id] = index }
        map
    }
    val photoByIdState = rememberUpdatedState(photoById)
    val photoIdsState = rememberUpdatedState(photoIds)
    val indexByIdState = rememberUpdatedState(indexById)
    val longPressState = rememberUpdatedState(onLongPressSelect)
    val dragRangeState = rememberUpdatedState(onDragRange)
    val stepColumnsState = rememberUpdatedState(onStepColumns)

    Box(
        modifier = modifier
            .onGloballyPositioned { dragState.container = it }
            .pointerInput(dragState) {
                detectLongPressDragSelect(
                    state = dragState,
                    photoForId = { photoByIdState.value[it] },
                    onLongPress = { longPressState.value(it) },
                    onDragOver = { anchorId, currentId ->
                        val a = indexByIdState.value[anchorId]
                        val b = indexByIdState.value[currentId]
                        if (a != null && b != null) {
                            val lo = minOf(a, b)
                            val hi = maxOf(a, b)
                            dragRangeState.value(photoIdsState.value.subList(lo, hi + 1))
                        }
                    }
                )
            }
            .pointerInput(Unit) {
                detectPinchToStepColumns { delta -> stepColumnsState.value(delta) }
            }
    ) {
        if (groupedByDay) {
            val now = remember { System.currentTimeMillis() }
            val groups = remember(photos) {
                val tz = TimeZone.getDefault()
                val map = LinkedHashMap<Long, MutableList<IndexedValue<PhotoItem>>>()
                photos.forEachIndexed { index, photo ->
                    val day = GalleryLogic.startOfDay(photo.dateTakenMs, tz)
                    map.getOrPut(day) { ArrayList() }.add(IndexedValue(index, photo))
                }
                map.entries.map { it.key to it.value }
            }
            LazyVerticalGrid(
                columns = GridCells.Fixed(columns),
                modifier = Modifier.fillMaxSize(),
                contentPadding = contentPadding,
                horizontalArrangement = Arrangement.spacedBy(2.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                groups.forEach { (day, list) ->
                    item(key = "header_$day", span = { GridItemSpan(maxLineSpan) }) {
                        Text(
                            text = GalleryLogic.dayLabel(day, now),
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(start = 10.dp, end = 10.dp, top = 12.dp, bottom = 6.dp)
                        )
                    }
                    items(
                        items = list,
                        key = { it.value.id }
                    ) { indexed ->
                        val photo = indexed.value
                        GridPhotoCell(
                            photo = photo,
                            dragState = dragState,
                            thumbSizePx = thumbSizePx,
                            selected = photo.id in selectedIds,
                            selectionMode = selectionMode,
                            favorite = photo.id.toString() in favorites,
                            onClick = {
                                if (selectionMode) onToggleSelect(photo) else onOpen(indexed.index)
                            }
                        )
                    }
                }
            }
        } else {
            LazyVerticalGrid(
                columns = GridCells.Fixed(columns),
                modifier = Modifier.fillMaxSize(),
                contentPadding = contentPadding,
                horizontalArrangement = Arrangement.spacedBy(2.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                itemsIndexed(
                    items = photos,
                    key = { _, photo -> photo.id }
                ) { index, photo ->
                    GridPhotoCell(
                        photo = photo,
                        dragState = dragState,
                        thumbSizePx = thumbSizePx,
                        selected = photo.id in selectedIds,
                        selectionMode = selectionMode,
                        favorite = photo.id.toString() in favorites,
                        onClick = {
                            if (selectionMode) onToggleSelect(photo) else onOpen(index)
                        }
                    )
                }
            }
        }
    }
}

@Composable
fun OneUiIconButton(
    icon: ImageVector,
    contentDescription: String?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    tint: Color = MaterialTheme.colorScheme.onSurface,
    background: Color = MaterialTheme.colorScheme.surfaceVariant,
    size: Dp = 42.dp,
    iconSize: Dp = 21.dp,
    enabled: Boolean = true
) {
    Box(
        modifier = modifier
            .size(size)
            .clip(CircleShape)
            .background(if (enabled) background else background.copy(alpha = 0.4f))
            .clickable(enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = if (enabled) tint else tint.copy(alpha = 0.4f),
            modifier = Modifier.size(iconSize)
        )
    }
}

@Composable
fun EmptyState(
    title: String,
    subtitle: String? = null,
    icon: ImageVector = Icons.Default.PhotoLibrary,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 32.dp, vertical = 72.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(
            modifier = Modifier
                .size(82.dp)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.surfaceVariant),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                icon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(36.dp)
            )
        }
        Spacer(Modifier.height(18.dp))
        Text(
            title,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
            textAlign = TextAlign.Center
        )
        if (!subtitle.isNullOrBlank()) {
            Spacer(Modifier.height(6.dp))
            Text(
                subtitle,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center
            )
        }
    }
}

@Composable
fun PermissionGate(
    onRequestPermission: () -> Unit,
    onOpenSettings: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .padding(horizontal = 28.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Box(
            modifier = Modifier
                .size(96.dp)
                .clip(RoundedCornerShape(30.dp))
                .background(MaterialTheme.colorScheme.primaryContainer),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                Icons.Default.PhotoLibrary,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(46.dp)
            )
        }
        Spacer(Modifier.height(24.dp))
        Text(
            "مرحباً بك في معرضي",
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.Bold
        )
        Spacer(Modifier.height(10.dp))
        Text(
            "نحتاج إذن الوصول إلى صورك لعرضها بسرعة وبشكل آمن. لا نرفع أي صورة إلى الإنترنت.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center
        )
        Spacer(Modifier.height(26.dp))
        Button(
            onClick = onRequestPermission,
            shape = RoundedCornerShape(50),
            colors = ButtonDefaults.buttonColors(
                containerColor = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary
            ),
            contentPadding = PaddingValues(horizontal = 28.dp, vertical = 14.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Text("السماح بالوصول إلى الصور", fontWeight = FontWeight.Bold, fontSize = 15.sp)
        }
        Spacer(Modifier.height(8.dp))
        TextButton(onClick = onOpenSettings) {
            Text("فتح إعدادات التطبيق", fontWeight = FontWeight.SemiBold)
        }
    }
}

/** شريط بطاقة ألبوم بأسلوب One UI. */
@Composable
fun SectionHeader(
    title: String,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    action: (@Composable () -> Unit)? = null
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                title,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (!subtitle.isNullOrBlank()) {
                Text(
                    subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        action?.invoke()
    }
}
