package com.ahmadajjaka.sahheh.omr

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AnswerGraderTest {
    @Test fun scoresOnlyClearSingleMarks() {
        val key = mapOf(1 to ("A" to 1.0), 2 to ("C" to 2.0), 3 to ("B" to 1.0))
        val scan = listOf(
            DetectedAnswer(1, listOf("A"), MarkState.SINGLE, 0.99),
            DetectedAnswer(2, listOf("B", "C"), MarkState.MULTIPLE, 0.99),
            DetectedAnswer(3, emptyList(), MarkState.EMPTY, 1.0)
        )
        val result = AnswerGrader.grade(key, scan)
        assertEquals(1.0, result.earnedMarks, 0.001)
        assertEquals(4.0, result.possibleMarks, 0.001)
        assertEquals(2, result.reviewCount)
        assertEquals(1, result.blankCount)
    }

    @Test fun lowConfidenceMustBeReviewed() {
        val result = AnswerGrader.grade(
            mapOf(1 to ("D" to 1.0)),
            listOf(DetectedAnswer(1, listOf("D"), MarkState.SINGLE, 0.4))
        )
        assertEquals(0.0, result.earnedMarks, 0.001)
        assertTrue(result.questions.single().needsReview)
    }
}
