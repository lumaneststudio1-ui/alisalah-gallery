package com.alisalah.gallery.ui

import android.app.Activity
import android.app.WallpaperManager
import android.graphics.Bitmap
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Wallpaper
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.alisalah.gallery.data.GalleryLogic
import com.alisalah.gallery.data.PhotoItem
import com.alisalah.gallery.image.FullImageLoader
import com.alisalah.gallery.root.RootMediaCache
import com.alisalah.gallery.root.RootShell
import com.alisalah.gallery.sharePhotos
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun ViewerScreen(
    photos: List<PhotoItem>,
    initialIndex: Int,
    favorites: Set<String>,
    onClose: () -> Unit,
    onToggleFavorite: (PhotoItem) -> Unit,
    onPhotoDeleted: (PhotoItem) -> Unit,
    onPhotoSaved: () -> Unit = {},
    autoSlideshow: Boolean = false
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val safeInitial = initialIndex.coerceIn(0, (photos.size - 1).coerceAtLeast(0))
    val pagerState = rememberPagerState(initialPage = safeInitial) { photos.size }

    var controlsVisible by remember { mutableStateOf(!autoSlideshow) }
    var menuOpen by remember { mutableStateOf(false) }
    var infoOpen by remember { mutableStateOf(false) }
    var deleteTarget by remember { mutableStateOf<PhotoItem?>(null) }
    var editTarget by remember { mutableStateOf<PhotoItem?>(null) }
    var slideshow by remember { mutableStateOf(autoSlideshow) }

    val currentPhoto = photos.getOrNull(pagerState.currentPage.coerceIn(0, (photos.size - 1).coerceAtLeast(0)))

    BackHandler(enabled = true) {
        if (slideshow) slideshow = false else onClose()
    }

    LaunchedEffect(pagerState.currentPage, photos.size) {
        currentPhoto?.let { FullImageLoader.preloadNeighbors(context, photos, pagerState.currentPage) }
    }

    LaunchedEffect(slideshow, pagerState.currentPage) {
        if (slideshow && photos.size > 1) {
            delay(3200)
            val next = (pagerState.currentPage + 1) % photos.size
            pagerState.animateScrollToPage(next)
        }
    }

    val deleteLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartIntentSenderForResult()
    ) { result ->
        val target = deleteTarget
        deleteTarget = null
        if (result.resultCode == Activity.RESULT_OK && target != null) {
            FullImageLoader.evict(target.id)
            onPhotoDeleted(target)
        }
    }

    val requestDelete: (PhotoItem) -> Unit = { photo ->
        if (photo.isRootFile) {
            scope.launch {
                val path = photo.rootPath
                val ok = withContext(Dispatchers.IO) {
                    if (path != null) RootShell.deleteFile(path) else false
                }
                if (ok) {
                    path?.let { runCatching { RootMediaCache.remove(context, it) } }
                    FullImageLoader.evict(photo.id)
                    onPhotoDeleted(photo)
                } else {
                    Toast.makeText(context, "تعذر حذف الصورة", Toast.LENGTH_SHORT).show()
                }
            }
        } else {
        val uri = Uri.parse(photo.uri)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            runCatching {
                val pi = MediaStore.createDeleteRequest(context.contentResolver, listOf(uri))
                deleteLauncher.launch(IntentSenderRequest.Builder(pi.intentSender).build())
            }.onFailure {
                Toast.makeText(context, "تعذر حذف الصورة", Toast.LENGTH_SHORT).show()
            }
        } else {
            scope.launch {
                val ok = withContext(Dispatchers.IO) {
                    runCatching { context.contentResolver.delete(uri, null, null) > 0 }.getOrDefault(false)
                }
                if (ok) {
                    FullImageLoader.evict(photo.id)
                    onPhotoDeleted(photo)
                } else {
                    Toast.makeText(context, "تعذر حذف الصورة", Toast.LENGTH_SHORT).show()
                }
            }
        }
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
    ) {
        HorizontalPager(
            state = pagerState,
            beyondViewportPageCount = 1,
            modifier = Modifier.fillMaxSize()
        ) { page ->
            val photo = photos.getOrNull(page)
            if (photo != null) {
                ZoomablePhoto(
                    photo = photo,
                    active = page == pagerState.currentPage,
                    onSingleTap = { controlsVisible = !controlsVisible }
                )
            }
        }

        if (controlsVisible && photos.isNotEmpty()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Color.Black.copy(alpha = 0.55f))
                    .statusBarsPadding()
                    .padding(horizontal = 6.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                OverlayIconButton(
                    icon = Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = "رجوع",
                    onClick = onClose
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    "${pagerState.currentPage + 1} / ${photos.size}",
                    color = Color.White,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.weight(1f)
                )
                val photo = currentPhoto
                if (photo != null) {
                    val isFav = photo.id.toString() in favorites
                    OverlayIconButton(
                        icon = if (isFav) Icons.Default.Favorite else Icons.Default.FavoriteBorder,
                        contentDescription = if (isFav) "إزالة من المفضلة" else "إضافة إلى المفضلة",
                        tint = if (isFav) Color(0xFFFF5A78) else Color.White,
                        onClick = { onToggleFavorite(photo) }
                    )
                    if (!photo.isRootFile) {
                        Spacer(Modifier.width(4.dp))
                        OverlayIconButton(
                            icon = Icons.Default.Share,
                            contentDescription = "مشاركة",
                            onClick = { sharePhotos(context, listOf(photo)) }
                        )
                    }
                    Spacer(Modifier.width(4.dp))
                    Box {
                        OverlayIconButton(
                            icon = Icons.Default.MoreVert,
                            contentDescription = "المزيد",
                            onClick = { menuOpen = true }
                        )
                        DropdownMenu(
                            expanded = menuOpen,
                            onDismissRequest = { menuOpen = false },
                            shape = RoundedCornerShape(20.dp),
                            containerColor = Color(0xFF1C1C1E)
                        ) {
                            DarkMenuItem("عرض الشرائح", Icons.Default.PlayArrow) {
                                menuOpen = false
                                slideshow = true
                                controlsVisible = false
                            }
                            DarkMenuItem("تعيين كخلفية", Icons.Default.Wallpaper) {
                                menuOpen = false
                                setAsWallpaper(context, photo, scope)
                            }
                            DarkMenuItem("معلومات", Icons.Default.Info) {
                                menuOpen = false
                                infoOpen = true
                            }
                            DarkMenuItem("تعديل", Icons.Default.Edit) {
                                menuOpen = false
                                editTarget = photo
                            }
                            DarkMenuItem("حذف", Icons.Default.DeleteOutline, tint = Color(0xFFFF453A)) {
                                menuOpen = false
                                deleteTarget = photo
                            }
                        }
                    }
                }
            }
        }

        if (controlsVisible && slideshow) {
            Row(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .navigationBarsPadding()
                    .padding(bottom = 28.dp)
                    .clip(RoundedCornerShape(50))
                    .background(Color.Black.copy(alpha = 0.6f))
                    .clickable { slideshow = false }
                    .padding(horizontal = 16.dp, vertical = 8.dp)
            ) {
                Text("إيقاف عرض الشرائح", color = Color.White, fontSize = 13.sp)
            }
        }
    }

    val info = currentPhoto
    if (infoOpen && info != null) {
        val fav = info.id.toString() in favorites
        AlertDialog(
            onDismissRequest = { infoOpen = false },
            shape = RoundedCornerShape(26.dp),
            containerColor = MaterialTheme.colorScheme.surface,
            title = {
                Text("معلومات الصورة", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    InfoRow("الاسم", info.displayName)
                    InfoRow("الألبوم", info.bucketName)
                    InfoRow("التاريخ", GalleryLogic.formatDate(info.dateTakenMs))
                    InfoRow("الأبعاد", GalleryLogic.formatResolution(info.width, info.height))
                    InfoRow("الحجم", GalleryLogic.formatBytes(info.sizeBytes))
                    InfoRow("النوع", info.mimeType)
                    InfoRow("المسار", info.relativePath.ifBlank { "—" })
                    InfoRow("المفضلة", if (fav) "نعم" else "لا")
                }
            },
            confirmButton = {
                TextButton(onClick = { infoOpen = false }) {
                    Text("حسناً", fontWeight = FontWeight.Bold)
                }
            }
        )
    }

    val editing = editTarget
    if (editing != null) {
        EditorScreen(
            photo = editing,
            onClose = { editTarget = null },
            onSaved = onPhotoSaved
        )
    }

    val pendingDelete = deleteTarget
    if (pendingDelete != null) {
        AlertDialog(
            onDismissRequest = { deleteTarget = null },
            shape = RoundedCornerShape(28.dp),
            containerColor = MaterialTheme.colorScheme.surface,
            title = { Text("حذف الصورة؟", fontWeight = FontWeight.Bold) },
            text = { Text("سيتم حذف «${pendingDelete.displayName}» من الجهاز نهائياً بعد التأكيد.") },
            confirmButton = {
                TextButton(onClick = {
                    val target = pendingDelete
                    deleteTarget = null
                    requestDelete(target)
                }) {
                    Text("حذف", color = MaterialTheme.colorScheme.error, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { deleteTarget = null }) {
                    Text("إلغاء", fontWeight = FontWeight.SemiBold)
                }
            }
        )
    }
}

