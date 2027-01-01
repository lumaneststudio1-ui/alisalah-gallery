package com.alisalah.gallery.data

import android.os.Environment
import com.alisalah.gallery.root.RootShell
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.abs

/**
 * فحص الصور الموجودة في الأماكن التي يحجبها أندرويد عن التطبيقات العادية:
 * Android/data وAndroid/obb والمجلدات المخفية (أسماؤها تبدأ بنقطة).
 * الصور المكتشفة تأخذ معرّفات سالبة وتُخزَّن بمسار rootfile:// لتُميَّز عن صور MediaStore.
 */
object RootImageScanner {
    private val imageExts = listOf(
        "jpg", "jpeg", "png", "webp", "gif", "bmp", "heic", "heif", "avif", "tiff", "tif"
    )

    private val imageMimes = mapOf(
        "jpg" to "image/jpeg", "jpeg" to "image/jpeg", "png" to "image/png",
        "webp" to "image/webp", "gif" to "image/gif", "bmp" to "image/bmp",
        "heic" to "image/heic", "heif" to "image/heif", "avif" to "image/avif",
        "tiff" to "image/tiff", "tif" to "image/tiff"
    )

    suspend fun scan(): List<PhotoItem> = withContext(Dispatchers.IO) {
        val base = runCatching { Environment.getExternalStorageDirectory().absolutePath }
            .getOrNull()
            ?.takeIf { it.isNotBlank() }
            ?: "/storage/emulated/0"

        val dirs = LinkedHashSet<String>()
        dirs.add("$base/Android/data")
        dirs.add("$base/Android/obb")

        val hidden = RootShell.run(
            "find ${RootShell.shellQuote(base)} -mindepth 1 -maxdepth 1 -type d -name '.*' 2>/dev/null",
            15_000L
        )
        if (hidden.stdout.isNotBlank()) {
            hidden.stdout.lineSequence()
                .map { it.trim() }
                .filter { it.isNotEmpty() && it.startsWith("/") && !it.endsWith("/.") && !it.endsWith("/..") }
                .forEach { dirs.add(it) }
        }

        val patterns = imageExts.joinToString(" -o ") { "-iname '*.${it}'" }
        val command = "find ${dirs.joinToString(" ") { RootShell.shellQuote(it) }} " +
            "-type f \\( $patterns \\) -exec stat -c '%s|%Y|%n' {} + 2>/dev/null"
        val result = RootShell.run(command, 90_000L)
        if (result.exitCode != 0 && result.stdout.isBlank()) return@withContext emptyList()

        val out = ArrayList<PhotoItem>()
        val seenPaths = HashSet<String>()
        result.stdout.lineSequence().forEach { line ->
            val parts = line.split('|', limit = 3)
            if (parts.size != 3) return@forEach
            val size = parts[0].toLongOrNull() ?: return@forEach
            val modifiedSec = parts[1].toLongOrNull() ?: 0L
            val path = parts[2]
            if (size <= 0L || !path.startsWith("/") || !seenPaths.add(path)) return@forEach
            val name = path.substringAfterLast('/')
            val folderPath = path.substringBeforeLast('/', "")
            if (name.isBlank() || folderPath.isBlank()) return@forEach
            val ext = name.substringAfterLast('.', "").lowercase()
            if (ext !in imageExts) return@forEach
            val folderName = folderPath.substringAfterLast('/').ifBlank { "التخزين الداخلي" }
            val idSeed = "root:$path:$size:$modifiedSec"
            val id = -(abs(idSeed.hashCode().toLong()) + 1L)
            out += PhotoItem(
                id = id,
                uri = PhotoItem.ROOT_URI_PREFIX + path,
                displayName = name,
                dateTakenMs = modifiedSec * 1000L,
                dateAddedSec = modifiedSec,
                sizeBytes = size,
                width = 0,
                height = 0,
                bucketId = "root:$folderPath",
                bucketName = folderName,
                relativePath = folderPath,
                mimeType = imageMimes[ext] ?: "image/*"
            )
        }
        out
    }
}
