package com.alisalah.gallery.ui

import android.graphics.Bitmap
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Face
import androidx.compose.material.icons.filled.Image
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.alisalah.gallery.data.FaceBox
import com.alisalah.gallery.data.PhotoItem

@Composable
fun AnalyzeScreen(
    analysis: AnalysisState,
    photoCount: Int = 0,
    onStart: () -> Unit,
    onCancel: () -> Unit,
    onOpen: (List<PhotoItem>, Int) -> Unit,
    onDelete: (List<PhotoItem>) -> Unit,
    modifier: Modifier = Modifier
) {
    var subTab by rememberSaveable { mutableStateOf(0) }
    var selected by remember { mutableStateOf<Set<Long>>(emptySet()) }
    val done = analysis as? AnalysisState.Done

    LaunchedEffect(done?.groups) {
        if (done != null) {
            selected = done.groups
                .flatMap { g -> g.items.filter { it.id != g.bestId } }
                .map { it.id }
                .toSet()
        }
    }

    BackHandler(enabled = subTab == 0 && selected.isNotEmpty()) {
        selected = emptySet()
    }

    Column(modifier.fillMaxSize()) {
        when (analysis) {
            is AnalysisState.Idle -> AnalyzeIntro(photoCount = photoCount, onStart = onStart)
            is AnalysisState.Running -> AnalyzeProgress(analysis = analysis, onCancel = onCancel)
            is AnalysisState.Error -> AnalyzeError(message = analysis.message, onRetry = onStart)
            is AnalysisState.Done -> {
                when {
                    analysis.scannedCount == 0 -> {
                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .verticalScroll(rememberScrollState()),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            EmptyState(
                                title = "لا توجد صور لتحليلها",
                                subtitle = "أضف صوراً إلى هاتفك ثم أعد المحاولة.",
                                icon = Icons.Default.Image
                            )
                            OutlinedButton(onClick = onStart) { Text("إعادة التحليل") }
                        }
                    }
                    else -> {
                        AnalyzeSubTabRow(
                            selectedTab = subTab,
                            groupCount = analysis.groups.size,
                            facePhotoCount = analysis.facePhotos.size,
                            onSelect = { subTab = it }
                        )
                        Box(Modifier.weight(1f)) {
                            if (subTab == 0) {
                                SimilarTab(
                                    done = analysis,
                                    selected = selected,
                                    onToggle = { id ->
                                        selected = if (id in selected) selected - id else selected + id
                                    },
                                    onOpen = onOpen,
                                    onStart = onStart
                                )
                            } else {
                                FacesTab(done = analysis, onOpen = onOpen, onStart = onStart)
                            }
                        }
                        if (subTab == 0 && selected.isNotEmpty()) {
                            AnalyzeDeleteBar(
                                count = selected.size,
                                onClear = { selected = emptySet() },
                                onDelete = {
                                    val map = analysis.groups.flatMap { it.items }.associateBy { it.id }
                                    val items = selected.mapNotNull { map[it] }
                                    if (items.isNotEmpty()) onDelete(items)
                                }
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun AnalyzeIntro(photoCount: Int, onStart: () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Spacer(Modifier.height(28.dp))
        Box(
            modifier = Modifier
                .size(86.dp)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.primaryContainer),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                Icons.Default.AutoAwesome,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(40.dp)
            )
        }
        Spacer(Modifier.height(16.dp))
        Text(
            "تحليل الصور",
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.Bold
        )
        Spacer(Modifier.height(8.dp))
        Text(
            "تحليل ذكي على جهازك بدون إنترنت: يكشف الصور المتشابهة والوجوه. يبدأ تلقائياً في الخلفية وتُحفظ النتائج، لذا ستكون جاهزة فوراً في المرات القادمة.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(horizontal = 8.dp)
        )
        if (photoCount > 0) {
            Spacer(Modifier.height(10.dp))
            Text(
                "سيتم فحص $photoCount صورة لأول مرة فقط، ثم تُحلَّل الصور الجديدة وحدها لاحقاً. يمكنك إلغاء التحليل في أي لحظة.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(horizontal = 8.dp)
            )
        }
        Spacer(Modifier.height(22.dp))
        AnalyzeFeatureCard(
            icon = Icons.Default.AutoAwesome,
            title = "الصور المتشابهة",
            subtitle = "تجميع اللقطات المتقاربة وتحديد الزائد منها تلقائياً للحذف"
        )
        Spacer(Modifier.height(10.dp))
        AnalyzeFeatureCard(
            icon = Icons.Default.Face,
            title = "اكتشاف الوجوه",
            subtitle = "عرض الصور التي تحتوي على وجوه مع عدد الوجوه في كل صورة"
        )
        Spacer(Modifier.height(26.dp))
        Button(
            onClick = onStart,
            shape = RoundedCornerShape(50),
            modifier = Modifier
                .fillMaxWidth()
                .height(52.dp)
        ) {
            Text("بدء التحليل", fontWeight = FontWeight.Bold, fontSize = 16.sp)
        }
        Spacer(Modifier.height(24.dp))
    }
}

@Composable
private fun AnalyzeFeatureCard(icon: ImageVector, title: String, subtitle: String) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(22.dp))
            .background(MaterialTheme.colorScheme.surface)
            .padding(14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(44.dp)
                .clip(RoundedCornerShape(14.dp))
                .background(MaterialTheme.colorScheme.primaryContainer),
            contentAlignment = Alignment.Center
        ) {
            Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(22.dp))
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
            Text(
                subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun AnalyzeProgress(analysis: AnalysisState.Running, onCancel: () -> Unit) {
    val fraction = if (analysis.total > 0) {
        (analysis.done.toFloat() / analysis.total.toFloat()).coerceIn(0f, 1f)
    } else 0f
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Box(contentAlignment = Alignment.Center) {
            CircularProgressIndicator(
                progress = { fraction },
                modifier = Modifier.size(104.dp),
                strokeWidth = 8.dp,
                trackColor = MaterialTheme.colorScheme.surfaceVariant
            )
            Text(
                "${(fraction * 100).toInt()}%",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold
            )
        }
        Spacer(Modifier.height(22.dp))
        Text(analysis.stage, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(6.dp))
        Text(
            "${analysis.done} من ${analysis.total} صورة",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Text(
            "يتم التحليل في الخلفية، ويمكنك متابعة استخدام المعرض أثناء ذلك. النتائج تُحفظ تلقائياً.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(horizontal = 16.dp)
        )
        Spacer(Modifier.height(18.dp))
        TextButton(onClick = onCancel) {
            Text("إلغاء التحليل", fontWeight = FontWeight.SemiBold)
        }
    }
}

@Composable
private fun AnalyzeError(message: String, onRetry: () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Icon(
            Icons.Default.Image,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.error,
            modifier = Modifier.size(54.dp)
        )
        Spacer(Modifier.height(12.dp))
        Text("تعذر تحليل الصور", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(6.dp))
        Text(
            message,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center
        )
        Spacer(Modifier.height(16.dp))
        Button(onClick = onRetry, shape = RoundedCornerShape(50)) {
            Text("إعادة المحاولة", fontWeight = FontWeight.Bold)
        }
    }
}

@Composable
private fun AnalyzeSubTabRow(
    selectedTab: Int,
    groupCount: Int,
    facePhotoCount: Int,
    onSelect: (Int) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        AnalyzeSubTab(
            label = "متشابهة ($groupCount)",
            icon = Icons.Default.AutoAwesome,
            selected = selectedTab == 0,
            onClick = { onSelect(0) },
            modifier = Modifier.weight(1f)
        )
        AnalyzeSubTab(
            label = "الوجوه ($facePhotoCount)",
            icon = Icons.Default.Face,
            selected = selectedTab == 1,
            onClick = { onSelect(1) },
            modifier = Modifier.weight(1f)
        )
    }
}

@Composable
private fun AnalyzeSubTab(
    label: String,
    icon: ImageVector,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val bg = if (selected) MaterialTheme.colorScheme.primaryContainer
    else MaterialTheme.colorScheme.surfaceVariant
    val fg = if (selected) MaterialTheme.colorScheme.onPrimaryContainer
    else MaterialTheme.colorScheme.onSurfaceVariant
    Row(
        modifier = modifier
            .clip(RoundedCornerShape(50))
            .background(bg)
            .clickable(onClick = onClick)
            .padding(vertical = 10.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(icon, contentDescription = null, tint = fg, modifier = Modifier.size(17.dp))
        Spacer(Modifier.width(6.dp))
        Text(label, color = fg, fontSize = 13.sp, fontWeight = FontWeight.Bold, maxLines = 1)
    }
}

@Composable
private fun SimilarTab(
    done: AnalysisState.Done,
    selected: Set<Long>,
    onToggle: (Long) -> Unit,
    onOpen: (List<PhotoItem>, Int) -> Unit,
    onStart: () -> Unit
) {
    if (done.groups.isEmpty()) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState()),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            EmptyState(
                title = "لا توجد صور متشابهة",
                subtitle = "تم فحص ${done.scannedCount} صورة ولم نجد مجموعات متشابهة.",
                icon = Icons.Default.CheckCircle
            )
            OutlinedButton(onClick = onStart) { Text("إعادة التحليل") }
        }
        return
    }
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 8.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item(key = "summary") {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(22.dp))
                    .background(MaterialTheme.colorScheme.surface)
                    .padding(start = 14.dp, end = 6.dp, top = 10.dp, bottom = 12.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        Icons.Default.AutoAwesome,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        "${done.groups.size} مجموعة متشابهة",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.weight(1f)
                    )
                    TextButton(onClick = onStart) { Text("إعادة التحليل", fontSize = 12.sp) }
                }
                Text(
                    "تم فحص ${done.scannedCount} صورة. الصور المحددة (ما عدا الأفضل في كل مجموعة) جاهزة للحذف — راجعها ثم اضغط حذف.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(end = 8.dp)
                )
            }
        }
        itemsIndexed(done.groups, key = { _, g -> "group_${g.id}" }) { index, group ->
            SimilarGroupCard(
                index = index,
                group = group,
                selected = selected,
                onToggle = onToggle,
                onOpen = onOpen
            )
        }
    }
}

