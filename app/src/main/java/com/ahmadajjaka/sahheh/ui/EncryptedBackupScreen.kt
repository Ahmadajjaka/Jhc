package com.ahmadajjaka.sahheh.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.ahmadajjaka.sahheh.data.BackupCipher
import com.ahmadajjaka.sahheh.data.SahhehDatabase

@Composable
fun EncryptedBackupScreen(database: SahhehDatabase, onBack: (() -> Unit)? = null) {
    val context = LocalContext.current
    var showExportPassword by remember { mutableStateOf(false) }
    var showImportPassword by remember { mutableStateOf(false) }
    var exportPasswordInput by remember { mutableStateOf("") }
    var importPasswordInput by remember { mutableStateOf("") }
    var exportPassword by remember { mutableStateOf("") }
    var encryptedPayload by remember { mutableStateOf<ByteArray?>(null) }
    var pendingRestore by remember { mutableStateOf<String?>(null) }
    var message by remember { mutableStateOf("النسخ الاحتياطية مشفّرة قبل حفظها خارج التطبيق.") }

    val exportLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/octet-stream")
    ) { uri ->
        if (uri != null) {
            runCatching {
                val json = database.exportBackupJson().toByteArray(Charsets.UTF_8)
                val encrypted = BackupCipher.encrypt(json, exportPassword.toCharArray())
                context.contentResolver.openOutputStream(uri)?.use { it.write(encrypted) }
                    ?: error("تعذّر فتح ملف الحفظ")
            }.onSuccess {
                message = "تم إنشاء نسخة احتياطية مشفّرة بنجاح. احتفظ بكلمة المرور؛ لا يمكن استعادة الملف من دونها."
            }.onFailure {
                message = "فشل التصدير: ${it.message}"
            }
        }
        exportPassword = ""
    }

    val importLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            runCatching {
                context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
                    ?: error("تعذّر قراءة الملف")
            }.onSuccess {
                encryptedPayload = it
                importPasswordInput = ""
                showImportPassword = true
            }.onFailure {
                message = "تعذّرت قراءة النسخة: ${it.message}"
            }
        }
    }

    if (showExportPassword) {
        AlertDialog(
            onDismissRequest = { showExportPassword = false; exportPasswordInput = "" },
            title = { Text("حماية النسخة الاحتياطية") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("أنشئ كلمة مرور من 8 أحرف على الأقل. استخدم كلمة تستطيع تذكرها؛ لا يمكن استعادة النسخة من دونها.")
                    OutlinedTextField(
                        value = exportPasswordInput,
                        onValueChange = { exportPasswordInput = it },
                        modifier = Modifier.fillMaxWidth(),
                        label = { Text("كلمة مرور التشفير") },
                        singleLine = true
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    if (exportPasswordInput.length >= 8) {
                        exportPassword = exportPasswordInput
                        exportPasswordInput = ""
                        showExportPassword = false
                        exportLauncher.launch("sahheh-backup-${System.currentTimeMillis()}.sahheh")
                    } else {
                        message = "كلمة المرور قصيرة؛ أدخل 8 أحرف على الأقل."
                    }
                }) { Text("متابعة التصدير") }
            },
            dismissButton = {
                TextButton(onClick = { showExportPassword = false; exportPasswordInput = "" }) { Text("إلغاء") }
            }
        )
    }

    if (showImportPassword) {
        AlertDialog(
            onDismissRequest = { showImportPassword = false; importPasswordInput = ""; encryptedPayload = null },
            title = { Text("فك تشفير النسخة") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("أدخل كلمة المرور التي استُخدمت عند إنشاء هذه النسخة.")
                    OutlinedTextField(
                        value = importPasswordInput,
                        onValueChange = { importPasswordInput = it },
                        modifier = Modifier.fillMaxWidth(),
                        label = { Text("كلمة مرور النسخة") },
                        singleLine = true
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    runCatching {
                        val bytes = encryptedPayload ?: error("لم يتم اختيار ملف")
                        BackupCipher.decrypt(bytes, importPasswordInput.toCharArray()).toString(Charsets.UTF_8)
                    }.onSuccess {
                        pendingRestore = it
                        message = "تم فك التشفير والتحقق من سلامة الملف. راجع تأكيد الاستعادة."
                        showImportPassword = false
                        importPasswordInput = ""
                        encryptedPayload = null
                    }.onFailure {
                        message = "تعذّر فك التشفير: ${it.message}"
                    }
                }) { Text("فك التشفير") }
            },
            dismissButton = {
                TextButton(onClick = { showImportPassword = false; importPasswordInput = ""; encryptedPayload = null }) { Text("إلغاء") }
            }
        )
    }

    if (pendingRestore != null) {
        AlertDialog(
            onDismissRequest = { pendingRestore = null },
            title = { Text("تأكيد استعادة النسخة") },
            text = {
                Text("تم التحقق من كلمة المرور وسلامة التشفير. ستُستبدل البيانات المحلية الحالية بالنسخة الاحتياطية. يُفضّل تصدير نسخة حالية أولاً.")
            },
            confirmButton = {
                TextButton(onClick = {
                    val json = pendingRestore
                    pendingRestore = null
                    if (json != null) {
                        runCatching { database.restoreBackupJson(json) }
                            .onSuccess { message = "تمت الاستعادة. عدد السجلات المستعادة: $it" }
                            .onFailure { message = "رفضت الاستعادة ولم تُعتمد العملية: ${it.message}" }
                    }
                }) { Text("استعادة واستبدال البيانات") }
            },
            dismissButton = {
                TextButton(onClick = { pendingRestore = null }) { Text("إلغاء") }
            }
        )
    }

    Column(
        Modifier.fillMaxSize().padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        if (onBack != null) TextButton(onClick = onBack) { Text("العودة إلى الأدوات") }
        Text("النسخ الاحتياطي المحلي المشفّر", color = Color(0xFF145B46))
        Text("تُشفّر بيانات الطلاب والامتحانات ومفاتيح الإجابة ونتائج التصحيح باستخدام AES-256-GCM، مع اشتقاق مفتاح من كلمة المرور. لا تُرسل البيانات إلى أي خادم.")
        Button(
            onClick = { showExportPassword = true },
            modifier = Modifier.fillMaxWidth()
        ) { Text("إنشاء نسخة احتياطية مشفّرة") }
        Button(
            onClick = { importLauncher.launch(arrayOf("*/*")) },
            modifier = Modifier.fillMaxWidth()
        ) { Text("اختيار نسخة مشفّرة واستعادتها") }
        Text(message, color = Color(0xFF145B46))
        Text("مهم: إذا نسيت كلمة المرور فلن يمكن فك تشفير النسخة. احتفظ بها في مكان آمن منفصل عن الملف.")
    }
}
