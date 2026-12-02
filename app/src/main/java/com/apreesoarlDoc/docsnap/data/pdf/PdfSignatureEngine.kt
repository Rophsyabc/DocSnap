package com.apreesoarlDoc.docsnap.data.pdf

import android.graphics.Bitmap
import com.tom_roush.pdfbox.io.MemoryUsageSetting
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.encryption.InvalidPasswordException
import com.tom_roush.pdfbox.pdmodel.font.PDType1Font
import com.tom_roush.pdfbox.pdmodel.graphics.image.LosslessFactory
import com.tom_roush.pdfbox.util.Matrix
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.util.UUID

enum class FillInkColor(val label: String, val r: Int, val g: Int, val b: Int) {
    BLACK("Black", 15, 23, 42),
    NAVY("Blue Ink", 15, 76, 129)
}

sealed interface FillElement {
    val id: String
    val pageIndex: Int
    /** Normalized 0f..1f from left edge of visual page */
    val normX: Float
    /** Normalized 0f..1f from top edge of visual page */
    val normY: Float
    /** Normalized width relative to visual page width */
    val normWidth: Float

    data class SignatureStamp(
        override val id: String = UUID.randomUUID().toString(),
        override val pageIndex: Int,
        override val normX: Float,
        override val normY: Float,
        override val normWidth: Float,
        val bitmap: Bitmap
    ) : FillElement

    data class TextStamp(
        override val id: String = UUID.randomUUID().toString(),
        override val pageIndex: Int,
        override val normX: Float,
        override val normY: Float,
        override val normWidth: Float = 0.35f,
        val text: String,
        val fontSizePt: Float = 14f,
        val color: FillInkColor = FillInkColor.BLACK
    ) : FillElement

    data class CheckmarkStamp(
        override val id: String = UUID.randomUUID().toString(),
        override val pageIndex: Int,
        override val normX: Float,
        override val normY: Float,
        override val normWidth: Float = 0.06f,
        val color: FillInkColor = FillInkColor.BLACK
    ) : FillElement

    data class WhiteoutBox(
        override val id: String = UUID.randomUUID().toString(),
        override val pageIndex: Int,
        override val normX: Float,
        override val normY: Float,
        override val normWidth: Float = 0.28f,
        val normHeight: Float = 0.045f
    ) : FillElement
}

/**
 * Stamps signatures, typed text, dates, checkmarks, and whiteout cover boxes
 * across PDF pages using AppendMode.APPEND so original vector text remains sharp.
 */
class PdfSignatureEngine {

