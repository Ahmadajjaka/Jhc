package com.ahmadajjaka.sahheh.ocr

import org.junit.Assert.assertEquals
import org.junit.Test

class OcrModelIntegrityTest {
    @Test fun computesGitBlobSha1IncludingGitHeader() {
        assertEquals(
            "b6fc4c620b67d95f953a5c1c1230aaab5db5a1b0",
            OcrModelIntegrity.gitBlobSha1("hello".toByteArray(Charsets.UTF_8))
        )
    }

    @Test fun emptyBlobUsesGitObjectHash() {
        assertEquals(
            "e69de29bb2d1d6434b8b29ae775ad8c2e48c5391",
            OcrModelIntegrity.gitBlobSha1(byteArrayOf())
        )
    }
}
