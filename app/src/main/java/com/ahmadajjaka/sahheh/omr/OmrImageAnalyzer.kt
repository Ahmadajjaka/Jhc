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
 * Reads generated SAHHEH OMR layouts from a photographed A4 sheet.
 * Four printed corner markers are detected and used by OmrPerspectiveRectifier
 * to estimate a projective transform before bubble sampling. Real-world camera
 * accuracy still requires validation against a representative capture set.
 */
object OmrImageAnalyzer {
    fun analyze(bitmap: Bitmap, layoutJson: String): OmrScanResult {
        require(bitmap.width > 0 && bitmap.height > 0)
        val layout = JSONObject(layoutJson)
        val pageWidth = layout.getDouble("pageWidthPt").toFloat()
        val pageHeight = layout.getDouble("pageHeightPt").toFloat()
        require(pageWidth > 0 && pageHeight > 0)
        require(layout.optString("templateId").startsWith("OMR-")) {
            "ملف التخطيط ليس قالب OMR معتمداً من مكتبة صحّح."
        }
        require(layout.optInt("version", 0) > 0) { "إصدار ملف تخطيط OMR غير صالح." }
        val labels = layout.optJSONArray("optionLabels")
            ?: throw IllegalArgumentException("ملف التخطيط لا يحتوي خيارات الإجابة.")
        require(labels.length() in 4..5) { "عدد خيارات الإجابة في ملف التخطيط غير مدعوم." }
        val uniqueLabels = (0 until labels.length()).map { labels.getString(it) }
        require(uniqueLabels.distinct().size == uniqueLabels.size &&
            uniqueLabels.all { it.matches(Regex("[A-E]")) }) {
            "تسميات خيارات الإجابة في ملف التخطيط غير صالحة."
        }
        val originalWidth = bitmap.width
        val originalHeight = bitmap.height
        val analysisBitmap = OmrPerspectiveRectifier.rectify(bitmap, layout)
        val warnings = mutableListOf<String>()
        warnings += "تمت معايرة علامات الزوايا الأربع وتصحيح منظور الورقة قبل قراءة الدوائر."
        validateCalibrationMarkers(analysisBitmap, layout, pageWidth, pageHeight)
        val sx = analysisBitmap.width / pageWidth
        val sy = analysisBitmap.height / pageHeight
        val questions = layout.getJSONArray("questions")
        require(questions.length() == layout.optInt("questionCount", -1)) {
            "عدد الأسئلة لا يطابق بيانات ملف التخطيط."
        }
        val questionNumbers = (0 until questions.length()).map {
            questions.getJSONObject(it).getInt("question")
        }
        require(questionNumbers.distinct().size == questionNumbers.size &&
            questionNumbers.all { it > 0 }) {
            "أرقام الأسئلة في ملف التخطيط مكررة أو غير صالحة."
        }
        val results = ArrayList<DetectedAnswer>(questions.length())

        for (i in 0 until questions.length()) {
            val question = questions.getJSONObject(i)
            val number = question.getInt("question")
            val options = question.getJSONObject("options")
            val scores = mutableListOf<Pair<String, Double>>()
            for (j in 0 until labels.length()) {
                val label = labels.getString(j)
                require(options.has(label)) { "بيانات الخيار $label مفقودة في السؤال " + questionNumbers[i] + "." }
                val point = options.getJSONObject(label)
                val x = point.getDouble("x").toFloat()
                val y = point.getDouble("y").toFloat()
                val pointRadius = point.getDouble("radius").toFloat()
                require(x in 0f..pageWidth && y in 0f..pageHeight && pointRadius in 1f..20f) {
                    "إحداثيات الخيار " + label + " في السؤال " + questionNumbers[i] + " خارج حدود الصفحة."
                }
                val cx = x * sx
                val cy = y * sy
                val radius = pointRadius * min(sx, sy)
                scores += label to darkPixelRatio(analysisBitmap, cx, cy, radius * 0.62f)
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
        return OmrScanResult(results, warnings, originalWidth, originalHeight)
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
