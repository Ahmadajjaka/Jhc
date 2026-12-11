package com.ahmadajjaka.sahheh.omr

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import org.json.JSONObject
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/**
 * Finds the four printed solid calibration squares and maps their centers to
 * the canonical A4 coordinates using a projective Android Matrix transform.
 * This is intentionally conservative: missing/ambiguous markers are rejected.
 */
object OmrPerspectiveRectifier {
    private data class Component(val left: Int, val top: Int, val right: Int, val bottom: Int, val area: Int) {
        val centerX get() = (left + right) / 2f
        val centerY get() = (top + bottom) / 2f
        val width get() = right - left + 1
        val height get() = bottom - top + 1
    }

    fun rectify(bitmap: Bitmap, layout: JSONObject): Bitmap {
        require(bitmap.width >= 300 && bitmap.height >= 400) { "دقة صورة الورقة منخفضة جداً للمعايرة." }
        val pageWidth = layout.getDouble("pageWidthPt").toFloat()
        val pageHeight = layout.getDouble("pageHeightPt").toFloat()
        val markers = layout.optJSONArray("calibrationMarkers")
            ?: throw IllegalArgumentException("قالب OMR لا يحتوي بيانات علامات المعايرة.")
        require(markers.length() == 4) { "المطلوب أربع علامات معايرة." }

        val scale = min(1f, 1200f / max(bitmap.width, bitmap.height))
        val scanWidth = max(1, (bitmap.width * scale).toInt())
        val scanHeight = max(1, (bitmap.height * scale).toInt())
        val pixels = IntArray(scanWidth * scanHeight)
        val scanBitmap = Bitmap.createScaledBitmap(bitmap, scanWidth, scanHeight, true)
        scanBitmap.getPixels(pixels, 0, scanWidth, 0, 0, scanWidth, scanHeight)
        if (scanBitmap !== bitmap) scanBitmap.recycle()

        val visited = BooleanArray(pixels.size)
        val queue = IntArray(pixels.size)
        val found = arrayOfNulls<Component>(4)
        val halfX = scanWidth * 0.42f
        val halfY = scanHeight * 0.42f

        for (start in pixels.indices) {
            if (visited[start] || luminance(pixels[start]) >= 78) continue
            var head = 0
            var tail = 0
            queue[tail++] = start
            visited[start] = true
            var left = scanWidth
            var top = scanHeight
            var right = 0
            var bottom = 0
            var area = 0
            while (head < tail) {
                val index = queue[head++]
                val x = index % scanWidth
                val y = index / scanWidth
                left = min(left, x); right = max(right, x)
                top = min(top, y); bottom = max(bottom, y)
                area++
                for (dy in -1..1) for (dx in -1..1) {
                    if (dx == 0 && dy == 0) continue
                    val nx = x + dx
                    val ny = y + dy
                    if (nx !in 0 until scanWidth || ny !in 0 until scanHeight) continue
                    val ni = ny * scanWidth + nx
                    if (!visited[ni] && luminance(pixels[ni]) < 78) {
                        visited[ni] = true
                        if (tail < queue.size) queue[tail++] = ni
                    }
                }
            }
            if (area < 45) continue
            val component = Component(left, top, right, bottom, area)
            val aspect = component.width.toFloat() / component.height
            val relativeWidth = component.width.toFloat() / scanWidth
            val relativeHeight = component.height.toFloat() / scanHeight
            // The printed calibration squares are small relative to an A4 page.
            // Reject large text blocks, page borders and unrelated dark regions.
            if (component.width < 7 || component.height < 7 ||
                aspect !in 0.65f..1.45f ||
                relativeWidth !in 0.004f..0.08f ||
                relativeHeight !in 0.004f..0.08f) continue
            val cx = component.centerX
            val cy = component.centerY
            val corner = when {
                cx < halfX && cy < halfY -> 0
                cx >= scanWidth - halfX && cy < halfY -> 1
                cx >= scanWidth - halfX && cy >= scanHeight - halfY -> 2
                cx < halfX && cy >= scanHeight - halfY -> 3
                else -> -1
            }
            if (corner >= 0 && (found[corner] == null || component.area > found[corner]!!.area)) {
                found[corner] = component
            }
        }

        val components = found.mapIndexed { index, component ->
            component ?: throw IllegalArgumentException(
                "لم يتم العثور بثقة على علامة المعايرة في زاوية الورقة رقم ${index + 1}. أعد التصوير مع ظهور الزوايا الأربع."
            )
        }
        val outputWidth = 1600
        val outputHeight = (outputWidth * pageHeight / pageWidth).toInt()
        val source = FloatArray(8)
        val destination = FloatArray(8)
        val outputScale = outputWidth / pageWidth
        for (i in 0 until 4) {
            val markerIndex = OmrCornerMapping.markerIndex(i)
            val marker = markers.getJSONObject(markerIndex)
            val expectedX = (marker.getDouble("x") + marker.getDouble("size") / 2.0).toFloat()
            val expectedY = (marker.getDouble("y") + marker.getDouble("size") / 2.0).toFloat()
            val component = components[i]
            source[i * 2] = component.centerX / scale
            source[i * 2 + 1] = component.centerY / scale
            destination[i * 2] = expectedX * outputScale
            destination[i * 2 + 1] = expectedY * outputScale
        }
        val transform = Matrix()
        require(transform.setPolyToPoly(source, 0, destination, 0, 4)) {
            "تعذّر حساب تصحيح منظور الورقة. أعد التصوير من زاوية أقرب إلى الأعلى."
        }
        val output = Bitmap.createBitmap(outputWidth, outputHeight, Bitmap.Config.ARGB_8888)
        Canvas(output).drawBitmap(bitmap, transform, Paint(Paint.FILTER_BITMAP_FLAG))
        return output
    }

    private fun luminance(pixel: Int): Int {
        val red = Color.red(pixel)
        val green = Color.green(pixel)
        val blue = Color.blue(pixel)
        return (0.299 * red + 0.587 * green + 0.114 * blue).toInt()
    }
}
