package com.apreesoarlDoc.docsnap.data.pdf

import com.tom_roush.pdfbox.io.MemoryUsageSetting
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.encryption.AccessPermission
import com.tom_roush.pdfbox.pdmodel.encryption.InvalidPasswordException
import com.tom_roush.pdfbox.pdmodel.encryption.StandardProtectionPolicy
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException

/**
 * Encrypts a PDF with a user password using PdfBox-Android 128-bit standard protection.
 */
class PdfProtectEngine {

    suspend fun protectWithPassword(
        sourcePdf: File,
        outputPdf: File,
        password: String,
        allowPrinting: Boolean = true
    ): PdfOperationResult = withContext(Dispatchers.IO) {
        if (!sourcePdf.exists() || sourcePdf.length() == 0L) {
            return@withContext PdfOperationResult.Failure(
                PdfErrorType.FILE_NOT_FOUND,
                "Source PDF not found."
            )
        }
        val cleanPassword = password.trim()
        if (cleanPassword.length < 4) {
            return@withContext PdfOperationResult.Failure(
                PdfErrorType.CORRUPT_OR_UNSUPPORTED,
                "Password must be at least 4 characters."
            )
        }

        val tempOutput = File(outputPdf.parentFile, "${outputPdf.name}.tmp")
        try {
            outputPdf.parentFile?.mkdirs()

            PDDocument.load(sourcePdf, MemoryUsageSetting.setupTempFileOnly()).use { doc ->
                if (doc.isEncrypted) {
                    return@withContext PdfOperationResult.Failure(
                        PdfErrorType.PASSWORD_PROTECTED,
                        "This PDF is already password-protected."
                    )
                }

                val permissions = AccessPermission().apply {
                    setCanPrint(allowPrinting)
                    setCanModify(false)
                    setCanExtractContent(false)
                }
                val policy = StandardProtectionPolicy(cleanPassword, cleanPassword, permissions).apply {
                    encryptionKeyLength = 128
                }
                doc.protect(policy)
                doc.save(tempOutput)

                val pageCount = doc.numberOfPages
                if (outputPdf.exists()) outputPdf.delete()
                if (!tempOutput.renameTo(outputPdf)) {
                    tempOutput.copyTo(outputPdf, overwrite = true)
                    tempOutput.delete()
                }

                PdfOperationResult.Success(
                    outputFile = outputPdf,
                    pageCount = pageCount,
                    sizeBytes = outputPdf.length()
                )
            }
        } catch (e: InvalidPasswordException) {
            tempOutput.delete()
            PdfOperationResult.Failure(
                PdfErrorType.PASSWORD_PROTECTED,
                "This PDF is already password-protected."
            )
        } catch (e: IOException) {
            tempOutput.delete()
            PdfOperationResult.Failure(
                PdfErrorType.IO_ERROR,
                e.localizedMessage ?: "Failed to lock PDF."
            )
        } catch (e: Exception) {
            tempOutput.delete()
            PdfOperationResult.Failure(
                PdfErrorType.CORRUPT_OR_UNSUPPORTED,
                e.localizedMessage ?: "Could not encrypt PDF."
            )
        }
    }
}
