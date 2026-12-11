package com.ahmadajjaka.sahheh.ui

import android.Manifest
import android.os.Build
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.content.Context
import android.net.Uri
import androidx.core.content.FileProvider
import java.io.File
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.TextButton
import androidx.compose.ui.platform.LocalContext
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.NetworkType
import com.ahmadajjaka.sahheh.ai.LocalAiModelDownloadWorker
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.delay
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.ahmadajjaka.sahheh.data.SahhehDatabase
import com.ahmadajjaka.sahheh.data.PdfTemplateGenerator
import com.ahmadajjaka.sahheh.data.ExamPdfReport
import com.ahmadajjaka.sahheh.data.TemplateCatalog
import com.ahmadajjaka.sahheh.omr.AnswerGrader
import com.ahmadajjaka.sahheh.omr.OmrImageAnalyzer
import com.ahmadajjaka.sahheh.ocr.OcrLanguage
import com.ahmadajjaka.sahheh.ocr.OcrModelManager
import com.ahmadajjaka.sahheh.ai.LocalAiAssistant
import com.ahmadajjaka.sahheh.ai.LocalAiModelManager
import com.ahmadajjaka.sahheh.ai.SahhehAiModel
import org.json.JSONArray
import org.json.JSONObject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private val Green = Color(0xFF145B46)

/**
 * Decodes camera and gallery images in two passes so oversized photos do not
 * allocate a full-resolution bitmap and exhaust the app's memory.
 */
private fun decodeSampledBitmap(context: Context, uri: Uri): Bitmap? {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    context.contentResolver.openInputStream(uri)?.use {
        BitmapFactory.decodeStream(it, null, bounds)
    } ?: return null
    if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null

    var sampleSize = 1
    while (bounds.outWidth / sampleSize > 3600 || bounds.outHeight / sampleSize > 4800) {
        sampleSize *= 2
    }
    val options = BitmapFactory.Options().apply {
        inSampleSize = sampleSize
        inPreferredConfig = Bitmap.Config.ARGB_8888
    }
    val decoded = context.contentResolver.openInputStream(uri)?.use {
        BitmapFactory.decodeStream(it, null, options)
    } ?: return null

    // Apply the camera/gallery EXIF orientation before OCR or OMR analysis.
    val orientation = runCatching {
        context.contentResolver.openInputStream(uri)?.use { stream ->
            if (stream != null) androidx.exifinterface.media.ExifInterface(stream).getAttributeInt(
                androidx.exifinterface.media.ExifInterface.TAG_ORIENTATION,
                androidx.exifinterface.media.ExifInterface.ORIENTATION_NORMAL
            ) else androidx.exifinterface.media.ExifInterface.ORIENTATION_NORMAL
        } ?: androidx.exifinterface.media.ExifInterface.ORIENTATION_NORMAL
    }.getOrDefault(androidx.exifinterface.media.ExifInterface.ORIENTATION_NORMAL)

    val transform = android.graphics.Matrix()
    when (orientation) {
        androidx.exifinterface.media.ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> transform.setScale(-1f, 1f)
        androidx.exifinterface.media.ExifInterface.ORIENTATION_ROTATE_180 -> transform.setRotate(180f)
        androidx.exifinterface.media.ExifInterface.ORIENTATION_FLIP_VERTICAL -> transform.setScale(1f, -1f)
        androidx.exifinterface.media.ExifInterface.ORIENTATION_TRANSPOSE -> {
            transform.setRotate(90f)
            transform.postScale(-1f, 1f)
        }
        androidx.exifinterface.media.ExifInterface.ORIENTATION_ROTATE_90 -> transform.setRotate(90f)
        androidx.exifinterface.media.ExifInterface.ORIENTATION_TRANSVERSE -> {
            transform.setRotate(-90f)
            transform.postScale(-1f, 1f)
        }
        androidx.exifinterface.media.ExifInterface.ORIENTATION_ROTATE_270 -> transform.setRotate(-90f)
    }
    if (transform.isIdentity) return decoded
    return try {
        Bitmap.createBitmap(decoded, 0, 0, decoded.width, decoded.height, transform, true).also {
            if (it !== decoded) decoded.recycle()
        }
    } catch (_: OutOfMemoryError) {
        decoded
    }
}

