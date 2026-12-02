package com.apreesoarlDoc.docsnap.data.pdf

import java.io.File

enum class PdfErrorType {
    FILE_NOT_FOUND,
    PASSWORD_PROTECTED,
    CORRUPT_OR_UNSUPPORTED,
    OUT_OF_MEMORY,
    IO_ERROR
}

sealed interface PdfOperationResult {
    data class Success(
        val outputFile: File,
        val pageCount: Int,
        val sizeBytes: Long,
        val note: String? = null
    ) : PdfOperationResult

    data class Failure(
        val errorType: PdfErrorType,
        val message: String
    ) : PdfOperationResult
}