@Composable
private fun InfoRow(label: String, value: String) {
    Column {
        Text(
            label,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            fontSize = 11.sp
        )
        Text(
            value,
            fontSize = 14.sp,
            fontWeight = FontWeight.Medium,
            maxLines = 3
        )
    }
}

@Composable
private fun DarkMenuItem(
    text: String,
    icon: ImageVector,
    tint: Color = Color.White,
    onClick: () -> Unit
) {
    DropdownMenuItem(
        text = { Text(text, color = Color.White) },
        leadingIcon = { Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(20.dp)) },
        onClick = onClick
    )
}

@Composable
private fun OverlayIconButton(
    icon: ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
    tint: Color = Color.White
) {
    Box(
        modifier = Modifier
            .size(42.dp)
            .clip(CircleShape)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            icon,
            contentDescription = contentDescription,
            tint = tint,
            modifier = Modifier.size(22.dp)
        )
    }
}

private fun setAsWallpaper(
    context: android.content.Context,
    photo: PhotoItem,
    scope: kotlinx.coroutines.CoroutineScope
) {
    Toast.makeText(context, "جاري تعيين الخلفية...", Toast.LENGTH_SHORT).show()
    scope.launch {
        val ok = withContext(Dispatchers.IO) {
            runCatching {
                context.contentResolver.openInputStream(Uri.parse(photo.uri))?.use { input ->
                    WallpaperManager.getInstance(context).setStream(input)
                } != null
            }.getOrDefault(false)
        }
        withContext(Dispatchers.Main) {
            Toast.makeText(
                context,
                if (ok) "تم تعيين الخلفية" else "تعذر تعيين الخلفية",
                Toast.LENGTH_SHORT
            ).show()
        }
    }
}

