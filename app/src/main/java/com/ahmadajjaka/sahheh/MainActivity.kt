package com.ahmadajjaka.sahheh

import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Verified
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.platform.LocalLayoutDirection
import com.ahmadajjaka.sahheh.data.PdfTemplateGenerator
import com.ahmadajjaka.sahheh.data.TemplateCatalog
import com.ahmadajjaka.sahheh.data.TemplateDefinition
import com.ahmadajjaka.sahheh.data.SahhehDatabase
import com.ahmadajjaka.sahheh.ui.StudentsScreen
import com.ahmadajjaka.sahheh.ui.ExamsScreen
import com.ahmadajjaka.sahheh.ui.ToolsScreen
import com.ahmadajjaka.sahheh.ui.ReportsScreen
import com.ahmadajjaka.sahheh.ui.OmrScannerScreen
import com.ahmadajjaka.sahheh.ui.BackupScreen
import androidx.compose.material3.TextButton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.launch
import java.io.File

private val Emerald = Color(0xFF145B46)
private val EmeraldLight = Color(0xFFE7F1EC)
private val Ivory = Color(0xFFFAF9F4)
private val Gold = Color(0xFFC5A45A)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { SahhehApp() }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@androidx.compose.runtime.Composable
private fun SahhehApp() {
    val context = LocalContext.current
    val database = remember { SahhehDatabase(context) }
    var customTemplates by remember { mutableStateOf(database.customTemplates()) }
    val allTemplates = remember(customTemplates) { TemplateCatalog.all + customTemplates }
    var selectedTab by remember { mutableStateOf("library") }
    val generator = remember { PdfTemplateGenerator(context) }
    val coroutineScope = rememberCoroutineScope()
    var ready by remember { mutableStateOf(false) }
    var generatedCount by remember { mutableStateOf(0) }
    var query by remember { mutableStateOf("") }
    var selectedFilter by remember { mutableStateOf("الكل") }
    var selectedStage by remember { mutableStateOf("الكل") }
    var selectedForExport by remember { mutableStateOf<File?>(null) }
    var editingTemplate by remember { mutableStateOf<TemplateDefinition?>(null) }
    var customTitle by remember { mutableStateOf("") }
    var customGrade by remember { mutableStateOf("") }
    var customSubject by remember { mutableStateOf("") }
    var customDescription by remember { mutableStateOf("") }
    var customSchoolName by remember { mutableStateOf("") }
    var customTeacherName by remember { mutableStateOf("") }
    var customDuration by remember { mutableStateOf("0") }
    var customTotalMarks by remember { mutableStateOf("0") }

    val pdfExporter = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/pdf")
    ) { uri: Uri? ->
        val source = selectedForExport
        if (uri != null && source != null) {
            runCatching {
                context.contentResolver.openOutputStream(uri)?.use { output ->
                    source.inputStream().use { input -> input.copyTo(output) }
                }
            }
        }
        selectedForExport = null
    }
    val jsonExporter = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/json")
    ) { uri: Uri? ->
        val source = selectedForExport
        if (uri != null && source != null) {
            runCatching {
                context.contentResolver.openOutputStream(uri)?.use { output ->
                    source.inputStream().use { input -> input.copyTo(output) }
                }
            }
        }
        selectedForExport = null
    }

    LaunchedEffect(Unit) {
        generatedCount = withContext(Dispatchers.IO) { generator.generateAll().size }
        ready = true
    }

    val visible = remember(query, selectedFilter, selectedStage, customTemplates) {
        allTemplates.filter { template ->
            val matchesQuery = query.isBlank() ||
                template.title.contains(query, ignoreCase = true) ||
                template.id.contains(query, ignoreCase = true) ||
                template.kind.contains(query, ignoreCase = true)
            val matchesFilter = when (selectedFilter) {
                "OMR" -> template.isOmr
                "قوالب عامة" -> !template.isOmr
                else -> true
            }
            val matchesStage = selectedStage == "الكل" || template.stage == selectedStage
            matchesQuery && matchesFilter && matchesStage
        }
    }

    MaterialTheme(
        colorScheme = lightColorScheme(
            primary = Emerald,
            onPrimary = Color.White,
            secondary = Gold,
            background = Ivory,
            surface = Color.White
        )
    ) {
        CompositionLocalProviderRtl {
            Scaffold(
                containerColor = Ivory,
                topBar = {
                    TopAppBar(
                        title = {
                            Column {
                                Text("صَحّح | SAHHEH", fontWeight = FontWeight.Bold, color = Emerald)
                                Text("مكتبة النماذج التعليمية", fontSize = 11.sp, color = Color.Gray)
                            }
                        }
                    )
                },
                bottomBar = {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(Color.White)
                            .horizontalScroll(rememberScrollState())
                            .padding(horizontal = 4.dp, vertical = 6.dp),
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        listOf("library" to "المكتبة", "students" to "الطلاب", "exams" to "الامتحانات", "scan" to "التصحيح", "reports" to "التقارير", "backup" to "النسخ", "tools" to "الأدوات").forEach { (tab, label) ->
                            TextButton(onClick = { selectedTab = tab }) {
                                Text(
                                    label,
                                    color = if (selectedTab == tab) Emerald else Color.Gray,
                                    fontSize = 11.sp,
                                    fontWeight = if (selectedTab == tab) FontWeight.Bold else FontWeight.Normal,
                                    maxLines = 1
                                )
                            }
                        }
                    }
                }
            ) { padding ->
                Column(
                    modifier = Modifier.fillMaxSize().padding(padding).padding(horizontal = 16.dp)
                ) {
                    when (selectedTab) {
                        "students" -> StudentsScreen(database)
                        "exams" -> ExamsScreen(database)
                        "scan" -> OmrScannerScreen(database, generator)
                        "reports" -> ReportsScreen(database)
                        "backup" -> BackupScreen(database)
                        "tools" -> ToolsScreen(database)
                        else -> {
                    Card(
                        colors = CardDefaults.cardColors(containerColor = Emerald),
                        shape = RoundedCornerShape(22.dp),
                        modifier = Modifier.fillMaxWidth().padding(top = 8.dp, bottom = 12.dp)
                    ) {
                        Column(Modifier.padding(18.dp)) {
                            Text("قوالب جاهزة للطباعة", color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                            Text(
                                "ملفات PDF وبيانات OMR تُنشأ محلياً على جهازك وتبقى متاحة دون إنترنت.",
                                color = Color(0xFFE5EEE9),
                                fontSize = 12.sp,
                                modifier = Modifier.padding(top = 6.dp)
                            )
                            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 12.dp)) {
                                Icon(Icons.Default.Verified, contentDescription = null, tint = Color(0xFFE3C77F), modifier = Modifier.size(18.dp))
                                Text(
                                    if (ready) "$generatedCount قالباً تم إنشاؤه والتحقق من وجود ملفه" else "جارٍ إنشاء ملفات المكتبة لأول مرة…",
                                    color = Color.White,
                                    fontSize = 11.sp,
                                    modifier = Modifier.padding(start = 7.dp)
                                )
                            }
                        }
                    }

                    OutlinedTextField(
                        value = query,
                        onValueChange = { query = it },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true,
                        placeholder = { Text("ابحث باسم القالب أو رقمه") },
                        leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                        shape = RoundedCornerShape(15.dp)
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(vertical = 10.dp)) {
                        listOf("الكل", "قوالب عامة", "OMR").forEach { filter ->
                            AssistChip(
                                onClick = { selectedFilter = filter },
                                label = { Text(filter) },
                                colors = androidx.compose.material3.AssistChipDefaults.assistChipColors(
                                    containerColor = if (selectedFilter == filter) EmeraldLight else Color.White,
                                    labelColor = if (selectedFilter == filter) Emerald else Color.DarkGray
                                )
                            )
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.padding(bottom = 8.dp)) {
                        listOf("الكل", "ابتدائي", "إعدادي", "ثانوي").forEach { stage ->
                            AssistChip(
                                onClick = { selectedStage = stage },
                                label = { Text(stage, fontSize = 10.sp) },
                                colors = androidx.compose.material3.AssistChipDefaults.assistChipColors(
                                    containerColor = if (selectedStage == stage) EmeraldLight else Color.White,
                                    labelColor = if (selectedStage == stage) Emerald else Color.DarkGray
                                )
                            )
                        }
                    }

                    if (!ready) {
                        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            CircularProgressIndicator(color = Emerald)
                        }
                    } else {
                        Text(
                            "القوالب المتاحة: ${visible.size}",
                            color = Emerald,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.padding(bottom = 8.dp)
                        )
                        LazyColumn(
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            items(visible, key = { it.id }) { template ->
                                TemplateCard(
                                    template = template,
                                    onPdf = {
                                        val file = generator.generate(template)
                                        selectedForExport = file
                                        pdfExporter.launch(file.name)
                                    },
                                    onJson = {
                                        val file = generator.layoutFileFor(template)
                                        if (file.exists()) {
                                            selectedForExport = file
                                            jsonExporter.launch(file.name)
                                        }
                                    },
                                    onEdit = {
                                        editingTemplate = template
                                        customTitle = template.title
                                        customGrade = template.grade
                                        customSubject = template.subject
                                        customDescription = template.description
                                        customSchoolName = template.schoolName
                                        customTeacherName = template.teacherName
                                        customDuration = template.durationMinutes.toString()
                                        customTotalMarks = template.totalMarks.toString()
                                    },
                                    onDelete = if (template.id.contains("-CUSTOM-")) {
                                        {
                                            database.deleteCustomTemplate(template.id)
                                            customTemplates = database.customTemplates()
                                        }
                                    } else null
                                )
                            }
                        }
                    }
                    Text(
                        "ملاحظة: هذه قوالب عامة مولّدة محلياً وليست نماذج رسمية من وزارة التربية.",
                        fontSize = 10.sp,
                        color = Color.Gray,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp)
                    )
                        }
                    }
                }
            }
        }
        editingTemplate?.let { original ->
            androidx.compose.material3.AlertDialog(
                onDismissRequest = { editingTemplate = null },
                title = { Text("تخصيص نسخة من القالب") },
                text = {
                    Column(
                        modifier = Modifier.verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedTextField(customTitle, { customTitle = it }, label = { Text("عنوان النموذج") }, singleLine = true)
                        OutlinedTextField(customGrade, { customGrade = it }, label = { Text("الصف") }, singleLine = true)
                        OutlinedTextField(customSubject, { customSubject = it }, label = { Text("المادة") }, singleLine = true)
                        OutlinedTextField(customDescription, { customDescription = it }, label = { Text("وصف النموذج") }, minLines = 2)
                        OutlinedTextField(customSchoolName, { customSchoolName = it }, label = { Text("اسم المدرسة") }, singleLine = true)
                        OutlinedTextField(customTeacherName, { customTeacherName = it }, label = { Text("اسم المدرس") }, singleLine = true)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedTextField(
                                customDuration, { customDuration = it.filter(Char::isDigit).take(4) },
                                modifier = Modifier.weight(1f), label = { Text("المدة بالدقائق") }, singleLine = true
                            )
                            OutlinedTextField(
                                customTotalMarks, { customTotalMarks = it.filter { ch -> ch.isDigit() || ch == '.' }.take(8) },
                                modifier = Modifier.weight(1f), label = { Text("العلامة الكلية") }, singleLine = true
                            )
                        }
                    }
                },
                confirmButton = {
                    Button(onClick = {
                        val duration = customDuration.toIntOrNull()
                        val marks = customTotalMarks.toDoubleOrNull()
                        if (customTitle.isNotBlank() && customGrade.isNotBlank() && customSubject.isNotBlank() &&
                            duration != null && duration >= 0 && marks != null && marks >= 0) {
                            val customized = original.copy(
                                id = original.id + "-CUSTOM-" + System.currentTimeMillis(),
                                title = customTitle.trim(), grade = customGrade.trim(),
                                subject = customSubject.trim(), description = customDescription.trim(),
                                schoolName = customSchoolName.trim(), teacherName = customTeacherName.trim(),
                                durationMinutes = duration, totalMarks = marks,
                                version = original.version + 1
                            )
                            editingTemplate = null
                            coroutineScope.launch {
                                val file = withContext(Dispatchers.IO) {
                                    database.saveCustomTemplate(customized)
                                    generator.generate(customized)
                                }
                                customTemplates = withContext(Dispatchers.IO) { database.customTemplates() }
                                selectedForExport = file
                                pdfExporter.launch(file.name)
                            }
                        }
                    }) { Text("إنشاء PDF مخصص") }
                },
                dismissButton = { TextButton(onClick = { editingTemplate = null }) { Text("إلغاء") } }
            )
        }
    }
}

