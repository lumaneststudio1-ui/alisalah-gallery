package com.alisalah.gallery.data

import android.content.Context

class GalleryPrefs(context: Context) {
    private val prefs = context.applicationContext
        .getSharedPreferences("gallery_prefs", Context.MODE_PRIVATE)

    fun favorites(): Set<String> =
        prefs.getStringSet(KEY_FAVORITES, emptySet())?.toSet() ?: emptySet()

    fun setFavorites(ids: Set<String>) {
        prefs.edit().putStringSet(KEY_FAVORITES, HashSet(ids)).apply()
    }

    fun sortMode(): SortMode =
        runCatching { SortMode.valueOf(prefs.getString(KEY_SORT, SortMode.NEWEST.name) ?: "") }
            .getOrDefault(SortMode.NEWEST)

    fun setSortMode(mode: SortMode) {
        prefs.edit().putString(KEY_SORT, mode.name).apply()
    }

    fun columns(): Int = GalleryLogic.clampColumns(prefs.getInt(KEY_COLUMNS, 3))

    fun setColumns(columns: Int) {
        prefs.edit().putInt(KEY_COLUMNS, GalleryLogic.clampColumns(columns)).apply()
    }

    private companion object {
        const val KEY_FAVORITES = "favorites"
        const val KEY_SORT = "sort_mode"
        const val KEY_COLUMNS = "columns"
    }
}
