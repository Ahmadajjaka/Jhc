package com.ahmadajjaka.sahheh.omr

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class OmrMarkClassifierTest {
    @Test fun clearSingleBubbleIsAccepted() {
        val result = OmrMarkClassifier.classify(
            1, listOf("A" to 0.82, "B" to 0.04, "C" to 0.03, "D" to 0.02)
        )
        assertEquals(MarkState.SINGLE, result.state)
        assertEquals(listOf("A"), result.selectedOptions)
        assertTrue(result.confidence >= 0.82)
    }

    @Test fun uniformlyLightBubblesAreBlank() {
        val result = OmrMarkClassifier.classify(
            2, listOf("A" to 0.08, "B" to 0.07, "C" to 0.06, "D" to 0.05)
        )
        assertEquals(MarkState.EMPTY, result.state)
        assertTrue(result.selectedOptions.isEmpty())
    }

    @Test fun faintOrCloseMarkRequiresHumanReview() {
        val faint = OmrMarkClassifier.classify(
            3, listOf("A" to 0.29, "B" to 0.12, "C" to 0.08, "D" to 0.04)
        )
        val close = OmrMarkClassifier.classify(
            4, listOf("A" to 0.43, "B" to 0.32, "C" to 0.08, "D" to 0.04)
        )
        assertEquals(MarkState.UNCERTAIN, faint.state)
        assertEquals(MarkState.UNCERTAIN, close.state)
    }

    @Test fun twoDarkBubblesAreNeverGuessed() {
        val result = OmrMarkClassifier.classify(
            5, listOf("A" to 0.79, "B" to 0.71, "C" to 0.05, "D" to 0.03)
        )
        assertEquals(MarkState.MULTIPLE, result.state)
        assertEquals(2, result.selectedOptions.size)
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsNonNormalizedScores() {
        OmrMarkClassifier.classify(
            6, listOf("A" to 1.2, "B" to 0.1, "C" to 0.1, "D" to 0.1)
        )
    }
}
