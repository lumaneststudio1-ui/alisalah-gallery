package com.alisalah.gallery.ui

import android.app.Activity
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.items as lazyRowItems
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.PhotoAlbum
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Sort
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.alisalah.gallery.MediaAccess
import com.alisalah.gallery.data.Album
import com.alisalah.gallery.data.GalleryLogic
import com.alisalah.gallery.data.PhotoItem
import com.alisalah.gallery.data.SmartCategory
import com.alisalah.gallery.data.SortMode
import com.alisalah.gallery.data.Story
import com.alisalah.gallery.image.ThumbnailLoader
import com.alisalah.gallery.root.RootMediaCache
import com.alisalah.gallery.root.RootShell
import com.alisalah.gallery.sharePhotos
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private enum class GalleryTab(val labelAr: String) {
    PHOTOS("الصور"),
    ALBUMS("الألبومات"),
    FAVORITES("المفضلة"),
    ANALYZE("تحليل")
}

private fun filterPhotos(list: List<PhotoItem>, query: String): List<PhotoItem> {
    val q = query.trim()
    if (q.isEmpty()) return list
    return list.filter {
        it.displayName.contains(q, ignoreCase = true) ||
            it.bucketName.contains(q, ignoreCase = true) ||
            it.relativePath.contains(q, ignoreCase = true)
    }
}

private fun thumbSizeFor(columns: Int): Int = when (columns) {
    2 -> 512
    3 -> 384
    4 -> 320
    5 -> 256
    else -> 224
}

