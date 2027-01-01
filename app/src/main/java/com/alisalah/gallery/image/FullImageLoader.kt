package com.alisalah.gallery.image

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.graphics.Matrix
import android.media.ExifInterface
import android.net.Uri
import android.os.Build
import android.util.LruCache
import com.alisalah.gallery.data.PhotoItem
import com.alisalah.gallery.root.RootMediaCache
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.math.roundToInt

/** صور العرض الكامل للعارض مع كاش ذاكرة وتحميل مسبق للصور المجاورة. */
object FullImageLoader {
    private const val MAX_DIMENSION = 2048

    private val memory: LruCache<String, Bitmap> by lazy {
        val max = (Runtime.getRuntime().maxMemory() / 4L)
            .coerceAtMost(96L * 1024L * 1024L)
            .coerceAtLeast(24L * 1024L * 1024L)
            .toInt()
        object : LruCache<String, Bitmap>(max) {
            override fun sizeOf(key: String, value: Bitmap): Int = value.byteCount.coerceAtLeast(1)
        }
    }
    private val io = Dispatchers.IO
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val decodeMutex = Mutex()

    fun peek(id: Long): Bitmap? = memory.get(id.toString())

    fun evict(id: Long) {
        memory.remove(id.toString())
    }

    suspend fun load(context: Context, item: PhotoItem): Bitmap? = withContext(io) {
        memory.get(item.id.toString())?.let { return@withContext it }
        decodeMutex.withLock {
            memory.get(item.id.toString())?.let { return@withLock it }
            val bmp = decodeFull(context.applicationContext, item)
            if (bmp != null) memory.put(item.id.toString(), bmp)
            bmp
        }
    }

    fun preloadNeighbors(context: Context, photos: List<PhotoItem>, index: Int) {
        val app = context.applicationContext
        val targets = listOfNotNull(photos.getOrNull(index + 1), photos.getOrNull(index - 1))
        if (targets.isEmpty()) return
        scope.launch {
            targets.forEach { item ->
                if (memory.get(item.id.toString()) == null) {
                    decodeMutex.withLock {
                        if (memory.get(item.id.toString()) == null) {
                            val bmp = decodeFull(app, item)
                            if (bmp != null) memory.put(item.id.toString(), bmp)
                        }
                    }
                }
            }
        }
    }

    private suspend fun decodeFull(context: Context, item: PhotoItem): Bitmap? {
        if (item.isRootFile) {
            val path = item.rootPath ?: return null
            val file = RootMediaCache.preparePath(context, path, item.sizeBytes) ?: return null
            return decodeFullFile(file)
        }
        val uri = Uri.parse(item.uri)
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            runCatching {
                val source = ImageDecoder.createSource(context.contentResolver, uri)
                ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
                    val w = info.size.width
                    val h = info.size.height
                    val longest = maxOf(w, h)
                    if (longest > MAX_DIMENSION) {
                        val scale = MAX_DIMENSION.toFloat() / longest.toFloat()
                        decoder.setTargetSize(
                            (w * scale).roundToInt().coerceAtLeast(1),
                            (h * scale).roundToInt().coerceAtLeast(1)
                        )
                    }
                    decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                }
            }.getOrNull()
        } else {
            decodeSampled(context, uri)
        }
    }

    private fun decodeFullFile(file: File): Bitmap? {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            runCatching {
                val source = ImageDecoder.createSource(file)
                ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
                    val w = info.size.width
                    val h = info.size.height
                    val longest = maxOf(w, h)
                    if (longest > MAX_DIMENSION) {
                        val scale = MAX_DIMENSION.toFloat() / longest.toFloat()
                        decoder.setTargetSize(
                            (w * scale).roundToInt().coerceAtLeast(1),
                            (h * scale).roundToInt().coerceAtLeast(1)
                        )
                    }
                    decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                }
            }.getOrNull()
        } else {
            decodeSampledFile(file)
        }
    }

    private fun decodeSampledFile(file: File): Bitmap? = runCatching {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.absolutePath, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        var sample = 1
        while (maxOf(bounds.outWidth, bounds.outHeight) / (sample * 2) >= MAX_DIMENSION) {
            sample *= 2
        }
        val opts = BitmapFactory.Options().apply { inSampleSize = sample }
        val decoded = BitmapFactory.decodeFile(file.absolutePath, opts) ?: return null
        val orientation = runCatching {
            ExifInterface(file.absolutePath).getAttributeInt(
                ExifInterface.TAG_ORIENTATION,
                ExifInterface.ORIENTATION_NORMAL
            )
        }.getOrDefault(ExifInterface.ORIENTATION_NORMAL)
        if (orientation == ExifInterface.ORIENTATION_NORMAL) return decoded
        val matrix = Matrix()
        when (orientation) {
            ExifInterface.ORIENTATION_ROTATE_90 -> matrix.postRotate(90f)
            ExifInterface.ORIENTATION_ROTATE_180 -> matrix.postRotate(180f)
            ExifInterface.ORIENTATION_ROTATE_270 -> matrix.postRotate(270f)
            ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> matrix.postScale(-1f, 1f)
            ExifInterface.ORIENTATION_FLIP_VERTICAL -> matrix.postScale(1f, -1f)
            else -> return decoded
        }
        Bitmap.createBitmap(decoded, 0, 0, decoded.width, decoded.height, matrix, true)
    }.getOrNull()

    private fun decodeSampled(context: Context, uri: Uri): Bitmap? = runCatching {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        context.contentResolver.openInputStream(uri)?.use { input ->
            BitmapFactory.decodeStream(input, null, bounds)
        }
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        var sample = 1
        while (maxOf(bounds.outWidth, bounds.outHeight) / (sample * 2) >= MAX_DIMENSION) {
            sample *= 2
        }
        val opts = BitmapFactory.Options().apply { inSampleSize = sample }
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
}