@Composable
private fun SimilarGroupCard(
    index: Int,
    group: SimilarGroup,
    selected: Set<Long>,
    onToggle: (Long) -> Unit,
    onOpen: (List<PhotoItem>, Int) -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(22.dp))
            .background(MaterialTheme.colorScheme.surface)
            .padding(vertical = 10.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 14.dp, end = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("مجموعة ${index + 1}", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
            Spacer(Modifier.width(8.dp))
            val chipBg = if (group.identical) MaterialTheme.colorScheme.errorContainer
            else MaterialTheme.colorScheme.primaryContainer
            val chipFg = if (group.identical) MaterialTheme.colorScheme.onErrorContainer
            else MaterialTheme.colorScheme.onPrimaryContainer
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(50))
                    .background(chipBg)
                    .padding(horizontal = 8.dp, vertical = 2.dp)
            ) {
                Text(
                    if (group.identical) "متطابقة" else "متشابهة",
                    color = chipFg,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold
                )
            }
            Spacer(Modifier.weight(1f))
            TextButton(
                onClick = { onOpen(group.items, 0) },
                contentPadding = PaddingValues(horizontal = 8.dp)
            ) {
                Text("معاينة", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
            }
        }
        Spacer(Modifier.height(6.dp))
        LazyRow(
            contentPadding = PaddingValues(horizontal = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            itemsIndexed(group.items, key = { _, p -> p.id }) { _, photo ->
                SimilarPhotoTile(
                    photo = photo,
                    isBest = photo.id == group.bestId,
                    selected = photo.id in selected,
                    onClick = { onToggle(photo.id) }
                )
            }
        }
    }
}