@Composable
fun GalleryScreen(
    viewModel: GalleryViewModel,
    hasAccess: MediaAccess,
    onRequestPermission: () -> Unit,
    onOpenSettings: () -> Unit,
    onExit: () -> Unit
) {
    val state by viewModel.state.collectAsState()
    val analysis by viewModel.analysis.collectAsState()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val haptic = LocalHapticFeedback.current

    var selectedTab by rememberSaveable { mutableStateOf(GalleryTab.PHOTOS) }
    var settingsOpen by rememberSaveable { mutableStateOf(false) }
    var searchOpen by remember { mutableStateOf(false) }
    var searchQuery by remember { mutableStateOf("") }
    var selection by remember { mutableStateOf<Set<Long>>(emptySet()) }
    var dragBaseSelection by remember { mutableStateOf<Set<Long>>(emptySet()) }
    var activeAlbumId by rememberSaveable { mutableStateOf<String?>(null) }
    var sortMenuOpen by remember { mutableStateOf(false) }
    var deleteConfirm by remember { mutableStateOf<List<PhotoItem>>(emptyList()) }
    var pendingDeleteIds by remember { mutableStateOf<Set<Long>>(emptySet()) }

    var viewerOpen by remember { mutableStateOf(false) }
    var viewerList by remember { mutableStateOf<List<PhotoItem>>(emptyList()) }
    var viewerIndex by remember { mutableStateOf(0) }
    var viewerSlideshow by remember { mutableStateOf(false) }
    var categoryKey by rememberSaveable { mutableStateOf(SmartCategory.ALL.name) }
    val smartCategory = SmartCategory.entries.firstOrNull { it.name == categoryKey } ?: SmartCategory.ALL

    LaunchedEffect(Unit) {
        ThumbnailLoader.trimDisk(context)
    }

    val deleteLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartIntentSenderForResult()
    ) { result ->
        val ids = pendingDeleteIds
        pendingDeleteIds = emptySet()
        if (result.resultCode == Activity.RESULT_OK && ids.isNotEmpty()) {
            viewModel.removePhotosLocally(ids)
            viewModel.refresh(force = true)
            selection = selection - ids
            if (viewerOpen) {
                viewerList = viewerList.filterNot { it.id in ids }
                if (viewerList.isEmpty()) {
                    viewerOpen = false
                } else {
                    viewerIndex = viewerIndex.coerceAtMost(viewerList.lastIndex)
                }
            }
        }
    }

    val performDelete: (List<PhotoItem>) -> Unit = { items ->
        if (items.isNotEmpty()) {
            val rootItems = items.filter { it.isRootFile }
            val mediaItems = items.filterNot { it.isRootFile }
            if (rootItems.isNotEmpty()) {
                scope.launch {
                    val deleted = withContext(Dispatchers.IO) {
                        rootItems.filter { item ->
                            val path = item.rootPath
                            val ok = path != null && RootShell.deleteFile(path)
                            if (ok && path != null) {
                                runCatching { RootMediaCache.remove(context, path) }
                            }
                            ok
                        }.map { it.id }.toSet()
                    }
                    if (deleted.isNotEmpty()) {
                        viewModel.removePhotosLocally(deleted)
                        viewModel.refresh(force = true)
                        selection = selection - deleted
                        if (viewerOpen) {
                            viewerList = viewerList.filterNot { it.id in deleted }
                            if (viewerList.isEmpty()) {
                                viewerOpen = false
                            } else {
                                viewerIndex = viewerIndex.coerceAtMost(viewerList.lastIndex)
                            }
                        }
                    }
                    if (deleted.size < rootItems.size) {
                        Toast.makeText(context, "تعذر حذف بعض الملفات", Toast.LENGTH_SHORT).show()
                    }
                }
            }
            if (mediaItems.isNotEmpty()) {
                val uris = mediaItems.map { Uri.parse(it.uri) }
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    runCatching {
                        val pi = MediaStore.createDeleteRequest(context.contentResolver, uris)
                        pendingDeleteIds = mediaItems.map { it.id }.toSet()
                        deleteLauncher.launch(IntentSenderRequest.Builder(pi.intentSender).build())
                    }.onFailure {
                        Toast.makeText(context, "تعذر حذف الصور", Toast.LENGTH_SHORT).show()
                    }
                } else {
                    scope.launch {
                        val ids = withContext(Dispatchers.IO) {
                            mediaItems.filter { item ->
                                runCatching {
                                    context.contentResolver.delete(Uri.parse(item.uri), null, null) > 0
                                }.getOrDefault(false)
                            }.map { it.id }.toSet()
                        }
                        if (ids.isNotEmpty()) {
                            viewModel.removePhotosLocally(ids)
                            viewModel.refresh(force = true)
                            selection = selection - ids
                        } else {
                            Toast.makeText(context, "تعذر حذف الصور", Toast.LENGTH_SHORT).show()
                        }
                    }
                }
            }
        }
    }

    BackHandler(enabled = hasAccess != MediaAccess.NONE && !viewerOpen) {
        when {
            settingsOpen -> settingsOpen = false
            selection.isNotEmpty() -> selection = emptySet()
            searchOpen -> {
                searchOpen = false
                searchQuery = ""
            }
            activeAlbumId != null -> activeAlbumId = null
            selectedTab != GalleryTab.PHOTOS -> {
                selectedTab = GalleryTab.PHOTOS
                searchOpen = false
                searchQuery = ""
            }
            else -> onExit()
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        if (hasAccess == MediaAccess.NONE) {
            PermissionGate(
                onRequestPermission = onRequestPermission,
                onOpenSettings = onOpenSettings
            )
        } else if (settingsOpen) {
            SettingsScreen(
                viewModel = viewModel,
                onBack = { settingsOpen = false }
            )
        } else {
            val activeAlbum = activeAlbumId?.let { id -> state.albums.firstOrNull { it.id == id } }
            val favoritePhotos = remember(state.photos, state.favorites, state.sortMode) {
                GalleryLogic.sortPhotos(
                    state.photos.filter { it.id.toString() in state.favorites },
                    state.sortMode
                )
            }
            val categoryPhotos = remember(state.photos, smartCategory) {
                GalleryLogic.filterByCategory(state.photos, smartCategory)
            }
            val timelinePhotos = filterPhotos(categoryPhotos, searchQuery)
            val favoriteFiltered = filterPhotos(favoritePhotos, searchQuery)
            val stories = remember(state.photos) { GalleryLogic.buildStories(state.photos) }
            val sortedAlbumPhotos = remember(activeAlbum?.items, state.sortMode) {
                activeAlbum?.let { GalleryLogic.sortPhotos(it.items, state.sortMode) } ?: emptyList()
            }
            val albumPhotos = filterPhotos(sortedAlbumPhotos, searchQuery)
            val columns = state.columns
            val thumbSizePx = thumbSizeFor(columns)
            val selectionMode = selection.isNotEmpty()
            val currentVisible = when {
                activeAlbum != null -> albumPhotos
                selectedTab == GalleryTab.FAVORITES -> favoriteFiltered
                selectedTab == GalleryTab.PHOTOS -> timelinePhotos
                else -> emptyList()
            }
            val selectedPhotos = currentVisible.filter { it.id in selection }

            val openViewer: (List<PhotoItem>, Int) -> Unit = { list, index ->
                if (list.isNotEmpty()) {
                    viewerList = list
                    viewerIndex = index.coerceIn(0, list.lastIndex)
                    viewerSlideshow = false
                    viewerOpen = true
                }
            }
            val openStory: (Story) -> Unit = { story ->
                if (story.items.isNotEmpty()) {
                    viewerList = story.items
                    viewerIndex = 0
                    viewerSlideshow = true
                    viewerOpen = true
                }
            }
            val toggleSelect: (PhotoItem) -> Unit = { photo ->
                selection = if (photo.id in selection) selection - photo.id else selection + photo.id
            }
            val longPressSelect: (PhotoItem) -> Unit = { photo ->
                if (selection.isEmpty()) {
                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                }
                dragBaseSelection = selection
                if (photo.id !in selection) selection = selection + photo.id
            }
            val applyDragRange: (List<Long>) -> Unit = { rangeIds ->
                selection = dragBaseSelection + rangeIds
            }
            val stepPhotoColumns: (Int) -> Unit = { delta ->
                viewModel.setColumns(GalleryLogic.clampColumns(state.columns + delta))
            }
            val stepAlbumColumns: (Int) -> Unit = { delta ->
                viewModel.setAlbumColumns(GalleryLogic.clampAlbumColumns(state.albumColumns + delta))
            }
            val selectTab: (GalleryTab) -> Unit = { tab ->
                if (tab != selectedTab || activeAlbumId != null) {
                    selectedTab = tab
                    activeAlbumId = null
                    selection = emptySet()
                    searchOpen = false
                    searchQuery = ""
                }
            }

            Column(Modifier.fillMaxSize()) {
                when {
                    selectionMode -> SelectionTopBar(
                        count = selectedPhotos.size.coerceAtLeast(selection.size),
                        onClose = { selection = emptySet() },
                        onShare = { sharePhotos(context, selectedPhotos) },
                        onFavorite = {
                            viewModel.addFavorites(selectedPhotos.map { it.id })
                            selection = emptySet()
                            Toast.makeText(context, "تمت الإضافة إلى المفضلة", Toast.LENGTH_SHORT).show()
                        },
                        onDelete = { if (selectedPhotos.isNotEmpty()) deleteConfirm = selectedPhotos }
                    )

                    activeAlbum != null -> DetailTopBar(
                        title = activeAlbum.name,
                        subtitle = "${albumPhotos.size} صورة",
                        onBack = { activeAlbumId = null },
                        onCycleColumns = { viewModel.setColumns(GalleryLogic.nextColumns(columns)) }
                    )

                    else -> RootTopBar(
                        title = when (selectedTab) {
                            GalleryTab.PHOTOS -> "الصور"
                            GalleryTab.ALBUMS -> "الألبومات"
                            GalleryTab.FAVORITES -> "المفضلة"
                            GalleryTab.ANALYZE -> "تحليل الصور"
                        },
                        subtitle = when (selectedTab) {
                            GalleryTab.PHOTOS -> "${timelinePhotos.size} صورة"
                            GalleryTab.ALBUMS -> "${state.albums.size} ألبوم"
                            GalleryTab.FAVORITES -> "${favoriteFiltered.size} صورة"
                            GalleryTab.ANALYZE -> when (val a = analysis) {
                                is AnalysisState.Running -> a.stage
                                is AnalysisState.Done ->
                                    "${a.scannedCount} صورة • ${a.groups.size} مجموعة • ${a.faceCount} وجه"
                                is AnalysisState.Error -> "تعذر التحليل"
                                AnalysisState.Idle -> "الصور المتشابهة والوجوه"
                            }
                        },
                        searchOpen = searchOpen,
                        searchQuery = searchQuery,
                        onSearchQuery = { searchQuery = it },
                        onToggleSearch = {
                            if (searchOpen) searchQuery = ""
                            searchOpen = !searchOpen
                        },
                        sortMenuOpen = sortMenuOpen,
                        onSortMenuChange = { sortMenuOpen = it },
                        sortMode = state.sortMode,
                        onSortMode = { mode ->
                            viewModel.updateSort(mode)
                            sortMenuOpen = false
                        },
                        showSort = selectedTab != GalleryTab.ALBUMS && selectedTab != GalleryTab.ANALYZE,
                        showColumns = selectedTab != GalleryTab.ANALYZE,
                        showSearch = selectedTab != GalleryTab.ANALYZE,
                        onCycleColumns = {
                            if (selectedTab == GalleryTab.ALBUMS) {
                                viewModel.setAlbumColumns(GalleryLogic.nextAlbumColumns(state.albumColumns))
                            } else {
                                viewModel.setColumns(GalleryLogic.nextColumns(columns))
                            }
                        },
                        onOpenSettings = { settingsOpen = true }
                    )
                }

                if (selectedTab == GalleryTab.PHOTOS && activeAlbum == null &&
                    !selectionMode && !searchOpen && state.photos.isNotEmpty()
                ) {
                    SmartCategoryRow(
                        selected = smartCategory,
                        onSelect = { categoryKey = it.name }
                    )
                }

                if (hasAccess == MediaAccess.PARTIAL && !selectionMode) {
                    PartialAccessBanner(onAllowAll = onRequestPermission)
                }

                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                ) {
                    when {
                        state.loading && state.photos.isEmpty() -> {
                            Column(
                                modifier = Modifier.align(Alignment.Center),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
                                Spacer(Modifier.height(14.dp))
                                Text(
                                    "جاري تجهيز صورك...",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }

                        activeAlbum != null -> {
                            if (albumPhotos.isEmpty()) {
                                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                    EmptyState(
                                        title = "لا توجد صور في هذا الألبوم",
                                        icon = Icons.Default.PhotoAlbum
                                    )
                                }
                            } else {
                                PhotoGrid(
                                    photos = albumPhotos,
                                    columns = columns,
                                    thumbSizePx = thumbSizePx,
                                    selectedIds = selection,
                                    selectionMode = selectionMode,
                                    favorites = state.favorites,
                                    groupedByDay = state.sortMode == SortMode.NEWEST || state.sortMode == SortMode.OLDEST,
                                    onOpen = { index -> openViewer(albumPhotos, index) },
                                    onToggleSelect = toggleSelect,
                                    onLongPressSelect = longPressSelect,
                                    onDragRange = applyDragRange,
                                    onStepColumns = stepPhotoColumns,
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .navigationBarsPadding()
                                )
                            }
                        }

                        selectedTab == GalleryTab.ALBUMS -> {
                            AlbumsContent(
                                albums = state.albums,
                                stories = stories,
                                query = searchQuery,
                                columns = state.albumColumns,
                                onStepColumns = stepAlbumColumns,
                                onOpenAlbum = { album ->
                                    activeAlbumId = album.id
                                    selection = emptySet()
                                    searchOpen = false
                                    searchQuery = ""
                                },
                                onOpenStory = openStory
                            )
                        }

                        selectedTab == GalleryTab.FAVORITES -> {
                            if (favoriteFiltered.isEmpty()) {
                                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                    EmptyState(
                                        title = if (searchQuery.isBlank()) "لا توجد صور مفضلة" else "لا توجد نتائج",
                                        subtitle = if (searchQuery.isBlank()) "اضغط مطولاً على أي صورة ثم اختر المفضلة، أو اضغط النجمة أثناء العرض." else null,
                                        icon = Icons.Default.Favorite
                                    )
                                }
                            } else {
                                PhotoGrid(
                                    photos = favoriteFiltered,
                                    columns = columns,
                                    thumbSizePx = thumbSizePx,
                                    selectedIds = selection,
                                    selectionMode = selectionMode,
                                    favorites = state.favorites,
                                    groupedByDay = state.sortMode == SortMode.NEWEST || state.sortMode == SortMode.OLDEST,
                                    onOpen = { index -> openViewer(favoriteFiltered, index) },
                                    onToggleSelect = toggleSelect,
                                    onLongPressSelect = longPressSelect,
                                    onDragRange = applyDragRange,
                                    onStepColumns = stepPhotoColumns,
                                    modifier = Modifier.fillMaxSize()
                                )
                            }
                        }

                        selectedTab == GalleryTab.ANALYZE -> {
                            AnalyzeScreen(
                                analysis = analysis,
                                photoCount = state.photos.size,
                                onStart = { viewModel.startAnalysis() },
                                onCancel = { viewModel.cancelAnalysis() },
                                onOpen = { list, index -> openViewer(list, index) },
                                onDelete = { items -> if (items.isNotEmpty()) deleteConfirm = items }
                            )
                        }

                        else -> {
                            if (timelinePhotos.isEmpty()) {
                                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                    EmptyState(
                                        title = when {
                                            searchQuery.isNotBlank() -> "لا توجد نتائج"
                                            smartCategory != SmartCategory.ALL -> "لا توجد صور في «${smartCategory.labelAr}»"
                                            else -> "لا توجد صور على الجهاز"
                                        },
                                        subtitle = when {
                                            searchQuery.isNotBlank() -> null
                                            smartCategory != SmartCategory.ALL -> "اختر تصنيفاً آخر أو «الكل» لعرض جميع الصور."
                                            else -> "التقط بعض الصور أو انسخها إلى هاتفك لتظهر هنا."
                                        },
                                        icon = Icons.Default.PhotoLibrary
                                    )
                                }
                            } else {
                                PhotoGrid(
                                    photos = timelinePhotos,
                                    columns = columns,
                                    thumbSizePx = thumbSizePx,
                                    selectedIds = selection,
                                    selectionMode = selectionMode,
                                    favorites = state.favorites,
                                    groupedByDay = state.sortMode == SortMode.NEWEST || state.sortMode == SortMode.OLDEST,
                                    onOpen = { index -> openViewer(timelinePhotos, index) },
                                    onToggleSelect = toggleSelect,
                                    onLongPressSelect = longPressSelect,
                                    onDragRange = applyDragRange,
                                    onStepColumns = stepPhotoColumns,
                                    modifier = Modifier.fillMaxSize()
                                )
                            }
                        }
                    }
                }

                if (!selectionMode && activeAlbum == null) {
                    GalleryBottomBar(
                        selectedTab = selectedTab,
                        onSelectTab = selectTab
                    )
                }
            }
        }

        if (viewerOpen && viewerList.isNotEmpty()) {
            ViewerScreen(
                photos = viewerList,
                initialIndex = viewerIndex,
                favorites = state.favorites,
                autoSlideshow = viewerSlideshow,
                onClose = {
                    viewerOpen = false
                    viewerSlideshow = false
                },
                onToggleFavorite = { viewModel.toggleFavorite(it.id) },
                onPhotoDeleted = { photo ->
                    viewerList = viewerList.filterNot { it.id == photo.id }
                    viewModel.removePhotosLocally(setOf(photo.id))
                    viewModel.refresh(force = true)
                    if (viewerList.isEmpty()) viewerOpen = false
                },
                onPhotoSaved = { viewModel.refresh(force = true) }
            )
        }
    }

    if (deleteConfirm.isNotEmpty()) {
        val count = deleteConfirm.size
        AlertDialog(
            onDismissRequest = { deleteConfirm = emptyList() },
            shape = RoundedCornerShape(28.dp),
            containerColor = MaterialTheme.colorScheme.surface,
            title = {
                Text(
                    if (count == 1) "حذف الصورة؟" else "حذف $count صور؟",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold
                )
            },
            text = {
                Text(
                    if (count == 1) "سيتم حذف «${deleteConfirm.first().displayName}» من الجهاز نهائياً."
                    else "سيتم حذف $count صورة مختارة من الجهاز نهائياً."
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    val items = deleteConfirm
                    deleteConfirm = emptyList()
                    performDelete(items)
                }) {
                    Text("حذف", color = MaterialTheme.colorScheme.error, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { deleteConfirm = emptyList() }) {
                    Text(
                        "إلغاء",
                        color = MaterialTheme.colorScheme.primary,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }
        )
    }
}

@Composable
private fun RootTopBar(
    title: String,
    subtitle: String,
    searchOpen: Boolean,
    searchQuery: String,
    onSearchQuery: (String) -> Unit,
    onToggleSearch: () -> Unit,
    sortMenuOpen: Boolean,
    onSortMenuChange: (Boolean) -> Unit,
    sortMode: SortMode,
    onSortMode: (SortMode) -> Unit,
    showSort: Boolean,
    showColumns: Boolean,
    showSearch: Boolean = true,
    onCycleColumns: () -> Unit,
    onOpenSettings: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.background)
            .statusBarsPadding()
            .padding(horizontal = 16.dp)
            .padding(top = 8.dp, bottom = 6.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 58.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (searchOpen) {
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .height(42.dp)
                        .clip(RoundedCornerShape(50))
                        .background(MaterialTheme.colorScheme.surfaceVariant)
                        .padding(horizontal = 14.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        Icons.Default.Search,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(19.dp)
                    )
                    Spacer(Modifier.width(8.dp))
                    Box(Modifier.weight(1f)) {
                        if (searchQuery.isEmpty()) {
                            Text(
                                "ابحث بالاسم أو المجلد...",
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                fontSize = 14.sp
                            )
                        }
                        BasicTextField(
                            value = searchQuery,
                            onValueChange = onSearchQuery,
                            singleLine = true,
                            textStyle = TextStyle(
                                color = MaterialTheme.colorScheme.onSurface,
                                fontSize = 14.sp
                            ),
                            cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
                Spacer(Modifier.width(8.dp))
                OneUiIconButton(
                    icon = Icons.Default.Close,
                    contentDescription = "إغلاق البحث",
                    onClick = onToggleSearch
                )
            } else {
                Column(Modifier.weight(1f)) {
                    Text(
                        title,
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1
                    )
                }
                if (showSort) {
                    Box {
                        OneUiIconButton(
                            icon = Icons.Default.Sort,
                            contentDescription = "ترتيب",
                            onClick = { onSortMenuChange(true) }
                        )
                        DropdownMenu(
                            expanded = sortMenuOpen,
                            onDismissRequest = { onSortMenuChange(false) },
                            shape = RoundedCornerShape(22.dp),
                            containerColor = MaterialTheme.colorScheme.surface
                        ) {
                            SortMode.entries.forEach { mode ->
                                DropdownMenuItem(
                                    text = {
                                        Text(
                                            mode.labelAr,
                                            fontWeight = if (mode == sortMode) FontWeight.Bold else FontWeight.Normal
                                        )
                                    },
                                    leadingIcon = {
                                        if (mode == sortMode) {
                                            Icon(
                                                Icons.Default.Check,
                                                contentDescription = null,
                                                tint = MaterialTheme.colorScheme.primary
                                            )
                                        } else {
                                            Spacer(Modifier.size(24.dp))
                                        }
                                    },
                                    onClick = { onSortMode(mode) }
                                )
                            }
                        }
                    }
                    Spacer(Modifier.width(8.dp))
                }
                if (showColumns) {
                    OneUiIconButton(
                        icon = Icons.Default.GridView,
                        contentDescription = "تغيير حجم الشبكة",
                        onClick = onCycleColumns
                    )
                    Spacer(Modifier.width(8.dp))
                }
                if (showSearch) {
                    OneUiIconButton(
                        icon = Icons.Default.Search,
                        contentDescription = "بحث",
                        onClick = onToggleSearch
                    )
                    Spacer(Modifier.width(8.dp))
                }
                OneUiIconButton(
                    icon = Icons.Default.Settings,
                    contentDescription = "الإعدادات",
                    onClick = onOpenSettings
                )
            }
        }
    }
}

@Composable
private fun DetailTopBar(
    title: String,
    subtitle: String,
    onBack: () -> Unit,
    onCycleColumns: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.background)
            .statusBarsPadding()
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        OneUiIconButton(
            icon = Icons.AutoMirrored.Filled.ArrowBack,
            contentDescription = "رجوع",
            onClick = onBack
        )
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text(
                title,
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1
            )
        }
        OneUiIconButton(
            icon = Icons.Default.GridView,
            contentDescription = "تغيير حجم الشبكة",
            onClick = onCycleColumns
        )
    }
}

