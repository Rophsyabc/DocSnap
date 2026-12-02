package com.apreesoarlDoc.docsnap.data.pdf

import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class PdfEngineMathTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun `compress render scale respects maxEdgePx cap`() {
        val letterScale = PdfCompressEngine.computeRenderScale(
            pageWidthPts = 612f,
            pageHeightPts = 792f,
            targetDpi = 150f,
            maxEdgePx = 2200
        )
        assertEquals(150f / 72f, letterScale, 0.001f)

        val cappedScale = PdfCompressEngine.computeRenderScale(
            pageWidthPts = 3000f,
            pageHeightPts = 2000f,
            targetDpi = 150f,
            maxEdgePx = 1150
        )
        assertEquals(1150f / 3000f, cappedScale, 0.001f)
    }

    @Test
    fun `id card layout fits image centered while preserving aspect ratio`() {
        val placed = IdCardLayoutEngine.fitCentered(
            imgW = 1000f,
            imgH = 500f,
            boxX = 50f,
            boxY = 100f,
            boxW = 400f,
            boxH = 300f
        )
        assertEquals(400f, placed.width, 0.01f)
        assertEquals(200f, placed.height, 0.01f)
        assertEquals(50f, placed.x, 0.01f)
        assertEquals(150f, placed.y, 0.01f)
        assertTrue(placed.y >= 100f && placed.y + placed.height <= 400f)
    }

    @Test
    fun `id card inSampleSize halves oversized images cleanly`() {
        assertEquals(1, IdCardLayoutEngine.calculateInSampleSize(1200, 800, 1800))
        assertEquals(4, IdCardLayoutEngine.calculateInSampleSize(4000, 3000, 1800))
    }

    @Test
    fun `page organizer normalizes arbitrary degree rotations`() {
        assertEquals(0, PdfPageOrganizerEngine.normalizeRotation(360))
        assertEquals(90, PdfPageOrganizerEngine.normalizeRotation(-270))
        assertEquals(180, PdfPageOrganizerEngine.normalizeRotation(540))
        assertEquals(270, PdfPageOrganizerEngine.normalizeRotation(-90))
    }

    @Test
    fun `protect engine rejects short password before touching files`() = runTest {
        val src = File(tempFolder.root, "sample.pdf").apply { writeText("dummy") }
        val out = File(tempFolder.root, "locked.pdf")
        val engine = PdfProtectEngine()

        val result = engine.protectWithPassword(src, out, "123")
        assertTrue(result is PdfOperationResult.Failure)
        assertEquals(PdfErrorType.CORRUPT_OR_UNSUPPORTED, (result as PdfOperationResult.Failure).errorType)
    }
}
