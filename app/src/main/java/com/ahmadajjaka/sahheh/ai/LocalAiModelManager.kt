package com.ahmadajjaka.sahheh.ai

import android.content.Context
import android.os.StatFs
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import kotlinx.coroutines.CancellationException

object SahhehAiModel {
    const val FILE_NAME = "Qwen3-0.6B.litertlm"
    const val DOWNLOAD_URL = "https://huggingface.co/litert-community/Qwen3-0.6B/resolve/main/Qwen3-0.6B.litertlm"
    const val SHA256 = "c5f39b4191926786c3e6668b62af4d6eb15248dfc7a5348252a9b406f33f2108"
    const val APPROXIMATE_SIZE_MB = 614
    const val LICENSE = "Apache-2.0"
}

/** Resumable Qwen3 model installer with a pinned upstream SHA-256 digest. */
class LocalAiModelManager(context: Context) {
    private val directory = File(context.filesDir, "local-ai")
    val modelFile: File get() = File(directory, SahhehAiModel.FILE_NAME)
    private val partialFile get() = File(directory, SahhehAiModel.FILE_NAME + ".part")

    fun isInstalled(): Boolean =
        modelFile.isFile && modelFile.length() > 500L * 1024L * 1024L &&
            sha256(modelFile) == SahhehAiModel.SHA256

    fun install(
        onProgress: (Long, Long) -> Unit = { _, _ -> },
        shouldStop: () -> Boolean = { false }
    ) {
        if (isInstalled()) return
        check(directory.mkdirs() || directory.isDirectory) { "تعذر إنشاء مجلد النموذج المحلي" }

        // Recover a fully downloaded file if the app was closed before the final rename.
        if (partialFile.isFile && partialFile.length() > 500L * 1024L * 1024L &&
            sha256(partialFile) == SahhehAiModel.SHA256
        ) {
            if (modelFile.exists()) modelFile.delete()
            check(partialFile.renameTo(modelFile)) { "تعذر استكمال تثبيت النموذج المكتمل" }
            return
        }
        val availableBytes = StatFs(directory.parentFile?.absolutePath ?: directory.absolutePath).availableBytes
        check(availableBytes >= 750L * 1024L * 1024L) {
            "يلزم توفير 750 MB على الأقل من مساحة التخزين لتنزيل النموذج."
        }
        val connection = (URL(SahhehAiModel.DOWNLOAD_URL).openConnection() as HttpURLConnection).apply {
            connectTimeout = 30_000
            readTimeout = 120_000
            instanceFollowRedirects = true
            setRequestProperty("User-Agent", "SAHHEH-Android-Local-AI")
            if (partialFile.exists() && partialFile.length() > 0) {
                setRequestProperty("Range", "bytes=${partialFile.length()}-")
            }
        }
        try {
            val response = connection.responseCode
            if (response == 416) {
                // A stale/complete partial file can make Range requests return 416.
                // Remove it so the next user retry starts a clean full download.
                partialFile.delete()
                error("انتهت صلاحية نقطة استئناف التنزيل؛ أُعيد ضبط الملف الجزئي. اضغط التنزيل مرة أخرى للبدء من جديد.")
            }
            if (response !in 200..299) error("تعذر تنزيل نموذج الذكاء الاصطناعي (HTTP $response)")
            val existingLength = partialFile.length()
            val append = if (response == HttpURLConnection.HTTP_PARTIAL) {
                val rangeStart = AiModelIntegrity.contentRangeStart(connection.getHeaderField("Content-Range"))
                check(rangeStart != null && rangeStart == existingLength && existingLength > 0L) {
                    partialFile.delete()
                    "استجابة استئناف التنزيل غير متطابقة؛ أعد المحاولة لبدء تنزيل سليم."
                }
                true
            } else {
                // A server that ignores Range returns 200; restart instead of appending duplicate bytes.
                partialFile.delete()
                false
            }
            val alreadyDownloaded = if (append) existingLength else 0L
            val responseLength = connection.contentLengthLong.coerceAtLeast(0L)
            val total = if (responseLength > 0) alreadyDownloaded + responseLength else -1L
            connection.inputStream.use { input ->
                FileOutputStream(partialFile, append).use { output ->
                    val buffer = ByteArray(256 * 1024)
                    var current = alreadyDownloaded
                    while (true) {
                        if (shouldStop()) throw CancellationException("تم إيقاف مهمة التنزيل مؤقتاً؛ سيُستأنف من آخر جزء محفوظ.")
                        val count = input.read(buffer)
                        if (count < 0) break
                        output.write(buffer, 0, count)
                        current += count
                        onProgress(current, total)
                    }
                    output.fd.sync()
                }
            }
            if (sha256(partialFile) != SahhehAiModel.SHA256) {
                partialFile.delete()
                error("فشل التحقق من SHA-256 للنموذج؛ حُذف الملف غير السليم ويمكن إعادة التنزيل.")
            }
            if (modelFile.exists()) modelFile.delete()
            check(partialFile.renameTo(modelFile)) { "تعذر تثبيت نموذج الذكاء الاصطناعي" }
        } finally {
            connection.disconnect()
        }
    }

    private fun sha256(file: File): String =
        file.inputStream().buffered().use { AiModelIntegrity.sha256(it) }
}

internal object AiModelIntegrity {
    private val contentRangePattern = Regex("^bytes (\\d+)-(\\d+)/(\\d+|\\*)$")

    fun contentRangeStart(header: String?): Long? {
        val match = header?.let(contentRangePattern::matchEntire) ?: return null
        val start = match.groupValues[1].toLongOrNull() ?: return null
        val end = match.groupValues[2].toLongOrNull() ?: return null
        if (end < start) return null
        val total = match.groupValues[3]
        if (total != "*" && (total.toLongOrNull()?.let { it <= end } != false)) return null
        return start
    }

    fun sha256(bytes: ByteArray): String = bytes.inputStream().use { sha256(it) }

    fun sha256(input: java.io.InputStream): String {
        val digest = MessageDigest.getInstance("SHA-256")
        val buffer = ByteArray(256 * 1024)
        while (true) {
            val count = input.read(buffer)
            if (count < 0) break
            digest.update(buffer, 0, count)
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }
}
