package com.ahmadajjaka.sahheh.data

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper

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
    SQLiteOpenHelper(context.applicationContext, "sahheh_local.db", null, 1) {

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
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        // Future schema changes must use explicit migrations; never silently erase user data.
    }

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
