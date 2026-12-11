package com.ahmadajjaka.sahheh.data

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream

class PdfTemplateGenerator(private val context: Context) {
    private val pageWidth = 595
    private val pageHeight = 842
    private val ink = 0xFF172B25.toInt()
    private val muted = 0xFF65736D.toInt()
    private val accent = 0xFF176B52.toInt()

    fun outputDirectory(): File = File(context.filesDir, "templates").apply { mkdirs() }

    fun generateAll(): List<File> = TemplateCatalog.all.mapNotNull { template ->
        runCatching { generate(template) }.getOrNull()
    }

    fun fileFor(template: TemplateDefinition): File =
        File(outputDirectory(), "${template.id}.pdf")

    fun generate(template: TemplateDefinition): File {
        val target = fileFor(template)
        // Custom templates may have been restored from a backup with the same ID
        // but updated metadata; regenerate them so the PDF always matches SQLite.
        if (target.exists() && target.length() > 500L && !template.id.contains("-CUSTOM-")) {
            if (template.isOmr && !layoutFileFor(template).exists()) writeOmrJson(template)
            return target
        }

        val document = PdfDocument()
        try {
            val pageCount = if (template.id == "GEN-BOOKLET-001") 4 else 1
            repeat(pageCount) { index ->
                val info = PdfDocument.PageInfo.Builder(pageWidth, pageHeight, index + 1).create()
                val page = document.startPage(info)
                if (template.isOmr) drawOmr(page.canvas, template)
                else drawGeneral(page.canvas, template, index + 1, pageCount)
                document.finishPage(page)
            }
            FileOutputStream(target).use { document.writeTo(it) }
        } finally {
            document.close()
        }
        if (template.isOmr) writeOmrJson(template)
        return target
    }

    fun layoutFileFor(template: TemplateDefinition): File =
        File(outputDirectory(), "${template.id}.json")

