package com.alisalah.gallery.data

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * نتيجة تحليل صورة واحدة محفوظة في الذاكرة الدائمة:
 * بصمة التشابه + مستطيلات الوجوه. الصور التي فشل فك ترميزها تُحفظ بـ ok=false
 * حتى لا يُعاد فحصها في كل مرة.
 */
data class CachedPhotoAnalysis(
    val ok: Boolean,
    val hash: Long,
    val avgR: Int,
    val avgG: Int,
    val avgB: Int,
    val aspect: Float,
    val faces: List<FaceBox>
) {
    fun fingerprint(index: Int): PhotoFingerprint? =
        if (!ok) null else PhotoFingerprint(index, hash, avgR, avgG, avgB, aspect)
}

/**
 * كاش نتائج تحليل الصور (تحليل الصور المتشابهة والوجوه) على شكل ملف JSON داخل مساحة التطبيق.
 * يجعل النتائج جاهزة فوراً عند فتح التطبيق، ولا يُعاد تحليل إلا الصور الجديدة أو المعدّلة.
 */
object AnalysisCache {
    private const val FILE_NAME = "analysis_cache_v1.json"
    private const val VERSION = 1

    /** مفتاح ثابت للصورة يتغير إذا تغيّر الملف (المعرّف أو التاريخ أو الحجم). */
    fun key(photo: PhotoItem): String =
        "${photo.id}:${photo.dateTakenMs}:${photo.sizeBytes}"

    private fun file(context: Context): File =
        File(context.applicationContext.filesDir, FILE_NAME)

    fun load(context: Context): MutableMap<String, CachedPhotoAnalysis> {
        val out = HashMap<String, CachedPhotoAnalysis>()
        runCatching {
            val f = file(context)
            if (!f.exists() || f.length() <= 0L) return out
            val root = JSONObject(f.readText())
            if (root.optInt("version", 0) != VERSION) return out
            val entries = root.optJSONObject("entries") ?: return out
            val keys = entries.keys()
            while (keys.hasNext()) {
                val key = keys.next()
                val o = entries.optJSONObject(key) ?: continue
                val ok = o.optBoolean("ok", true)
                val hash = o.optString("h", "0").toLongOrNull() ?: 0L
                val avgR = o.optInt("r", 0).coerceIn(0, 255)
                val avgG = o.optInt("g", 0).coerceIn(0, 255)
                val avgB = o.optInt("b", 0).coerceIn(0, 255)
                val aspect = o.optDouble("ar", 1.0).toFloat()
                    .takeIf { it.isFinite() && it > 0f } ?: 1f
                val faces = ArrayList<FaceBox>()
                val arr = o.optJSONArray("faces")
                if (arr != null) {
                    var i = 0
                    while (i + 3 < arr.length()) {
                        val l = arr.optDouble(i, 0.0).toFloat().coerceIn(0f, 1f)
                        val t = arr.optDouble(i + 1, 0.0).toFloat().coerceIn(0f, 1f)
                        val r = arr.optDouble(i + 2, 0.0).toFloat().coerceIn(0f, 1f)
                        val b = arr.optDouble(i + 3, 0.0).toFloat().coerceIn(0f, 1f)
                        if (r > l && b > t) faces.add(FaceBox(l, t, r, b))
                        i += 4
                    }
                }
                out[key] = CachedPhotoAnalysis(ok, hash, avgR, avgG, avgB, aspect, faces)
            }
        }
        return out
    }

    /**
     * حفظ ذري للملف. إذا مُرّرت keepKeys تُحذف المدخلات القديمة التي لم تعد صورها موجودة.
     */
    fun save(
        context: Context,
        entries: Map<String, CachedPhotoAnalysis>,
        keepKeys: Set<String>? = null
    ) {
        runCatching {
            val jsonEntries = JSONObject()
            entries.forEach { (key, e) ->
                if (keepKeys != null && key !in keepKeys) return@forEach
                val o = JSONObject()
                o.put("ok", e.ok)
                o.put("h", e.hash.toString())
                o.put("r", e.avgR)
                o.put("g", e.avgG)
                o.put("b", e.avgB)
                o.put("ar", e.aspect.toDouble())
                if (e.faces.isNotEmpty()) {
                    val faces = JSONArray()
                    e.faces.forEach { f ->
                        faces.put(f.left.toDouble())
                        faces.put(f.top.toDouble())
                        faces.put(f.right.toDouble())
                        faces.put(f.bottom.toDouble())
                    }
                    o.put("faces", faces)
                }
                jsonEntries.put(key, o)
            }
            val root = JSONObject()
            root.put("version", VERSION)
            root.put("entries", jsonEntries)
            val text = root.toString()
            val target = file(context)
            val tmp = File(target.parentFile, target.name + ".tmp")
            tmp.writeText(text)
            if (target.exists()) target.delete()
            if (!tmp.renameTo(target)) {
                target.writeText(text)
                runCatching { tmp.delete() }
            }
        }
    }

    fun clear(context: Context) {
        runCatching { file(context).delete() }
    }
}