@Composable
private fun SelectionTopBar(
    count: Int,
    onClose: () -> Unit,
    onShare: () -> Unit,
    onFavorite: () -> Unit,
    onDelete: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.background)
            .statusBarsPadding()
            .padding(horizontal = 8.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        OneUiIconButton(
            icon = Icons.Default.Close,
            contentDescription = "إلغاء التحديد",
            onClick = onClose,
            background = Color.Transparent
        )
        Spacer(Modifier.width(6.dp))
        Text(
            "تم تحديد $count",
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.weight(1f)
        )
        OneUiIconButton(
            icon = Icons.Default.Share,
            contentDescription = "مشاركة",
            onClick = onShare,
            background = Color.Transparent
        )
        Spacer(Modifier.width(4.dp))
        OneUiIconButton(
            icon = Icons.Default.Favorite,
            contentDescription = "إضافة إلى المفضلة",
            onClick = onFavorite,
            background = Color.Transparent
        )
        Spacer(Modifier.width(4.dp))
        OneUiIconButton(
            icon = Icons.Default.DeleteOutline,
            contentDescription = "حذف",
            onClick = onDelete,
            tint = MaterialTheme.colorScheme.error,
            background = Color.Transparent
        )
    }
}

@Composable
private fun PartialAccessBanner(onAllowAll: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 4.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(MaterialTheme.colorScheme.primaryContainer)
            .padding(start = 12.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            Icons.Default.Info,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(18.dp)
        )
        Spacer(Modifier.width(8.dp))
        Text(
            "الوصول إلى صور محددة فقط",
            modifier = Modifier.weight(1f),
            fontSize = 12.sp,
            fontWeight = FontWeight.Medium,
            color = MaterialTheme.colorScheme.onPrimaryContainer
        )
        TextButton(onClick = onAllowAll) {
            Text("السماح بالكل", fontSize = 12.sp, fontWeight = FontWeight.Bold)
        }
    }
}

