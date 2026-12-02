package com.apreesoarlDoc.docsnap.data.pdf

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import com.tom_roush.pdfbox.pdmodel.graphics.image.JPEGFactory
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import kotlin.math.max
import kotlin.math.roundToInt

enum class CompressionPreset(
    val label: String,
    val description: String,
    val targetDpi: Float,
    val maxEdgePx: Int,
    val jpegQuality: Float,
    val requiresUnlock: Boolean
) {
    LOW(
        label = "High Quality",
        description = "Crisp text & diagrams (~150 DPI)",
        targetDpi = 150f,
        maxEdgePx = 2200,
        jpegQuality = 0.78f,
        requiresUnlock = false
    ),
    MEDIUM(
        label = "Balanced",
        description = "Ideal for email & portals (~110 DPI)",
        targetDpi = 110f,
        maxEdgePx = 1650,
        jpegQuality = 0.58f,
        requiresUnlock = true
    ),
    HIGH(
        label = "Max Compression",
        description = "Smallest file size (<1 MB target, ~72 DPI)",
        targetDpi = 72f,
        maxEdgePx = 1150,
        jpegQuality = 0.38f,
        requiresUnlock = true
    )
}

/**
 * Compresses image-heavy and scanned PDFs page-by-page with bounded bitmap memory
 * and direct DCT/JPEG stream embedding via PdfBox-Android.
 */
class PdfCompressEngine {

    suspend fun compress(
        inputFile: File,
        outputFile: File,
        preset: CompressionPreset
    ): PdfOperationResult = withContext(Dispatchers.IO) {
        if (!inputFile.exists() || inputFile.length() == 0L) {
            return@withContext PdfOperationResult.Failure(
                PdfErrorType.FILE_NOT_FOUND,
                "Source PDF does not exist."
            )
        }

        val tempOutput = File(outputFile.parentFile, "${outputFile.name}.tmp")
        try {
            outputFile.parentFile?.mkdirs()

            ParcelFileDescriptor.open(inputFile, ParcelFileDescriptor.MODE_READ_ONLY).use { pfd ->
                PdfRenderer(pfd).use { renderer ->
                    val pageCount = renderer.pageCount
                    if (pageCount == 0) {
                        return@withContext PdfOperationResult.Failure(
                            PdfErrorType.CORRUPT_OR_UNSUPPORTED,
                            "PDF contains no pages."
                        )
                    }

                    PDDocument().use { outDoc ->
                        for (index in 0 until pageCount) {
                            renderer.openPage(index).use { page ->
                                val pageWidthPts = page.width.toFloat().coerceAtLeast(1f)
                                val pageHeightPts = page.height.toFloat().coerceAtLeast(1f)

                                val scale = computeRenderScale(
                                    pageWidthPts = pageWidthPts,
                                    pageHeightPts = pageHeightPts,
                                    targetDpi = preset.targetDpi,
                                    maxEdgePx = preset.maxEdgePx
                                )

                                val bitmapWidth = (pageWidthPts * scale).roundToInt().coerceAtLeast(1)
                                val bitmapHeight = (pageHeightPts * scale).roundToInt().coerceAtLeast(1)

                                val bitmap = Bitmap.createBitmap(
                                    bitmapWidth,
                                    bitmapHeight,
                                    Bitmap.Config.ARGB_8888
                                )
                                try {
                                    // Fill white background so transparent PDF pages don't turn black in JPEG
                                    Canvas(bitmap).drawColor(Color.WHITE)
                                    page.render(
                                        bitmap,
                                        null,
                                        null,
                                        PdfRenderer.Page.RENDER_MODE_FOR_PRINT
                                    )

                                    val pdPage = PDPage(PDRectangle(pageWidthPts, pageHeightPts))
                                    outDoc.addPage(pdPage)

                                    val jpegImage = JPEGFactory.createFromImage(
                                        outDoc,
                                        bitmap,
                                        preset.jpegQuality
                                    )
                                    PDPageContentStream(outDoc, pdPage).use { stream ->
                                        stream.drawImage(
                                            jpegImage,
                                            0f,
                                            0f,
                                            pageWidthPts,
                                            pageHeightPts
                                        )
                                    }
                                } finally {
                                    bitmap.recycle()
                                }
                            }
                        }
                        outDoc.save(tempOutput)
                    }

                    val inputBytes = inputFile.length()
                    val compressedBytes = tempOutput.length()
                    val note = if (compressedBytes >= inputBytes) {
                        "This PDF is already compact (likely text-based). Original size was smaller."
                    } else {
                        null
                    }

                    if (outputFile.exists()) outputFile.delete()
                    if (!tempOutput.renameTo(outputFile)) {
                        tempOutput.copyTo(outputFile, overwrite = true)
                        tempOutput.delete()
                    }

                    PdfOperationResult.Success(
                        outputFile = outputFile,
                        pageCount = pageCount,
                        sizeBytes = outputFile.length(),
                        note = note
                    )
                }
            }
        } catch (e: SecurityException) {
            tempOutput.delete()
            PdfOperationResult.Failure(
                PdfErrorType.PASSWORD_PROTECTED,
                "Password-protected PDFs cannot be compressed."
            )
        } catch (e: OutOfMemoryError) {
            tempOutput.delete()
            PdfOperationResult.Failure(
                PdfErrorType.OUT_OF_MEMORY,
                "PDF page resolution exceeded available device memory."
            )
        } catch (e: IOException) {
            tempOutput.delete()
            PdfOperationResult.Failure(
                PdfErrorType.IO_ERROR,
                e.localizedMessage ?: "Failed to compress PDF."
            )
        } catch (e: Exception) {
            tempOutput.delete()
            PdfOperationResult.Failure(
                PdfErrorType.CORRUPT_OR_UNSUPPORTED,
                e.localizedMessage ?: "Could not process this PDF."
            )
        }
    }

    companion object {
        internal fun computeRenderScale(
            pageWidthPts: Float,
            pageHeightPts: Float,
            targetDpi: Float,
            maxEdgePx: Int
        ): Float {
            val baseScale = targetDpi / 72f
            val longestPts = max(pageWidthPts, pageHeightPts).coerceAtLeast(1f)
            val maxAllowedScale = maxEdgePx.toFloat() / longestPts
            return minOf(baseScale, maxAllowedScale).coerceAtLeast(0.25f)
        }
    }
}
