package com.ahmadajjaka.sahheh.omr

import org.junit.Assert.assertEquals
import org.junit.Test

class OmrCornerMappingTest {
    @Test fun clockwiseImageCornersMapToRowMajorTemplateMarkers() {
        assertEquals(0, OmrCornerMapping.markerIndex(0)) // top-left
        assertEquals(1, OmrCornerMapping.markerIndex(1)) // top-right
        assertEquals(3, OmrCornerMapping.markerIndex(2)) // bottom-right
        assertEquals(2, OmrCornerMapping.markerIndex(3)) // bottom-left
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsInvalidCornerIndex() {
        OmrCornerMapping.markerIndex(4)
    }
}
