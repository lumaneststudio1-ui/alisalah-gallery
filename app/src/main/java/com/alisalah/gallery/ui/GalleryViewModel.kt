package com.alisalah.gallery.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.alisalah.gallery.data.Album
import com.alisalah.gallery.data.FaceBox
import com.alisalah.gallery.data.GalleryLogic
import com.alisalah.gallery.data.GalleryPrefs
import com.alisalah.gallery.data.MediaCache
import com.alisalah.gallery.data.MediaRepository
import com.alisalah.gallery.data.PhotoAnalysisLogic
import com.alisalah.gallery.data.PhotoFingerprint
import com.alisalah.gallery.data.PhotoItem
import com.alisalah.gallery.data.SortMode
import com.alisalah.gallery.data.ThemeMode
import com.alisalah.gallery.image.FullImageLoader
import com.alisalah.gallery.image.PhotoAnalyzer
import com.alisalah.gallery.root.RootMediaCache
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class GalleryUiState(
    val loading: Boolean = true,
    val photos: List<PhotoItem> = emptyList(),
    val albums: List<Album> = emptyList(),
    val favorites: Set<String> = emptySet(),
    val sortMode: SortMode = SortMode.NEWEST,
    val columns: Int = 3,
    val albumColumns: Int = 2,
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val rootEnabled: Boolean = false
)

data class SimilarGroup(
    val id: Int,
    val items: List<PhotoItem>,
    val bestId: Long,
    val identical: Boolean
)

data class FacePhoto(
    val photo: PhotoItem,
    val faces: List<FaceBox>
)

sealed interface AnalysisState {
    data object Idle : AnalysisState
    data class Running(val stage: String, val done: Int, val total: Int) : AnalysisState
    data class Done(
        val groups: List<SimilarGroup>,
        val facePhotos: List<FacePhoto>,
        val scannedCount: Int,
        val faceCount: Int
    ) : AnalysisState
    data class Error(val message: String) : AnalysisState
}

class GalleryViewModel(application: Application) : AndroidViewModel(application) {
    private val prefs = GalleryPrefs(application)
    private val repository = MediaRepository(application)
    private val cache = MediaCache(application)

    private val _state = MutableStateFlow(
        GalleryUiState(
            favorites = prefs.favorites(),
            sortMode = prefs.sortMode(),
            columns = prefs.columns(),
            albumColumns = prefs.albumColumns(),
            themeMode = prefs.themeMode(),
            rootEnabled = prefs.rootEnabled()
        )
    )
    val state: StateFlow<GalleryUiState> = _state.asStateFlow()

    private val _analysis = MutableStateFlow<AnalysisState>(AnalysisState.Idle)
    val analysis: StateFlow<AnalysisState> = _analysis.asStateFlow()

    private var refreshJob: Job? = null
    private var analysisJob: Job? = null
    private var lastRefreshMs = 0L

    init {
        // عرض فوري من الكاش بينما يكتمل مسح MediaStore في الخلفية
        viewModelScope.launch {
            val rootEnabled = prefs.rootEnabled()
            val cached = withContext(Dispatchers.IO) {
                runCatching { cache.read() }.getOrDefault(emptyList())
            }.filter { rootEnabled || !it.isRootFile }
            if (cached.isNotEmpty()) {
                _state.update { st ->
                    st.copy(
                        photos = GalleryLogic.sortPhotos(cached, st.sortMode),
                        albums = buildAlbums(cached),
                        loading = false
                    )
                }
            }
        }
    }

