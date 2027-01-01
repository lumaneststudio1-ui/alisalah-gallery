package com.alisalah.gallery.data

import android.content.Context
import android.util.Log
import org.json.JSONArray
import java.io.File

/** كاش JSON خفيف لعرض الصور فوراً عند فتح التطبيق قبل اكتمال مسح MediaStore. */
class MediaCache(private val context: Context) {
    private val file: File get() = File(context.filesDir, "photos_cache.json")

    fun read(): List<PhotoItem> = runCatching {
        val f = file
        if (!f.exists()) return emptyList()
        val text = f.readText()
        if (text.length < 3) return emptyList()
        val arr = JSONArray(text)
        val out = ArrayList<PhotoItem>(arr.length())
        for (i in 0 until arr.length()) {
            arr.optJSONObject(i)?.let { PhotoItem.fromJson(it) }?.let { out.add(it) }
        }
        out
    }.onFailure { Log.w("GalleryCache", "read failed", it) }.getOrDefault(emptyList())

    fun write(photos: List<PhotoItem>) {
        runCatching {
            val arr = JSONArray()
            photos.forEach { arr.put(it.toJson()) }
            val tmp = File(context.filesDir, "photos_cache.json.tmp")
            tmp.writeText(arr.toString())
            val target = file
            if (target.exists()) target.delete()
            if (!tmp.renameTo(target)) {
                tmp.copyTo(target, overwrite = true)
                tmp.delete()
            }
        }.onFailure { Log.w("GalleryCache", "write failed", it) }
    }
}
