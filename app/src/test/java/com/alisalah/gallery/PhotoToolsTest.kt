package com.alisalah.gallery

import com.alisalah.gallery.data.EditAdjustments
import com.alisalah.gallery.data.EditFilter
import com.alisalah.gallery.data.PhotoAnalysisLogic
import com.alisalah.gallery.data.PhotoEditLogic
import com.alisalah.gallery.data.PhotoFingerprint
import com.alisalah.gallery.data.PhotoItem
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PhotoToolsTest {
    private fun fp(
        index: Int,
        hash: Long,
        r: Int = 100,
        g: Int = 100,
        b: Int = 100,
        aspect: Float = 1f
    ) = PhotoFingerprint(index, hash, r, g, b, aspect)

    private fun photo(id: Long, width: Int, height: Int, size: Long) = PhotoItem(
        id = id,
        uri = "content://media/external/images/media/$id",
        displayName = "IMG_$id.jpg",
        dateTakenMs = 1_700_000_000_000L + id,
        dateAddedSec = 1_700_000_000L,
        sizeBytes = size,
        width = width,
        height = height,
        bucketId = "camera",
        bucketName = "Camera",
        relativePath = "DCIM/Camera/",
        mimeType = "image/jpeg"
    )

    @Test
    fun hammingDistance_countsDifferentBits() {
        assertEquals(0, PhotoAnalysisLogic.hammingDistance(0b1010L, 0b1010L))
        assertEquals(1, PhotoAnalysisLogic.hammingDistance(0b1010L, 0b1000L))
    }

    @Test
    fun areSimilar_checksHashColorAndAspect() {
        val hash = 0x0F0F0F0F0F0F0F0FL
        val base = fp(0, hash)
        assertTrue(PhotoAnalysisLogic.areSimilar(base, fp(1, hash xor 0b11L)))

        val farHash = hash xor 0xFFFFL
        assertFalse(PhotoAnalysisLogic.areSimilar(base, fp(1, farHash)))
        assertFalse(PhotoAnalysisLogic.areSimilar(base, base.copy(index = 1, avgR = 220)))
        assertFalse(PhotoAnalysisLogic.areSimilar(base, base.copy(index = 1, aspectRatio = 2f)))
        assertTrue(PhotoAnalysisLogic.areSimilar(base, base.copy(index = 1, aspectRatio = 1.1f)))
    }

    @Test
    fun groupSimilar_groupsCloseFingerprintsOnly() {
        val hash = 0x0F0F0F0F0F0F0F0FL
        val items = listOf(
            fp(0, hash),
            fp(1, hash xor 0b111L),
            fp(2, hash xor 0xFFFFFFL),
            fp(3, hash, r = 230),
            fp(4, hash xor 0b1L)
        )
        val groups = PhotoAnalysisLogic.groupSimilar(items)
        assertEquals(1, groups.size)
        assertEquals(listOf(0, 1, 4), groups.first().sorted())
    }

    @Test
    fun groupSimilar_ignoresSingleItems() {
        val items = listOf(fp(0, 1L), fp(1, 0xFFFFFFFFL), fp(2, 0x00FF00FFL))
        assertTrue(PhotoAnalysisLogic.groupSimilar(items).isEmpty())
    }

    @Test
    fun bestIndex_prefersResolutionThenSizeThenDate() {
        val photos = listOf(
            photo(1, 1080, 1920, 5000),
            photo(2, 4000, 3000, 1000),
            photo(3, 4000, 3000, 3000)
        )
        assertEquals(2, PhotoAnalysisLogic.bestIndex(photos, listOf(0, 1, 2)))
        assertEquals(1, PhotoAnalysisLogic.bestIndex(photos, listOf(0, 1)))
        assertEquals(null, PhotoAnalysisLogic.bestIndex(photos, emptyList()))
    }

    @Test
    fun rotate_cyclesByQuarterTurns() {
        assertEquals(90, PhotoEditLogic.rotate(0, true))
        assertEquals(0, PhotoEditLogic.rotate(270, true))
        assertEquals(270, PhotoEditLogic.rotate(0, false))
        assertEquals(90, PhotoEditLogic.rotate(180, false))
    }

    @Test
    fun colorMatrix_defaultAdjustmentsIsIdentity() {
        val actual = PhotoEditLogic.colorMatrix(EditAdjustments())
        assertArrayEquals(PhotoEditLogic.identity(), actual, 0.0001f)
    }

    @Test
    fun colorMatrix_brightnessAddsOffset() {
        val m = PhotoEditLogic.colorMatrix(EditAdjustments(brightness = 0.5f))
        assertEquals(55f, m[4], 0.01f)
        assertEquals(55f, m[9], 0.01f)
        assertEquals(55f, m[14], 0.01f)
        assertEquals(1f, m[0], 0.0001f)
    }

    @Test
    fun colorMatrix_grayscaleProducesEqualChannels() {
        val m = PhotoEditLogic.colorMatrix(EditAdjustments(filter = EditFilter.GRAY))
        val r = (m[0] * 255f + m[4]).coerceIn(0f, 255f)
        val g = (m[5] * 255f + m[9]).coerceIn(0f, 255f)
        val b = (m[10] * 255f + m[14]).coerceIn(0f, 255f)
        assertEquals(r, g, 0.01f)
        assertEquals(g, b, 0.01f)
    }

    @Test
    fun cropRect_convertsNormalizedToPixelsAndClamps() {
        assertArrayEquals(
            intArrayOf(25, 10, 50, 30),
            PhotoEditLogic.cropRect(100, 50, 0.25f, 0.2f, 0.75f, 0.8f)
        )
        assertArrayEquals(
            intArrayOf(0, 0, 100, 50),
            PhotoEditLogic.cropRect(100, 50, 0f, 0f, 1f, 1f)
        )
        val clamped = PhotoEditLogic.cropRect(100, 50, 0.9f, -1f, 0.1f, 2f)
        assertTrue(clamped[2] >= 1)
        assertTrue(clamped[3] >= 1)
        assertTrue(clamped[0] + clamped[2] <= 100)
        assertTrue(clamped[1] + clamped[3] <= 50)
    }
}
