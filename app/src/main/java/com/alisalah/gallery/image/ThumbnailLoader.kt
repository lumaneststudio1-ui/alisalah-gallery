package com.alisalah.gallery.image

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.graphics.Rect
import android.media.ExifInterface
import android.net.Uri
import android.os.Build
import android.util.LruCache
import android.util.Size
import com.alisalah.gallery.data.PhotoItem
import com.alisalah.gallery.root.RootMediaCache
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.io.InputStream

/**
 * محمّل مصغّرات عالي السرعة:
 * 1) LruCache في الذاكرة، 2) كاش JPEG على القرص، 3) MediaStore.loadThumbnail (API 29+).
 */
object ThumbnailLoader {
    private const val MAX_DISK_BYTES = 120L * 1024L * 1024L
    private const val MAX_AGE_MS = 30L * 24L * 60L * 60L * 1000L

    private val memory: LruCache<String, Bitmap> by lazy {
        val max = (Runtime.getRuntime().maxMemory() / 7L)
            .coerceAtMost(72L * 1024L * 1024L)
            .coerceAtLeast(16L * 1024L * 1024L)
            .toInt()
        object : LruCache<String, Bitmap>(max) {
            override fun sizeOf(key: String, value: Bitmap): Int = value.byteCount.coerceAtLeast(1)
        }
    }

    private val io = Dispatchers.IO
    private val diskScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private fun dir(context: Context): File {
        val d = File(context.applicationContext.cacheDir, "thumbs")
        if (!d.exists()) d.mkdirs()
        return d
    }

    fun key(item: PhotoItem, sizePx: Int): String = "${item.id}_$sizePx"

    fun peek(item: PhotoItem, sizePx: Int): Bitmap? = memory.get(key(item, sizePx))

    /** تحميل مؤقت للتحليل: لا يكتب شيئاً على كاش القرص حتى لا يمتلئ التخزين بآلاف الصور. */
    suspend fun loadTransient(context: Context, item: PhotoItem, sizePx: Int): Bitmap? =
        withContext(io) {
            val app = context.applicationContext
            memory.get(key(item, sizePx))?.let { return@withContext it }
            if (item.isRootFile) {
                loadFromRoot(app, item, sizePx)
            } else {
                loadFromResolver(app, item, sizePx)
            }
        }

    suspend fun load(context: Context, item: PhotoItem, sizePx: Int): Bitmap? = withContext(io) {
        val app = context.applicationContext
        val cacheKey = key(item, sizePx)
        memory.get(cacheKey)?.let { return@withContext it }

        val diskFile = File(dir(app), "$cacheKey.jpg")
        if (diskFile.exists() && diskFile.length() > 0L) {
            val diskBmp = runCatching { BitmapFactory.decodeFile(diskFile.absolutePath) }.getOrNull()
            if (diskBmp != null) {
                memory.put(cacheKey, diskBmp)
                runCatching { diskFile.setLastModified(System.currentTimeMillis()) }
                return@withContext diskBmp
            }
            runCatching { diskFile.delete() }
        }

        val bmp = if (item.isRootFile) {
            loadFromRoot(app, item, sizePx)
        } else {
            loadFromResolver(app, item, sizePx)
        }
        if (bmp != null) {
            memory.put(cacheKey, bmp)
            diskScope.launch { writeDisk(diskFile, bmp) }
        }
        bmp
    }

    private suspend fun loadFromRoot(context: Context, item: PhotoItem, sizePx: Int): Bitmap? {
        val path = item.rootPath ?: return null
        val file = RootMediaCache.preparePath(context, path, item.sizeBytes) ?: return null
        return decodeFileSampled(file, sizePx)
    }

