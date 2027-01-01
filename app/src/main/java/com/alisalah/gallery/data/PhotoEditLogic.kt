package com.alisalah.gallery.data

/** فلاتر جاهزة لمحرر الصور. */
enum class EditFilter(
    val labelAr: String,
    val grayscale: Boolean = false,
    val sepia: Boolean = false,
    val saturation: Float = 0f,
    val contrast: Float = 0f,
    val brightness: Float = 0f,
    val warmth: Float = 0f
) {
    NONE("أصلي"),
    VIVID("حيوي", saturation = 0.45f, contrast = 0.15f),
    WARM("دافئ", warmth = 0.4f, saturation = 0.1f),
    COOL("بارد", warmth = -0.45f),
    GRAY("أبيض وأسود", grayscale = true),
    SEPIA("سيبيا", sepia = true),
    FADE("باهت", saturation = -0.3f, contrast = -0.22f, brightness = 0.06f)
}

/** حالة تعديل الصورة: ألوان + تدوير/قلب + قص بإحداثيات نسبية (0..1). */
data class EditAdjustments(
    val brightness: Float = 0f,
    val contrast: Float = 0f,
    val saturation: Float = 0f,
    val warmth: Float = 0f,
    val filter: EditFilter = EditFilter.NONE,
    val rotation: Int = 0,
    val flipH: Boolean = false,
    val flipV: Boolean = false,
    val cropLeft: Float = 0f,
    val cropTop: Float = 0f,
    val cropRight: Float = 1f,
    val cropBottom: Float = 1f
) {
    val hasColorChanges: Boolean
        get() = brightness != 0f || contrast != 0f || saturation != 0f || warmth != 0f || filter != EditFilter.NONE

    val hasCrop: Boolean
        get() = cropLeft > 0.001f || cropTop > 0.001f || cropRight < 0.999f || cropBottom < 0.999f
}

/** حسابات محرر الصور (دوال خالصة قابلة للاختبار). */
object PhotoEditLogic {
    fun rotate(current: Int, clockwise: Boolean): Int =
        if (clockwise) (current + 90) % 360 else (current + 270) % 360

    fun identity(): FloatArray = floatArrayOf(
        1f, 0f, 0f, 0f, 0f,
        0f, 1f, 0f, 0f, 0f,
        0f, 0f, 1f, 0f, 0f,
        0f, 0f, 0f, 1f, 0f
    )

    /** ضرب مصفوفتين 4x5: النتيجة تمثل تطبيق b أولاً ثم a. */
    fun multiply(a: FloatArray, b: FloatArray): FloatArray {
        val out = FloatArray(20)
        for (row in 0 until 4) {
            for (col in 0 until 5) {
                var sum = 0f
                for (k in 0 until 4) sum += a[row * 5 + k] * b[k * 5 + col]
                if (col == 4) sum += a[row * 5 + 4]
                out[row * 5 + col] = sum
            }
        }
        return out
    }

    fun saturationMatrix(saturation: Float): FloatArray {
        val s = 1f + saturation.coerceIn(-1f, 1f)
        val lr = 0.213f
        val lg = 0.715f
        val lb = 0.072f
        val inv = 1f - s
        return floatArrayOf(
            lr * inv + s, lg * inv, lb * inv, 0f, 0f,
            lr * inv, lg * inv + s, lb * inv, 0f, 0f,
            lr * inv, lg * inv, lb * inv + s, 0f, 0f,
            0f, 0f, 0f, 1f, 0f
        )
    }

    fun contrastMatrix(contrast: Float): FloatArray {
        val c = 1f + contrast.coerceIn(-1f, 1f)
        val t = 128f * (1f - c)
        return floatArrayOf(
            c, 0f, 0f, 0f, t,
            0f, c, 0f, 0f, t,
            0f, 0f, c, 0f, t,
            0f, 0f, 0f, 1f, 0f
        )
    }

    fun brightnessMatrix(brightness: Float): FloatArray {
        val t = brightness.coerceIn(-1f, 1f) * 110f
        return floatArrayOf(
            1f, 0f, 0f, 0f, t,
            0f, 1f, 0f, 0f, t,
            0f, 0f, 1f, 0f, t,
            0f, 0f, 0f, 1f, 0f
        )
    }

    fun warmthMatrix(warmth: Float): FloatArray {
        val w = warmth.coerceIn(-1f, 1f)
        return floatArrayOf(
            1f, 0f, 0f, 0f, w * 40f,
            0f, 1f, 0f, 0f, w * 8f,
            0f, 0f, 1f, 0f, -w * 40f,
            0f, 0f, 0f, 1f, 0f
        )
    }

    fun sepiaMatrix(): FloatArray = floatArrayOf(
        0.393f, 0.769f, 0.189f, 0f, 0f,
        0.349f, 0.686f, 0.168f, 0f, 0f,
        0.272f, 0.534f, 0.131f, 0f, 0f,
        0f, 0f, 0f, 1f, 0f
    )

    /** يبني مصفوفة ألوان أندرويد (4x5) من الإعدادات الحالية. */
    fun colorMatrix(adj: EditAdjustments): FloatArray {
        val filter = adj.filter
        var matrix = identity()
        if (filter.grayscale) matrix = multiply(saturationMatrix(-1f), matrix)
        matrix = multiply(
            saturationMatrix(filter.saturation + adj.saturation),
            matrix
        )
        if (filter.sepia) matrix = multiply(sepiaMatrix(), matrix)
        matrix = multiply(contrastMatrix(filter.contrast + adj.contrast), matrix)
        matrix = multiply(brightnessMatrix(filter.brightness + adj.brightness), matrix)
        matrix = multiply(warmthMatrix(filter.warmth + adj.warmth), matrix)
        return matrix
    }

    /** مستطيل القص بالبكسل: [x, y, width, height] مقيّد داخل أبعاد الصورة. */
    fun cropRect(width: Int, height: Int, left: Float, top: Float, right: Float, bottom: Float): IntArray {
        if (width <= 0 || height <= 0) return intArrayOf(0, 0, 0, 0)
        val l = (left.coerceIn(0f, 1f) * width).toInt().coerceIn(0, width - 1)
        val t = (top.coerceIn(0f, 1f) * height).toInt().coerceIn(0, height - 1)
        val r = (right.coerceIn(0f, 1f) * width).toInt().coerceIn(l + 1, width)
        val b = (bottom.coerceIn(0f, 1f) * height).toInt().coerceIn(t + 1, height)
        return intArrayOf(l, t, r - l, b - t)
    }
}
