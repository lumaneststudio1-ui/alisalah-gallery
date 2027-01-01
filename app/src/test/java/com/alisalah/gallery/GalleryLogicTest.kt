package com.alisalah.gallery

import com.alisalah.gallery.data.GalleryLogic
import com.alisalah.gallery.data.PhotoItem
import com.alisalah.gallery.data.SortMode
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Calendar
import java.util.TimeZone

class GalleryLogicTest {
    private val tz = TimeZone.getTimeZone("UTC")

    private fun photo(
        id: Long,
        name: String = "IMG_$id.jpg",
        taken: Long = 1_700_000_000_000L,
        size: Long = 1_000L,
        bucket: String = "Camera"
    ) = PhotoItem(
        id = id,
        uri = "content://media/external/images/media/$id",
        displayName = name,
        dateTakenMs = taken,
        dateAddedSec = taken / 1000L,
        sizeBytes = size,
        width = 1080,
        height = 1920,
        bucketId = bucket.lowercase(),
        bucketName = bucket,
        relativePath = "DCIM/$bucket/",
        mimeType = "image/jpeg"
    )

    private fun utc(year: Int, month: Int, day: Int, hour: Int = 12): Long {
        val cal = Calendar.getInstance(tz)
        cal.clear()
        cal.set(year, month, day, hour, 0, 0)
        return cal.timeInMillis
    }

    @Test
    fun clampColumns_keepsBetweenTwoAndSix() {
        assertEquals(2, GalleryLogic.clampColumns(0))
        assertEquals(2, GalleryLogic.clampColumns(2))
        assertEquals(4, GalleryLogic.clampColumns(4))
        assertEquals(6, GalleryLogic.clampColumns(9))
    }

    @Test
    fun nextColumns_cyclesFromSixBackToTwo() {
        assertEquals(3, GalleryLogic.nextColumns(2))
        assertEquals(6, GalleryLogic.nextColumns(5))
        assertEquals(2, GalleryLogic.nextColumns(6))
    }

    @Test
    fun albumColumns_clampedBetweenTwoAndFourAndCycle() {
        assertEquals(2, GalleryLogic.clampAlbumColumns(1))
        assertEquals(2, GalleryLogic.clampAlbumColumns(2))
        assertEquals(4, GalleryLogic.clampAlbumColumns(4))
        assertEquals(4, GalleryLogic.clampAlbumColumns(9))
        assertEquals(3, GalleryLogic.nextAlbumColumns(2))
        assertEquals(4, GalleryLogic.nextAlbumColumns(3))
        assertEquals(2, GalleryLogic.nextAlbumColumns(4))
    }

    @Test
    fun sortPhotos_newestAndOldestAndNameAndSize() {
        val a = photo(1, "beta.jpg", taken = 300L, size = 50L)
        val b = photo(2, "Alpha.jpg", taken = 100L, size = 500L)
        val c = photo(3, "gamma.jpg", taken = 200L, size = 250L)
        val input = listOf(a, b, c)

        assertEquals(listOf(1L, 3L, 2L), GalleryLogic.sortPhotos(input, SortMode.NEWEST).map { it.id })
        assertEquals(listOf(2L, 3L, 1L), GalleryLogic.sortPhotos(input, SortMode.OLDEST).map { it.id })
        assertEquals(
            listOf(2L, 1L, 3L),
            GalleryLogic.sortPhotos(input, SortMode.NAME).map { it.id }
        )
        assertEquals(listOf(2L, 3L, 1L), GalleryLogic.sortPhotos(input, SortMode.SIZE).map { it.id })
    }

    @Test
    fun startOfDay_matchesCalendarMidnightInUtc() {
        val ms = utc(2024, Calendar.MARCH, 15, 18)
        val start = GalleryLogic.startOfDay(ms, tz)
        val cal = Calendar.getInstance(tz).apply { timeInMillis = start }
        assertEquals(2024, cal.get(Calendar.YEAR))
        assertEquals(Calendar.MARCH, cal.get(Calendar.MONTH))
        assertEquals(15, cal.get(Calendar.DAY_OF_MONTH))
        assertEquals(0, cal.get(Calendar.HOUR_OF_DAY))
        assertEquals(0, cal.get(Calendar.MINUTE))
        assertEquals(0, cal.get(Calendar.SECOND))
        assertEquals(0, cal.get(Calendar.MILLISECOND))
    }

    @Test
    fun groupByDay_groupsOnlyNeededDaysAndPreservesOrder() {
        val day1 = utc(2024, Calendar.MAY, 1, 9)
        val day2 = utc(2024, Calendar.MAY, 2, 9)
        val items = listOf(
            photo(1, taken = day2 + 1000),
            photo(2, taken = day2 + 50),
            photo(3, taken = day1)
        )
        val groups = GalleryLogic.groupByDay(items, tz)
        assertEquals(2, groups.size)
        assertEquals(listOf(1L, 2L), groups[0].second.map { it.id })
        assertEquals(listOf(3L), groups[1].second.map { it.id })
        assertEquals(GalleryLogic.startOfDay(day2, tz), groups[0].first)
    }

    @Test
    fun dayLabel_todayAndYesterdayAndOlder() {
        val today = utc(2025, Calendar.JANUARY, 10, hour = 0)
        val now = today + 15 * 60 * 60 * 1000L
        assertEquals("اليوم", GalleryLogic.dayLabel(today, now, tz))
        assertEquals("أمس", GalleryLogic.dayLabel(today - 24L * 60 * 60 * 1000, now, tz))
        val older = utc(2025, Calendar.JANUARY, 1, hour = 0)
        val label = GalleryLogic.dayLabel(older, now, tz)
        assertTrue(label.isNotBlank())
        assertTrue(label != "اليوم" && label != "أمس")
    }

    @Test
    fun formatBytes_formatsB_Kb_Mb_Gb() {
        assertEquals("512 B", GalleryLogic.formatBytes(512))
        assertEquals("1.0 KB", GalleryLogic.formatBytes(1024))
        assertEquals("1.5 MB", GalleryLogic.formatBytes((1.5 * 1024 * 1024).toLong()))
        assertEquals("2.00 GB", GalleryLogic.formatBytes(2L * 1024 * 1024 * 1024))
    }

    @Test
    fun formatResolution_handlesKnownAndUnknown() {
        assertEquals("1080 × 1920", GalleryLogic.formatResolution(1080, 1920))
        assertEquals("غير معروف", GalleryLogic.formatResolution(0, 0))
    }

    @Test
    fun photoItem_jsonRoundTripPreservesFields() {
        val original = photo(42, "صورة.jpg", taken = 1_712_345_678_000L, size = 987654L, bucket = "WhatsApp")
        val restored = PhotoItem.fromJson(JSONObject(original.toJson().toString()))
        assertNotNull(restored)
        assertEquals(original, restored)
    }

    @Test
    fun photoItem_fromJsonReturnsNullOnBrokenObject() {
        val broken = JSONObject().put("foo", "bar")
        assertEquals(null, PhotoItem.fromJson(broken))
    }
}
