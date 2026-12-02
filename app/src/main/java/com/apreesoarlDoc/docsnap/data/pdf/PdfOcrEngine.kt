package com.apreesoarlDoc.docsnap.data.pdf

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlin.math.roundToInt

data class OcrPageText(
    val pageNumber: Int,
    val text: String
)

sealed interface PdfOcrResult {
    data class Success(
        val pages: List<OcrPageText>,
        val fullText: String
    ) : PdfOcrResult

    data class Failure(val message: String) : PdfOcrResult
}

/**
 * Offline on-device OCR engine using Android PdfRenderer + Google ML Kit Text Recognition.
 * Processes pages sequentially with immediate bitmap recycling to prevent OOM.
 */
class PdfOcrEngine {

    suspend fun extractText(pdfFile: File): PdfOcrResult = withContext(Dispatchers.IO) {
        if (!pdfFile.exists() || pdfFile.length() == 0L) {
            return@withContext PdfOcrResult.Failure("Source PDF not found.")
        }

        val recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
        try {
            ParcelFileDescriptor.open(pdfFile, ParcelFileDescriptor.MODE_READ_ONLY).use { pfd ->
                PdfRenderer(pfd).use { renderer ->
                    val count = renderer.pageCount
                    if (count == 0) {
                        return@withContext PdfOcrResult.Failure("PDF has no pages.")
                    }

                    val pageResults = mutableListOf<OcrPageText>()
                    for (idx in 0 until count) {
                        val pageText = renderer.openPage(idx).use { page ->
                            val scale = PdfCompressEngine.computeRenderScale(
                                pageWidthPts = page.width.toFloat(),
                                pageHeightPts = page.height.toFloat(),
                                targetDpi = 160f,
                                maxEdgePx = 2200
                            )
                            val w = (page.width * scale).roundToInt().coerceAtLeast(320)
                            val h = (page.height * scale).roundToInt().coerceAtLeast(320)
                            val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
                            try {
                                Canvas(bmp).drawColor(Color.WHITE)
                                page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_PRINT)
                                recognizeBitmapText(recognizer, bmp)
                            } finally {
                                bmp.recycle()
                            }
                        }
                        pageResults.add(OcrPageText(pageNumber = idx + 1, text = pageText.trim()))
                    }

                    val combined = pageResults
                        .filter { it.text.isNotBlank() }
                        .joinToString("\n\n") { page ->
                            if (pageResults.size > 1) "--- Page ${page.pageNumber} ---\n${page.text}" else page.text
                        }

                    PdfOcrResult.Success(
                        pages = pageResults,
                        fullText = combined
                    )
                }
            }
        } catch (e: SecurityException) {
            PdfOcrResult.Failure("Password-protected PDFs cannot be scanned with OCR.")
        } catch (e: OutOfMemoryError) {
            PdfOcrResult.Failure("Not enough memory to run OCR on this PDF.")
        } catch (e: Exception) {
            PdfOcrResult.Failure(e.localizedMessage ?: "OCR failed on this PDF.")
        } finally {
            runCatching { recognizer.close() }
        }
    }

    private suspend fun recognizeBitmapText(
        recognizer: com.google.mlkit.vision.text.TextRecognizer,
        bitmap: Bitmap
    ): String = suspendCancellableCoroutine { cont ->
        val inputImage = InputImage.fromBitmap(bitmap, 0)
        recognizer.process(inputImage)
            .addOnSuccessListener { result ->
                if (cont.isActive) cont.resume(result.text)
            }
            .addOnFailureListener { exc ->
                if (cont.isActive) cont.resumeWithException(exc)
            }
    }
}
