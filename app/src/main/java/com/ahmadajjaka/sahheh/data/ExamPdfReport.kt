package com.ahmadajjaka.sahheh.data

import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import java.io.ByteArrayOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Builds a printable A4 report from locally stored, already graded exam rows. */
object ExamPdfReport {
    fun create(exam: ExamRecord, rows: List<ExamReportRow>): ByteArray {
        require(rows.isNotEmpty()) { "لا توجد نتائج لتصديرها." }
        val document = PdfDocument()
        val output = ByteArrayOutputStream()
        val pageWidth = 595
        val pageHeight = 842
        val margin = 36f
        val rowHeight = 30f
        val perPage = 19
        val pages = (rows.size + perPage - 1) / perPage
        try {
            repeat(pages) { pageIndex ->
                val info = PdfDocument.PageInfo.Builder(pageWidth, pageHeight, pageIndex + 1).create()
                val page = document.startPage(info)
                val canvas = page.canvas
                val green = 0xFF145B46.toInt()
                val ink = 0xFF24332D.toInt()
                val muted = 0xFF66736D.toInt()
                fun paint(size: Float, color: Int = ink, bold: Boolean = false) =
                    Paint(Paint.ANTI_ALIAS_FLAG).apply {
                        textSize = size
                        this.color = color
                        typeface = Typeface.create("sans-serif", if (bold) Typeface.BOLD else Typeface.NORMAL)
                    }
                fun text(value: String, x: Float, y: Float, p: Paint) {
                    val rtl = value.any { it in '\\u0600'..'\\u06FF' }
                    canvas.drawTextRun(value, 0, value.length, 0, value.length, x, y, rtl, p)
                }
                if (pageIndex == 0) {
                    text("SAHHEH | صَحِّح", margin, 42f, paint(12f, muted, true))
                    text("تقرير نتائج الامتحان", margin, 78f, paint(20f, green, true))
                    text("الامتحان: ${exam.title}", margin, 108f, paint(12f, ink, true))
                    text("المادة: ${exam.subject}    الصف: ${exam.grade}", margin, 132f, paint(10f, muted))
                    text("عدد النتائج: ${rows.size}    العلامة الكلية: ${exam.totalMarks}", margin, 154f, paint(10f, muted))
                } else {
                    text("SAHHEH | ${exam.title}", margin, 42f, paint(12f, green, true))
                }
                val startY = if (pageIndex == 0) 190f else 82f
                val headers = listOf("الطالب", "الصف", "العلامة", "النسبة", "مراجعة")
                val xs = listOf(margin, 260f, 340f, 420f, 500f)
                headers.forEachIndexed { index, label -> text(label, xs[index], startY, paint(9f, green, true)) }
                canvas.drawLine(margin, startY + 8f, pageWidth - margin, startY + 8f, paint(1f, green))
                val from = pageIndex * perPage
                val to = minOf(rows.size, from + perPage)
                rows.subList(from, to).forEachIndexed { localIndex, row ->
                    val y = startY + 30f + localIndex * rowHeight
                    val values = listOf(
                        row.studentName.take(30), row.studentGrade,
                        String.format(Locale.US, "%.1f/%.1f", row.earnedMarks, row.possibleMarks),
                        String.format(Locale.US, "%.1f%%", row.percent),
                        row.reviewRequired.toString()
                    )
                    values.forEachIndexed { index, value -> text(value, xs[index], y, paint(8.5f)) }
                    canvas.drawLine(margin, y + 8f, pageWidth - margin, y + 8f, paint(0.5f, 0xFFD8DFDB.toInt()))
                }
                text("صفحة ${pageIndex + 1} من $pages • ${SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())}",
                    margin, 815f, paint(8f, muted))
                document.finishPage(page)
            }
            document.writeTo(output)
            return output.toByteArray()
        } finally {
            document.close()
        }
    }
}
