package com.alisalah.gallery.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.alisalah.gallery.data.Album
import com.alisalah.gallery.data.GalleryLogic
import com.alisalah.gallery.data.GalleryPrefs
import com.alisalah.gallery.data.MediaCache
import com.alisalah.gallery.data.MediaRepository
import com.alisalah.gallery.data.PhotoItem
import com.alisalah.gallery.data.SortMode
import com.alisalah.gallery.data.ThemeMode
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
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
    val themeMode: ThemeMode = ThemeMode.SYSTEM
)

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
            themeMode = prefs.themeMode()
        )
    )
    val state: StateFlow<GalleryUiState> = _state.asStateFlow()

    private var refreshJob: Job? = null
    private var lastRefreshMs = 0L

    init {
        // عرض فوري من الكاش بينما يكتمل مسح MediaStore في الخلفية
        viewModelScope.launch {
            val cached = withContext(Dispatchers.IO) { runCatching { cache.read() }.getOrDefault(emptyList()) }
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
        if (refreshJob?.isActive == true) return
        val now = System.currentTimeMillis()
        if (!force && _state.value.photos.isNotEmpty() && now - lastRefreshMs < 3000L) return
        refreshJob = viewModelScope.launch {
            if (_state.value.photos.isEmpty()) {
                _state.update { it.copy(loading = true) }
            }
            val result = runCatching { repository.scanImages() }
            lastRefreshMs = System.currentTimeMillis()
            result.onSuccess { scanned ->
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
        _state.update { st ->
            val remain = st.photos.filterNot { it.id in ids }
            st.copy(
                photos = remain,
                albums = buildAlbums(remain),
                favorites = st.favorites - ids.map { it.toString() }.toSet()
            )
        }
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