@Composable
private fun GalleryBottomBar(
    selectedTab: GalleryTab,
    onSelectTab: (GalleryTab) -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.surface)
            .navigationBarsPadding()
    ) {
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            BottomTabItem(
                label = GalleryTab.PHOTOS.labelAr,
                icon = Icons.Default.PhotoLibrary,
                selected = selectedTab == GalleryTab.PHOTOS,
                onClick = { onSelectTab(GalleryTab.PHOTOS) },
                modifier = Modifier.weight(1f)
            )
            BottomTabItem(
                label = GalleryTab.ALBUMS.labelAr,
                icon = Icons.Default.PhotoAlbum,
                selected = selectedTab == GalleryTab.ALBUMS,
                onClick = { onSelectTab(GalleryTab.ALBUMS) },
                modifier = Modifier.weight(1f)
            )
            BottomTabItem(
                label = GalleryTab.FAVORITES.labelAr,
                icon = Icons.Default.Favorite,
                selected = selectedTab == GalleryTab.FAVORITES,
                onClick = { onSelectTab(GalleryTab.FAVORITES) },
                modifier = Modifier.weight(1f)
            )
            BottomTabItem(
                label = GalleryTab.ANALYZE.labelAr,
                icon = Icons.Default.AutoAwesome,
                selected = selectedTab == GalleryTab.ANALYZE,
                onClick = { onSelectTab(GalleryTab.ANALYZE) },
                modifier = Modifier.weight(1f)
            )
        }
    }
}

