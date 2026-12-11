package com.ahmadajjaka.sahheh.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TemplateCatalogTest {
    @Test
    fun catalogContainsTenGeneralTemplatesAndTwelveOmrLayouts() {
        assertEquals(10, TemplateCatalog.all.count { !it.isOmr })
        assertEquals(12, TemplateCatalog.all.count { it.isOmr })
        assertEquals(22, TemplateCatalog.all.size)
    }

    @Test
    fun omrCatalogCoversAllRequestedQuestionCountsAndOptionSets() {
        val expectedCounts = setOf(20, 40, 60, 80, 100, 120)
        val omr = TemplateCatalog.all.filter { it.isOmr }
        assertEquals(expectedCounts, omr.map { it.questionCount }.toSet())
        assertEquals(setOf(4, 5), omr.map { it.optionCount }.toSet())
        assertTrue(omr.all { it.id.isNotBlank() && it.version > 0 })
    }

    @Test
    fun templateIdsAreUnique() {
        assertEquals(TemplateCatalog.all.size, TemplateCatalog.all.map { it.id }.toSet().size)
    }
}