    fun refresh(force: Boolean = false) {
        if (!force && refreshJob?.isActive == true) return
        val now = System.currentTimeMillis()
        if (!force && _state.value.photos.isNotEmpty() && now - lastRefreshMs < 3000L) return
        if (force) refreshJob?.cancel()
        val rootEnabled = _state.value.rootEnabled
        refreshJob = viewModelScope.launch {
            if (_state.value.photos.isEmpty()) {
                _state.update { it.copy(loading = true) }
            }
            val result = try {
                Result.success(repository.scanImages(rootEnabled))
            } catch (ce: CancellationException) {
                throw ce
            } catch (t: Throwable) {
                Result.failure(t)
            }
            lastRefreshMs = System.currentTimeMillis()
            result.onSuccess { scanned ->
                if (_state.value.rootEnabled != rootEnabled) return@onSuccess
                val sorted = GalleryLogic.sortPhotos(scanned, _state.value.sortMode)
                _state.update {
                    it.copy(
                        photos = sorted,
                        albums = buildAlbums(scanned),
                        loading = false
                    )
                }
                if (scanned.isNotEmpty()) {
                    withContext(Dispatchers.IO) { runCatching { cache.write(scanned) } }
                }
            }.onFailure {
                _state.update { it.copy(loading = false) }
            }
        }
    }

    fun updateSort(mode: SortMode) {
        prefs.setSortMode(mode)
        _state.update {
            it.copy(sortMode = mode, photos = GalleryLogic.sortPhotos(it.photos, mode))
        }
    }

    fun setColumns(columns: Int) {
        val c = GalleryLogic.clampColumns(columns)
        prefs.setColumns(c)
        _state.update { it.copy(columns = c) }
    }

    fun setAlbumColumns(columns: Int) {
        val c = GalleryLogic.clampAlbumColumns(columns)
        prefs.setAlbumColumns(c)
        _state.update { it.copy(albumColumns = c) }
    }

    fun setThemeMode(mode: ThemeMode) {
        prefs.setThemeMode(mode)
        _state.update { it.copy(themeMode = mode) }
    }

    fun setRootEnabled(enabled: Boolean) {
        if (_state.value.rootEnabled == enabled) return
        prefs.setRootEnabled(enabled)
        if (!enabled) {
            _state.update { st ->
                val remain = st.photos.filterNot { it.isRootFile }
                st.copy(
                    rootEnabled = false,
                    photos = GalleryLogic.sortPhotos(remain, st.sortMode),
                    albums = buildAlbums(remain)
                )
            }
            viewModelScope.launch(Dispatchers.IO) {
                runCatching { RootMediaCache.clear(getApplication()) }
            }
        } else {
            _state.update { it.copy(rootEnabled = true) }
        }
        cancelAnalysis()
        refresh(force = true)
    }

    fun toggleFavorite(photoId: Long) {
        _state.update { st ->
            val key = photoId.toString()
            val next = if (key in st.favorites) st.favorites - key else st.favorites + key
            prefs.setFavorites(next)
            st.copy(favorites = next)
        }
    }

    fun addFavorites(photoIds: Collection<Long>) {
        _state.update { st ->
            val next = st.favorites + photoIds.map { it.toString() }
            prefs.setFavorites(next)
            st.copy(favorites = next)
        }
    }

    fun removeFavorites(photoIds: Collection<Long>) {
        _state.update { st ->
            val next = st.favorites - photoIds.map { it.toString() }.toSet()
            prefs.setFavorites(next)
            st.copy(favorites = next)
        }
    }

    /** تحديث فوري للواجهة بعد الحذف (قبل وصول نتيجة إعادة المسح). */
    fun removePhotosLocally(ids: Set<Long>) {
        if (ids.isEmpty()) return
        ids.forEach { FullImageLoader.evict(it) }
        _state.update { st ->
            val remain = st.photos.filterNot { it.id in ids }
            st.copy(
                photos = remain,
                albums = buildAlbums(remain),
                favorites = st.favorites - ids.map { it.toString() }.toSet()
            )
        }
        if (_analysis.value is AnalysisState.Running) cancelAnalysis()
        _analysis.update { st ->
            if (st is AnalysisState.Done) {
                val groups = st.groups.mapNotNull { g ->
                    val remain = g.items.filterNot { it.id in ids }
                    if (remain.size < 2) return@mapNotNull null
                    val bestId = if (remain.any { it.id == g.bestId }) {
                        g.bestId
                    } else {
                        remain.maxWithOrNull(
                            compareBy<PhotoItem>(
                                { it.width.toLong() * it.height },
                                { it.sizeBytes },
                                { it.dateTakenMs }
                            )
                        )?.id ?: remain.first().id
                    }
                    g.copy(items = remain, bestId = bestId)
                }
                val faces = st.facePhotos.filterNot { it.photo.id in ids }
                st.copy(groups = groups, facePhotos = faces, faceCount = faces.sumOf { it.faces.size })
            } else st
        }
    }

