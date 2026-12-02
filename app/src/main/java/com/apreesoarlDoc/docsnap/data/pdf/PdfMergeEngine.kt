package com.apreesoarlDoc.docsnap.data.pdf

import com.tom_roush.pdfbox.io.MemoryUsageSetting
import com.tom_roush.pdfbox.multipdf.PDFMergerUtility
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.encryption.InvalidPasswordException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException

/**
 * Lossless PDF merger backed by Apache 2.0 PdfBox-Android.
 * Preserves vector text, fonts, and links without rasterizing pages.
 */
class PdfMergeEngine {

    suspend fun merge(
        inputFiles: List<File>,
        outputFile: File
    ): PdfOperationResult = withContext(Dispatchers.IO) {
        if (inputFiles.size < 2) {
            return@withContext PdfOperationResult.Failure(
                PdfErrorType.CORRUPT_OR_UNSUPPORTED,
                "Select at least 2 PDF files to merge."
            )
        }

        for (file in inputFiles) {
            if (!file.exists() || file.length() == 0L) {
                return@withContext PdfOperationResult.Failure(
                    PdfErrorType.FILE_NOT_FOUND,
                    "File missing or empty: ${file.name}"
                )
            }
        }

        val tempOutput = File(outputFile.parentFile, "${outputFile.name}.tmp")
        try {
            outputFile.parentFile?.mkdirs()

            val merger = PDFMergerUtility().apply {
                destinationFileName = tempOutput.absolutePath
            }

            // Pre-validate encrypted/corrupt inputs before starting stream merge
            var expectedPages = 0
            for (file in inputFiles) {
                PDDocument.load(file, MemoryUsageSetting.setupTempFileOnly()).use { doc ->
                    if (doc.isEncrypted) {
                        return@withContext PdfOperationResult.Failure(
                            PdfErrorType.PASSWORD_PROTECTED,
                            "${file.name} is password-protected and cannot be merged."
                        )
                    }
                    expectedPages += doc.numberOfPages
                }
                merger.addSource(file)
            }

            merger.mergeDocuments(MemoryUsageSetting.setupTempFileOnly())

            if (outputFile.exists()) outputFile.delete()
            if (!tempOutput.renameTo(outputFile)) {
                tempOutput.copyTo(outputFile, overwrite = true)
                tempOutput.delete()
            }

            PdfOperationResult.Success(
                outputFile = outputFile,
                pageCount = expectedPages,
                sizeBytes = outputFile.length()
            )
        } catch (e: InvalidPasswordException) {
            tempOutput.delete()
            PdfOperationResult.Failure(
                PdfErrorType.PASSWORD_PROTECTED,
                "One of the selected PDFs is password-protected."
            )
        } catch (e: OutOfMemoryError) {
            tempOutput.delete()
            PdfOperationResult.Failure(
                PdfErrorType.OUT_OF_MEMORY,
                "Not enough memory to merge these PDFs."
            )
        } catch (e: IOException) {
            tempOutput.delete()
            PdfOperationResult.Failure(
                PdfErrorType.IO_ERROR,
                e.localizedMessage ?: "Failed to merge PDFs."
            )
        } catch (e: Exception) {
            tempOutput.delete()
            PdfOperationResult.Failure(
                PdfErrorType.CORRUPT_OR_UNSUPPORTED,
                e.localizedMessage ?: "Unsupported or corrupt PDF."
            )
        }
    }

    suspend fun getPageCount(file: File): Int = withContext(Dispatchers.IO) {
        runCatching {
            PDDocument.load(file, MemoryUsageSetting.setupTempFileOnly()).use { it.numberOfPages }
        }.getOrDefault(0)
    }
}
