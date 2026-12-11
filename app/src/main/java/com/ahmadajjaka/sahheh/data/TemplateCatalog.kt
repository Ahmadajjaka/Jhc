package com.ahmadajjaka.sahheh.data

data class TemplateDefinition(
    val id: String,
    val title: String,
    val description: String,
    val stage: String,
    val grade: String,
    val subject: String,
    val kind: String,
    val questionCount: Int = 0,
    val optionCount: Int = 0,
    val isOmr: Boolean = false,
    val sourceLabel: String = "قالب عام من إنشاء التطبيق",
    val version: Int = 1,
    val schoolName: String = "",
    val teacherName: String = "",
    val durationMinutes: Int = 0,
    val totalMarks: Double = 0.0
)

object TemplateCatalog {
    private val general = listOf(
        TemplateDefinition("GEN-EXAM-001", "امتحان تحريري", "قالب امتحان عام قابل للتخصيص", "عام", "كل الصفوف", "عام", "امتحان"),
        TemplateDefinition("GEN-MONTH-001", "اختبار شهري", "اختبار دوري مع بيانات الطالب والدرجة", "عام", "كل الصفوف", "عام", "اختبار"),
        TemplateDefinition("GEN-FINAL-001", "امتحان فصلي نهائي", "ورقة امتحان متعددة الأقسام", "عام", "كل الصفوف", "عام", "امتحان"),
        TemplateDefinition("GEN-DIAG-001", "اختبار تشخيصي", "قالب لتحديد المستوى القبلي", "عام", "كل الصفوف", "عام", "اختبار"),
        TemplateDefinition("GEN-WORK-001", "ورقة عمل", "تدريبات ومساحات إجابة", "عام", "كل الصفوف", "عام", "ورقة عمل"),
        TemplateDefinition("GEN-ANSWER-001", "ورقة إجابة", "مساحات منظمة للإجابات القصيرة والمقالية", "عام", "كل الصفوف", "عام", "إجابة"),
        TemplateDefinition("GEN-BOOKLET-001", "دفتر إجابة متعدد الصفحات", "دفتر إجابة من أربع صفحات", "عام", "كل الصفوف", "عام", "دفتر"),
        TemplateDefinition("GEN-RUBRIC-001", "سلم تصحيح", "جدول معايير وعلامات وملاحظات", "عام", "كل الصفوف", "عام", "تقييم"),
        TemplateDefinition("GEN-GRADES-001", "كشف علامات", "جدول أسماء وعلامات قابل للتعبئة", "عام", "كل الصفوف", "عام", "كشف"),
        TemplateDefinition("GEN-FOLLOW-001", "بطاقة متابعة طالب", "نموذج متابعة الأداء والملاحظات", "عام", "كل الصفوف", "عام", "متابعة")
    )

    // 100 editable curriculum-oriented templates. They are original blank teaching
    // resources, not copies or claims of official Ministry examination papers.
    private val curriculum = buildList {
        val primarySubjects = listOf("اللغة العربية", "الرياضيات", "العلوم", "التربية الاجتماعية", "اللغة الإنكليزية")
        for (gradeNumber in 1..6) {
            primarySubjects.forEachIndexed { index, subject ->
                add(TemplateDefinition(
                    id = "SYR-PRI-G$gradeNumber-${index + 1}",
                    title = "نموذج تدريبي — الصف $gradeNumber — $subject",
                    description = "ورقة تدريب وتقويم قابلة للتعديل وفق موضوعات الصف، مع أسئلة ومساحات إجابة.",
                    stage = "ابتدائي", grade = "الصف $gradeNumber", subject = subject,
                    kind = "نموذج حسب المنهاج", sourceLabel = "قالب تدريبي أصلي؛ ليس نموذجاً وزارياً رسمياً"
                ))
            }
        }

        val middleSubjects = listOf(
            "اللغة العربية", "الرياضيات", "العلوم", "الفيزياء", "الكيمياء",
            "علم الأحياء", "اللغة الإنكليزية", "اللغة الفرنسية", "الاجتماعيات", "التربية الدينية"
        )
        for (gradeNumber in 7..9) {
            middleSubjects.forEachIndexed { index, subject ->
                add(TemplateDefinition(
                    id = "SYR-MID-G$gradeNumber-${index + 1}",
                    title = "نموذج تدريبي — الصف $gradeNumber — $subject",
                    description = "نموذج تقويم قابل للتحرير يتضمن بيانات الطالب وأسئلة متنوعة ومساحات للإجابة.",
                    stage = "إعدادي", grade = "الصف $gradeNumber", subject = subject,
                    kind = "نموذج حسب المنهاج", sourceLabel = "قالب تدريبي أصلي؛ ليس نموذجاً وزارياً رسمياً"
                ))
            }
        }

        val secondaryGroups = listOf(
            "الصف العاشر" to listOf("العربية", "الرياضيات", "الفيزياء", "الكيمياء", "علم الأحياء", "الإنكليزية", "الفرنسية", "التاريخ"),
            "الحادي عشر العلمي" to listOf("العربية", "الرياضيات", "الفيزياء", "الكيمياء", "علم الأحياء", "الإنكليزية", "الفرنسية", "العلوم"),
            "الحادي عشر الأدبي" to listOf("العربية", "الفلسفة", "التاريخ", "الجغرافيا", "الإنكليزية", "الفرنسية", "الرياضيات", "التربية الدينية"),
            "الثالث الثانوي العلمي" to listOf("العربية", "الرياضيات", "الفيزياء", "الكيمياء", "علم الأحياء", "الإنكليزية", "الفرنسية", "العلوم"),
            "الثالث الثانوي الأدبي" to listOf("العربية", "الفلسفة", "التاريخ", "الجغرافيا", "الإنكليزية", "الفرنسية", "الرياضيات", "التربية الدينية")
        )
        secondaryGroups.forEachIndexed { groupIndex, (gradeName, subjects) ->
            subjects.forEachIndexed { subjectIndex, subject ->
                add(TemplateDefinition(
                    id = "SYR-SEC-G${groupIndex + 1}-${subjectIndex + 1}",
                    title = "نموذج تدريبي — $gradeName — $subject",
                    description = "ورقة تدريب ومراجعة للمرحلة الثانوية، قابلة للتحرير والطباعة.",
                    stage = "ثانوي", grade = gradeName, subject = subject,
                    kind = "نموذج حسب المنهاج", sourceLabel = "قالب تدريبي أصلي؛ ليس نموذجاً وزارياً رسمياً"
                ))
            }
        }
    }

    private val omr = buildList {
        val counts = listOf(20, 40, 60, 80, 100, 120)
        counts.forEach { count ->
            listOf(4, 5).forEach { options ->
                val labels = if (options == 4) "A-D" else "A-E"
                add(
                    TemplateDefinition(
                        id = "OMR-$count-$options-V1",
                        title = "ورقة OMR — $count سؤالاً ($labels)",
                        description = "ورقة اختيار من متعدد مع علامات معايرة وملف إحداثيات JSON",
                        stage = "عام",
                        grade = "كل الصفوف",
                        subject = "عام",
                        kind = "OMR",
                        questionCount = count,
                        optionCount = options,
                        isOmr = true,
                        sourceLabel = "قالب OMR مولّد محلياً"
                    )
                )
            }
        }
    }

    val all: List<TemplateDefinition> = general + curriculum + omr

    fun phases(): List<String> = listOf("الكل", "عام", "ابتدائي", "إعدادي", "ثانوي")

    fun forStage(stage: String): List<TemplateDefinition> =
        if (stage == "الكل") all else all.filter { it.stage == stage }
}