    // ------------------------- تحليل الصور (متشابهة + وجوه) -------------------------

    fun startAnalysis() {
        analysisJob?.cancel()
        val photos = _state.value.photos
        if (photos.isEmpty()) {
            _analysis.value = AnalysisState.Done(emptyList(), emptyList(), 0, 0)
            return
        }
        analysisJob = viewModelScope.launch {
            try {
                val app = getApplication<Application>()
                _analysis.value = AnalysisState.Running("تحليل الصور المتشابهة...", 0, photos.size)
                val fingerprints = ArrayList<PhotoFingerprint>(photos.size)
                for ((index, photo) in photos.withIndex()) {
                    ensureActive()
                    PhotoAnalyzer.fingerprint(app, photo, index)?.let { fingerprints.add(it) }
                    if ((index + 1) % 4 == 0 || index == photos.lastIndex) {
                        _analysis.value = AnalysisState.Running(
                            "تحليل الصور المتشابهة...", index + 1, photos.size
                        )
                    }
                }

                val similar = PhotoAnalysisLogic.groupSimilar(fingerprints)
                val groups = similar.mapIndexedNotNull { gi, indices ->
                    val items = indices.mapNotNull { photos.getOrNull(it) }
                    if (items.size < 2) return@mapIndexedNotNull null
                    val bestIdx = PhotoAnalysisLogic.bestIndex(photos, indices) ?: indices.first()
                    val hashCount = fingerprints
                        .filter { it.index in indices }
                        .map { it.hash }
                        .distinct()
                        .size
                    SimilarGroup(
                        id = gi,
                        items = items,
                        bestId = photos[bestIdx].id,
                        identical = hashCount <= 1
                    )
                }

                _analysis.value = AnalysisState.Running("البحث عن الوجوه...", 0, photos.size)
                val faceResults = ArrayList<FacePhoto>()
                for ((index, photo) in photos.withIndex()) {
                    ensureActive()
                    val faces = PhotoAnalyzer.detectFaces(app, photo)
                    if (!faces.isNullOrEmpty()) {
                        faceResults.add(FacePhoto(photo, faces))
                    }
                    if ((index + 1) % 2 == 0 || index == photos.lastIndex) {
                        _analysis.value = AnalysisState.Running(
                            "البحث عن الوجوه...", index + 1, photos.size
                        )
                    }
                }

                val sortedFaces = faceResults.sortedWith(
                    compareByDescending<FacePhoto> { it.faces.size }
                        .thenByDescending { it.photo.dateTakenMs }
                )
                _analysis.value = AnalysisState.Done(
                    groups = groups,
                    facePhotos = sortedFaces,
                    scannedCount = photos.size,
                    faceCount = sortedFaces.sumOf { it.faces.size }
                )
            } catch (ce: CancellationException) {
                throw ce
            } catch (t: Throwable) {
                _analysis.value = AnalysisState.Error(t.message ?: "تعذر تحليل الصور")
            }
        }
    }

    fun cancelAnalysis() {
        analysisJob?.cancel()
        analysisJob = null
        _analysis.value = AnalysisState.Idle
    }

    private fun buildAlbums(photos: List<PhotoItem>): List<Album> =
        photos.groupBy { it.bucketId.ifBlank { "other" } }
            .map { (id, list) ->
                val items = list.sortedByDescending { it.dateTakenMs }
                val name = items.firstOrNull()?.bucketName?.takeIf { it.isNotBlank() } ?: "صور"
                Album(id = id, name = name, items = items)
            }
            .sortedByDescending { album -> album.items.maxOfOrNull { it.dateTakenMs } ?: 0L }
}
