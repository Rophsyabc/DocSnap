package com.apreesoarlDoc.docsnap.data.pdf

import com.tom_roush.pdfbox.io.MemoryUsageSetting
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.encryption.InvalidPasswordException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException

data class PageTransformSpec(
    /** 0-based page index in the source PDF */
    val sourcePageIndex: Int,
    /** Additional clockwise rotation in degrees (0, 90, 180, 270) */
    val additionalRotationDeg: Int = 0
)

/**
 * Losslessly reorders, rotates, deletes, or extracts/splits PDF pages via PdfBox-Android.
 */
class PdfPageOrganizerEngine {

    suspend fun rebuildPdf(
        sourcePdf: File,
        outputPdf: File,
        keptPagesInOrder: List<PageTransformSpec>
    ): PdfOperationResult = withContext(Dispatchers.IO) {
        if (!sourcePdf.exists() || sourcePdf.length() == 0L) {
            return@withContext PdfOperationResult.Failure(
                PdfErrorType.FILE_NOT_FOUND,
                "Source PDF not found."
            )
        }
        if (keptPagesInOrder.isEmpty()) {
            return@withContext PdfOperationResult.Failure(
                PdfErrorType.CORRUPT_OR_UNSUPPORTED,
                "At least 1 page must remain in the PDF."
            )
        }

        val tempOutput = File(outputPdf.parentFile, "${outputPdf.name}.tmp")
        try {
            outputPdf.parentFile?.mkdirs()

            PDDocument.load(sourcePdf, MemoryUsageSetting.setupTempFileOnly()).use { srcDoc ->
                if (srcDoc.isEncrypted) {
                    return@withContext PdfOperationResult.Failure(
                        PdfErrorType.PASSWORD_PROTECTED,
                        "Password-protected PDFs cannot be reorganized."
                    )
                }

                val total = srcDoc.numberOfPages
                PDDocument(MemoryUsageSetting.setupTempFileOnly()).use { outDoc ->
                    for (spec in keptPagesInOrder) {
                        if (spec.sourcePageIndex !in 0 until total) continue
                        val srcPage = srcDoc.getPage(spec.sourcePageIndex)
                        val imported = outDoc.importPage(srcPage)
                        val normalizedRotation = normalizeRotation(srcPage.rotation + spec.additionalRotationDeg)
                        imported.rotation = normalizedRotation
                    }
                    if (outDoc.numberOfPages == 0) {
                        return@withContext PdfOperationResult.Failure(
                            PdfErrorType.CORRUPT_OR_UNSUPPORTED,
                            "No valid pages selected."
                        )
                    }
                    outDoc.save(tempOutput)
                    val outCount = outDoc.numberOfPages

                    if (outputPdf.exists()) outputPdf.delete()
                    if (!tempOutput.renameTo(outputPdf)) {
                        tempOutput.copyTo(outputPdf, overwrite = true)
                        tempOutput.delete()
                    }

                    PdfOperationResult.Success(
                        outputFile = outputPdf,
                        pageCount = outCount,
                        sizeBytes = outputPdf.length()
                    )
                }
            }
        } catch (e: InvalidPasswordException) {
            tempOutput.delete()
            PdfOperationResult.Failure(
                PdfErrorType.PASSWORD_PROTECTED,
                "Password-protected PDFs cannot be reorganized."
            )
        } catch (e: IOException) {
            tempOutput.delete()
            PdfOperationResult.Failure(
                PdfErrorType.IO_ERROR,
                e.localizedMessage ?: "Failed to organize PDF pages."
            )
        } catch (e: Exception) {
            tempOutput.delete()
            PdfOperationResult.Failure(
                PdfErrorType.CORRUPT_OR_UNSUPPORTED,
                e.localizedMessage ?: "Could not organize PDF pages."
            )
        }
    }

    companion object {
        internal fun normalizeRotation(degrees: Int): Int {
            val mod = ((degrees % 360) + 360) % 360
            return when {
                mod < 45 || mod >= 315 -> 0
                mod < 135 -> 90
                mod < 225 -> 180
                else -> 270
            }
        }
    }
}