    suspend fun applyFillElements(
        sourcePdf: File,
        outputPdf: File,
        elements: List<FillElement>
    ): PdfOperationResult = withContext(Dispatchers.IO) {
        if (!sourcePdf.exists() || sourcePdf.length() == 0L) {
            return@withContext PdfOperationResult.Failure(
                PdfErrorType.FILE_NOT_FOUND,
                "Source PDF not found."
            )
        }
        if (elements.isEmpty()) {
            return@withContext PdfOperationResult.Failure(
                PdfErrorType.CORRUPT_OR_UNSUPPORTED,
                "Place at least one signature, text, checkmark, or whiteout box first."
            )
        }

        val tempOutput = File(outputPdf.parentFile, "${outputPdf.name}.tmp")
        try {
            outputPdf.parentFile?.mkdirs()

            PDDocument.load(sourcePdf, MemoryUsageSetting.setupTempFileOnly()).use { doc ->
                if (doc.isEncrypted) {
                    return@withContext PdfOperationResult.Failure(
                        PdfErrorType.PASSWORD_PROTECTED,
                        "Password-protected PDFs cannot be modified."
                    )
                }

                val grouped = elements.groupBy {
                    it.pageIndex.coerceIn(0, (doc.numberOfPages - 1).coerceAtLeast(0))
                }

                for ((pageIndex, pageElements) in grouped) {
                    val page = doc.getPage(pageIndex)
                    val cropBox = page.cropBox
                    val rotation = ((page.rotation % 360) + 360) % 360
                    val visualW = if (rotation == 90 || rotation == 270) cropBox.height else cropBox.width
                    val visualH = if (rotation == 90 || rotation == 270) cropBox.width else cropBox.height

                    PDPageContentStream(
                        doc,
                        page,
                        PDPageContentStream.AppendMode.APPEND,
                        true,
                        true
                    ).use { stream ->
                        // Align stream coordinate system to upright visual page space (0..visualW, 0..visualH)
                        stream.saveGraphicsState()
                        when (rotation) {
                            90 -> stream.transform(Matrix(0f, 1f, -1f, 0f, cropBox.upperRightX, cropBox.lowerLeftY))
                            180 -> stream.transform(Matrix(-1f, 0f, 0f, -1f, cropBox.upperRightX, cropBox.upperRightY))
                            270 -> stream.transform(Matrix(0f, -1f, 1f, 0f, cropBox.lowerLeftX, cropBox.upperRightY))
                            else -> stream.transform(Matrix(1f, 0f, 0f, 1f, cropBox.lowerLeftX, cropBox.lowerLeftY))
                        }

                        // Draw whiteout boxes first so typed text/signatures placed over them stay visible
                        val ordered = pageElements.sortedBy { if (it is FillElement.WhiteoutBox) 0 else 1 }
                        for (element in ordered) {
                            when (element) {
                                is FillElement.WhiteoutBox -> {
                                    val boxW = (element.normWidth.coerceIn(0.05f, 0.95f)) * visualW
                                    val boxH = (element.normHeight.coerceIn(0.02f, 0.50f)) * visualH
                                    val x = (element.normX.coerceIn(0f, 1f) * visualW).coerceAtMost(visualW - boxW)
                                    val y = (visualH - element.normY.coerceIn(0f, 1f) * visualH - boxH)
                                        .coerceIn(0f, visualH - boxH)
                                    stream.setNonStrokingColor(255, 255, 255)
                                    stream.addRect(x, y, boxW, boxH)
                                    stream.fill()
                                }

                                is FillElement.SignatureStamp -> {
                                    val aspect = element.bitmap.height.toFloat() /
                                        element.bitmap.width.toFloat().coerceAtLeast(1f)
                                    val drawW = (element.normWidth.coerceIn(0.08f, 0.85f)) * visualW
                                    val drawH = drawW * aspect
                                    val x = (element.normX.coerceIn(0f, 1f) * visualW).coerceAtMost(visualW - drawW)
                                    val y = (visualH - element.normY.coerceIn(0f, 1f) * visualH - drawH)
                                        .coerceIn(0f, visualH - drawH)
                                    val pdImage = LosslessFactory.createFromImage(doc, element.bitmap)
                                    stream.drawImage(pdImage, x, y, drawW, drawH)
                                }

                                is FillElement.TextStamp -> {
                                    val safeText = sanitizePdfText(element.text)
                                    if (safeText.isNotEmpty()) {
                                        val fontSize = element.fontSizePt.coerceIn(8f, 42f)
                                        val x = (element.normX.coerceIn(0f, 0.95f) * visualW)
                                        val y = (visualH - element.normY.coerceIn(0f, 1f) * visualH - fontSize)
                                            .coerceIn(4f, visualH - fontSize)
                                        stream.beginText()
                                        stream.setFont(PDType1Font.HELVETICA_BOLD, fontSize)
                                        stream.setNonStrokingColor(element.color.r, element.color.g, element.color.b)
                                        stream.newLineAtOffset(x, y)
                                        stream.showText(safeText)
                                        stream.endText()
                                    }
                                }

                                is FillElement.CheckmarkStamp -> {
                                    val size = (element.normWidth.coerceIn(0.03f, 0.20f)) * visualW
                                    val x = (element.normX.coerceIn(0f, 1f) * visualW).coerceAtMost(visualW - size)
                                    val y = (visualH - element.normY.coerceIn(0f, 1f) * visualH - size)
                                        .coerceIn(0f, visualH - size)
                                    // Draw crisp vector checkmark
                                    stream.setStrokingColor(element.color.r, element.color.g, element.color.b)
                                    stream.setLineWidth((size * 0.14f).coerceAtLeast(1.5f))
                                    stream.setLineCapStyle(1)
                                    stream.setLineJoinStyle(1)
                                    stream.moveTo(x + size * 0.15f, y + size * 0.48f)
                                    stream.lineTo(x + size * 0.42f, y + size * 0.20f)
                                    stream.lineTo(x + size * 0.88f, y + size * 0.82f)
                                    stream.stroke()
                                }
                            }
                        }

                        stream.restoreGraphicsState()
                    }
                }

                doc.save(tempOutput)
                val pages = doc.numberOfPages

                if (outputPdf.exists()) outputPdf.delete()
                if (!tempOutput.renameTo(outputPdf)) {
                    tempOutput.copyTo(outputPdf, overwrite = true)
                    tempOutput.delete()
                }

                PdfOperationResult.Success(
                    outputFile = outputPdf,
                    pageCount = pages,
                    sizeBytes = outputPdf.length()
                )
            }
        } catch (e: InvalidPasswordException) {
            tempOutput.delete()
            PdfOperationResult.Failure(
                PdfErrorType.PASSWORD_PROTECTED,
                "Password-protected PDFs cannot be modified."
            )
        } catch (e: IOException) {
            tempOutput.delete()
            PdfOperationResult.Failure(
                PdfErrorType.IO_ERROR,
                e.localizedMessage ?: "Failed to save filled PDF."
            )
        } catch (e: Exception) {
            tempOutput.delete()
            PdfOperationResult.Failure(
                PdfErrorType.CORRUPT_OR_UNSUPPORTED,
                e.localizedMessage ?: "Could not update PDF."
            )
        }
    }

    private fun sanitizePdfText(input: String): String {
        // PDType1Font.HELVETICA supports WinAnsiEncoding; replace unsupported control/emoji chars safely.
        return input.replace("\n", " ")
            .map { ch -> if (ch.code in 32..255) ch else '?' }
            .joinToString("")
            .trim()
    }
}