    private fun basePaint(size: Float, color: Int = ink, bold: Boolean = false) =
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textSize = size
            this.color = color
            typeface = if (bold) Typeface.create("sans-serif", Typeface.BOLD) else Typeface.create("sans-serif", Typeface.NORMAL)
        }

    /**
     * Canvas.drawText does not shape Arabic joining forms. drawTextRun uses
     * Android's text shaper while keeping the existing PDF baseline geometry.
     */
    private fun drawShapedText(canvas: Canvas, text: String, x: Float, y: Float, paint: Paint) {
        val rtl = text.any { ch ->
            ch in '\u0600'..'\u06FF' || ch in '\u0750'..'\u077F' || ch in '\u08A0'..'\u08FF'
        }
        canvas.drawTextRun(text, 0, text.length, 0, text.length, x, y, rtl, paint)
    }

    private fun drawHeader(canvas: Canvas, title: String, subtitle: String) {
        val p = basePaint(18f, accent, true)
        drawShapedText(canvas, "SAHHEH  |  صَحِّح", 42f, 42f, basePaint(12f, muted, true))
        drawShapedText(canvas, title, 42f, 82f, p)
        drawShapedText(canvas, subtitle, 42f, 105f, basePaint(9f, muted))
        val line = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = accent; strokeWidth = 1.4f }
        canvas.drawLine(42f, 118f, 553f, 118f, line)
    }

    private fun drawStudentFields(
        canvas: Canvas,
        y: Float = 145f,
        template: TemplateDefinition? = null
    ) {
        val p = basePaint(if (template == null) 10f else 9f)
        if (template == null) {
            drawShapedText(canvas, "المدرسة: ........................................", 42f, y, p)
            drawShapedText(canvas, "الصف: ....................", 360f, y, p)
            drawShapedText(canvas, "الاسم: ........................................", 42f, y + 28f, p)
            drawShapedText(canvas, "المادة: ....................", 360f, y + 28f, p)
            drawShapedText(canvas, "التاريخ: ....................", 42f, y + 56f, p)
            drawShapedText(canvas, "العلامة: ........ / ........", 360f, y + 56f, p)
            return
        }

        val school = template.schoolName.take(30).ifBlank { "................................" }
        val teacher = template.teacherName.take(26).ifBlank { "................................" }
        val grade = template.grade.take(24)
        val subject = template.subject.take(24)
        val duration = if (template.durationMinutes > 0) "${template.durationMinutes} دقيقة" else "........"
        val marks = if (template.totalMarks > 0) {
            java.text.DecimalFormat("0.##", java.text.DecimalFormatSymbols(java.util.Locale.ROOT))
                .format(template.totalMarks)
        } else "........"

        drawShapedText(canvas, "المدرسة: $school", 42f, y, p)
        drawShapedText(canvas, "المدرس: $teacher", 300f, y, p)
        drawShapedText(canvas, "اسم الطالب: ................................", 42f, y + 28f, p)
        drawShapedText(canvas, "الصف: $grade", 360f, y + 28f, p)
        drawShapedText(canvas, "المادة: $subject", 42f, y + 56f, p)
        drawShapedText(canvas, "المدة: $duration  •  العلامة: $marks", 300f, y + 56f, p)
    }

    private fun drawGeneral(canvas: Canvas, t: TemplateDefinition, pageNumber: Int, pageCount: Int) {
        drawHeader(canvas, t.title, t.description)
        drawStudentFields(canvas, template = t)
        drawShapedText(canvas, "${t.stage}  •  ${t.grade}  •  ${t.subject}", 45f, 230f, basePaint(9f, muted, true))
        val p = basePaint(11f, ink, true)
        val body = basePaint(10f)
        when (t.id) {
            "GEN-RUBRIC-001" -> {
                drawShapedText(canvas, "معيار التصحيح", 45f, 250f, p)
                drawShapedText(canvas, "العلامة", 365f, 250f, p)
                drawShapedText(canvas, "ملاحظات", 455f, 250f, p)
                repeat(12) { i ->
                    val y = 270f + i * 38f
                    canvas.drawLine(42f, y, 553f, y, basePaint(1f, muted))
                    drawShapedText(canvas, "${i + 1}. ................................................", 45f, y + 23f, body)
                    drawShapedText(canvas, "........", 370f, y + 23f, body)
                    drawShapedText(canvas, "................", 455f, y + 23f, body)
                }
            }
            "GEN-GRADES-001" -> {
                drawShapedText(canvas, "الرقم", 48f, 250f, p)
                drawShapedText(canvas, "اسم الطالب", 105f, 250f, p)
                drawShapedText(canvas, "العلامة", 410f, 250f, p)
                repeat(15) { i ->
                    val y = 270f + i * 32f
                    canvas.drawLine(42f, y, 553f, y, basePaint(1f, muted))
                    drawShapedText(canvas, "${i + 1}", 55f, y + 21f, body)
                    drawShapedText(canvas, "........................................", 105f, y + 21f, body)
                    drawShapedText(canvas, "..............", 410f, y + 21f, body)
                }
            }
            "GEN-FOLLOW-001" -> {
                drawShapedText(canvas, "المجال", 45f, 250f, p)
                drawShapedText(canvas, "مواطن القوة", 205f, 250f, p)
                drawShapedText(canvas, "جوانب تحتاج دعماً", 385f, 250f, p)
                repeat(9) { i ->
                    val y = 280f + i * 48f
                    canvas.drawLine(42f, y, 553f, y, basePaint(1f, muted))
                    drawShapedText(canvas, "........................", 45f, y + 28f, body)
                    drawShapedText(canvas, "........................", 205f, y + 28f, body)
                    drawShapedText(canvas, "........................", 385f, y + 28f, body)
                }
            }
            else -> drawCurriculumQuestions(canvas, t, body, p)
        }
        drawShapedText(canvas, "Template ID: ${t.id}   |   Version: ${t.version}   |   Page $pageNumber/$pageCount", 42f, 815f, basePaint(8f, muted))
    }

    private fun drawCurriculumQuestions(
        canvas: Canvas,
        template: TemplateDefinition,
        body: Paint,
        heading: Paint
    ) {
        drawShapedText(canvas, "التدريبات والأسئلة", 45f, 250f, heading)
        val subject = template.subject
        val prompts = when {
            subject.contains("رياضيات") -> listOf(
                "أكمل خطوات الحل", "احسب الناتج موضحاً الطريقة", "حل المسألة الآتية",
                "اكتشف الخطأ وصححه", "مسألة تطبيقية", "تحقق من صحة الحل"
            )
            subject.contains("عربية") || subject == "العربية" -> listOf(
                "اقرأ النص ثم أجب عن الأسئلة", "استخرج المطلوب من النص",
                "أعرب أو حلل المثال", "طبق القاعدة اللغوية", "اكتب فقرة مترابطة",
                "راجع إجابتك وصححها"
            )
            subject.contains("فيزياء") || subject.contains("كيمياء") ||
                subject.contains("علوم") || subject.contains("أحياء") -> listOf(
                "عرّف المصطلح العلمي", "فسر الظاهرة أو علل", "قارن بين المفهومين",
                "أكمل المخطط أو الجدول", "حل المسألة أو التطبيق", "استنتج من المعطيات"
            )
            subject.contains("إنكليزية") || subject.contains("إنكليزي") ||
                subject.contains("فرنسية") || subject.contains("الإنكليزية") -> listOf(
                "Vocabulary: complete the exercise", "Grammar: choose the correct form",
                "Reading: answer the questions", "Rewrite the sentence",
                "Translate the following", "Write a short paragraph"
            )
            subject.contains("تاريخ") || subject.contains("جغرافيا") ||
                subject.contains("اجتماع") -> listOf(
                "عرّف المفهوم أو المصطلح", "اذكر الأسباب والنتائج",
                "قارن بين الحدثين", "رتب الأحداث أو المراحل",
                "فسر الظاهرة", "استنتج من الوثيقة أو الخريطة"
            )
            else -> listOf(
                "أجب عن السؤال بدقة", "اشرح الفكرة بأسلوبك",
                "اذكر مثالاً مناسباً", "قارن بين العناصر",
                "علل إجابتك", "اكتب خلاصة منظمة"
            )
        }
        val earlyPrimary = template.stage == "ابتدائي" &&
            (template.grade.contains("1") || template.grade.contains("2") || template.grade.contains("3"))
        val count = if (earlyPrimary) 5 else 6
        val rowHeight = if (count == 5) 100f else 88f
        repeat(count) { i ->
            val y = 278f + i * rowHeight
            drawShapedText(canvas, "${i + 1}. ${prompts[i]}", 45f, y, body)
            canvas.drawLine(48f, y + 35f, 548f, y + 35f, basePaint(0.7f, muted))
            canvas.drawLine(48f, y + 62f, 548f, y + 62f, basePaint(0.7f, muted))
            if (template.stage == "ابتدائي") {
                canvas.drawLine(48f, y + 82f, 548f, y + 82f, basePaint(0.5f, muted))
            }
        }
        drawShapedText(canvas, "العلامة والتصحيح: ................................................................", 45f, 790f, basePaint(9f, muted))
    }

    private fun drawOmr(canvas: Canvas, t: TemplateDefinition) {
        drawHeader(canvas, t.title, "أظلل دائرة واحدة فقط لكل سؤال. استخدم قلماً داكناً.")
        drawStudentFields(canvas, 142f)
        val marker = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF000000.toInt() }
        val markerSize = 14f
        listOf(
            RectF(28f, 28f, 28f + markerSize, 28f + markerSize),
            RectF(553f, 28f, 553f + markerSize, 28f + markerSize),
            RectF(28f, 790f, 28f + markerSize, 790f + markerSize),
            RectF(553f, 790f, 553f + markerSize, 790f + markerSize)
        ).forEach { canvas.drawRect(it, marker) }

        val labels = if (t.optionCount == 4) listOf("A", "B", "C", "D") else listOf("A", "B", "C", "D", "E")
        val bubble = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0xFF111111.toInt()
            style = Paint.Style.STROKE
            strokeWidth = 1.1f
        }
        val text = basePaint(7.5f, ink)
        val header = basePaint(8f, accent, true)
        val startY = 235f
        val rowGap = when {
            t.questionCount <= 40 -> 25f
            t.questionCount <= 60 -> 17f
            t.questionCount <= 80 -> 13.5f
            else -> 9.2f
        }
        val rowsPerColumn = (t.questionCount + 1) / 2
        val colStarts = listOf(52f, 310f)
        val radius = if (t.questionCount >= 100) 3.3f else 4.5f
        val optionGap = if (t.optionCount == 4) 31f else 28f
        val optionStartOffset = 58f
        labels.forEachIndexed { index, label ->
            drawShapedText(canvas, label, colStarts[0] + optionStartOffset + index * optionGap, 238f, header)
            drawShapedText(canvas, label, colStarts[1] + optionStartOffset + index * optionGap, 238f, header)
        }

        val coords = JSONArray()
        for (q in 1..t.questionCount) {
            val col = if (q <= rowsPerColumn) 0 else 1
            val row = if (col == 0) q - 1 else q - rowsPerColumn - 1
            val y = startY + row * rowGap
            val x0 = colStarts[col]
            drawShapedText(canvas, q.toString().padStart(3, '0'), x0, y + 3f, text)
            val optionObject = JSONObject()
            labels.forEachIndexed { index, label ->
                val cx = x0 + optionStartOffset + index * optionGap
                canvas.drawCircle(cx, y, radius, bubble)
                optionObject.put(label, JSONObject().put("x", cx.toDouble()).put("y", y.toDouble()).put("radius", radius.toDouble()))
            }
            coords.put(JSONObject().put("question", q).put("page", 1).put("options", optionObject))
        }
        drawShapedText(canvas, "Template ID: ${t.id}  |  Version: ${t.version}  |  A4 / 595x842 pt", 42f, 815f, basePaint(8f, muted))
        // The layout JSON is generated from the same coordinates used to draw the bubbles.
        pendingLayouts[t.id] = JSONObject()
            .put("templateId", t.id)
            .put("version", t.version)
            .put("pageWidthPt", pageWidth)
            .put("pageHeightPt", pageHeight)
            .put("questionCount", t.questionCount)
            .put("optionLabels", JSONArray(labels))
            .put("calibrationMarkers", JSONArray().put(JSONObject().put("x", 28).put("y", 28).put("size", 14))
                .put(JSONObject().put("x", 553).put("y", 28).put("size", 14))
                .put(JSONObject().put("x", 28).put("y", 790).put("size", 14))
                .put(JSONObject().put("x", 553).put("y", 790).put("size", 14)))
            .put("questions", coords)
            .put("coordinateUnit", "PDF points; origin at top-left")
            .put("source", "Generated from the same drawing geometry; calibrate against camera captures before production use.")
    }

    private val pendingLayouts = mutableMapOf<String, JSONObject>()

    private fun writeOmrJson(t: TemplateDefinition) {
        val layout = pendingLayouts[t.id] ?: run {
            // Regenerate the layout deterministically using the exact drawing routine.
            val doc = PdfDocument()
            val page = doc.startPage(PdfDocument.PageInfo.Builder(pageWidth, pageHeight, 1).create())
            drawOmr(page.canvas, t)
            doc.finishPage(page)
            doc.close()
            pendingLayouts[t.id]
        } ?: return
        layoutFileFor(t).writeText(layout.toString(2), Charsets.UTF_8)
    }
}
