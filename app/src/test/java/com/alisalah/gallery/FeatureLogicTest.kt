package com.alisalah.gallery

import com.alisalah.gallery.data.GalleryLogic
import com.alisalah.gallery.data.PhotoItem
import com.alisalah.gallery.data.SmartCategory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.TimeZone

class FeatureLogicTest {
    private fun photo(
        id: Long,
        name: String = "IMG_$id.jpg",
        bucket: String = "Camera",
        path: String = "DCIM/Camera/",
        dateMs: Long = 1_700_000_000_000L
    ) = PhotoItem(
        id = id,
        uri = "content://media/external/images/media/$id",
        displayName = name,
        dateTakenMs = dateMs,
        dateAddedSec = dateMs / 1000L,
        sizeBytes = 1000L,
        width = 1000,
        height = 1000,
        bucketId = bucket,
        bucketName = bucket,
        relativePath = path,
        mimeType = "image/jpeg"
    )

    @Test
    fun smartCategory_matchesCameraScreenshotsAndOthers() {
        val camera = photo(1, bucket = "Camera", path = "DCIM/Camera/")
        val screenshot = photo(2, name = "Screenshot_1.png", bucket = "Screenshots", path = "Pictures/Screenshots/")
        val dcimScreenshot = photo(3, name = "Screenshot_2.png", bucket = "Screenshots", path = "DCIM/Screenshots/")
        val whatsapp = photo(4, name = "IMG-1.jpg", bucket = "WhatsApp Images", path = "Android/media/com.whatsapp/WhatsApp/Media/WhatsApp Images/")
        val download = photo(5, name = "photo.png", bucket = "Download", path = "Download/")
        val edited = photo(6, name = "IMG_edit_123.jpg", bucket = "GalleryEditor", path = "Pictures/GalleryEditor/")

        assertTrue(GalleryLogic.matchesCategory(camera, SmartCategory.CAMERA))
        assertFalse(GalleryLogic.matchesCategory(screenshot, SmartCategory.CAMERA))
        assertFalse(GalleryLogic.matchesCategory(dcimScreenshot, SmartCategory.CAMERA))
        assertTrue(GalleryLogic.matchesCategory(screenshot, SmartCategory.SCREENSHOTS))
        assertTrue(GalleryLogic.matchesCategory(dcimScreenshot, SmartCategory.SCREENSHOTS))
        assertTrue(GalleryLogic.matchesCategory(whatsapp, SmartCategory.WHATSAPP))
        assertTrue(GalleryLogic.matchesCategory(download, SmartCategory.DOWNLOADS))
        assertTrue(GalleryLogic.matchesCategory(edited, SmartCategory.EDITED))
        assertFalse(GalleryLogic.matchesCategory(camera, SmartCategory.SCREENSHOTS))
        SmartCategory.entries.forEach { category ->
            assertTrue(GalleryLogic.matchesCategory(camera, SmartCategory.ALL))
            assertEquals(category == SmartCategory.ALL, GalleryLogic.matchesCategory(camera, SmartCategory.ALL) && category == SmartCategory.ALL)
        }
    }

    @Test
    fun filterByCategory_keepsOrderAndFilters() {
        val photos = listOf(
            photo(1, bucket = "Camera", path = "DCIM/Camera/"),
            photo(2, bucket = "Screenshots", path = "Pictures/Screenshots/"),
            photo(3, bucket = "Camera", path = "DCIM/Camera/")
        )
        assertEquals(photos, GalleryLogic.filterByCategory(photos, SmartCategory.ALL))
        assertEquals(listOf(2L), GalleryLogic.filterByCategory(photos, SmartCategory.SCREENSHOTS).map { it.id })
        assertEquals(listOf(1L, 3L), GalleryLogic.filterByCategory(photos, SmartCategory.CAMERA).map { it.id })
    }

    @Test
    fun buildStories_groupsDaysWithMinimumPhotosNewestFirst() {
        val utc = TimeZone.getTimeZone("UTC")
        val day1 = GalleryLogic.startOfDay(1_700_000_000_000L, utc)
        val day2 = day1 + 24L * 60L * 60L * 1000L
        val photos = listOf(
            photo(1, dateMs = day1 + 1_000L),
            photo(2, dateMs = day1 + 9_000L),
            photo(3, dateMs = day1 + 5_000L),
            photo(4, dateMs = day2 + 1_000L),
            photo(5, dateMs = day2 + 2_000L)
        )
        val stories = GalleryLogic.buildStories(photos, timeZone = utc)
        assertEquals(1, stories.size)
        assertEquals(day1, stories[0].dateMs)
        assertEquals(listOf(2L, 3L, 1L), stories[0].items.map { it.id })
        assertTrue(stories[0].title.isNotBlank())
        assertEquals(2L, stories[0].cover?.id)

        val more = photos + listOf(
            photo(6, dateMs = day2 + 3_000L),
            photo(7, dateMs = day2 + 4_000L)
        )
        val twoStories = GalleryLogic.buildStories(more, timeZone = utc)
        assertEquals(2, twoStories.size)
        assertEquals(day2, twoStories[0].dateMs)
        assertEquals(listOf(7L, 6L, 5L, 4L), twoStories[0].items.map { it.id })
        assertEquals(1, GalleryLogic.buildStories(more, maxStories = 1, timeZone = utc).size)
    }

    @Test
    fun shouldDetectFaces_skipsScreenshotsAndTinyImages() {
        val camera = photo(1, bucket = "Camera", path = "DCIM/Camera/")
        val screenshot = photo(2, name = "Screenshot_1.png", bucket = "Screenshots", path = "Pictures/Screenshots/")
        val tiny = photo(3, bucket = "Camera", path = "DCIM/Camera/").copy(width = 120, height = 120)
        assertTrue(GalleryLogic.shouldDetectFaces(camera))
        assertFalse(GalleryLogic.shouldDetectFaces(screenshot))
        assertFalse(GalleryLogic.shouldDetectFaces(tiny))
    }

    @Test
    fun buildStories_ignoresUndatedAndEmptyPhotos() {
        val undated = listOf(
            photo(1, dateMs = 0L),
            photo(2, dateMs = 0L),
            photo(3, dateMs = 0L)
        )
        assertTrue(GalleryLogic.buildStories(undated).isEmpty())
        assertTrue(GalleryLogic.buildStories(emptyList()).isEmpty())
    }
}
