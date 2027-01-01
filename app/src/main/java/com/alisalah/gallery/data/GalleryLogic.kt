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
}
