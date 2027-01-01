package com.alisalah.gallery.data

import kotlin.math.abs

/** بصمة مبسّطة للصورة: هاش الإدراك (dHash) + متوسط اللون + نسبة الأبعاد. */
data class PhotoFingerprint(
    val index: Int,
    val hash: Long,
    val avgR: Int,
    val avgG: Int,
    val avgB: Int,
    val aspectRatio: Float
)

/** مستطيل وجه بإحداثيات نسبية (0..1) داخل الصورة. */
data class FaceBox(
    val left: Float,
    val top: Float,
    val right: Float,
    val bottom: Float
)

/** منطق تحليل الصور (دوال خالصة قابلة للاختبار). */
object PhotoAnalysisLogic {
    const val HASH_THRESHOLD = 10
    const val COLOR_THRESHOLD = 56
    const val ASPECT_THRESHOLD = 0.28f

    fun hammingDistance(a: Long, b: Long): Int = java.lang.Long.bitCount(a xor b)

    fun areSimilar(a: PhotoFingerprint, b: PhotoFingerprint): Boolean {
        if (hammingDistance(a.hash, b.hash) > HASH_THRESHOLD) return false

        if (abs(a.avgR - b.avgR) > COLOR_THRESHOLD ||
            abs(a.avgG - b.avgG) > COLOR_THRESHOLD ||
            abs(a.avgB - b.avgB) > COLOR_THRESHOLD
        ) return false

        if (a.aspectRatio > 0f && b.aspectRatio > 0f) {
            val ratio = maxOf(a.aspectRatio, b.aspectRatio) / minOf(a.aspectRatio, b.aspectRatio)
            if (ratio > 1f + ASPECT_THRESHOLD) return false
        }
        return true
    }

    /**
     * يجمع الصور المتشابهة في مجموعات (كل مجموعة عنصران على الأقل).
     * يُعيد فهارس الصور الأصلية داخل كل مجموعة.
     */
    fun groupSimilar(items: List<PhotoFingerprint>, minGroupSize: Int = 2): List<List<Int>> {
        if (items.isEmpty()) return emptyList()
        val parent = IntArray(items.size) { it }

        fun find(x: Int): Int {
            var root = x
            while (parent[root] != root) root = parent[root]
            var cur = x
            while (parent[cur] != cur) {
                val next = parent[cur]
                parent[cur] = root
                cur = next
            }
            return root
        }

        fun union(a: Int, b: Int) {
            val ra = find(a)
            val rb = find(b)
            if (ra != rb) {
                if (ra < rb) parent[rb] = ra else parent[ra] = rb
            }
        }

        for (i in items.indices) {
            for (j in i + 1 until items.size) {
                if (areSimilar(items[i], items[j])) union(i, j)
            }
        }

        val groups = LinkedHashMap<Int, MutableList<Int>>()
        items.forEachIndexed { idx, fp ->
            groups.getOrPut(find(idx)) { ArrayList() }.add(fp.index)
        }
        return groups.values
            .filter { it.size >= minGroupSize }
            .sortedWith(compareByDescending<List<Int>> { it.size }.thenBy { it.first() })
    }

    /** أفضل صورة في المجموعة (أكبر دقة ثم أكبر حجماً ثم الأحدث) للحفاظ عليها كأصل. */
    fun bestIndex(photos: List<PhotoItem>, indices: List<Int>): Int? {
        if (indices.isEmpty()) return null
        return indices.maxWithOrNull(
            compareBy<Int>(
                { photos.getOrNull(it)?.let { p -> p.width.toLong() * p.height.toLong() } ?: 0L },
                { photos.getOrNull(it)?.sizeBytes ?: 0L },
                { photos.getOrNull(it)?.dateTakenMs ?: 0L }
            )
        )
    }
}
