package com.ahmadajjaka.sahheh.omr

import android.graphics.Bitmap
import org.json.JSONObject
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

data class OmrScanResult(
    val answers: List<DetectedAnswer>,
    val warnings: List<String>,
    val imageWidth: Int,
    val imageHeight: Int
)

/**
 * Reads generated SAHHEH OMR layouts from a straight, tightly-cropped A4 image.
 * The four printed calibration squares are checked before reading bubbles. This
 * validates alignment; it does not perform perspective rectification.
 */
object OmrImageAnalyzer {
    fun analyze(bitmap: Bitmap, layoutJson: String): OmrScanResult {
        require(bitmap.width > 0 && bitmap.height > 0)
        val layout = JSONObject(layoutJson)
        val pageWidth = layout.getDouble("pageWidthPt").toFloat()
        val pageHeight = layout.getDouble("pageHeightPt").toFloat()
        require(pageWidth > 0 && pageHeight > 0)
        val expectedRatio = pageWidth / pageHeight
        val actualRatio = bitmap.width.toFloat() / bitmap.height.toFloat()
        require(kotlin.math.abs(actualRatio - expectedRatio) <= 0.045f) {
            "نسبة أبعاد الصورة لا تطابق قالب A4. لن نعطي نتيجة قد تكون خاطئة؛ قصّ الصفحة كاملة دون ميل أو منظور ثم أعد المحاولة."
        }
        val warnings = mutableListOf<String>()
        validateCalibrationMarkers(bitmap, layout, pageWidth, pageHeight)
        val sx = bitmap.width / pageWidth
        val sy = bitmap.height / pageHeight
        val questions = layout.getJSONArray("questions")
        val results = ArrayList<DetectedAnswer>(questions.length())

        for (i in 0 until questions.length()) {
            val question = questions.getJSONObject(i)
            val number = question.getInt("question")
            val options = question.getJSONObject("options")
            val labels = layout.getJSONArray("optionLabels")
            val scores = mutableListOf<Pair<String, Double>>()
            for (j in 0 until labels.length()) {
                val label = labels.getString(j)
                val point = options.getJSONObject(label)
                val cx = point.getDouble("x").toFloat() * sx
                val cy = point.getDouble("y").toFloat() * sy
                val radius = point.getDouble("radius").toFloat() * min(sx, sy)
                scores += label to darkPixelRatio(bitmap, cx, cy, radius * 0.62f)
            }
            val ranked = scores.sortedByDescending { it.second }
            val strongest = ranked.firstOrNull()?.second ?: 0.0
            val second = ranked.getOrNull(1)?.second ?: 0.0
            val selected = ranked.filter { it.second >= 0.34 }.map { it.first }
            val state: MarkState
            val confidence: Double
            val chosen: List<String>
            when {
                selected.size > 1 -> {
                    state = MarkState.MULTIPLE
                    confidence = min(1.0, selected.size / 2.0)
                    chosen = selected
                }
                strongest < 0.16 -> {
                    state = MarkState.EMPTY
                    confidence = 1.0 - strongest
                    chosen = emptyList()
                }
                strongest < 0.34 || strongest - second < 0.12 -> {
                    state = MarkState.UNCERTAIN
                    confidence = max(0.0, strongest - second)
                    chosen = emptyList()
                }
                else -> {
                    state = MarkState.SINGLE
                    confidence = min(1.0, max(0.0, (strongest - second) / 0.55))
                    chosen = listOf(ranked.first().first)
                }
            }
            results += DetectedAnswer(number, chosen, state, confidence)
        }
        if (results.any { it.state == MarkState.UNCERTAIN || it.state == MarkState.MULTIPLE }) {
            warnings += "توجد إجابات ملتبسة؛ راجعها يدوياً قبل اعتماد النتيجة."
        }
        return OmrScanResult(results, warnings, bitmap.width, bitmap.height)
    }

    /**
     * Rejects pages whose four printed corner markers are missing, cropped, or
     * too distorted for the generated coordinate map. Sampling the inner area
     * avoids counting antialiased marker edges as valid ink.
     */
    private fun validateCalibrationMarkers(
        bitmap: Bitmap,
        layout: JSONObject,
        pageWidth: Float,
        pageHeight: Float
    ) {
        val markers = layout.optJSONArray("calibrationMarkers")
            ?: throw IllegalArgumentException("قالب OMR لا يحتوي بيانات علامات المعايرة.")
        require(markers.length() == 4) {
            "قالب OMR لا يحتوي علامات المعايرة الأربع المطلوبة."
        }
        val sx = bitmap.width / pageWidth
        val sy = bitmap.height / pageHeight
        for (index in 0 until markers.length()) {
            val marker = markers.getJSONObject(index)
            val left = marker.getDouble("x").toFloat()
            val top = marker.getDouble("y").toFloat()
            val size = marker.getDouble("size").toFloat()
            require(size > 0f)
            val centerX = (left + size / 2f) * sx
            val centerY = (top + size / 2f) * sy
            val half = size * min(sx, sy) * 0.22f
            val darkness = darkPixelRatio(bitmap, centerX, centerY, half)
            require(darkness >= 0.72) {
                "تعذر التحقق من علامة المعايرة رقم ${index + 1}. تأكد من ظهور زوايا الورقة الأربع كاملة، ثم صوّرها بشكل مستقيم."
            }
        }
    }

    private fun darkPixelRatio(bitmap: Bitmap, cx: Float, cy: Float, radius: Float): Double {
        val left = max(0, (cx - radius).toInt())
        val right = min(bitmap.width - 1, (cx + radius).toInt())
        val top = max(0, (cy - radius).toInt())
        val bottom = min(bitmap.height - 1, (cy + radius).toInt())
        if (left >= right || top >= bottom) return 0.0
        val radiusSquared = radius * radius
        var dark = 0
        var sampled = 0
        val step = max(1, (radius / 5f).toInt())
        var y = top
        while (y <= bottom) {
            var x = left
            while (x <= right) {
                val dx = x - cx
                val dy = y - cy
                if (dx * dx + dy * dy <= radiusSquared) {
                    val pixel = bitmap.getPixel(x, y)
                    val red = (pixel shr 16) and 0xFF
                    val green = (pixel shr 8) and 0xFF
                    val blue = pixel and 0xFF
                    val luminance = (0.299 * red + 0.587 * green + 0.114 * blue).toInt()
                    if (luminance < 105) dark++
                    sampled++
                }
                x += step
            }
            y += step
        }
        return if (sampled == 0) 0.0 else dark.toDouble() / sampled
    }
}