@Composable
private fun BottomTabItem(
    label: String,
    icon: ImageVector,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val tint = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(18.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(
            modifier = Modifier
                .width(56.dp)
                .height(30.dp)
                .clip(RoundedCornerShape(50))
                .background(
                    if (selected) MaterialTheme.colorScheme.primary.copy(alpha = 0.14f)
                    else Color.Transparent
                ),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                icon,
                contentDescription = label,
                tint = tint,
                modifier = Modifier.size(21.dp)
            )
        }
        Spacer(Modifier.height(2.dp))
        Text(
            label,
            fontSize = 11.sp,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
            color = tint,
            maxLines = 1
        )
    }
}

@Composable
private fun SmartCategoryRow(
    selected: SmartCategory,
    onSelect: (SmartCategory) -> Unit
) {
    LazyRow(
        modifier = Modifier.fillMaxWidth(),
        contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 2.dp, bottom = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        lazyRowItems(SmartCategory.entries, key = { it.name }) { category ->
            val active = category == selected
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(50))
                    .background(
                        if (active) MaterialTheme.colorScheme.primary
                        else MaterialTheme.colorScheme.surfaceVariant
                    )
                    .clickable { onSelect(category) }
                    .padding(horizontal = 14.dp, vertical = 7.dp)
            ) {
                Text(
                    category.labelAr,
                    color = if (active) MaterialTheme.colorScheme.onPrimary
                    else MaterialTheme.colorScheme.onSurfaceVariant,
                    fontSize = 13.sp,
                    fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                    maxLines = 1
                )
            }
        }
    }
}

