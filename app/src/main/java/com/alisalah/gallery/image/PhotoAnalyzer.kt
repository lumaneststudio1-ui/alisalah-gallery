package com.alisalah.gallery.image

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.PointF
import android.media.FaceDetector
import com.alisalah.gallery.data.FaceBox
import com.alisalah.gallery.data.PhotoFingerprint
import com.alisalah.gallery.data.PhotoItem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** نتيجة تحليل صورة واحدة: بصمة التشابه + الوجوه المكتشفة. */
data class PhotoAnalysisResult(
    val fingerprint: PhotoFingerprint?,
    val faces: List<FaceBox>
)

/**
 * تحليل الصور على الجهاز: بصمة للتشابه + اكتشاف الوجوه بأداة أندرويد المدمجة (بدون إنترنت).
 * يُحمّل المصغّر مرة واحدة (480px) ويُستخدم للبصمة وللوجوه معاً لتسريع التحليل.
 */
object PhotoAnalyzer {
    // حجم مصغّر البصمة سريع جداً، ومصغّر الوجوه أكبر قليلاً لدقة أفضل.
    private const val FINGERPRINT_SIZE = 192
    private const val FACE_SIZE = 384
    private const val MAX_FACES = 8

    suspend fun analyze(
        context: Context,
        photo: PhotoItem,
        index: Int,
        detectFaces: Boolean = true
    ): PhotoAnalysisResult? =
        withContext(Dispatchers.Default) {
            val thumbSize = if (detectFaces) FACE_SIZE else FINGERPRINT_SIZE
            val bmp = ThumbnailLoader.loadTransient(context, photo, thumbSize)
                ?: return@withContext null
            val fingerprint = runCatching { fingerprintOf(bmp, photo, index) }.getOrNull()
            val faces = if (detectFaces) {
                runCatching { detectFacesIn(bmp) }.getOrDefault(emptyList())
            } else emptyList()
            PhotoAnalysisResult(fingerprint, faces)
        }

    private fun fingerprintOf(bmp: Bitmap, photo: PhotoItem, index: Int): PhotoFingerprint {
        val small = Bitmap.createScaledBitmap(bmp, 9, 8, true)
        val pixels = IntArray(81)
        small.getPixels(pixels, 0, 9, 0, 0, 9, 8)
        if (small !== bmp) runCatching { small.recycle() }

        var hash = 0L
        var bit = 0
        var sumR = 0L
        var sumG = 0L
        var sumB = 0L
        pixels.forEach { p ->
            sumR += Color.red(p)
            sumG += Color.green(p)
            sumB += Color.blue(p)
        }
        for (y in 0 until 8) {
            for (x in 0 until 8) {
                val left = luminance(pixels[y * 9 + x])
                val right = luminance(pixels[y * 9 + x + 1])
                if (left > right) hash = hash or (1L shl bit)
                bit++
            }
        }
        val aspect = when {
            bmp.width > 0 && bmp.height > 0 -> bmp.width.toFloat() / bmp.height.toFloat()
            photo.width > 0 && photo.height > 0 -> photo.width.toFloat() / photo.height.toFloat()
            else -> 0f
        }
        return PhotoFingerprint(
            index = index,
            hash = hash,
            avgR = (sumR / 81).toInt(),
            avgG = (sumG / 81).toInt(),
            avgB = (sumB / 81).toInt(),
            aspectRatio = aspect
        )
    }

    private fun luminance(pixel: Int): Int =
        (Color.red(pixel) * 299 + Color.green(pixel) * 587 + Color.blue(pixel) * 114) / 1000

    private fun detectFacesIn(bmp: Bitmap): List<FaceBox> {
        val longest = maxOf(bmp.width, bmp.height)
        if (longest <= 1) return emptyList()
        val work = if (longest > FACE_SIZE) {
            val scale = FACE_SIZE.toFloat() / longest.toFloat()
            Bitmap.createScaledBitmap(
                bmp,
                (bmp.width * scale).toInt().coerceAtLeast(1),
                (bmp.height * scale).toInt().coerceAtLeast(1),
                true
            )
        } else bmp
        try {
            val rgb565 = if (work.config == Bitmap.Config.RGB_565) {
                work
            } else {
                work.copy(Bitmap.Config.RGB_565, false) ?: return emptyList()
            }
            try {
                val detector = FaceDetector(rgb565.width, rgb565.height, MAX_FACES)
                val detected = arrayOfNulls<FaceDetector.Face>(MAX_FACES)
                val count = detector.findFaces(rgb565, detected)
                val out = ArrayList<FaceBox>(count)
                val mid = PointF()
                for (i in 0 until count) {
                    val face = detected[i] ?: continue
                    face.getMidPoint(mid)
                    val eyes = face.eyesDistance()
                    if (eyes <= 0f) continue
                    val halfW = eyes * 1.15f
                    val halfH = eyes * 1.45f
                    val left = ((mid.x - halfW) / rgb565.width).coerceIn(0f, 1f)
                    val top = ((mid.y - halfH) / rgb565.height).coerceIn(0f, 1f)
                    val right = ((mid.x + halfW) / rgb565.width).coerceIn(0f, 1f)
                    val bottom = ((mid.y + halfH) / rgb565.height).coerceIn(0f, 1f)
                    if (right - left > 0.02f && bottom - top > 0.02f) {
                        out += FaceBox(left, top, right, bottom)
                    }
                }
                return out
            } finally {
                if (rgb565 !== work && rgb565 !== bmp) runCatching { rgb565.recycle() }
            }
        } finally {
            if (work !== bmp) runCatching { work.recycle() }
        }
    }
}
