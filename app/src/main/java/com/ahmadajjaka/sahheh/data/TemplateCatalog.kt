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
    val version: Int = 1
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

    val all: List<TemplateDefinition> = general + omr

    fun phases(): List<String> = listOf("الكل", "عام", "ابتدائي", "إعدادي", "ثانوي")

    fun forStage(stage: String): List<TemplateDefinition> =
        if (stage == "الكل") all else all.filter { it.stage == stage }
}
