package com.apreesoarlDoc.docsnap.data.model

enum class DocumentSourceType(val badgeLabel: String) {
    SCAN("Scanned"),
    ID_CARD("ID Card A4"),
    MERGED("Merged"),
    COMPRESSED("Compressed"),
    SIGNED("Signed & Filled"),
    ORGANIZED("Organized"),
    PROTECTED("Locked PDF"),
    IMPORTED("Imported")
}

data class DocSnapDocument(
    val id: String,
    val title: String,
    val filePath: String,
    val thumbnailPath: String?,
    val pageCount: Int,
    val sizeBytes: Long,
    val createdAtMillis: Long,
    val sourceType: DocumentSourceType
)