@androidx.compose.runtime.Composable
private fun CompositionLocalProviderRtl(content: @androidx.compose.runtime.Composable () -> Unit) {
    androidx.compose.runtime.CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
        content()
    }
}

@androidx.compose.runtime.Composable
private fun TemplateCard(
    template: TemplateDefinition,
    onPdf: () -> Unit,
    onJson: () -> Unit,
    onEdit: () -> Unit,
    onDelete: (() -> Unit)? = null
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(17.dp),
        colors = CardDefaults.cardColors(containerColor = Color.White),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp)
    ) {
        Column(Modifier.padding(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Surface(color = EmeraldLight, shape = RoundedCornerShape(12.dp), modifier = Modifier.size(42.dp)) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(Icons.Default.Description, contentDescription = null, tint = Emerald)
                    }
                }
                Column(Modifier.weight(1f).padding(horizontal = 10.dp)) {
                    Text(template.title, fontWeight = FontWeight.Bold, color = Color(0xFF1E3029), maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Text("${template.kind} • ${template.stage} • ${template.grade} • ${template.subject}", fontSize = 10.sp, color = Color.Gray, maxLines = 2, overflow = TextOverflow.Ellipsis)
                }
                Text("v${template.version}", fontSize = 10.sp, color = Gold, fontWeight = FontWeight.Bold)
            }
            Text(template.description, fontSize = 11.sp, color = Color(0xFF65736D), modifier = Modifier.padding(top = 10.dp, bottom = 10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TextButton(onClick = onEdit) { Text("تخصيص") }
                if (onDelete != null) {
                    TextButton(onClick = onDelete) { Text("حذف") }
                }
                Button(onClick = onPdf, enabled = true, modifier = Modifier.weight(1f)) {
                    Icon(Icons.Default.Download, contentDescription = null, modifier = Modifier.size(16.dp))
                    Text("حفظ PDF", modifier = Modifier.padding(start = 5.dp), fontSize = 12.sp)
                }
                if (template.isOmr) {
                    Button(
                        onClick = onJson,
                        modifier = Modifier.weight(1f),
                        colors = androidx.compose.material3.ButtonDefaults.buttonColors(containerColor = Color(0xFFE9E2D0), contentColor = Emerald)
                    ) {
                        Text("ملف OMR JSON", fontSize = 11.sp)
                    }
                }
            }
        }
    }
}
