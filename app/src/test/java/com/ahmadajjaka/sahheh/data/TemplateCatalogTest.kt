package com.ahmadajjaka.sahheh.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TemplateCatalogTest {
    @Test
    fun catalogContainsOneHundredCurriculumTemplatesAndTwelveOmrLayouts() {
        assertEquals(110, TemplateCatalog.all.count { !it.isOmr })
        assertEquals(100, TemplateCatalog.all.count { it.kind == "نموذج حسب المنهاج" })
        assertEquals(30, TemplateCatalog.all.count { it.stage == "ابتدائي" })
        assertEquals(30, TemplateCatalog.all.count { it.stage == "إعدادي" })
        assertEquals(40, TemplateCatalog.all.count { it.stage == "ثانوي" })
        assertEquals(12, TemplateCatalog.all.count { it.isOmr })
        assertEquals(122, TemplateCatalog.all.size)
        assertTrue(TemplateCatalog.all.filter { it.kind == "نموذج حسب المنهاج" }
            .all { it.sourceLabel.contains("ليس نموذجاً وزارياً") })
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
