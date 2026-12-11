package com.ahmadajjaka.sahheh.ocr

import android.content.Context
import android.graphics.Bitmap
import com.googlecode.tesseract.android.TessBaseAPI
import java.io.File
import java.io.FileOutputStream
import java.io.RandomAccessFile
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest

enum class OcrLanguage(
    val code: String,
    val fileName: String,
    val gitBlobSha1: String
) {
    ARABIC("ara", "ara.traineddata", "c8d129c67821c1592cac46836686b057ecc203dc"),
    ENGLISH("eng", "eng.traineddata", "bbef4675053b5b468cdb477053e28b1c698ba08e")
}

data class OcrTextResult(val text: String, val confidencePercent: Int)

/**
 * Installs official Tesseract tessdata_fast language packs on demand.
 * Downloads are resumable and verified against the pinned Git object SHA-1
 * published by the official tesseract-ocr/tessdata_fast repository.
 */
class OcrModelManager(context: Context) {
    private val root = File(context.filesDir, "tesseract")
    private val tessdata = File(root, "tessdata")

    fun isInstalled(language: OcrLanguage): Boolean =
        File(tessdata, language.fileName).isFile &&
            gitBlobSha1(File(tessdata, language.fileName)) == language.gitBlobSha1

    fun install(language: OcrLanguage, onProgress: (Long, Long) -> Unit = { _, _ -> }) {
        if (isInstalled(language)) return
        check(tessdata.mkdirs() || tessdata.isDirectory) { "تعذر إنشاء مجلد نماذج OCR" }

        val destination = File(tessdata, language.fileName)
        val partial = File(tessdata, language.fileName + ".part")
        val url = URL("https://raw.githubusercontent.com/tesseract-ocr/tessdata_fast/main/${language.fileName}")
        val connection = (url.openConnection() as HttpURLConnection).apply {
            connectTimeout = 20_000
            readTimeout = 60_000
            setRequestProperty("User-Agent", "SAHHEH-Android-OCR")
            if (partial.exists() && partial.length() > 0) {
                setRequestProperty("Range", "bytes=${partial.length()}-")
            }
        }

        try {
            val response = connection.responseCode
            if (response !in 200..299) error("تعذر تنزيل نموذج OCR (HTTP $response)")
            val append = response == HttpURLConnection.HTTP_PARTIAL && partial.exists()
            if (!append) partial.delete()
            val existing = if (append) partial.length() else 0L
            val responseLength = connection.contentLengthLong.coerceAtLeast(0L)
            val total = if (responseLength > 0) existing + responseLength else -1L
            connection.inputStream.use { input ->
                FileOutputStream(partial, append).use { output ->
                    val buffer = ByteArray(64 * 1024)
                    var downloaded = existing
                    while (true) {
                        val count = input.read(buffer)
                        if (count < 0) break
                        output.write(buffer, 0, count)
                        downloaded += count
                        onProgress(downloaded, total)
                    }
                    output.fd.sync()
                }
            }
            val actual = gitBlobSha1(partial)
            check(actual == language.gitBlobSha1) {
                "فشل التحقق من سلامة نموذج ${language.code}؛ لم يتم تثبيته."
            }
            if (destination.exists()) destination.delete()
            check(partial.renameTo(destination)) { "تعذر تثبيت نموذج OCR" }
        } finally {
            connection.disconnect()
        }
    }

    fun recognize(bitmap: Bitmap, languages: Set<OcrLanguage>): OcrTextResult {
        require(languages.isNotEmpty()) { "اختر لغة واحدة على الأقل." }
        languages.forEach { language ->
            check(isInstalled(language)) { "نموذج ${language.code} غير مثبت." }
        }
        val api = TessBaseAPI()
        val languageArgument = languages.joinToString("+") { it.code }
        check(api.init(root.absolutePath, languageArgument, TessBaseAPI.OEM_LSTM_ONLY)) {
            "تعذر تشغيل محرك OCR للنماذج المحددة."
        }
        return try {
            api.setImage(bitmap)
            OcrTextResult(
                text = api.utF8Text.orEmpty().trim(),
                confidencePercent = api.meanConfidence().coerceIn(0, 100)
            )
        } finally {
            api.clear()
            api.end()
        }
    }

    private fun gitBlobSha1(file: File): String {
        val digest = MessageDigest.getInstance("SHA-1")
        val header = "blob ${file.length()}\u0000".toByteArray(Charsets.UTF_8)
        digest.update(header)
        file.inputStream().buffered().use { input ->
            val buffer = ByteArray(64 * 1024)
            while (true) {
                val count = input.read(buffer)
                if (count < 0) break
                digest.update(buffer, 0, count)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }
}