@Composable
private fun SimilarPhotoTile(
    photo: PhotoItem,
    isBest: Boolean,
    selected: Boolean,
    onClick: () -> Unit
) {
    val thumb = rememberPhotoThumb(photo, 256)
    Box(
        modifier = Modifier
            .size(116.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant)
            .clickable(onClick = onClick)
    ) {
        if (thumb != null) {
            val imageBitmap = remember(thumb) { thumb.asImageBitmap() }
            Image(
                bitmap = imageBitmap,
                contentDescription = photo.displayName,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
        } else {
            Icon(
                Icons.Default.Image,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f),
                modifier = Modifier
                    .align(Alignment.Center)
                    .size(24.dp)
            )
        }
        if (selected) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.18f))
            )
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .border(3.dp, MaterialTheme.colorScheme.primary, RoundedCornerShape(16.dp))
            )
        }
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
        if (isBest) {
            Box(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(6.dp)
                    .clip(RoundedCornerShape(50))
                    .background(MaterialTheme.colorScheme.primary)
                    .padding(horizontal = 8.dp, vertical = 3.dp)
            ) {
                Text(
                    "الأفضل",
                    color = MaterialTheme.colorScheme.onPrimary,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold
                )
            }
        }
    }
}

@Composable
private fun FacesTab(
    done: AnalysisState.Done,
    onOpen: (List<PhotoItem>, Int) -> Unit,
    onStart: () -> Unit
) {
    if (done.facePhotos.isEmpty()) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState()),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            EmptyState(
                title = "لم يتم العثور على وجوه",
                subtitle = "تم فحص ${done.scannedCount} صورة دون اكتشاف وجوه واضحة.",
                icon = Icons.Default.Face
            )
            OutlinedButton(onClick = onStart) { Text("إعادة التحليل") }
        }
        return
    }
    val photos = remember(done.facePhotos) { done.facePhotos.map { it.photo } }
    LazyVerticalGrid(
        columns = GridCells.Fixed(3),
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 8.dp, bottom = 24.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        item(key = "faces_header", span = { GridItemSpan(maxLineSpan) }) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(22.dp))
                    .background(MaterialTheme.colorScheme.surface)
                    .padding(start = 14.dp, end = 6.dp, top = 10.dp, bottom = 12.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        Icons.Default.Face,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        "${done.faceCount} وجه في ${done.facePhotos.size} صورة",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.weight(1f)
                    )
                    TextButton(onClick = onStart) { Text("إعادة التحليل", fontSize = 12.sp) }
                }
                Spacer(Modifier.height(8.dp))
                LazyRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    contentPadding = PaddingValues(end = 8.dp)
                ) {
                    itemsIndexed(done.facePhotos, key = { _, fp -> "avatar_${fp.photo.id}" }) { index, fp ->
                        FaceAvatar(fp = fp, onClick = { onOpen(photos, index) })
                    }
                }
            }
        }
        itemsIndexed(done.facePhotos, key = { _, fp -> "photo_${fp.photo.id}" }) { index, fp ->
            FacePhotoTile(fp = fp, onClick = { onOpen(photos, index) })
        }
    }
}

