package com.ahmadajjaka.sahheh.omr

import kotlin.math.max
import kotlin.math.min

/**
 * Converts normalized bubble darkness measurements into a conservative mark.
 * Kept independent of Android Bitmap so thresholds can be unit-tested.
 */
object OmrMarkClassifier {
    fun classify(
        questionNumber: Int,
        scores: List<Pair<String, Double>>
    ): DetectedAnswer {
        require(questionNumber > 0) { "Question number must be positive." }
        require(scores.size in 4..5) { "Expected four or five option scores." }
        require(scores.map { it.first }.distinct().size == scores.size) {
            "Option labels must be unique."
        }
        require(scores.all { it.first.matches(Regex("[A-E]")) && it.second.isFinite() && it.second in 0.0..1.0 }) {
            "Option scores must have valid labels and normalized finite values."
        }

        val ranked = scores.sortedByDescending { it.second }
        val strongest = ranked.first().second
        val second = ranked.getOrNull(1)?.second ?: 0.0
        val selected = ranked.filter { it.second >= 0.34 }.map { it.first }

        return when {
            selected.size > 1 -> DetectedAnswer(
                questionNumber, selected, MarkState.MULTIPLE,
                min(1.0, selected.size / 2.0)
            )
            strongest < 0.16 -> DetectedAnswer(
                questionNumber, emptyList(), MarkState.EMPTY, 1.0 - strongest
            )
            strongest < 0.34 || strongest - second < 0.12 -> DetectedAnswer(
                questionNumber, emptyList(), MarkState.UNCERTAIN,
                max(0.0, strongest - second)
            )
            else -> DetectedAnswer(
                questionNumber, listOf(ranked.first().first), MarkState.SINGLE,
                min(1.0, max(0.0, (strongest - second) / 0.55))
            )
        }
    }
}