@Composable
fun StudentsScreen(database: SahhehDatabase) {
    var name by remember { mutableStateOf("") }
    var grade by remember { mutableStateOf("") }
    var section by remember { mutableStateOf("") }
    var search by remember { mutableStateOf("") }
    var refresh by remember { mutableStateOf(0) }
    val students = remember(search, refresh) { database.students(search) }

    Column(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text("إدارة الطلاب", color = Green)
        OutlinedTextField(name, { name = it }, Modifier.fillMaxWidth(), label = { Text("اسم الطالب") }, singleLine = true)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(grade, { grade = it }, Modifier.weight(1f), label = { Text("الصف") }, singleLine = true)
            OutlinedTextField(section, { section = it }, Modifier.weight(1f), label = { Text("الشعبة") }, singleLine = true)
        }
        Button(onClick = {
            if (name.isNotBlank() && grade.isNotBlank()) {
                database.addStudent(name, grade, section)
                name = ""; section = ""; refresh++
            }
        }, modifier = Modifier.fillMaxWidth()) { Text("إضافة طالب") }
        OutlinedTextField(search, { search = it }, Modifier.fillMaxWidth(), label = { Text("بحث عن طالب") }, singleLine = true)
        Text("عدد النتائج: ${students.size}")
        LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items(students, key = { it.id }) { student ->
                Card(colors = CardDefaults.cardColors(containerColor = Color.White), modifier = Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(12.dp)) {
                        Text(student.fullName, color = Green)
                        Text("الصف ${student.grade} • الشعبة ${student.section}")
                        Row(horizontalArrangement = Arrangement.End, modifier = Modifier.fillMaxWidth()) {
                            Button(onClick = { database.deleteStudent(student.id); refresh++ }) { Text("حذف") }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun ExamsScreen(database: SahhehDatabase) {
    var title by remember { mutableStateOf("") }
    var subject by remember { mutableStateOf("") }
    var grade by remember { mutableStateOf("") }
    var total by remember { mutableStateOf("100") }
    var questionNumber by remember { mutableStateOf("1") }
    var correctAnswer by remember { mutableStateOf("A") }
    var questionMark by remember { mutableStateOf("1") }
    var selectedExamId by remember { mutableStateOf<Long?>(null) }
    var refresh by remember { mutableStateOf(0) }
    val exams = remember(refresh) { database.exams() }
    val selectedExam = exams.firstOrNull { it.id == selectedExamId }
    val answerKeys = remember(selectedExamId, refresh) {
        selectedExamId?.let(database::answerKeys).orEmpty()
    }

    Column(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text("إدارة الامتحانات ومفاتيح الإجابة", color = Green)
        OutlinedTextField(title, { title = it }, Modifier.fillMaxWidth(), label = { Text("اسم الامتحان") }, singleLine = true)
        OutlinedTextField(subject, { subject = it }, Modifier.fillMaxWidth(), label = { Text("المادة") }, singleLine = true)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(grade, { grade = it }, Modifier.weight(1f), label = { Text("الصف") }, singleLine = true)
            OutlinedTextField(total, { total = it }, Modifier.weight(1f), label = { Text("العلامة الكلية") }, singleLine = true)
        }
        Button(onClick = {
            val marks = total.toDoubleOrNull()
            if (title.isNotBlank() && marks != null && marks > 0) {
                selectedExamId = database.addExam(title, subject, grade, "", marks)
                title = ""; subject = ""; refresh++
            }
        }, modifier = Modifier.fillMaxWidth()) { Text("إنشاء امتحان") }

        Text("الامتحانات المحفوظة: ${exams.size}")
        LazyColumn(
            modifier = Modifier.weight(if (selectedExam == null) 1f else 0.65f),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            items(exams, key = { it.id }) { exam ->
                Card(colors = CardDefaults.cardColors(containerColor = Color.White), modifier = Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(12.dp)) {
                        Text(exam.title, color = Green)
                        Text("${exam.subject} • ${exam.grade} • العلامة الكلية: ${exam.totalMarks}")
                        Button(onClick = { selectedExamId = exam.id }) {
                            Text(if (selectedExamId == exam.id) "مفتاح الإجابة محدد" else "إدارة مفتاح الإجابة")
                        }
                    }
                }
            }
        }

        if (selectedExam != null) {
            Text("مفتاح الإجابة: ${selectedExam.title}", color = Green)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(questionNumber, { questionNumber = it.filter(Char::isDigit) },
                    Modifier.weight(1f), label = { Text("رقم السؤال") }, singleLine = true)
                OutlinedTextField(correctAnswer, { correctAnswer = it.uppercase().take(2) },
                    Modifier.weight(1f), label = { Text("الإجابة الصحيحة") }, singleLine = true)
                OutlinedTextField(questionMark, { questionMark = it }, Modifier.weight(1f),
                    label = { Text("العلامة") }, singleLine = true)
            }
            Button(onClick = {
                val number = questionNumber.toIntOrNull()
                val mark = questionMark.toDoubleOrNull()
                if (number != null && number > 0 && correctAnswer.isNotBlank() && mark != null && mark > 0) {
                    database.saveAnswerKey(selectedExam.id, number, correctAnswer, mark)
                    refresh++
                    questionNumber = ((number + 1)).toString()
                }
            }, modifier = Modifier.fillMaxWidth()) { Text("حفظ إجابة السؤال") }
            Text("الأسئلة المحفوظة: ${answerKeys.size}")
            LazyColumn(modifier = Modifier.weight(0.55f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                items(answerKeys, key = { it.first }) { entry ->
                    Text("السؤال ${entry.first}: ${entry.second.first} — ${entry.second.second} علامة")
                }
            }
        }
    }
}

@Composable
fun ToolsScreen(database: SahhehDatabase) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val ocrManager = remember { OcrModelManager(context) }
    val aiModelManager = remember { LocalAiModelManager(context) }
    val workManager = remember { WorkManager.getInstance(context) }
    val aiAssistant = remember { LocalAiAssistant(context) }
    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { }
    var aiModelInstalled by remember { mutableStateOf(false) }
    var aiPrompt by remember { mutableStateOf("") }
    var aiAnswer by remember { mutableStateOf("") }
    var aiBusy by remember { mutableStateOf(false) }
    var aiDownloading by remember { mutableStateOf(false) }
    var aiDownloadedBytes by remember { mutableStateOf(0L) }
    var aiTotalBytes by remember { mutableStateOf(-1L) }
    var aiStatus by remember { mutableStateOf("مساعد محلي اختياري؛ يحتاج تنزيل النموذج أول مرة.") }
    var aiInitialized by remember { mutableStateOf(false) }
    var aiWorkMonitor by remember { mutableStateOf(0) }
    LaunchedEffect(Unit) {
        aiModelInstalled = withContext(Dispatchers.IO) { aiModelManager.isInstalled() }
    }
    LaunchedEffect(aiModelInstalled, aiWorkMonitor) {
        if (aiModelInstalled) return@LaunchedEffect
        var emptyWorkChecks = 0
        while (true) {
            val work = withContext(Dispatchers.IO) {
                workManager.getWorkInfosForUniqueWork(LocalAiModelDownloadWorker.UNIQUE_WORK_NAME).get().firstOrNull()
            }
            if (work == null) {
                emptyWorkChecks++
                if (emptyWorkChecks < 6) {
                    delay(1000)
                    continue
                }
                aiBusy = false
                aiDownloading = false
                break
            }
            emptyWorkChecks = 0
            aiDownloadedBytes = work.progress.getLong(LocalAiModelDownloadWorker.KEY_DOWNLOADED, 0L)
            aiTotalBytes = work.progress.getLong(LocalAiModelDownloadWorker.KEY_TOTAL, -1L)
            when (work.state) {
                WorkInfo.State.SUCCEEDED -> {
                    aiModelInstalled = withContext(Dispatchers.IO) { aiModelManager.isInstalled() }
                    aiBusy = false
                    aiDownloading = false
                    aiStatus = if (aiModelInstalled) "اكتمل تنزيل النموذج والتحقق من سلامته." else "انتهت المهمة لكن لم يكتمل تثبيت النموذج؛ أعد المحاولة."
                    break
                }
                WorkInfo.State.FAILED -> {
                    aiBusy = false
                    aiDownloading = false
                    aiStatus = "فشل التنزيل: ${work.outputData.getString(LocalAiModelDownloadWorker.KEY_ERROR) ?: "حدث خطأ غير معروف"}"
                    break
                }
                WorkInfo.State.CANCELLED -> {
                    aiBusy = false
                    aiDownloading = false
                    aiStatus = "توقف التنزيل؛ الملف الجزئي محفوظ ويمكن استئنافه."
                    break
                }
                WorkInfo.State.RUNNING, WorkInfo.State.ENQUEUED, WorkInfo.State.BLOCKED -> {
                    aiBusy = true
                    aiDownloading = true
                    aiStatus = if (work.state == WorkInfo.State.RUNNING) "التنزيل مستمر في الخلفية؛ يمكنك مغادرة التطبيق." else "التنزيل بانتظار اتصال بالإنترنت وسيبدأ تلقائياً."
                }
            }
            delay(1000)
        }
    }
    DisposableEffect(aiAssistant) {
        onDispose { kotlinx.coroutines.CoroutineScope(Dispatchers.IO).launch { runCatching { aiAssistant.release() } } }
    }
    var showBackup by remember { mutableStateOf(false) }
    var ocrStatus by remember { mutableStateOf("نزّل حزمة اللغة مرة واحدة؛ بعدها يعمل التعرف دون إنترنت.") }
    var ocrText by remember { mutableStateOf("") }
    var ocrBusy by remember { mutableStateOf(false) }
    var selectedOcrLanguage by remember { mutableStateOf(OcrLanguage.ARABIC) }
    var arabicOcrInstalled by remember { mutableStateOf(false) }
    var englishOcrInstalled by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        val installed = withContext(Dispatchers.IO) {
            ocrManager.isInstalled(OcrLanguage.ARABIC) to ocrManager.isInstalled(OcrLanguage.ENGLISH)
        }
        arabicOcrInstalled = installed.first
        englishOcrInstalled = installed.second
    }
    val imagePicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) {
            ocrBusy = true
            ocrStatus = "جارٍ تحليل الصورة محلياً..."
            scope.launch {
                val result = withContext(Dispatchers.IO) {
                    runCatching {
                        val bitmap = decodeSampledBitmap(context, uri)
                            ?: error("تعذر قراءة الصورة")
                        try {
                            ocrManager.recognize(bitmap, setOf(selectedOcrLanguage))
                        } finally {
                            bitmap.recycle()
                        }
                    }
                }
                ocrBusy = false
                result.fold(
                    onSuccess = {
                        ocrText = it.text
                        ocrStatus = "اكتمل التحليل المحلي — ثقة المحرك: ${it.confidencePercent}%"
                    },
                    onFailure = { ocrStatus = "تعذر التحليل: ${it.message}" }
                )
            }
        }
    }
    if (showBackup) {
        BackupScreen(database, onBack = { showBackup = false })
        return
    }
    val tools = listOf(
        "مكتبة القوالب وملفات PDF" to "متاحة — إنشاء محلي",
        "إدارة الطلاب والصفوف" to "متاحة — حفظ محلي في SQLite",
        "الامتحانات ومفاتيح الإجابة" to "متاحة — إنشاء الامتحان وحفظ المفتاح",
        "تصحيح OMR" to "اكتشاف علامات الزوايا وتصحيح المنظور ثم قراءة الدوائر؛ يلزم التحقق الميداني بصور كاميرا متنوعة",
        "تقارير العلامات والإحصاءات" to "إحصاءات مباشرة من قاعدة البيانات المحلية",
        "OCR عربي وإنجليزي" to "محرك Tesseract محلي؛ نزّل ملفات اللغة مرة واحدة ثم اعمل دون إنترنت",
        "المساعد المحلي بالذكاء الاصطناعي" to "متاح بعد تنزيل نموذج Qwen3 والتحقق من SHA-256؛ يعمل على CPU دون API"
    )
    Column(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text("أدوات صَحّح", color = Green)
        tools.forEach { (item, status) ->
            Card(colors = CardDefaults.cardColors(containerColor = Color.White), modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp)) {
                    Text(item, color = Green)
                    Text(status, color = Color.Gray)
                }
            }
        }
        Card(colors = CardDefaults.cardColors(containerColor = Color.White), modifier = Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("التعرّف الضوئي على النصوص OCR", color = Green)
                Text("العربية والإنجليزية للنصوص المطبوعة — النماذج الرسمية من tessdata_fast، مع استئناف التنزيل والتحقق من البصمة. الخط اليدوي يحتاج مراجعة بشرية ولا نعد بدقة غير مختبرة.")
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        enabled = !ocrBusy,
                        onClick = {
                            selectedOcrLanguage = OcrLanguage.ARABIC
                            ocrBusy = true
                            ocrStatus = "جارٍ تثبيت نموذج العربية..."
                            scope.launch {
                                val result = withContext(Dispatchers.IO) {
                                    runCatching { ocrManager.install(OcrLanguage.ARABIC) }
                                }
                                ocrBusy = false
                                ocrStatus = result.fold(
                                    onSuccess = { arabicOcrInstalled = true; "نموذج العربية مثبت ومتحقق منه." },
                                    onFailure = { "فشل تثبيت العربية: ${it.message}" }
                                )
                            }
                        },
                        modifier = Modifier.weight(1f)
                    ) { Text("تثبيت العربية") }
                    Button(
                        enabled = !ocrBusy,
                        onClick = {
                            selectedOcrLanguage = OcrLanguage.ENGLISH
                            ocrBusy = true
                            ocrStatus = "جارٍ تثبيت نموذج الإنجليزية..."
                            scope.launch {
                                val result = withContext(Dispatchers.IO) {
                                    runCatching { ocrManager.install(OcrLanguage.ENGLISH) }
                                }
                                ocrBusy = false
                                ocrStatus = result.fold(
                                    onSuccess = { englishOcrInstalled = true; "نموذج الإنجليزية مثبت ومتحقق منه." },
                                    onFailure = { "فشل تثبيت الإنجليزية: ${it.message}" }
                                )
                            }
                        },
                        modifier = Modifier.weight(1f)
                    ) { Text("تثبيت الإنجليزية") }
                }
                Button(
                    enabled = !ocrBusy && if (selectedOcrLanguage == OcrLanguage.ARABIC) arabicOcrInstalled else englishOcrInstalled,
                    onClick = { imagePicker.launch("image/*") },
                    modifier = Modifier.fillMaxWidth()
                ) { Text("اختيار صورة وقراءة النص") }
                Text(ocrStatus, color = Color.Gray)
                if (ocrBusy) androidx.compose.material3.LinearProgressIndicator(Modifier.fillMaxWidth())
                if (ocrText.isNotBlank()) {
                    OutlinedTextField(
                        value = ocrText,
                        onValueChange = { ocrText = it },
                        modifier = Modifier.fillMaxWidth(),
                        label = { Text("النص المستخرج — قابل للتعديل") },
                        minLines = 4
                    )
                }
            }
        }
        Card(colors = CardDefaults.cardColors(containerColor = Color.White), modifier = Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("المساعد الذكي المحلي", color = Green)
                Text("Qwen3-0.6B • يعمل على معالج الهاتف دون API أو اتصال بعد تنزيل النموذج. الحجم التقريبي 614 MB، وترخيص النموذج Apache-2.0.")
                if (!aiModelInstalled) {
                    Button(
                        enabled = !aiBusy,
                        onClick = {
                            if (Build.VERSION.SDK_INT >= 33) {
                                notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                            }
                            val request = OneTimeWorkRequestBuilder<LocalAiModelDownloadWorker>()
                                .setConstraints(
                                    Constraints.Builder()
                                        .setRequiredNetworkType(NetworkType.CONNECTED)
                                        .build()
                                )
                                .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS)
                                .build()
                            workManager.enqueueUniqueWork(
                                LocalAiModelDownloadWorker.UNIQUE_WORK_NAME,
                                ExistingWorkPolicy.KEEP,
                                request
                            )
                            aiBusy = true
                            aiDownloading = true
                            aiStatus = "بدأ تنزيل النموذج في الخلفية. يمكنك الخروج من التطبيق؛ سيظهر تقدم التنزيل في الإشعارات."
                            aiWorkMonitor++
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) { Text("تنزيل النموذج في الخلفية") }
                } else {
                    Text("النموذج مثبت وتم التحقق من بصمته.", color = Green)
                    OutlinedTextField(
                        value = aiPrompt,
                        onValueChange = { aiPrompt = it },
                        modifier = Modifier.fillMaxWidth(),
                        label = { Text("اسأل مساعد صَحّح") },
                        minLines = 2
                    )
                    Button(
                        enabled = !aiBusy && aiPrompt.isNotBlank(),
                        onClick = {
                            val prompt = aiPrompt.trim()
                            aiBusy = true
                            aiStatus = if (aiInitialized) "جارٍ توليد الإجابة محلياً..." else "جارٍ تحميل النموذج في الذاكرة..."
                            scope.launch {
                                val result = withContext(Dispatchers.IO) {
                                    runCatching {
                                        if (!aiInitialized) aiAssistant.initialize()
                                        aiAssistant.ask(prompt)
                                    }
                                }
                                aiBusy = false
                                result.fold(
                                    onSuccess = {
                                        aiInitialized = true
                                        aiAnswer = it
                                        aiStatus = "تمت الإجابة محلياً على الجهاز."
                                    },
                                    onFailure = { aiStatus = "تعذر تشغيل المساعد: ${it.message}" }
                                )
                            }
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) { Text("إرسال السؤال") }
                    if (aiAnswer.isNotBlank()) {
                        OutlinedTextField(
                            value = aiAnswer,
                            onValueChange = { aiAnswer = it },
                            modifier = Modifier.fillMaxWidth(),
                            label = { Text("إجابة المساعد") },
                            minLines = 4,
                            readOnly = true
                        )
                    }
                }
                Text(aiStatus, color = Color.Gray)
                if (aiBusy) {
                    androidx.compose.material3.LinearProgressIndicator(Modifier.fillMaxWidth())
                    if (aiDownloading) {
                        val downloadedMb = aiDownloadedBytes / (1024f * 1024f)
                        val totalMb = aiTotalBytes / (1024f * 1024f)
                        val progressText = if (aiTotalBytes > 0L) {
                            val percent = (aiDownloadedBytes * 100L / aiTotalBytes).coerceIn(0L, 100L)
                            "تم تنزيل %.1f من %.1f MB (%d%%)".format(downloadedMb, totalMb, percent)
                        } else {
                            "تم تنزيل %.1f MB".format(downloadedMb)
                        }
                        Text(progressText, color = Green)
                    } else {
                        Text("قد يستغرق التوليد وقتاً بحسب سرعة معالج الهاتف والذاكرة المتاحة.", color = Color.Gray)
                    }
                }
            }
        }
        Card(colors = CardDefaults.cardColors(containerColor = Color.White), modifier = Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("النسخ الاحتياطي والاستعادة", color = Green)
                Text("حفظ أو استعادة الطلاب والامتحانات ومفاتيح الإجابة ونتائج التصحيح والقوالب المخصصة ضمن نسخة احتياطية مشفرة.")
                Button(onClick = { showBackup = true }, modifier = Modifier.fillMaxWidth()) {
                    Text("فتح النسخ الاحتياطي")
                }
            }
        }
    }
}