@Composable
private fun AlbumsContent(
    albums: List<Album>,
    stories: List<Story>,
    query: String,
    columns: Int,
    onStepColumns: (Int) -> Unit,
    onOpenAlbum: (Album) -> Unit,
    onOpenStory: (Story) -> Unit
) {
    val filtered = remember(albums, query) {
        val q = query.trim()
        if (q.isEmpty()) albums
        else albums.filter { it.name.contains(q, ignoreCase = true) }
    }
    val showStories = query.isBlank() && stories.isNotEmpty()
    Column(Modifier.fillMaxSize()) {
        if (showStories) {
            SectionHeader(
                title = "قصص",
                subtitle = "لحظاتك المجمّعة تلقائياً — اضغط لتشغيل العرض"
            )
            LazyRow(
                contentPadding = PaddingValues(horizontal = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                lazyRowItems(stories, key = { it.id }) { story ->
                    StoryCard(story = story, onClick = { onOpenStory(story) })
                }
            }
            Spacer(Modifier.height(10.dp))
        }
        if (filtered.isEmpty()) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                contentAlignment = Alignment.Center
            ) {
                EmptyState(
                    title = if (query.isBlank()) "لا توجد ألبومات بعد" else "لا توجد نتائج",
                    subtitle = if (query.isBlank()) "ستظهر مجلدات صورك تلقائياً هنا." else null,
                    icon = Icons.Default.Folder
                )
            }
            return@Column
        }
        val stepState = rememberUpdatedState(onStepColumns)
        val gap = when {
            columns >= 4 -> 8.dp
            columns == 3 -> 10.dp
            else -> 12.dp
        }
        val edge = if (columns >= 4) 10.dp else 12.dp
        val coverSize = when {
            columns >= 4 -> 256
            columns == 3 -> 384
            else -> 512
        }
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .pointerInput(Unit) {
                    detectPinchToStepColumns { delta -> stepState.value(delta) }
                }
        ) {
            LazyVerticalGrid(
                columns = GridCells.Fixed(columns),
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(start = edge, end = edge, top = 8.dp, bottom = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(gap),
                verticalArrangement = Arrangement.spacedBy(gap + 4.dp)
            ) {
                items(filtered, key = { it.id }) { album ->
                    AlbumCard(
                        album = album,
                        coverSize = coverSize,
                        compact = columns >= 4,
                        onClick = { onOpenAlbum(album) }
                    )
                }
            }
        }
    }
}

