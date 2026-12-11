package com.ahmadajjaka.sahheh.omr

enum class MarkState { EMPTY, SINGLE, MULTIPLE, UNCERTAIN }

data class DetectedAnswer(
    val questionNumber: Int,
    val selectedOptions: List<String>,
    val state: MarkState,
    val confidence: Double
)

data class QuestionGrade(
    val questionNumber: Int,
    val detected: String?,
    val expected: String,
    val earned: Double,
    val possible: Double,
    val needsReview: Boolean
)

data class GradingSummary(
    val questions: List<QuestionGrade>,
    val earnedMarks: Double,
    val possibleMarks: Double,
    val correctCount: Int,
    val wrongCount: Int,
    val blankCount: Int,
    val reviewCount: Int
)

/**
 * Scores already-detected OMR responses. Image recognition is deliberately
 * separate: ambiguous/multiple marks are never silently guessed.
 */
object AnswerGrader {
    fun grade(
        answerKey: Map<Int, Pair<String, Double>>,
        detected: List<DetectedAnswer>,
        confidenceThreshold: Double = 0.82
    ): GradingSummary {
        require(confidenceThreshold in 0.0..1.0)
        val byQuestion = detected.associateBy { it.questionNumber }
        val rows = answerKey.toSortedMap().map { (number, key) ->
            val response = byQuestion[number]
            val needsReview = response == null ||
                response.state == MarkState.MULTIPLE ||
                response.state == MarkState.UNCERTAIN ||
                response.confidence < confidenceThreshold
            val chosen = response?.takeIf {
                it.state == MarkState.SINGLE && it.selectedOptions.size == 1 &&
                    it.confidence >= confidenceThreshold
            }?.selectedOptions?.firstOrNull()
            val earned = if (!needsReview && chosen.equals(key.first, ignoreCase = true)) key.second else 0.0
            QuestionGrade(number, chosen, key.first, earned, key.second, needsReview)
        }
        return GradingSummary(
            questions = rows,
            earnedMarks = rows.sumOf { it.earned },
            possibleMarks = rows.sumOf { it.possible },
            correctCount = rows.count { !it.needsReview && it.detected.equals(it.expected, true) },
            wrongCount = rows.count { !it.needsReview && it.detected != null && !it.detected.equals(it.expected, true) },
            blankCount = rows.count { byQuestion[it.questionNumber]?.state == MarkState.EMPTY },
            reviewCount = rows.count { it.needsReview }
        )
    }
}
