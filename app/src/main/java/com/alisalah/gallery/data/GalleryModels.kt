package com.alisalah.gallery.data

import org.json.JSONObject

/** صورة واحدة مقروءة من MediaStore. لا تُدرج ملفات PDF هنا إطلاقاً. */
data class PhotoItem(
    val id: Long,
    val uri: String,
    val displayName: String,
    val dateTakenMs: Long,
    val dateAddedSec: Long,
    val sizeBytes: Long,
    val width: Int,
    val height: Int,
    val bucketId: String,
    val bucketName: String,
    val relativePath: String,
    val mimeType: String
) {
    /** صورة تم اكتشافها عبر الروت في مكان لا يصل إليه MediaStore. */
    val isRootFile: Boolean get() = uri.startsWith(ROOT_URI_PREFIX)

    /** مسار الملف الحقيقي لصور الروت فقط. */
    val rootPath: String? get() = if (isRootFile) uri.removePrefix(ROOT_URI_PREFIX) else null

    fun toJson(): JSONObject = JSONObject().apply {
        put("id", id)
        put("uri", uri)
        put("displayName", displayName)
        put("dateTakenMs", dateTakenMs)
        put("dateAddedSec", dateAddedSec)
        put("sizeBytes", sizeBytes)
        put("width", width)
        put("height", height)
        put("bucketId", bucketId)
        put("bucketName", bucketName)
        put("relativePath", relativePath)
        put("mimeType", mimeType)
    }

    companion object {
        const val ROOT_URI_PREFIX = "rootfile://"

        fun fromJson(o: JSONObject): PhotoItem? = runCatching {
            PhotoItem(
                id = o.getLong("id"),
                uri = o.getString("uri"),
                displayName = o.optString("displayName", "صورة"),
                dateTakenMs = o.optLong("dateTakenMs", 0L),
                dateAddedSec = o.optLong("dateAddedSec", 0L),
                sizeBytes = o.optLong("sizeBytes", 0L),
                width = o.optInt("width", 0),
                height = o.optInt("height", 0),
                bucketId = o.optString("bucketId", "other"),
                bucketName = o.optString("bucketName", "صور"),
                relativePath = o.optString("relativePath", ""),
                mimeType = o.optString("mimeType", "image/*")
            )
        }.getOrNull()
    }
}

enum class SortMode(val labelAr: String) {
    NEWEST("الأحدث أولاً"),
    OLDEST("الأقدم أولاً"),
    NAME("الاسم"),
    SIZE("الأكبر حجماً")
}

/** تصنيفات ذكية سريعة لتصفية الصور في تبويب الصور (مثل معرض سامسونج). */
enum class SmartCategory(val labelAr: String) {
    ALL("الكل"),
    CAMERA("الكاميرا"),
    SCREENSHOTS("لقطات الشاشة"),
    DOWNLOADS("التنزيلات"),
    WHATSAPP("واتساب"),
    EDITED("معدّلة")
}

/** قصة: صور يوم واحد (٣ صور فأكثر) تُعرض تلقائياً كعرض شرائح. */
data class Story(
    val id: String,
    val title: String,
    val dateMs: Long,
    val items: List<PhotoItem>
) {
    val cover: PhotoItem? get() = items.firstOrNull()
}

data class Album(
    val id: String,
    val name: String,
    val items: List<PhotoItem>
) {
    val cover: PhotoItem? get() = items.firstOrNull()
    val totalSizeBytes: Long get() = items.sumOf { it.sizeBytes }
}
