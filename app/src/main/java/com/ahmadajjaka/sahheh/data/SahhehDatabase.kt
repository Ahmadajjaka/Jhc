package com.ahmadajjaka.sahheh.data

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import org.json.JSONArray
import org.json.JSONObject

data class StudentRecord(
    val id: Long,
    val fullName: String,
    val grade: String,
    val section: String,
    val guardianPhone: String,
    val notes: String
)

data class ReportSummary(
    val studentsCount: Int,
    val examsCount: Int,
    val gradedCount: Int,
    val averagePercent: Double,
    val highestPercent: Double,
    val reviewCount: Int
)

data class ExamReportRow(
    val resultId: Long,
    val studentName: String,
    val studentGrade: String,
    val earnedMarks: Double,
    val possibleMarks: Double,
    val percent: Double,
    val reviewRequired: Int,
    val createdAt: Long
)

data class ExamRecord(
    val id: Long,
    val title: String,
    val subject: String,
    val grade: String,
    val examDate: String,
    val totalMarks: Double
)

/**
 * Offline-first storage. Student and exam records remain on this device;
 * no account, cloud service, or network permission is required.
 */
class SahhehDatabase(context: Context) :
    SQLiteOpenHelper(context.applicationContext, "sahheh_local.db", null, 4) {

    override fun onConfigure(db: SQLiteDatabase) {
        super.onConfigure(db)
        db.setForeignKeyConstraintsEnabled(true)
    }

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL("""
            CREATE TABLE students (
              id INTEGER PRIMARY KEY AUTOINCREMENT,
              full_name TEXT NOT NULL,
              grade TEXT NOT NULL DEFAULT '',
              section TEXT NOT NULL DEFAULT '',
              guardian_phone TEXT NOT NULL DEFAULT '',
              notes TEXT NOT NULL DEFAULT '',
              created_at INTEGER NOT NULL
            )
        """.trimIndent())
        db.execSQL("""
            CREATE TABLE exams (
              id INTEGER PRIMARY KEY AUTOINCREMENT,
              title TEXT NOT NULL,
              subject TEXT NOT NULL DEFAULT '',
              grade TEXT NOT NULL DEFAULT '',
              exam_date TEXT NOT NULL DEFAULT '',
              total_marks REAL NOT NULL DEFAULT 100,
              created_at INTEGER NOT NULL
            )
        """.trimIndent())
        db.execSQL("""
            CREATE TABLE answer_keys (
              id INTEGER PRIMARY KEY AUTOINCREMENT,
              exam_id INTEGER NOT NULL,
              question_number INTEGER NOT NULL,
              correct_answer TEXT NOT NULL,
              mark REAL NOT NULL DEFAULT 1,
              UNIQUE(exam_id, question_number),
              FOREIGN KEY(exam_id) REFERENCES exams(id) ON DELETE CASCADE
            )
        """.trimIndent())
        db.execSQL("""
            CREATE TABLE grading_results (
              id INTEGER PRIMARY KEY AUTOINCREMENT,
              exam_id INTEGER NOT NULL,
              student_id INTEGER,
              answers_json TEXT NOT NULL,
              earned_marks REAL NOT NULL,
              possible_marks REAL NOT NULL,
              review_required INTEGER NOT NULL DEFAULT 0,
              created_at INTEGER NOT NULL,
              FOREIGN KEY(exam_id) REFERENCES exams(id),
              FOREIGN KEY(student_id) REFERENCES students(id)
            )
        """.trimIndent())
        db.execSQL("CREATE INDEX idx_students_grade ON students(grade, section)")
        db.execSQL("CREATE INDEX idx_results_exam ON grading_results(exam_id)")
        createPerformanceIndexes(db)
        createCustomTemplatesTable(db)
    }

    /**
     * Versioned, additive migrations. Existing teacher records are preserved;
     * schema upgrades add indexes, tables or nullable/defaulted metadata columns
     * without dropping or rewriting existing rows.
     */
    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        if (oldVersion < 2) {
            createPerformanceIndexes(db)
        }
        if (oldVersion < 3) {
            createCustomTemplatesTable(db)
        }
        // Version 2 and older create the current table shape above; only
        // version 3 already has the table but lacks the four metadata columns.
        if (oldVersion == 3) {
            addCustomTemplateMetadataColumns(db)
        }
    }

    private fun createCustomTemplatesTable(db: SQLiteDatabase) {
        db.execSQL("""
            CREATE TABLE IF NOT EXISTS custom_templates (
              id TEXT PRIMARY KEY NOT NULL,
              title TEXT NOT NULL,
              description TEXT NOT NULL DEFAULT '',
              stage TEXT NOT NULL DEFAULT '',
              grade TEXT NOT NULL DEFAULT '',
              subject TEXT NOT NULL DEFAULT '',
              kind TEXT NOT NULL DEFAULT '',
              question_count INTEGER NOT NULL DEFAULT 0,
              option_count INTEGER NOT NULL DEFAULT 0,
              is_omr INTEGER NOT NULL DEFAULT 0,
              source_label TEXT NOT NULL DEFAULT '',
              version INTEGER NOT NULL DEFAULT 1,
              school_name TEXT NOT NULL DEFAULT '',
              teacher_name TEXT NOT NULL DEFAULT '',
              duration_minutes INTEGER NOT NULL DEFAULT 0,
              total_marks REAL NOT NULL DEFAULT 0,
              updated_at INTEGER NOT NULL
            )
        """.trimIndent())
        db.execSQL("CREATE INDEX IF NOT EXISTS idx_custom_templates_updated ON custom_templates(updated_at DESC)")
    }

    private fun addCustomTemplateMetadataColumns(db: SQLiteDatabase) {
        db.execSQL("ALTER TABLE custom_templates ADD COLUMN school_name TEXT NOT NULL DEFAULT ''")
        db.execSQL("ALTER TABLE custom_templates ADD COLUMN teacher_name TEXT NOT NULL DEFAULT ''")
        db.execSQL("ALTER TABLE custom_templates ADD COLUMN duration_minutes INTEGER NOT NULL DEFAULT 0")
        db.execSQL("ALTER TABLE custom_templates ADD COLUMN total_marks REAL NOT NULL DEFAULT 0")
    }

    private fun createPerformanceIndexes(db: SQLiteDatabase) {
        db.execSQL("CREATE INDEX IF NOT EXISTS idx_students_name ON students(full_name COLLATE NOCASE)")
        db.execSQL("CREATE INDEX IF NOT EXISTS idx_exams_date ON exams(exam_date, created_at)")
        db.execSQL("CREATE INDEX IF NOT EXISTS idx_results_student ON grading_results(student_id)")
        db.execSQL("CREATE INDEX IF NOT EXISTS idx_results_created ON grading_results(created_at DESC)")
    }

    /** Stores a user-customized template locally so it remains in the library after restart. */
    fun saveCustomTemplate(template: TemplateDefinition) {
        require(template.id.isNotBlank() && template.title.isNotBlank())
        require(template.durationMinutes >= 0 && template.totalMarks >= 0.0 && template.totalMarks.isFinite()) {
            "بيانات مدة الامتحان وعلامته غير صالحة"
        }
        val values = ContentValues().apply {
            put("id", template.id); put("title", template.title)
            put("description", template.description); put("stage", template.stage)
            put("grade", template.grade); put("subject", template.subject)
            put("kind", template.kind); put("question_count", template.questionCount)
            put("option_count", template.optionCount); put("is_omr", if (template.isOmr) 1 else 0)
            put("source_label", template.sourceLabel); put("version", template.version)
            put("school_name", template.schoolName); put("teacher_name", template.teacherName)
            put("duration_minutes", template.durationMinutes); put("total_marks", template.totalMarks)
            put("updated_at", System.currentTimeMillis())
        }
        writableDatabase.insertWithOnConflict("custom_templates", null, values, SQLiteDatabase.CONFLICT_REPLACE)
    }

    fun customTemplates(): List<TemplateDefinition> {
        val result = mutableListOf<TemplateDefinition>()
        readableDatabase.query(
            "custom_templates",
            arrayOf("id", "title", "description", "stage", "grade", "subject", "kind",
                "question_count", "option_count", "is_omr", "source_label", "version",
                "school_name", "teacher_name", "duration_minutes", "total_marks"),
            null, null, null, null, "updated_at DESC"
        ).use { cursor ->
            while (cursor.moveToNext()) result += TemplateDefinition(
                id = cursor.getString(0), title = cursor.getString(1),
                description = cursor.getString(2), stage = cursor.getString(3),
                grade = cursor.getString(4), subject = cursor.getString(5),
                kind = cursor.getString(6), questionCount = cursor.getInt(7),
                optionCount = cursor.getInt(8), isOmr = cursor.getInt(9) != 0,
                sourceLabel = cursor.getString(10), version = cursor.getInt(11),
                schoolName = cursor.getString(12), teacherName = cursor.getString(13),
                durationMinutes = cursor.getInt(14), totalMarks = cursor.getDouble(15)
            )
        }
        return result
    }

    fun deleteCustomTemplate(id: String): Boolean =
        writableDatabase.delete("custom_templates", "id=?", arrayOf(id)) > 0

    fun addStudent(fullName: String, grade: String, section: String = "",
                   guardianPhone: String = "", notes: String = ""): Long {
        require(fullName.isNotBlank()) { "اسم الطالب مطلوب" }
        val values = ContentValues().apply {
            put("full_name", fullName.trim())
            put("grade", grade.trim())
            put("section", section.trim())
            put("guardian_phone", guardianPhone.trim())
            put("notes", notes.trim())
            put("created_at", System.currentTimeMillis())
        }
        return writableDatabase.insertOrThrow("students", null, values)
    }

    fun students(search: String = ""): List<StudentRecord> {
        val result = mutableListOf<StudentRecord>()
        val pattern = "%${search.trim()}%"
        readableDatabase.query(
            "students", arrayOf("id", "full_name", "grade", "section", "guardian_phone", "notes"),
            if (search.isBlank()) null else "full_name LIKE ? OR grade LIKE ?",
            if (search.isBlank()) null else arrayOf(pattern, pattern),
            null, null, "full_name COLLATE NOCASE ASC"
        ).use { c ->
            while (c.moveToNext()) result += StudentRecord(
                c.getLong(0), c.getString(1), c.getString(2), c.getString(3),
                c.getString(4), c.getString(5)
            )
        }
        return result
    }

    fun deleteStudent(id: Long): Boolean =
        writableDatabase.delete("students", "id=?", arrayOf(id.toString())) > 0

    fun addExam(title: String, subject: String, grade: String,
                examDate: String, totalMarks: Double = 100.0): Long {
        require(title.isNotBlank()) { "اسم الامتحان مطلوب" }
        require(totalMarks > 0) { "العلامة الكلية يجب أن تكون أكبر من صفر" }
        val values = ContentValues().apply {
            put("title", title.trim()); put("subject", subject.trim())
            put("grade", grade.trim()); put("exam_date", examDate.trim())
            put("total_marks", totalMarks); put("created_at", System.currentTimeMillis())
        }
        return writableDatabase.insertOrThrow("exams", null, values)
    }

    fun exams(): List<ExamRecord> {
        val result = mutableListOf<ExamRecord>()
        readableDatabase.query("exams", arrayOf("id", "title", "subject", "grade", "exam_date", "total_marks"),
            null, null, null, null, "exam_date DESC, id DESC").use { c ->
            while (c.moveToNext()) result += ExamRecord(
                c.getLong(0), c.getString(1), c.getString(2), c.getString(3),
                c.getString(4), c.getDouble(5)
            )
        }
        return result
    }

    fun saveAnswerKey(examId: Long, questionNumber: Int, correctAnswer: String, mark: Double = 1.0) {
        require(questionNumber > 0 && correctAnswer.isNotBlank() && mark > 0)
        val values = ContentValues().apply {
            put("exam_id", examId); put("question_number", questionNumber)
            put("correct_answer", correctAnswer.trim().uppercase()); put("mark", mark)
        }
        writableDatabase.insertWithOnConflict("answer_keys", null, values, SQLiteDatabase.CONFLICT_REPLACE)
    }

    fun reportSummary(): ReportSummary {
        val db = readableDatabase
        val students = db.rawQuery("SELECT COUNT(*) FROM students", null).use { c ->
            if (c.moveToFirst()) c.getInt(0) else 0
        }
        val exams = db.rawQuery("SELECT COUNT(*) FROM exams", null).use { c ->
            if (c.moveToFirst()) c.getInt(0) else 0
        }
        val aggregate = db.rawQuery(
            """SELECT COUNT(*),
                COALESCE(AVG(CASE WHEN possible_marks > 0 THEN earned_marks * 100.0 / possible_marks END), 0),
                COALESCE(MAX(CASE WHEN possible_marks > 0 THEN earned_marks * 100.0 / possible_marks END), 0),
                COALESCE(SUM(review_required), 0)
               FROM grading_results""".trimIndent(), null
        ).use { c ->
            if (c.moveToFirst()) listOf(c.getInt(0), c.getDouble(1), c.getDouble(2), c.getInt(3))
            else listOf(0, 0.0, 0.0, 0)
        }
        return ReportSummary(students, exams, aggregate[0] as Int,
            aggregate[1] as Double, aggregate[2] as Double, aggregate[3] as Int)
    }

    /** Detailed results for one exam, ordered from newest to oldest. */
    fun examReportRows(examId: Long): List<ExamReportRow> {
        val rows = mutableListOf<ExamReportRow>()
        readableDatabase.rawQuery(
            """SELECT g.id, COALESCE(s.full_name, 'غير محدد'),
                COALESCE(s.grade, e.grade, ''), g.earned_marks, g.possible_marks,
                CASE WHEN g.possible_marks > 0 THEN g.earned_marks * 100.0 / g.possible_marks ELSE 0 END,
                g.review_required, g.created_at
               FROM grading_results g
               JOIN exams e ON e.id = g.exam_id
               LEFT JOIN students s ON s.id = g.student_id
               WHERE g.exam_id = ?
               ORDER BY g.created_at DESC""".trimIndent(),
            arrayOf(examId.toString())
        ).use { cursor ->
            while (cursor.moveToNext()) rows += ExamReportRow(
                cursor.getLong(0), cursor.getString(1), cursor.getString(2),
                cursor.getDouble(3), cursor.getDouble(4), cursor.getDouble(5),
                cursor.getInt(6), cursor.getLong(7)
            )
        }
        return rows
    }

    fun examReportCsv(examId: Long): String {
        fun cell(value: String) = "\"" + value.replace("\"", "\"\"") + "\""
        val output = StringBuilder("\uFEFF")
        output.append(listOf("اسم الطالب", "الصف", "العلامة", "العلامة الكلية", "النسبة", "مراجعة", "التاريخ").joinToString(",") { cell(it) }).append("\r\n")
        examReportRows(examId).forEach { row ->
            val date = java.text.SimpleDateFormat("yyyy-MM-dd HH:mm", java.util.Locale.ROOT).format(java.util.Date(row.createdAt))
            val values = listOf(row.studentName, row.studentGrade, row.earnedMarks.toString(),
                row.possibleMarks.toString(), "%.2f".format(java.util.Locale.ROOT, row.percent),
                row.reviewRequired.toString(), date)
            output.append(values.joinToString(",") { cell(it) }).append("\r\n")
        }
        return output.toString()
    }

    fun saveGradingResult(
        examId: Long,
        studentId: Long?,
        answersJson: String,
        earnedMarks: Double,
        possibleMarks: Double,
        reviewRequired: Int
    ): Long {
        require(earnedMarks >= 0 && possibleMarks > 0 && earnedMarks <= possibleMarks)
        val values = ContentValues().apply {
            put("exam_id", examId)
            if (studentId == null) putNull("student_id") else put("student_id", studentId)
            put("answers_json", answersJson)
            put("earned_marks", earnedMarks)
            put("possible_marks", possibleMarks)
            put("review_required", reviewRequired)
            put("created_at", System.currentTimeMillis())
        }
        return writableDatabase.insertOrThrow("grading_results", null, values)
    }

    /** Excel-friendly UTF-8 CSV of recorded grades, with a BOM for Arabic text. */
    fun exportResultsCsv(): String {
        fun csv(value: String): String = "\"" + value.replace("\"", "\"\"") + "\""
        val output = StringBuilder("\uFEFF")
        output.append(listOf("اسم الطالب", "الصف", "الامتحان", "المادة", "العلامة", "العلامة الكلية", "النسبة المئوية", "حالات المراجعة", "تاريخ التسجيل").joinToString(",") { csv(it) })
        output.append("\r\n")
        readableDatabase.rawQuery(
            """SELECT COALESCE(s.full_name,''), COALESCE(s.grade,e.grade,''), e.title,
                e.subject, g.earned_marks, g.possible_marks, g.review_required, g.created_at
               FROM grading_results g
               JOIN exams e ON e.id=g.exam_id
               LEFT JOIN students s ON s.id=g.student_id
               ORDER BY g.created_at DESC""".trimIndent(), null
        ).use { c ->
            while (c.moveToNext()) {
                val earned = c.getDouble(4)
                val possible = c.getDouble(5)
                val percent = if (possible > 0) earned * 100.0 / possible else 0.0
                val date = java.text.SimpleDateFormat("yyyy-MM-dd HH:mm", java.util.Locale.ROOT)
                    .format(java.util.Date(c.getLong(7)))
                val values = listOf(
                    c.getString(0), c.getString(1), c.getString(2), c.getString(3),
                    earned.toString(), possible.toString(), "%.2f".format(java.util.Locale.ROOT, percent),
                    c.getInt(6).toString(), date
                )
                output.append(values.joinToString(",") { csv(it) }).append("\r\n")
            }
        }
        return output.toString()
    }

    /** Exports every locally stored record as a versioned JSON backup. */
    fun exportBackupJson(): String {
        val db = readableDatabase
        fun rows(sql: String, mapper: (android.database.Cursor) -> JSONObject): JSONArray {
            val array = JSONArray()
            db.rawQuery(sql, null).use { cursor ->
                while (cursor.moveToNext()) array.put(mapper(cursor))
            }
            return array
        }
        val root = JSONObject()
            .put("app", "SAHHEH")
            .put("backupVersion", 1)
            .put("createdAt", System.currentTimeMillis())
            .put("students", rows("SELECT id,full_name,grade,section,guardian_phone,notes,created_at FROM students") { c ->
                JSONObject().put("id", c.getLong(0)).put("fullName", c.getString(1))
                    .put("grade", c.getString(2)).put("section", c.getString(3))
                    .put("guardianPhone", c.getString(4)).put("notes", c.getString(5))
                    .put("createdAt", c.getLong(6))
            })
            .put("exams", rows("SELECT id,title,subject,grade,exam_date,total_marks,created_at FROM exams") { c ->
                JSONObject().put("id", c.getLong(0)).put("title", c.getString(1))
                    .put("subject", c.getString(2)).put("grade", c.getString(3))
                    .put("examDate", c.getString(4)).put("totalMarks", c.getDouble(5))
                    .put("createdAt", c.getLong(6))
            })
            .put("answerKeys", rows("SELECT id,exam_id,question_number,correct_answer,mark FROM answer_keys") { c ->
                JSONObject().put("id", c.getLong(0)).put("examId", c.getLong(1))
                    .put("questionNumber", c.getInt(2)).put("correctAnswer", c.getString(3))
                    .put("mark", c.getDouble(4))
            })
            .put("gradingResults", rows("SELECT id,exam_id,student_id,answers_json,earned_marks,possible_marks,review_required,created_at FROM grading_results") { c ->
                JSONObject().put("id", c.getLong(0)).put("examId", c.getLong(1))
                    .put("studentId", if (c.isNull(2)) JSONObject.NULL else c.getLong(2))
                    .put("answersJson", c.getString(3)).put("earnedMarks", c.getDouble(4))
                    .put("possibleMarks", c.getDouble(5)).put("reviewRequired", c.getInt(6))
                    .put("createdAt", c.getLong(7))
            })
            .put("customTemplates", rows("SELECT id,title,description,stage,grade,subject,kind,question_count,option_count,is_omr,source_label,version,school_name,teacher_name,duration_minutes,total_marks FROM custom_templates") { c ->
                JSONObject().put("id", c.getString(0)).put("title", c.getString(1))
                    .put("description", c.getString(2)).put("stage", c.getString(3))
                    .put("grade", c.getString(4)).put("subject", c.getString(5))
                    .put("kind", c.getString(6)).put("questionCount", c.getInt(7))
                    .put("optionCount", c.getInt(8)).put("isOmr", c.getInt(9) != 0)
                    .put("sourceLabel", c.getString(10)).put("version", c.getInt(11))
                    .put("schoolName", c.getString(12)).put("teacherName", c.getString(13))
                    .put("durationMinutes", c.getInt(14)).put("totalMarks", c.getDouble(15))
            })
        return root.toString(2)
    }

    /**
     * Replaces local records only after validating the backup envelope.
     * Import is transactional: any invalid row rolls the entire restore back.
     */
    fun restoreBackupJson(json: String): Int {
        val root = JSONObject(json)
        require(root.optString("app") == "SAHHEH") { "ملف النسخة الاحتياطية غير تابع لتطبيق صحّح" }
        require(root.optInt("backupVersion", -1) == 1) { "إصدار النسخة الاحتياطية غير مدعوم" }
        val students = root.getJSONArray("students")
        val exams = root.getJSONArray("exams")
        val keys = root.getJSONArray("answerKeys")
        val results = root.getJSONArray("gradingResults")
        val customTemplates = root.optJSONArray("customTemplates") ?: JSONArray()
        val db = writableDatabase
        var restored = 0
        db.beginTransaction()
        try {
            db.delete("grading_results", null, null)
            db.delete("custom_templates", null, null)
            db.delete("answer_keys", null, null)
            db.delete("exams", null, null)
            db.delete("students", null, null)

            for (i in 0 until students.length()) {
                val x = students.getJSONObject(i)
                val v = ContentValues().apply {
                    put("id", x.getLong("id")); put("full_name", x.getString("fullName"))
                    put("grade", x.optString("grade")); put("section", x.optString("section"))
                    put("guardian_phone", x.optString("guardianPhone")); put("notes", x.optString("notes"))
                    put("created_at", x.optLong("createdAt"))
                }
                db.insertOrThrow("students", null, v); restored++
            }
            for (i in 0 until exams.length()) {
                val x = exams.getJSONObject(i)
                val v = ContentValues().apply {
                    put("id", x.getLong("id")); put("title", x.getString("title"))
                    put("subject", x.optString("subject")); put("grade", x.optString("grade"))
                    put("exam_date", x.optString("examDate")); put("total_marks", x.getDouble("totalMarks"))
                    put("created_at", x.optLong("createdAt"))
                }
                db.insertOrThrow("exams", null, v); restored++
            }
            for (i in 0 until keys.length()) {
                val x = keys.getJSONObject(i)
                val v = ContentValues().apply {
                    put("id", x.getLong("id")); put("exam_id", x.getLong("examId"))
                    put("question_number", x.getInt("questionNumber"))
                    put("correct_answer", x.getString("correctAnswer")); put("mark", x.getDouble("mark"))
                }
                db.insertOrThrow("answer_keys", null, v); restored++
            }
            for (i in 0 until results.length()) {
                val x = results.getJSONObject(i)
                val v = ContentValues().apply {
                    put("id", x.getLong("id")); put("exam_id", x.getLong("examId"))
                    if (x.isNull("studentId")) putNull("student_id") else put("student_id", x.getLong("studentId"))
                    put("answers_json", x.getString("answersJson")); put("earned_marks", x.getDouble("earnedMarks"))
                    put("possible_marks", x.getDouble("possibleMarks")); put("review_required", x.getInt("reviewRequired"))
                    put("created_at", x.optLong("createdAt"))
                }
                db.insertOrThrow("grading_results", null, v); restored++
            }
            for (i in 0 until customTemplates.length()) {
                val x = customTemplates.getJSONObject(i)
                val v = ContentValues().apply {
                    put("id", x.getString("id")); put("title", x.getString("title"))
                    put("description", x.optString("description")); put("stage", x.optString("stage"))
                    put("grade", x.optString("grade")); put("subject", x.optString("subject"))
                    put("kind", x.optString("kind")); put("question_count", x.optInt("questionCount"))
                    put("option_count", x.optInt("optionCount")); put("is_omr", if (x.optBoolean("isOmr")) 1 else 0)
                    put("source_label", x.optString("sourceLabel")); put("version", x.optInt("version", 1))
                    put("school_name", x.optString("schoolName"))
                    put("teacher_name", x.optString("teacherName"))
                    put("duration_minutes", x.optInt("durationMinutes"))
                    put("total_marks", x.optDouble("totalMarks"))
                    put("updated_at", System.currentTimeMillis())
                }
                db.insertOrThrow("custom_templates", null, v); restored++
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
        return restored
    }

    fun answerKeys(examId: Long): List<Pair<Int, Pair<String, Double>>> {
        val result = mutableListOf<Pair<Int, Pair<String, Double>>>()
        readableDatabase.query(
            "answer_keys", arrayOf("question_number", "correct_answer", "mark"),
            "exam_id=?", arrayOf(examId.toString()), null, null, "question_number ASC"
        ).use { c ->
            while (c.moveToNext()) {
                result += c.getInt(0) to (c.getString(1) to c.getDouble(2))
            }
        }
        return result
    }

    fun answerKey(examId: Long): Map<Int, Pair<String, Double>> {
        val result = linkedMapOf<Int, Pair<String, Double>>()
        readableDatabase.query("answer_keys", arrayOf("question_number", "correct_answer", "mark"),
            "exam_id=?", arrayOf(examId.toString()), null, null, "question_number ASC").use { c ->
            while (c.moveToNext()) result[c.getInt(0)] = c.getString(1) to c.getDouble(2)
        }
        return result
    }
}
