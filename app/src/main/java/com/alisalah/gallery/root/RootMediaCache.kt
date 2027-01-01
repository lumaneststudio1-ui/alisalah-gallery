package com.alisalah.gallery.root

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.security.MessageDigest

/**
 * كاش محلي للصور التي لا تُقرأ إلا عبر الروت (Android/data وAndroid/obb والمجلدات المخفية).
 * تُنسخ الصورة عند الحاجة إلى ذاكرة التطبيق المؤقتة لعرض مصغّرها أو فتحها.
 */
object RootMediaCache {
    private const val DIR_NAME = "root_media"
    private const val MAX_FILES = 8

    private fun hash(value: String): String {
        val digest = MessageDigest.getInstance("SHA-1").digest(value.toByteArray(Charsets.UTF_8))
        return digest.joinToString("") { byte -> (byte.toInt() and 0xFF).toString(16).padStart(2, '0') }
    }

    private fun cacheDir(context: Context): File =
        File(context.applicationContext.cacheDir, DIR_NAME).apply { if (!exists()) mkdirs() }

    private fun fileName(path: String): String {
        val ext = path.substringAfterLast('.', "").lowercase()
            .filter { it.isLetterOrDigit() }
            .take(8)
        val base = hash(path)
        return if (ext.isEmpty()) base else "$base.$ext"
    }

    fun existingFile(context: Context, path: String): File? {
        val file = File(cacheDir(context), fileName(path))
        return if (file.exists() && file.length() > 0L) file else null
    }

    suspend fun preparePath(context: Context, path: String, expectedSize: Long = 0L): File? =
        withContext(Dispatchers.IO) {
            val dir = cacheDir(context)
            val dest = File(dir, fileName(path))
            if (dest.exists() && dest.length() > 0L &&
                (expectedSize <= 0L || dest.length() == expectedSize)
            ) {
                runCatching { dest.setLastModified(System.currentTimeMillis()) }
                return@withContext dest
            }
            val ok = RootShell.copyFileTo(path, dest)
            if (!ok) return@withContext null
            trim(dir, keep = dest)
            dest
        }

    fun remove(context: Context, path: String) {
        runCatching { File(cacheDir(context), fileName(path)).delete() }
    }

    private fun trim(dir: File, keep: File, maxFiles: Int = MAX_FILES) {
        val files = dir.listFiles()
            ?.filter { it.isFile && it != keep && !it.name.endsWith(".part") }
            ?.sortedByDescending { it.lastModified() }
            ?: return
        val allowed = (maxFiles - 1).coerceAtLeast(0)
        files.drop(allowed).forEach { runCatching { it.delete() } }
    }

    fun clear(context: Context) {
        runCatching { cacheDir(context).deleteRecursively() }
    }
}
