package com.alisalah.gallery.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.alisalah.gallery.data.Album
import com.alisalah.gallery.data.AnalysisCache
import com.alisalah.gallery.data.CachedPhotoAnalysis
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
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong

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

    // كاش تحليل الصور في الذاكرة (يُحمَّل مرة واحدة من الملف) + حالة التشغيل التلقائي
    private var analysisCache: MutableMap<String, CachedPhotoAnalysis>? = null
    private val cacheMutex = Mutex()
    private var analyzedSignature: Long? = null
    private var cancelledSignature: Long? = null
    private var pendingAutoSync = false

    init {
        // عرض فوري من الكاش بينما يكتمل مسح MediaStore في الخلفية
        viewModelScope.launch {
            val rootEnabled = prefs.rootEnabled()
            val cached = withContext(Dispatchers.IO) {
                runCatching { cache.read() }.getOrDefault(emptyList())
            }.filter { rootEnabled || !it.isRootFile }
            ensureAnalysisCache()
            if (cached.isNotEmpty() && _state.value.photos.isEmpty()) {
                _state.update { st ->
                    st.copy(
                        photos = GalleryLogic.sortPhotos(cached, st.sortMode),
                        albums = buildAlbums(cached),
                        loading = false
                    )
                }
                syncAnalysis(cached)
            }
        }
    }

    private suspend fun ensureAnalysisCache(): MutableMap<String, CachedPhotoAnalysis> {
        analysisCache?.let { return it }
        return cacheMutex.withLock {
            analysisCache?.let { return@withLock it }
            val loaded = withContext(Dispatchers.IO) {
                runCatching { AnalysisCache.load(getApplication()) }
                    .getOrDefault(HashMap())
            }
            analysisCache = loaded
            loaded
        }
    }

    private fun photosSignature(photos: List<PhotoItem>): Long {
        var h = 1125899906842597L
        for (p in photos) {
            h = 31L * h + p.id
            h = 31L * h + p.dateTakenMs
            h = 31L * h + p.sizeBytes
        }
        return 31L * h + photos.size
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
                // التحليل يبدأ تلقائياً في الخلفية، ولا يعيد تحليل إلا الصور الجديدة/المعدّلة
                syncAnalysis(scanned)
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
        resetAnalysisState()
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
        if (_analysis.value is AnalysisState.Running) {
            analysisJob?.cancel()
            pendingAutoSync = true
            analyzedSignature = null
            _analysis.value = AnalysisState.Idle
        }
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

    /**
     * يزامن التحليل مع قائمة الصور الحالية:
     * - النتائج المحفوظة تظهر فوراً (بدون إعادة تحليل).
     * - الصور الجديدة فقط تُحلَّل في الخلفية تلقائياً.
     * - لا يعاد التحليل إذا ألغاه المستخدم حتى تتغير الصور.
     */
    private fun syncAnalysis(photos: List<PhotoItem>) {
        if (photos.isEmpty()) {
            analysisJob?.cancel()
            analysisJob = null
            pendingAutoSync = false
            analyzedSignature = null
            val cur = _analysis.value
            if (cur !is AnalysisState.Done || cur.scannedCount != 0) {
                _analysis.value = AnalysisState.Idle
            }
            return
        }
        val sig = photosSignature(photos)
        if (sig == cancelledSignature) return
        val jobRunning = analysisJob?.isCompleted == false
        if (jobRunning) {
            if (sig != analyzedSignature) {
                // صور جديدة/محذوفة أثناء التحليل: نلغي الجولة الحالية ونعيد المزامنة بعد حفظ التقدم
                analysisJob?.cancel()
                pendingAutoSync = true
            }
            return
        }
        if (sig == analyzedSignature && _analysis.value is AnalysisState.Done) return
        viewModelScope.launch {
            ensureAnalysisCache()
            if (photosSignature(_state.value.photos) != sig) return@launch
            if (sig == cancelledSignature) return@launch
            if (analysisJob?.isCompleted == false) {
                pendingAutoSync = true
                return@launch
            }
            if (sig == analyzedSignature && _analysis.value is AnalysisState.Done) return@launch
            analyzedSignature = sig
            launchAnalysis(photos, sig)
        }
    }

    private fun launchAnalysis(photos: List<PhotoItem>, sig: Long) {
        val app = getApplication<Application>()
        analysisJob = viewModelScope.launch {
            pendingAutoSync = false
            val cacheMap = ensureAnalysisCache()
            val keys = photos.map { AnalysisCache.key(it) }
            val validKeys = keys.toHashSet()
            var dirty = false
            try {
                val missing = photos.indices.filter { keys[it] !in cacheMap }
                if (missing.isEmpty()) {
                    _analysis.value = buildDone(photos, keys, cacheMap)
                    return@launch
                }
                _analysis.value = AnalysisState.Running("تحليل الصور...", 0, missing.size)
                val workers = Runtime.getRuntime().availableProcessors().coerceIn(2, 6)
                val semaphore = Semaphore(workers)
                val progress = AtomicInteger(0)
                val lastSaveAt = AtomicLong(System.currentTimeMillis())
                val saveInFlight = AtomicBoolean(false)

                coroutineScope {
                    for (idx in missing) {
                        launch {
                            semaphore.withPermit {
                                val photo = photos[idx]
                                val result = PhotoAnalyzer.analyze(app, photo, idx, GalleryLogic.shouldDetectFaces(photo))
                                val entry = if (result == null) {
                                    CachedPhotoAnalysis(false, 0L, 0, 0, 0, 0f, emptyList())
                                } else {
                                    val fp = result.fingerprint
                                    CachedPhotoAnalysis(
                                        ok = fp != null,
                                        hash = fp?.hash ?: 0L,
                                        avgR = fp?.avgR ?: 0,
                                        avgG = fp?.avgG ?: 0,
                                        avgB = fp?.avgB ?: 0,
                                        aspect = fp?.aspectRatio ?: 0f,
                                        faces = result.faces
                                    )
                                }
                                cacheMap[keys[idx]] = entry
                                dirty = true
                                val done = progress.incrementAndGet()
                                if (done % 4 == 0 || done == missing.size) {
                                    _analysis.value = AnalysisState.Running(
                                        "تحليل الصور...", done, missing.size
                                    )
                                }
                                val now = System.currentTimeMillis()
                                if (done % 200 == 0 || now - lastSaveAt.get() >= 5000L) {
                                    if (saveInFlight.compareAndSet(false, true)) {
                                        lastSaveAt.set(now)
                                        val snapshot = HashMap(cacheMap)
                                        launch(Dispatchers.IO) {
                                            try {
                                                AnalysisCache.save(app, snapshot, validKeys)
                                            } finally {
                                                saveInFlight.set(false)
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
                _analysis.value = buildDone(photos, keys, cacheMap)
            } catch (ce: CancellationException) {
                throw ce
            } catch (t: Throwable) {
                _analysis.value = AnalysisState.Error(t.message ?: "تعذر تحليل الصور")
            } finally {
                if (dirty) {
                    val snapshot = HashMap(cacheMap)
                    withContext(NonCancellable + Dispatchers.IO) {
                        AnalysisCache.save(app, snapshot, validKeys)
                    }
                }
                analysisJob = null
                if (pendingAutoSync) {
                    pendingAutoSync = false
                    val latest = _state.value.photos
                    viewModelScope.launch { syncAnalysis(latest) }
                }
            }
        }
    }

    private fun buildDone(
        photos: List<PhotoItem>,
        keys: List<String>,
        entries: Map<String, CachedPhotoAnalysis>
    ): AnalysisState.Done {
        val fingerprints = ArrayList<PhotoFingerprint>(photos.size)
        val facePhotos = ArrayList<FacePhoto>()
        photos.forEachIndexed { idx, photo ->
            val entry = entries[keys[idx]] ?: return@forEachIndexed
            entry.fingerprint(idx)?.let { fingerprints.add(it) }
            if (entry.faces.isNotEmpty()) {
                facePhotos.add(FacePhoto(photo, entry.faces))
            }
        }

        val groups = PhotoAnalysisLogic.groupSimilar(fingerprints).mapIndexedNotNull { gi, indices ->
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

        val sortedFaces = facePhotos.sortedWith(
            compareByDescending<FacePhoto> { it.faces.size }
                .thenByDescending { it.photo.dateTakenMs }
        )
        return AnalysisState.Done(
            groups = groups,
            facePhotos = sortedFaces,
            scannedCount = photos.size,
            faceCount = sortedFaces.sumOf { it.faces.size }
        )
    }

    /** يعيد تشغيل/إكمال التحليل يدوياً (يستخدم النتائج المحفوظة فوراً إن وُجدت). */
    fun startAnalysis() {
        val photos = _state.value.photos
        if (photos.isEmpty()) {
            _analysis.value = AnalysisState.Done(emptyList(), emptyList(), 0, 0)
            return
        }
        cancelledSignature = null
        pendingAutoSync = false
        val sig = photosSignature(photos)
        viewModelScope.launch {
            ensureAnalysisCache()
            if (photosSignature(_state.value.photos) != sig) return@launch
            if (analysisJob?.isCompleted == false) {
                pendingAutoSync = true
                return@launch
            }
            analyzedSignature = sig
            launchAnalysis(photos, sig)
        }
    }

    fun cancelAnalysis() {
        analysisJob?.cancel()
        pendingAutoSync = false
        val photos = _state.value.photos
        cancelledSignature = if (photos.isEmpty()) null else photosSignature(photos)
        analyzedSignature = null
        _analysis.value = AnalysisState.Idle
    }

    private fun resetAnalysisState() {
        analysisJob?.cancel()
        pendingAutoSync = true
        analyzedSignature = null
        cancelledSignature = null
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