@Composable
fun ReportsScreen(database: SahhehDatabase) {
    val context = LocalContext.current
    var refresh by remember { mutableStateOf(0) }
    val report = remember(refresh) { database.reportSummary() }
    val exams = remember(refresh) { database.exams() }
    var selectedExamId by remember { mutableStateOf<Long?>(null) }
    var examMenuExpanded by remember { mutableStateOf(false) }
    val selectedExam = exams.firstOrNull { it.id == selectedExamId }
    val examRows = remember(selectedExamId, refresh) {
        selectedExamId?.let(database::examReportRows).orEmpty()
    }
    var exportMessage by remember { mutableStateOf("") }
    var pdfExporting by remember { mutableStateOf(false) }
    val exportScope = rememberCoroutineScope()
    val csvExporter = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("text/csv")
    ) { uri ->
        if (uri != null) {
            runCatching {
                context.contentResolver.openOutputStream(uri)?.use {
                    it.write(database.exportResultsCsv().toByteArray(Charsets.UTF_8))
                } ?: error("تعذّر فتح ملف التصدير")
            }.onSuccess { exportMessage = "تم تصدير سجل العلامات الكامل بصيغة CSV." }
                .onFailure { exportMessage = "فشل التصدير: ${it.message}" }
        }
    }
    val examCsvExporter = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("text/csv")
    ) { uri ->
        val examId = selectedExamId
        if (uri != null && examId != null) {
            runCatching {
                context.contentResolver.openOutputStream(uri)?.use {
                    it.write(database.examReportCsv(examId).toByteArray(Charsets.UTF_8))
                } ?: error("تعذّر فتح ملف التصدير")
            }.onSuccess { exportMessage = "تم تصدير نتائج الامتحان المحدد." }
                .onFailure { exportMessage = "فشل التصدير: ${it.message}" }
        }
    }
    val examPdfExporter = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/pdf")
    ) { uri ->
        val exam = selectedExam
        if (uri != null && exam != null) {
            pdfExporting = true
            exportScope.launch {
                val result = withContext(Dispatchers.IO) {
                    runCatching {
                        val bytes = ExamPdfReport.create(exam, database.examReportRows(exam.id))
                        context.contentResolver.openOutputStream(uri)?.use { it.write(bytes) }
                            ?: error("تعذّر فتح ملف PDF")
                    }
                }
                pdfExporting = false
                exportMessage = result.fold(
                    onSuccess = { "تم إنشاء تقرير PDF للامتحان المحدد." },
                    onFailure = { "فشل إنشاء PDF: ${it.message}" }
                )
            }
        }
    }
    Column(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
            Text("التقارير والإحصاءات", color = Green)
            Button(onClick = { refresh++ }) { Text("تحديث") }
        }
        Text("الأرقام محسوبة من السجلات المحفوظة محلياً على هذا الجهاز.")
        val metrics = listOf(
            "عدد الطلاب" to report.studentsCount.toString(),
            "عدد الامتحانات" to report.examsCount.toString(),
            "نتائج التصحيح المسجلة" to report.gradedCount.toString(),
            "متوسط العلامات" to "${"%.1f".format(report.averagePercent)}%",
            "أعلى علامة" to "${"%.1f".format(report.highestPercent)}%",
            "نتائج تحتاج مراجعة" to report.reviewCount.toString()
        )
        LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.weight(1f)) {
            items(metrics) { metric ->
                Card(colors = CardDefaults.cardColors(containerColor = Color.White), modifier = Modifier.fillMaxWidth()) {
                    Row(Modifier.fillMaxWidth().padding(14.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text(metric.first)
                        Text(metric.second, color = Green)
                    }
                }
            }
            item {
                Text("تقرير امتحان محدد", color = Green)
                Box {
                    Button(onClick = { examMenuExpanded = true }, modifier = Modifier.fillMaxWidth()) {
                        Text(selectedExam?.let { "${it.title} • ${it.subject}" } ?: "اختر امتحاناً لعرض نتائجه")
                    }
                    DropdownMenu(expanded = examMenuExpanded, onDismissRequest = { examMenuExpanded = false }) {
                        exams.forEach { exam ->
                            DropdownMenuItem(
                                text = { Text("${exam.title} • ${exam.grade}") },
                                onClick = { selectedExamId = exam.id; examMenuExpanded = false }
                            )
                        }
                    }
                }
                if (selectedExam != null) {
                    Text("عدد النتائج: ${examRows.size} • ${selectedExam.totalMarks} علامة كلية")
                    Button(
                        onClick = { examCsvExporter.launch("sahheh-exam-${selectedExam.id}-results.csv") },
                        modifier = Modifier.fillMaxWidth(),
                        enabled = examRows.isNotEmpty()
                    ) { Text("تصدير نتائج هذا الامتحان CSV") }
                    Button(
                        onClick = { examPdfExporter.launch("sahheh-exam-${selectedExam.id}-report.pdf") },
                        modifier = Modifier.fillMaxWidth(),
                        enabled = examRows.isNotEmpty() && !pdfExporting
                    ) { Text(if (pdfExporting) "جارٍ إنشاء التقرير…" else "إنشاء تقرير PDF قابل للطباعة") }
                    examRows.forEach { row ->
                        Card(colors = CardDefaults.cardColors(containerColor = Color.White), modifier = Modifier.fillMaxWidth()) {
                            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                Text(row.studentName, color = Green)
                                Text("الصف ${row.studentGrade} • ${"%.1f".format(row.earnedMarks)} / ${"%.1f".format(row.possibleMarks)}")
                                Text("النسبة: ${"%.1f".format(row.percent)}% • حالات المراجعة: ${row.reviewRequired}")
                            }
                        }
                    }
                    if (examRows.isEmpty()) Text("لا توجد نتائج مسجلة لهذا الامتحان بعد.", color = Color.Gray)
                }
                Button(onClick = { csvExporter.launch("sahheh-all-grades-${System.currentTimeMillis()}.csv") },
                    modifier = Modifier.fillMaxWidth()) { Text("تصدير سجل العلامات الكامل CSV") }
                if (exportMessage.isNotBlank()) Text(exportMessage, color = Green)
                if (report.gradedCount == 0) Text("لا توجد نتائج مصححة بعد. ستظهر الإحصاءات بعد تسجيل النتائج.", color = Color.Gray)
            }
        }
    }
}