@Composable
private fun StoryCard(story: Story, onClick: () -> Unit) {
    val cover = story.cover
    val bitmap = if (cover != null) rememberPhotoThumb(cover, 256) else null
    Box(
        modifier = Modifier
            .width(148.dp)
            .height(196.dp)
            .clip(RoundedCornerShape(22.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant)
            .clickable(onClick = onClick)
    ) {
        if (bitmap != null) {
            Image(
                bitmap = remember(bitmap) { bitmap.asImageBitmap() },
                contentDescription = story.title,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
        } else {
            Icon(
                Icons.Default.PhotoLibrary,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f),
                modifier = Modifier
                    .align(Alignment.Center)
                    .size(34.dp)
            )
        }
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        listOf(Color.Transparent, Color.Black.copy(alpha = 0.80f))
                    )
                )
        )
        Box(
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(8.dp)
                .size(26.dp)
                .clip(CircleShape)
                .background(Color.Black.copy(alpha = 0.45f)),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                Icons.Default.PlayArrow,
                contentDescription = null,
                tint = Color.White,
                modifier = Modifier.size(16.dp)
            )
        }
        Column(
            modifier = Modifier
                .align(Alignment.BottomStart)
                .padding(10.dp)
        ) {
            Text(
                story.title,
                color = Color.White,
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                "${story.items.size} صور",
                color = Color.White.copy(alpha = 0.85f),
                fontSize = 11.sp
            )
        }
    }
}

