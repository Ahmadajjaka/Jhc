package com.ahmadajjaka.sahheh.ui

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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.ahmadajjaka.sahheh.data.SahhehDatabase

private val Green = Color(0xFF145B46)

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
fun ToolsScreen() {
    val tools = listOf(
        "مكتبة القوالب وملفات PDF" to "متاحة",
        "إدارة الطلاب والصفوف" to "متاحة — حفظ محلي",
        "إنشاء الامتحانات" to "متاحة — مفاتيح الإجابة قيد استكمال الواجهة",
        "تصحيح OMR" to "نواة احتساب العلامات متاحة — قراءة الصور قيد التطوير",
        "تقارير العلامات والإحصاءات" to "ملخص مباشر من قاعدة البيانات المحلية",
        "المساعد المحلي بالذكاء الاصطناعي" to "المرحلة الأخيرة — بعد اكتمال الأدوات الأساسية",
        "النسخ الاحتياطي والاستعادة" to "قيد التطوير"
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
    }
}

@Composable
fun ReportsScreen(database: SahhehDatabase) {
    var refresh by remember { mutableStateOf(0) }
    val report = remember(refresh) { database.reportSummary() }
    Column(
        Modifier.fillMaxSize().padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Row(horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
            Text("التقارير والإحصاءات", color = Green)
            Button(onClick = { refresh++ }) { Text("تحديث") }
        }
        Text("الأرقام التالية محسوبة من السجلات المحفوظة على هذا الجهاز.")
        val metrics = listOf(
            "عدد الطلاب" to report.studentsCount.toString(),
            "عدد الامتحانات" to report.examsCount.toString(),
            "نتائج التصحيح المسجلة" to report.gradedCount.toString(),
            "متوسط العلامات" to "${"%.1f".format(report.averagePercent)}%",
            "أعلى علامة" to "${"%.1f".format(report.highestPercent)}%",
            "نتائج تحتاج مراجعة" to report.reviewCount.toString()
        )
        LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items(metrics) { metric ->
                Card(
                    colors = CardDefaults.cardColors(containerColor = Color.White),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        Modifier.fillMaxWidth().padding(16.dp),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(metric.first)
                        Text(metric.second, color = Green)
                    }
                }
            }
        }
        if (report.gradedCount == 0) {
            Text("لا توجد نتائج مصححة بعد. ستظهر الإحصاءات بعد تسجيل نتائج الامتحانات.", color = Color.Gray)
        }
    }
}
