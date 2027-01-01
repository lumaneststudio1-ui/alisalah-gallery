package com.alisalah.gallery.pdf

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.pdf.LoadParams
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.Build
import android.os.ParcelFileDescriptor
import android.provider.OpenableColumns
import android.util.LruCache
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import kotlin.math.roundToInt

class PdfDocument(
    val renderer: PdfRenderer,
    val pageCount: Int,
    val firstPageRatio: Float
)

/** يفتح ملف PDF (content:// أو file://) ويعيد مستنداً جاهزاً للعرض. */
fun openPdfDocument(context: Context, uri: Uri, password: String?): PdfDocument {
    val pfd = openSeekableDescriptor(context, uri)
    var renderer: PdfRenderer? = null
    try {
        renderer = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.VANILLA_ICE_CREAM && password != null) {
            PdfRenderer(pfd, LoadParams.Builder().setPassword(password).build())
        } else {
            PdfRenderer(pfd)
        }
        val pageCount = renderer.pageCount
        if (pageCount <= 0) throw IOException("الملف لا يحتوي على صفحات")
        var ratio = 1f / 1.414f
        runCatching {
            val first = renderer.openPage(0)
            try {
                if (first.width > 0 && first.height > 0) {
                    ratio = first.width.toFloat() / first.height.toFloat()
                }
            } finally {
                first.close()
            }
        }
        return PdfDocument(renderer, pageCount, ratio)
    } catch (t: Throwable) {
        if (renderer != null) {
            runCatching { renderer.close() }
        } else {
            runCatching { pfd.close() }
        }
        throw t
    }
}

private fun openSeekableDescriptor(context: Context, uri: Uri): ParcelFileDescriptor {
    if (uri.scheme == "file" || uri.scheme == null) {
        val path = uri.path ?: throw IOException("مسار الملف غير صالح")
        val file = File(path)
        if (!file.exists()) throw IOException("الملف غير موجود")
        return ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
    }
    val resolver = context.contentResolver
    val pfd = resolver.openFileDescriptor(uri, "r")
        ?: throw IOException("لا يمكن فتح الملف")
    if (pfd.statSize >= 0L) return pfd
    // بعض المزودين يعيدون أنبوباً غير قابل للتنقل؛ ننسخه إلى ملف مؤقت قابل للتنقل.
    runCatching { pfd.close() }
    val temp = File(context.cacheDir, "pdf_source_${System.currentTimeMillis()}.pdf")
    resolver.openInputStream(uri)?.use { input ->
        temp.outputStream().use { output -> input.copyTo(output) }
    } ?: throw IOException("لا يمكن قراءة الملف")
    return ParcelFileDescriptor.open(temp, ParcelFileDescriptor.MODE_READ_ONLY)
}

fun resolvePdfDisplayName(context: Context, uri: Uri): String {
    if (uri.scheme == "content") {
        runCatching {
            context.contentResolver.query(
                uri,
                arrayOf(OpenableColumns.DISPLAY_NAME),
                null,
                null,
                null
            )?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (idx >= 0) {
                        val name = cursor.getString(idx)
                        if (!name.isNullOrBlank()) return name
                    }
                }
            }
        }
    }
    val segment = uri.lastPathSegment?.substringAfterLast('/')
    return if (!segment.isNullOrBlank()) Uri.decode(segment) else "مستند PDF"
}

/**
 * يحمّل صفحات PDF عند الطلب مع كاش LRU بالذاكرة وتجهيز الصفحة المجاورة مسبقاً.
 * كل استدعاءات PdfRenderer متسلسلة عبر قفل واحد (صفحة واحدة مفتوحة في أي لحظة).
 */
class PdfPageLoader(private val document: PdfDocument) {
    private val lock = Any()
    private val ratios = HashMap<Int, Float>()
    private val prefetchScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val cache: LruCache<Int, Bitmap> = object : LruCache<Int, Bitmap>(
        (Runtime.getRuntime().maxMemory() / 8L).coerceAtMost(64L * 1024L * 1024L).toInt()
    ) {
        override fun sizeOf(key: Int, value: Bitmap): Int = value.byteCount.coerceAtLeast(1)
    }

    @Volatile
    private var closed = false

    val pageCount: Int get() = document.pageCount

    fun ratio(pageIndex: Int): Float {
        synchronized(lock) { ratios[pageIndex] }?.let { return it }
        return document.firstPageRatio
    }

    fun peek(pageIndex: Int): Bitmap? = synchronized(lock) { cache.get(pageIndex) }

    suspend fun render(pageIndex: Int, targetWidthPx: Int): Bitmap? = withContext(Dispatchers.IO) {
        val width = targetWidthPx.coerceIn(320, 2048)
        synchronized(lock) {
            if (closed) return@withContext null
            cache.get(pageIndex)?.let { return@withContext it }
            renderLocked(pageIndex, width)
        }
    }

    private fun renderLocked(pageIndex: Int, width: Int): Bitmap? {
        if (closed || pageIndex !in 0 until document.pageCount) return null
        return runCatching {
            val page = document.renderer.openPage(pageIndex)
            try {
                val pw = page.width.coerceAtLeast(1)
                val ph = page.height.coerceAtLeast(1)
                val height = (width.toFloat() * ph / pw).roundToInt().coerceIn(1, 8192)
                val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
                bitmap.eraseColor(Color.WHITE)
                page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                ratios[pageIndex] = pw.toFloat() / ph
                cache.put(pageIndex, bitmap)
                bitmap
            } finally {
                page.close()
            }
        }.getOrNull()
    }

    /** تجهيز الصفحات المجاورة في الخلفية دون تأخير الصفحة الحالية. */
    fun prefetchAround(pageIndex: Int, targetWidthPx: Int) {
        if (closed) return
        val width = targetWidthPx.coerceIn(320, 2048)
        val targets = listOf(pageIndex + 1, pageIndex - 1)
            .filter { it in 0 until document.pageCount }
        if (targets.isEmpty()) return
        prefetchScope.launch {
            targets.forEach { index ->
                synchronized(lock) {
                    if (closed) return@launch
                    if (cache.get(index) == null) {
                        renderLocked(index, width)
                    }
                }
            }
        }
    }

    fun close() {
        synchronized(lock) {
            if (closed) return
            closed = true
            cache.evictAll()
            runCatching { document.renderer.close() }
        }
    }
}
