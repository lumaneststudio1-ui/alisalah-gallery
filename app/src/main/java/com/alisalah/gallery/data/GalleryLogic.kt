package com.alisalah.gallery.data

import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.GregorianCalendar
import java.util.Locale
import java.util.TimeZone

/** دوال منطقية خالصة (قابلة للاختبار) للفرز والتجميع والتنسيق. */
object GalleryLogic {
    private const val DAY_MS = 24L * 60L * 60L * 1000L
    private val arabicLocale = Locale("ar", "EG")

    fun clampColumns(columns: Int): Int = columns.coerceIn(2, 6)

    fun nextColumns(current: Int): Int {
        val c = clampColumns(current)
        return if (c >= 6) 2 else c + 1
    }

    fun clampAlbumColumns(columns: Int): Int = columns.coerceIn(2, 4)

    fun nextAlbumColumns(current: Int): Int {
        val c = clampAlbumColumns(current)
        return if (c >= 4) 2 else c + 1
    }

    fun sortPhotos(photos: List<PhotoItem>, mode: SortMode): List<PhotoItem> = when (mode) {
        SortMode.NEWEST -> photos.sortedByDescending { it.dateTakenMs }
        SortMode.OLDEST -> photos.sortedBy { it.dateTakenMs }
        SortMode.NAME -> photos.sortedWith(
            compareBy(String.CASE_INSENSITIVE_ORDER) { p: PhotoItem -> p.displayName }
        )
        SortMode.SIZE -> photos.sortedByDescending { it.sizeBytes }
    }

    fun startOfDay(ms: Long, timeZone: TimeZone = TimeZone.getDefault()): Long {
        val cal = GregorianCalendar(timeZone)
        cal.timeInMillis = ms
        cal.set(Calendar.HOUR_OF_DAY, 0)
        cal.set(Calendar.MINUTE, 0)
        cal.set(Calendar.SECOND, 0)
        cal.set(Calendar.MILLISECOND, 0)
        return cal.timeInMillis
    }

    /** تجميع متتالي حسب اليوم مع الحفاظ على ترتيب القائمة (قائمة الأيام + صور كل يوم). */
    fun groupByDay(
        photos: List<PhotoItem>,
        timeZone: TimeZone = TimeZone.getDefault()
    ): List<Pair<Long, List<PhotoItem>>> {
        val map = LinkedHashMap<Long, MutableList<PhotoItem>>()
        photos.forEach { photo ->
            val day = startOfDay(photo.dateTakenMs, timeZone)
            map.getOrPut(day) { ArrayList() }.add(photo)
        }
        return map.map { (day, items) -> day to items }
    }

    fun dayLabel(
        dayStartMs: Long,
        nowMs: Long,
        timeZone: TimeZone = TimeZone.getDefault()
    ): String {
        val today = startOfDay(nowMs, timeZone)
        return when (dayStartMs) {
            today -> "اليوم"
            today - DAY_MS -> "أمس"
            else -> SimpleDateFormat("d MMMM yyyy", arabicLocale).apply {
                this.timeZone = timeZone
            }.format(Date(dayStartMs))
        }
    }

    fun formatDate(ms: Long): String =
        SimpleDateFormat("d MMMM yyyy • h:mm a", arabicLocale).format(Date(ms))

    fun formatBytes(bytes: Long): String {
        if (bytes < 1024L) return "$bytes B"
        val kb = bytes / 1024.0
        if (kb < 1024.0) return String.format(Locale.US, "%.1f KB", kb)
        val mb = kb / 1024.0
        if (mb < 1024.0) return String.format(Locale.US, "%.1f MB", mb)
        val gb = mb / 1024.0
        return String.format(Locale.US, "%.2f GB", gb)
    }

    fun formatResolution(width: Int, height: Int): String =
        if (width > 0 && height > 0) "$width × $height" else "غير معروف"

    /** هل تنتمي الصورة إلى التصنيف الذكي المحدد؟ */
    fun matchesCategory(photo: PhotoItem, category: SmartCategory): Boolean {
        if (category == SmartCategory.ALL) return true
        val folder = photo.relativePath.replace('\\', '/').lowercase()
        val bucket = photo.bucketName.lowercase()
        val name = photo.displayName.lowercase()
        fun inFolder(vararg keys: String): Boolean =
            keys.any { bucket.contains(it) || folder.contains(it) }
        return when (category) {
            SmartCategory.ALL -> true
            SmartCategory.CAMERA ->
                !inFolder("screenshot", "screenshots", "لقطات") &&
                    (bucket.contains("camera") || folder.startsWith("dcim/") || folder == "dcim")
            SmartCategory.SCREENSHOTS ->
                inFolder("screenshot", "screenshots", "لقطات") || name.startsWith("screenshot")
            SmartCategory.DOWNLOADS -> inFolder("download", "تنزيل")
            SmartCategory.WHATSAPP -> inFolder("whatsapp", "واتساب")
            SmartCategory.EDITED ->
                inFolder("galleryeditor", "editor") ||
                    name.startsWith("img_edit_") || name.startsWith("collage_")
        }
    }

    fun filterByCategory(photos: List<PhotoItem>, category: SmartCategory): List<PhotoItem> =
        if (category == SmartCategory.ALL) photos else photos.filter { matchesCategory(it, category) }

    /** اكتشاف الوجوه يُتخطّى في لقطات الشاشة والصور الصغيرة جداً لتسريع التحليل. */
    fun shouldDetectFaces(photo: PhotoItem): Boolean {
        if (matchesCategory(photo, SmartCategory.SCREENSHOTS)) return false
        if (photo.width in 1..199 || photo.height in 1..199) return false
        return true
    }

    /** يبني «القصص»: يجمع صور كل يوم فيها ٣ صور فأكثر، الأحدث أولاً، وبحد أقصى معيّن. */
    fun buildStories(
        photos: List<PhotoItem>,
        minPhotos: Int = 3,
        maxStories: Int = 10,
        timeZone: TimeZone = TimeZone.getDefault()
    ): List<Story> {
        if (photos.isEmpty() || minPhotos < 2) return emptyList()
        val map = LinkedHashMap<Long, MutableList<PhotoItem>>()
        photos.forEach { photo ->
            if (photo.dateTakenMs <= 0L) return@forEach
            val day = startOfDay(photo.dateTakenMs, timeZone)
            map.getOrPut(day) { ArrayList() }.add(photo)
        }
        return map.entries
            .filter { it.value.size >= minPhotos }
            .sortedByDescending { it.key }
            .take(maxStories)
            .map { (day, list) ->
                val sorted = list.sortedByDescending { it.dateTakenMs }
                Story(
                    id = "story_$day",
                    title = storyTitle(day, timeZone),
                    dateMs = day,
                    items = sorted
                )
            }
    }

    fun storyTitle(dayStartMs: Long, timeZone: TimeZone = TimeZone.getDefault()): String =
        SimpleDateFormat("EEEE، d MMMM yyyy", arabicLocale).apply {
            this.timeZone = timeZone
        }.format(Date(dayStartMs))
}