@Composable
private fun FaceAvatar(fp: FacePhoto, onClick: () -> Unit) {
    val thumb = rememberPhotoThumb(fp.photo, 256)
    val face = fp.faces.firstOrNull()
    val cropped = remember(thumb, face) { cropFace(thumb, face) }
    Box(
        modifier = Modifier
            .size(66.dp)
            .clip(CircleShape)
            .background(MaterialTheme.colorScheme.surfaceVariant)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        if (cropped != null) {
            val imageBitmap = remember(cropped) { cropped.asImageBitmap() }
            Image(
                bitmap = imageBitmap,
                contentDescription = fp.photo.displayName,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
        } else {
            Icon(
                Icons.Default.Face,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(28.dp)
            )
        }
    }
}

private fun cropFace(thumb: Bitmap?, face: FaceBox?): Bitmap? {
    if (thumb == null || face == null) return null
    return runCatching {
        val l = (face.left * thumb.width).toInt().coerceIn(0, thumb.width - 1)
        val t = (face.top * thumb.height).toInt().coerceIn(0, thumb.height - 1)
        val r = (face.right * thumb.width).toInt().coerceIn(l + 1, thumb.width)
        val b = (face.bottom * thumb.height).toInt().coerceIn(t + 1, thumb.height)
        val side = minOf(r - l, b - t).coerceAtLeast(1)
        val cx = (l + r) / 2
        val cy = (t + b) / 2
        val x = (cx - side / 2).coerceIn(0, thumb.width - side)
        val y = (cy - side / 2).coerceIn(0, thumb.height - side)
        Bitmap.createBitmap(thumb, x, y, side, side)
    }.getOrNull()
}

@Composable
private fun FacePhotoTile(fp: FacePhoto, onClick: () -> Unit) {
    val thumb = rememberPhotoThumb(fp.photo, 256)
    Box(
        modifier = Modifier
            .aspectRatio(1f)
            .clip(RoundedCornerShape(16.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant)
            .clickable(onClick = onClick)
    ) {
        if (thumb != null) {
            val imageBitmap = remember(thumb) { thumb.asImageBitmap() }
            Image(
                bitmap = imageBitmap,
                contentDescription = fp.photo.displayName,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
        } else {
            Icon(
                Icons.Default.Image,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f),
                modifier = Modifier
                    .align(Alignment.Center)
                    .size(24.dp)
            )
        }
        Box(
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(6.dp)
                .clip(RoundedCornerShape(50))
                .background(Color.Black.copy(alpha = 0.6f))
                .padding(horizontal = 6.dp, vertical = 2.dp)
        ) {
            Text(
                if (fp.faces.size == 1) "وجه" else "${fp.faces.size} وجوه",
                color = Color.White,
                fontSize = 10.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun AnalyzeDeleteBar(
    count: Int,
    onClear: () -> Unit,
    onDelete: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.surface)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                "المحدد: $count",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.weight(1f)
            )
            TextButton(onClick = onClear) {
                Text("إلغاء التحديد", fontWeight = FontWeight.SemiBold)
            }
            Spacer(Modifier.width(6.dp))
            Button(
                onClick = onDelete,
                shape = RoundedCornerShape(50),
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.error,
                    contentColor = MaterialTheme.colorScheme.onError
                )
            ) {
                Icon(
                    Icons.Default.DeleteOutline,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(Modifier.width(6.dp))
                Text("حذف", fontWeight = FontWeight.Bold)
            }
        }
    }
}
