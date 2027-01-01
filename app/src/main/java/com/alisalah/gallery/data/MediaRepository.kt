package com.alisalah.gallery.data

import android.content.ContentUris
import android.content.Context
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/**
 * مسح سريع لصور الجهاز من MediaStore.Images فقط.
 * لا يستعلم أبداً عن المستندات أو ملفات PDF، لذا لا تظهر PDF داخل المعرض.
 */
class MediaRepository(private val context: Context) {

    /** يمسح صور MediaStore، ويضيف صور الأماكن المحجوبة عبر الروت عند تفعيل الوضع. */
    suspend fun scanImages(rootEnabled: Boolean = false): List<PhotoItem> {
        val media = scanMediaStoreImages()
        if (!rootEnabled) return media
        val root = runCatching { RootImageScanner.scan() }.getOrDefault(emptyList())
        return media + root
    }

    private suspend fun scanMediaStoreImages(): List<PhotoItem> = withContext(Dispatchers.IO) {
        val resolver = context.contentResolver
        val collection: Uri = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL)
        } else {
            MediaStore.Images.Media.EXTERNAL_CONTENT_URI
        }

        val projection = mutableListOf(
            MediaStore.Images.Media._ID,
            MediaStore.Images.Media.DISPLAY_NAME,
            MediaStore.Images.Media.DATE_TAKEN,
            MediaStore.Images.Media.DATE_ADDED,
            MediaStore.Images.Media.SIZE,
            MediaStore.Images.Media.WIDTH,
            MediaStore.Images.Media.HEIGHT,
            MediaStore.Images.Media.MIME_TYPE
        )
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            projection += MediaStore.Images.Media.BUCKET_ID
            projection += MediaStore.Images.Media.BUCKET_DISPLAY_NAME
            projection += MediaStore.Images.Media.RELATIVE_PATH
        } else {
            @Suppress("DEPRECATION")
            projection += MediaStore.Images.Media.DATA
        }

        val out = ArrayList<PhotoItem>()
        val cursor = runCatching {
            resolver.query(
                collection,
                projection.toTypedArray(),
                null,
                null,
                "${MediaStore.Images.Media.DATE_ADDED} DESC"
            )
        }.getOrNull() ?: return@withContext emptyList()

        cursor.use { c ->
            val idIdx = c.getColumnIndexOrThrow(MediaStore.Images.Media._ID)
            val nameIdx = c.getColumnIndexOrThrow(MediaStore.Images.Media.DISPLAY_NAME)
            val takenIdx = c.getColumnIndexOrThrow(MediaStore.Images.Media.DATE_TAKEN)
            val addedIdx = c.getColumnIndexOrThrow(MediaStore.Images.Media.DATE_ADDED)
            val sizeIdx = c.getColumnIndexOrThrow(MediaStore.Images.Media.SIZE)
            val widthIdx = c.getColumnIndexOrThrow(MediaStore.Images.Media.WIDTH)
            val heightIdx = c.getColumnIndexOrThrow(MediaStore.Images.Media.HEIGHT)
            val mimeIdx = c.getColumnIndexOrThrow(MediaStore.Images.Media.MIME_TYPE)

            val bucketIdIdx = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                c.getColumnIndex(MediaStore.Images.Media.BUCKET_ID)
            } else -1
            val bucketNameIdx = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                c.getColumnIndex(MediaStore.Images.Media.BUCKET_DISPLAY_NAME)
            } else -1
            val relPathIdx = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                c.getColumnIndex(MediaStore.Images.Media.RELATIVE_PATH)
            } else -1
            val dataIdx = if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) {
                @Suppress("DEPRECATION")
                c.getColumnIndex(MediaStore.Images.Media.DATA)
            } else -1

            while (c.moveToNext()) {
                val mime = c.getString(mimeIdx) ?: ""
                // حماية إضافية: لا نقبل إلا الصور فعلياً (PDF وأي مستند مستبعد)
                if (mime.isNotEmpty() && !mime.startsWith("image/")) continue

                val id = c.getLong(idIdx)
                val name = c.getString(nameIdx)?.takeIf { it.isNotBlank() } ?: "صورة"
                val takenRaw = c.getLong(takenIdx)
                val addedSec = c.getLong(addedIdx)
                val dateTaken = when {
                    takenRaw <= 0L -> 0L
                    takenRaw < 100_000_000_000L -> takenRaw * 1000L
                    else -> takenRaw
                }
                val effectiveDate = if (dateTaken > 0L) dateTaken else addedSec * 1000L

                var bucketId = ""
                var bucketName = ""
                var relativePath = ""
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    if (bucketIdIdx >= 0) bucketId = c.getString(bucketIdIdx) ?: ""
                    if (bucketNameIdx >= 0) bucketName = c.getString(bucketNameIdx) ?: ""
                    if (relPathIdx >= 0) relativePath = c.getString(relPathIdx) ?: ""
                } else if (dataIdx >= 0) {
                    val dataPath = c.getString(dataIdx) ?: ""
                    if (dataPath.isNotEmpty()) {
                        val parent = File(dataPath).parent ?: ""
                        bucketId = parent
                        bucketName = File(parent).name
                        relativePath = parent
                    }
                }
                if (bucketId.isBlank()) bucketId = "other"
                if (bucketName.isBlank()) bucketName = "صور"

                out += PhotoItem(
                    id = id,
                    uri = ContentUris.withAppendedId(collection, id).toString(),
                    displayName = name,
                    dateTakenMs = effectiveDate,
                    dateAddedSec = addedSec,
                    sizeBytes = c.getLong(sizeIdx).coerceAtLeast(0L),
                    width = c.getInt(widthIdx).coerceAtLeast(0),
                    height = c.getInt(heightIdx).coerceAtLeast(0),
                    bucketId = bucketId,
                    bucketName = bucketName,
                    relativePath = relativePath,
                    mimeType = mime.ifBlank { "image/*" }
                )
            }
        }
        out
    }
}