@Composable
fun OmrScannerScreen(database: SahhehDatabase, generator: PdfTemplateGenerator) {
    val context = LocalContext.current
    var templateId by remember { mutableStateOf("OMR-20-4-V1") }
    var templateMenuExpanded by remember { mutableStateOf(false) }
    val omrTemplates = remember { TemplateCatalog.all.filter { it.isOmr } }
    var selectedExamId by remember { mutableStateOf<Long?>(null) }
    var examMenuExpanded by remember { mutableStateOf(false) }
    val registeredExams = remember { database.exams() }
    var selectedStudentId by remember { mutableStateOf<Long?>(null) }
    var studentMenuExpanded by remember { mutableStateOf(false) }
    val registeredStudents = remember { database.students() }
    var bitmap by remember { mutableStateOf<Bitmap?>(null) }
    var status by remember { mutableStateOf("اختر صورة لورقة OMR مصوّرة بشكل مستقيم وكامل.") }
    var scan by remember { mutableStateOf<com.ahmadajjaka.sahheh.omr.OmrScanResult?>(null) }
    var summary by remember { mutableStateOf<com.ahmadajjaka.sahheh.omr.GradingSummary?>(null) }
    var saved by remember { mutableStateOf(false) }
    var manualCorrections by remember { mutableStateOf<Map<Int, String>>(emptyMap()) }
    var cameraUri by remember { mutableStateOf<Uri?>(null) }
    val cameraCapture = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { success ->
        val uri = cameraUri
        if (success && uri != null) {
            val decoded = runCatching { decodeSampledBitmap(context, uri) }.getOrNull()
            bitmap = decoded
            scan = null
            summary = null
            saved = false
            status = if (decoded == null) "تعذّر تحميل صورة الكاميرا." else "تم التقاط الورقة. تأكد من ظهور علامات الزوايا الأربع بوضوح ثم حلّلها."
        } else {
            status = "تم إلغاء التصوير."
        }
    }
    val imagePicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) {
            val decoded = runCatching { decodeSampledBitmap(context, uri) }.getOrNull()
            bitmap = decoded
            scan = null
            summary = null
            saved = false
            status = if (decoded == null) "تعذّر فتح الصورة." else "تم تحميل الصورة؛ اضغط تحليل الورقة."
        }
    }

    Column(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text("تصحيح ورقة OMR", color = Green)
        Text("المعالجة محلية على الجهاز. يكتشف التطبيق علامات الزوايا الأربع ويصحح منظور الورقة تلقائياً؛ احرص على ظهور الصفحة كاملة والعلامات الأربع بوضوح وإضاءة متوازنة.")
        Box {
            Button(onClick = { templateMenuExpanded = true }, modifier = Modifier.fillMaxWidth()) {
                val selectedTemplate = omrTemplates.firstOrNull { it.id == templateId }
                Text(selectedTemplate?.let { "${it.title} — ${it.id}" } ?: "اختيار قالب ورقة الإجابة")
            }
            DropdownMenu(expanded = templateMenuExpanded, onDismissRequest = { templateMenuExpanded = false }) {
                omrTemplates.forEach { template ->
                    DropdownMenuItem(
                        text = { Text("${template.questionCount} سؤال • ${template.optionCount} خيارات • ${template.id}") },
                        onClick = {
                            templateId = template.id
                            templateMenuExpanded = false
                            bitmap = null
                            scan = null
                            summary = null
                            saved = false
                        }
                    )
                }
            }
        }
        Box {
            Button(onClick = { examMenuExpanded = true }, modifier = Modifier.fillMaxWidth()) {
                val selected = registeredExams.firstOrNull { it.id == selectedExamId }
                Text(selected?.let { "الامتحان: ${it.title} — ${it.subject}" } ?: "اختيار الامتحان المحفوظ")
            }
            DropdownMenu(expanded = examMenuExpanded, onDismissRequest = { examMenuExpanded = false }) {
                registeredExams.forEach { exam ->
                    DropdownMenuItem(
                        text = { Text("#${exam.id} — ${exam.title} — ${exam.grade}") },
                        onClick = {
                            selectedExamId = exam.id
                            examMenuExpanded = false
                        }
                    )
                }
            }
        }
        Box {
            Button(onClick = { studentMenuExpanded = true }, modifier = Modifier.fillMaxWidth()) {
                val selectedName = registeredStudents.firstOrNull { it.id == selectedStudentId }?.fullName
                Text(selectedName?.let { "الطالب: $it" } ?: "اختيار طالب (اختياري)")
            }
            DropdownMenu(expanded = studentMenuExpanded, onDismissRequest = { studentMenuExpanded = false }) {
                DropdownMenuItem(text = { Text("من دون ربط طالب") }, onClick = {
                    selectedStudentId = null
                    studentMenuExpanded = false
                })
                registeredStudents.forEach { student ->
                    DropdownMenuItem(
                        text = { Text("${student.fullName} — ${student.grade} ${student.section}") },
                        onClick = {
                            selectedStudentId = student.id
                            studentMenuExpanded = false
                        }
                    )
                }
            }
        }
        Button(onClick = { imagePicker.launch("image/*") }, modifier = Modifier.fillMaxWidth()) {
            Text(if (bitmap == null) "اختيار صورة الورقة" else "تغيير صورة الورقة")
        }
        Button(onClick = {
            runCatching {
                val dir = File(context.cacheDir, "omr_capture").apply { mkdirs() }
                val photo = File.createTempFile("sahheh_omr_", ".jpg", dir)
                FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", photo)
            }.onSuccess { uri ->
                cameraUri = uri
                cameraCapture.launch(uri)
            }.onFailure { status = "تعذّر فتح الكاميرا: ${it.message}" }
        }, modifier = Modifier.fillMaxWidth()) {
            Text("تصوير ورقة OMR بالكاميرا")
        }
        Button(
            onClick = {
                val template = TemplateCatalog.all.firstOrNull { it.id == templateId && it.isOmr }
                val image = bitmap
                if (template == null || image == null) {
                    status = "تحقق من معرّف القالب واختر صورة أولاً."
                } else {
                    runCatching {
                        val layoutFile = generator.layoutFileFor(template)
                        if (!layoutFile.exists()) generator.generate(template)
                        OmrImageAnalyzer.analyze(image, layoutFile.readText())
                    }.onSuccess {
                        scan = it
                        manualCorrections = emptyMap()
                        summary = null
                        saved = false
                        status = "اكتمل تحليل ${it.answers.size} سؤالاً. راجع الحالات الملتبسة قبل الحفظ."
                    }.onFailure {
                        status = "تعذّر تحليل الورقة: ${it.message ?: "خطأ غير معروف"}"
                    }
                }
            },
            enabled = bitmap != null,
            modifier = Modifier.fillMaxWidth()
        ) { Text("تحليل الدوائر محلياً") }
        Text(status, color = Green)
        scan?.let { result ->
            Text("الأبعاد: ${result.imageWidth} × ${result.imageHeight}")
            result.warnings.forEach { Text(it, color = Color(0xFF9A5A18)) }
            Text("مكتشفة: ${result.answers.count { a -> a.state == com.ahmadajjaka.sahheh.omr.MarkState.SINGLE }} • فارغة: ${result.answers.count { a -> a.state == com.ahmadajjaka.sahheh.omr.MarkState.EMPTY }} • متعددة/ملتبسة: ${result.answers.count { a -> a.state == com.ahmadajjaka.sahheh.omr.MarkState.MULTIPLE || a.state == com.ahmadajjaka.sahheh.omr.MarkState.UNCERTAIN }}")
            val uncertainAnswers = result.answers.filter {
                it.state == com.ahmadajjaka.sahheh.omr.MarkState.UNCERTAIN ||
                    it.state == com.ahmadajjaka.sahheh.omr.MarkState.MULTIPLE
            }
            if (uncertainAnswers.isNotEmpty()) {
                Text("مراجعة الإجابات الملتبسة يدوياً قبل المطابقة", color = Color(0xFF9A5A18))
                uncertainAnswers.forEach { answer ->
                    OutlinedTextField(
                        value = manualCorrections[answer.questionNumber].orEmpty(),
                        onValueChange = { value ->
                            val cleaned = value.trim().uppercase().filter { it in "ABCDE" }.take(1)
                            manualCorrections = if (cleaned.isEmpty()) manualCorrections - answer.questionNumber
                                else manualCorrections + (answer.questionNumber to cleaned)
                        },
                        modifier = Modifier.fillMaxWidth(),
                        label = { Text("السؤال ${answer.questionNumber}: أدخل الخيار الصحيح بعد مراجعة الصورة") },
                        singleLine = true
                    )
                }
            }
            Button(onClick = {
                val id = selectedExamId
                val key = id?.let(database::answerKey).orEmpty()
                if (id == null || key.isEmpty()) {
                    status = "اختر امتحاناً لديه مفتاح إجابة محفوظ."
                } else {
                    val reviewedAnswers = result.answers.map { answer ->
                        val correction = manualCorrections[answer.questionNumber]
                        if (correction == null) answer else answer.copy(
                            selectedOptions = listOf(correction),
                            state = com.ahmadajjaka.sahheh.omr.MarkState.SINGLE,
                            confidence = 1.0
                        )
                    }
                    val graded = AnswerGrader.grade(key, reviewedAnswers)
                    summary = graded
                    saved = false
                }
            }, modifier = Modifier.fillMaxWidth()) { Text("مطابقة بعد المراجعة مع مفتاح الإجابة") }
        }
        summary?.let { graded ->
            Text("النتيجة: ${"%.2f".format(graded.earnedMarks)} / ${"%.2f".format(graded.possibleMarks)}", color = Green)
            Text("صحيح: ${graded.correctCount} • خطأ: ${graded.wrongCount} • فارغ: ${graded.blankCount} • مراجعة: ${graded.reviewCount}")
            Button(onClick = {
                val examId = selectedExamId
                if (examId != null && !saved) {
                    val answersJson = JSONArray().apply {
                        graded.questions.forEach { q ->
                            put(JSONObject().put("question", q.questionNumber)
                                .put("detected", q.detected ?: JSONObject.NULL)
                                .put("expected", q.expected)
                                .put("earned", q.earned)
                                .put("possible", q.possible)
                                .put("review", q.needsReview))
                        }
                    }.toString()
                    runCatching {
                        database.saveGradingResult(
                            examId, selectedStudentId, answersJson,
                            graded.earnedMarks, graded.possibleMarks, graded.reviewCount
                        )
                    }.onSuccess {
                        saved = true
                        status = "تم حفظ نتيجة التصحيح محلياً."
                    }.onFailure {
                        status = "لم يتم حفظ النتيجة: ${it.message}"
                    }
                }
            }, enabled = !saved, modifier = Modifier.fillMaxWidth()) {
                Text(if (saved) "تم حفظ النتيجة" else "حفظ النتيجة في السجل")
            }
            LazyColumn(modifier = Modifier.weight(0.7f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                items(graded.questions, key = { it.questionNumber }) { q ->
                    Text("س${q.questionNumber}: المكتشف ${q.detected ?: "—"} • الصحيح ${q.expected} • ${q.earned}/${q.possible}" +
                        if (q.needsReview) " • يحتاج مراجعة" else "")
                }
            }
        }
    }
}

@Composable
fun BackupScreen(database: SahhehDatabase, onBack: (() -> Unit)? = null) {
    EncryptedBackupScreen(database, onBack)
}