@Composable
private fun AlbumCard(
    album: Album,
    coverSize: Int,
    compact: Boolean,
    onClick: () -> Unit
) {
    val cover = album.cover
    val bitmap = if (cover != null) rememberPhotoThumb(cover, coverSize) else null
    val corner = if (compact) 16.dp else 24.dp
    val coverCorner = if (compact) 14.dp else 22.dp
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(corner))
            .clickable(onClick = onClick)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(1f)
                .clip(RoundedCornerShape(coverCorner))
                .background(MaterialTheme.colorScheme.surfaceVariant),
            contentAlignment = Alignment.Center
        ) {
            if (bitmap != null) {
                val imageBitmap = remember(bitmap) { bitmap.asImageBitmap() }
                Image(
                    bitmap = imageBitmap,
                    contentDescription = album.name,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            } else {
                Icon(
                    Icons.Default.Folder,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.45f),
                    modifier = Modifier.size(if (compact) 28.dp else 42.dp)
                )
            }
            Box(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(if (compact) 5.dp else 8.dp)
                    .clip(RoundedCornerShape(50))
                    .background(Color.Black.copy(alpha = 0.55f))
                    .padding(horizontal = 7.dp, vertical = 2.dp)
            ) {
                Text(
                    "${album.items.size}",
                    color = Color.White,
                    fontSize = if (compact) 10.sp else 11.sp,
                    fontWeight = FontWeight.Bold
                )
            }
        }
        Spacer(Modifier.height(if (compact) 5.dp else 8.dp))
        Text(
            album.name,
            style = if (compact) MaterialTheme.typography.bodyMedium else MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 4.dp)
        )
        Text(
            if (compact) "${album.items.size} صورة"
            else "${album.items.size} صورة • ${GalleryLogic.formatBytes(album.totalSizeBytes)}",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 4.dp)
        )
    }
}