@Composable
private fun ZoomablePhoto(
    photo: PhotoItem,
    active: Boolean,
    onSingleTap: () -> Unit
) {
    val context = LocalContext.current
    var bitmap by remember(photo.id) { mutableStateOf<Bitmap?>(FullImageLoader.peek(photo.id)) }
    var failed by remember(photo.id) { mutableStateOf(false) }
    var scale by remember(photo.id) { mutableFloatStateOf(1f) }
    var offset by remember(photo.id) { mutableStateOf(Offset.Zero) }
    var boxSize by remember { mutableStateOf(IntSize.Zero) }

    LaunchedEffect(photo.id, active) {
        if (bitmap == null) {
            val loaded = FullImageLoader.load(context, photo)
            if (loaded != null) {
                bitmap = loaded
                failed = false
            } else {
                failed = true
            }
        }
    }

    fun clampOffset(candidate: Offset, zoom: Float): Offset {
        if (zoom <= 1f || boxSize == IntSize.Zero) return Offset.Zero
        val maxX = (boxSize.width * (zoom - 1f)) / 2f
        val maxY = (boxSize.height * (zoom - 1f)) / 2f
        return Offset(
            candidate.x.coerceIn(-maxX, maxX),
            candidate.y.coerceIn(-maxY, maxY)
        )
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .onSizeChanged { boxSize = it }
            .pointerInput(photo.id) {
                detectTapGestures(
                    onTap = { onSingleTap() },
                    onDoubleTap = {
                        if (scale > 1.05f) {
                            scale = 1f
                            offset = Offset.Zero
                        } else {
                            scale = 2.5f
                        }
                    }
                )
            }
            .pointerInput(photo.id) {
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false)
                    do {
                        val event = awaitPointerEvent()
                        if (event.changes.size > 1) {
                            val zoomChange = event.calculateZoom()
                            val panChange = event.calculatePan()
                            if (zoomChange != 1f) {
                                val nextScale = (scale * zoomChange).coerceIn(1f, 5f)
                                val ratio = nextScale / scale
                                val nextOffset = clampOffset(offset * ratio + panChange, nextScale)
                                scale = nextScale
                                offset = nextOffset
                            } else if (scale > 1f && panChange != Offset.Zero) {
                                offset = clampOffset(offset + panChange, scale)
                            }
                            event.changes.forEach { it.consume() }
                        }
                    } while (event.changes.any { it.pressed })
                }
            },
        contentAlignment = Alignment.Center
    ) {
        val bmp = bitmap
        if (bmp != null) {
            val imageBitmap = remember(bmp) { bmp.asImageBitmap() }
            Image(
                bitmap = imageBitmap,
                contentDescription = photo.displayName,
                contentScale = ContentScale.Fit,
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        scaleX = scale
                        scaleY = scale
                        translationX = offset.x
                        translationY = offset.y
                    }
            )
        } else if (failed) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text("تعذر تحميل الصورة", color = Color.White, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(6.dp))
                Text(photo.displayName, color = Color.White.copy(alpha = 0.7f), fontSize = 12.sp, textAlign = TextAlign.Center)
            }
        } else {
            CircularProgressIndicator(color = Color.White, strokeWidth = 2.5.dp)
        }
    }
}