    private fun decodeFileSampled(file: File, reqSize: Int): Bitmap? = runCatching {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.absolutePath, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        var sample = 1
        while (bounds.outWidth / (sample * 2) >= reqSize && bounds.outHeight / (sample * 2) >= reqSize) {
            sample *= 2
        }
        val opts = BitmapFactory.Options().apply {
            inSampleSize = sample
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        val decoded = BitmapFactory.decodeFile(file.absolutePath, opts) ?: return null
        val orientation = runCatching {
            ExifInterface(file.absolutePath).getAttributeInt(
                ExifInterface.TAG_ORIENTATION,
                ExifInterface.ORIENTATION_NORMAL
            )
        }.getOrDefault(ExifInterface.ORIENTATION_NORMAL)
        rotateByOrientation(decoded, orientation)
    }.getOrNull()

    private fun rotateByOrientation(bitmap: Bitmap, orientation: Int): Bitmap {
        return runCatching {
            if (orientation == ExifInterface.ORIENTATION_NORMAL) return bitmap
            val matrix = Matrix()
            when (orientation) {
                ExifInterface.ORIENTATION_ROTATE_90 -> matrix.postRotate(90f)
                ExifInterface.ORIENTATION_ROTATE_180 -> matrix.postRotate(180f)
                ExifInterface.ORIENTATION_ROTATE_270 -> matrix.postRotate(270f)
                ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> matrix.postScale(-1f, 1f)
                ExifInterface.ORIENTATION_FLIP_VERTICAL -> matrix.postScale(1f, -1f)
                else -> return bitmap
            }
            Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
        }.getOrDefault(bitmap)
    }

    private fun loadFromResolver(context: Context, item: PhotoItem, sizePx: Int): Bitmap? {
        val uri = Uri.parse(item.uri)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val thumb = runCatching {
                context.contentResolver.loadThumbnail(uri, Size(sizePx, sizePx), null)
            }.getOrNull()
            if (thumb != null) return thumb
        }
        return decodeSampled(context, uri, sizePx)
    }

    private fun decodeSampled(context: Context, uri: Uri, reqSize: Int): Bitmap? = runCatching {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        context.contentResolver.openInputStream(uri)?.use { input ->
            BitmapFactory.decodeStream(input, null, bounds)
        }
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        var sample = 1
        while (bounds.outWidth / (sample * 2) >= reqSize && bounds.outHeight / (sample * 2) >= reqSize) {
            sample *= 2
        }
        val opts = BitmapFactory.Options().apply {
            inSampleSize = sample
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        val decoded = context.contentResolver.openInputStream(uri)?.use { input ->
            BitmapFactory.decodeStream(input, null, opts)
        } ?: return null
        applyExif(context, uri, decoded)
    }.getOrNull()

    private fun applyExif(context: Context, uri: Uri, bitmap: Bitmap): Bitmap {
        return runCatching {
            val orientation = context.contentResolver.openInputStream(uri)?.use { input ->
                ExifInterface(input).getAttributeInt(
                    ExifInterface.TAG_ORIENTATION,
                    ExifInterface.ORIENTATION_NORMAL
                )
            } ?: ExifInterface.ORIENTATION_NORMAL
            if (orientation == ExifInterface.ORIENTATION_NORMAL) return bitmap
            val matrix = Matrix()
            when (orientation) {
                ExifInterface.ORIENTATION_ROTATE_90 -> matrix.postRotate(90f)
                ExifInterface.ORIENTATION_ROTATE_180 -> matrix.postRotate(180f)
                ExifInterface.ORIENTATION_ROTATE_270 -> matrix.postRotate(270f)
                ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> matrix.postScale(-1f, 1f)
                ExifInterface.ORIENTATION_FLIP_VERTICAL -> matrix.postScale(1f, -1f)
                else -> return bitmap
            }
            Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
        }.getOrDefault(bitmap)
    }

    private fun writeDisk(file: File, bitmap: Bitmap) {
        runCatching {
            file.parentFile?.mkdirs()
            val tmp = File(file.parentFile, file.name + ".tmp")
            FileOutputStream(tmp).use { out ->
                bitmap.compress(Bitmap.CompressFormat.JPEG, 82, out)
            }
            if (file.exists()) file.delete()
            if (!tmp.renameTo(file)) {
                tmp.copyTo(file, overwrite = true)
                tmp.delete()
            }
        }
    }

    /** مسح كاش المصغّرات من الذاكرة والقرص (لا يحذف الصور الأصلية). */
    suspend fun clearDisk(context: Context) = withContext(Dispatchers.IO) {
        runCatching {
            memory.evictAll()
            dir(context).listFiles()?.forEach { it.delete() }
            RootMediaCache.clear(context)
        }
    }

    /** تنظيف دوري لكاش المصغّرات القديم/الزائد. */
    suspend fun trimDisk(context: Context) = withContext(Dispatchers.IO) {
        runCatching {
            val d = dir(context)
            val now = System.currentTimeMillis()
            val files = d.listFiles() ?: return@runCatching
            files.forEach { f ->
                if (f.name.endsWith(".tmp") || now - f.lastModified() > MAX_AGE_MS) f.delete()
            }
            val remaining = d.listFiles()?.sortedByDescending { it.lastModified() } ?: return@runCatching
            var total = 0L
            remaining.forEach { f ->
                total += f.length()
                if (total > MAX_DISK_BYTES) f.delete()
            }
        }
    }
}
