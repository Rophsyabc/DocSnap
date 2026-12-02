package com.apreesoarlDoc.docsnap.data.repository

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.ParcelFileDescriptor
import android.provider.MediaStore
import android.provider.OpenableColumns
import androidx.core.content.FileProvider
import com.apreesoarlDoc.docsnap.data.model.DocSnapDocument
import com.apreesoarlDoc.docsnap.data.model.DocumentSourceType
import com.apreesoarlDoc.docsnap.data.pdf.PdfMergeEngine
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.util.UUID
import kotlin.math.roundToInt

/**
 * Manages persisted PDF documents inside app-private storage (`filesDir/documents/`),
 * generates first-page thumbnails, and exports to Downloads/Share sheets.
 */
class DocumentRepository(
    private val context: Context,
    private val mergeEngine: PdfMergeEngine
) {
    private val docsDir = File(context.filesDir, "documents").apply { mkdirs() }
    private val thumbsDir = File(context.filesDir, "thumbnails").apply { mkdirs() }
    private val indexFile = File(context.filesDir, "documents_index.json")
    private val indexMutex = Mutex()

    private val _documents = MutableStateFlow<List<DocSnapDocument>>(emptyList())
    val documents: StateFlow<List<DocSnapDocument>> = _documents.asStateFlow()

    suspend fun loadDocuments() = withContext(Dispatchers.IO) {
        indexMutex.withLock {
            _documents.value = readIndexFromDisk()
                .filter { File(it.filePath).exists() }
                .sortedByDescending { it.createdAtMillis }
        }
    }

    fun newWorkingPdfFile(prefix: String = "DocSnap"): File {
        val safeName = "${prefix}_${System.currentTimeMillis()}_${UUID.randomUUID().toString().take(6)}.pdf"
        return File(docsDir, safeName)
    }

    suspend fun importFromUri(
        uri: Uri,
        suggestedTitle: String? = null,
        sourceType: DocumentSourceType = DocumentSourceType.IMPORTED,
        knownPageCount: Int? = null
    ): DocSnapDocument? = withContext(Dispatchers.IO) {
        val targetFile = newWorkingPdfFile(sourceType.name.lowercase())
        try {
            context.contentResolver.openInputStream(uri)?.use { input ->
                FileOutputStream(targetFile).use { output ->
                    input.copyTo(output)
                }
            } ?: return@withContext null

            if (!targetFile.exists() || targetFile.length() == 0L) {
                targetFile.delete()
                return@withContext null
            }

            val resolvedTitle = suggestedTitle
                ?: resolveDisplayName(uri)?.removeSuffix(".pdf")
                ?: "Scan_${System.currentTimeMillis() / 1000}"

            val pageCount = knownPageCount ?: mergeEngine.getPageCount(targetFile).coerceAtLeast(1)
            registerFile(
                file = targetFile,
                title = resolvedTitle,
                pageCount = pageCount,
                sourceType = sourceType
            )
        } catch (_: Exception) {
            targetFile.delete()
            null
        }
    }

    suspend fun registerFile(
        file: File,
        title: String,
        pageCount: Int,
        sourceType: DocumentSourceType
    ): DocSnapDocument = withContext(Dispatchers.IO) {
        val id = UUID.randomUUID().toString()
        val thumbFile = renderFirstPageThumbnail(file, id)
        val doc = DocSnapDocument(
            id = id,
            title = title.trim().ifBlank { "Untitled Document" },
            filePath = file.absolutePath,
            thumbnailPath = thumbFile?.absolutePath,
            pageCount = pageCount.coerceAtLeast(1),
            sizeBytes = file.length(),
            createdAtMillis = System.currentTimeMillis(),
            sourceType = sourceType
        )
        indexMutex.withLock {
            val updated = listOf(doc) + readIndexFromDisk().filterNot { it.id == id }
            writeIndexToDisk(updated)
            _documents.value = updated.sortedByDescending { it.createdAtMillis }
        }
        doc
    }

    suspend fun renameDocument(id: String, newTitle: String) = withContext(Dispatchers.IO) {
        val clean = newTitle.trim()
        if (clean.isBlank()) return@withContext
        indexMutex.withLock {
            val updated = readIndexFromDisk().map { doc ->
                if (doc.id == id) doc.copy(title = clean) else doc
            }
            writeIndexToDisk(updated)
            _documents.value = updated.sortedByDescending { it.createdAtMillis }
        }
    }

    suspend fun deleteDocument(id: String) = withContext(Dispatchers.IO) {
        indexMutex.withLock {
            val current = readIndexFromDisk()
            val target = current.firstOrNull { it.id == id }
            if (target != null) {
                File(target.filePath).delete()
                target.thumbnailPath?.let { File(it).delete() }
            }
            val updated = current.filterNot { it.id == id }
            writeIndexToDisk(updated)
            _documents.value = updated.sortedByDescending { it.createdAtMillis }
        }
    }

    fun getDocumentById(id: String): DocSnapDocument? =
        _documents.value.firstOrNull { it.id == id }

    fun createShareIntent(doc: DocSnapDocument): Intent {
        val file = File(doc.filePath)
        val contentUri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            file
        )
        return Intent(Intent.ACTION_SEND).apply {
            type = "application/pdf"
            putExtra(Intent.EXTRA_STREAM, contentUri)
            putExtra(Intent.EXTRA_SUBJECT, "${doc.title}.pdf")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
    }

    suspend fun saveToDownloads(doc: DocSnapDocument): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val source = File(doc.filePath)
            if (!source.exists()) throw IOException("Document file not found.")
            val sanitizedTitle = doc.title.replace(Regex("[^a-zA-Z0-9._ -]"), "_").trim()
            val fileName = "$sanitizedTitle.pdf"

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val values = ContentValues().apply {
                    put(MediaStore.Downloads.DISPLAY_NAME, fileName)
                    put(MediaStore.Downloads.MIME_TYPE, "application/pdf")
                    put(MediaStore.Downloads.RELATIVE_PATH, "${Environment.DIRECTORY_DOWNLOADS}/DocSnap")
                    put(MediaStore.Downloads.IS_PENDING, 1)
                }
                val resolver = context.contentResolver
                val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                    ?: throw IOException("Unable to create file in Downloads.")
                resolver.openOutputStream(uri)?.use { out ->
                    source.inputStream().use { input -> input.copyTo(out) }
                } ?: throw IOException("Unable to write to Downloads.")

                values.clear()
                values.put(MediaStore.Downloads.IS_PENDING, 0)
                resolver.update(uri, values, null, null)
                "Downloads/DocSnap/$fileName"
            } else {
                @Suppress("DEPRECATION")
                val downloadsDir = File(
                    Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS),
                    "DocSnap"
                ).apply { mkdirs() }
                val dest = File(downloadsDir, fileName)
                source.copyTo(dest, overwrite = true)
                dest.absolutePath
            }
        }
    }

    suspend fun saveTextToDownloads(title: String, content: String): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val sanitizedTitle = title.replace(Regex("[^a-zA-Z0-9._ -]"), "_").trim().ifBlank { "DocSnap_OCR" }
            val fileName = "$sanitizedTitle.txt"
            val bytes = content.toByteArray(Charsets.UTF_8)

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val values = ContentValues().apply {
                    put(MediaStore.Downloads.DISPLAY_NAME, fileName)
                    put(MediaStore.Downloads.MIME_TYPE, "text/plain")
                    put(MediaStore.Downloads.RELATIVE_PATH, "${Environment.DIRECTORY_DOWNLOADS}/DocSnap")
                    put(MediaStore.Downloads.IS_PENDING, 1)
                }
                val resolver = context.contentResolver
                val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                    ?: throw IOException("Unable to create text file in Downloads.")
                resolver.openOutputStream(uri)?.use { out ->
                    out.write(bytes)
                } ?: throw IOException("Unable to write text file.")

                values.clear()
                values.put(MediaStore.Downloads.IS_PENDING, 0)
                resolver.update(uri, values, null, null)
                "Downloads/DocSnap/$fileName"
            } else {
                @Suppress("DEPRECATION")
                val downloadsDir = File(
                    Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS),
                    "DocSnap"
                ).apply { mkdirs() }
                val dest = File(downloadsDir, fileName)
                dest.writeBytes(bytes)
                dest.absolutePath
            }
        }
    }

    private fun renderFirstPageThumbnail(pdfFile: File, id: String): File? {
        return try {
            ParcelFileDescriptor.open(pdfFile, ParcelFileDescriptor.MODE_READ_ONLY).use { pfd ->
                PdfRenderer(pfd).use { renderer ->
                    if (renderer.pageCount <= 0) return null
                    renderer.openPage(0).use { page ->
                        val targetW = 240
                        val aspect = page.height.toFloat() / page.width.toFloat().coerceAtLeast(1f)
                        val targetH = (targetW * aspect).roundToInt().coerceIn(120, 420)
                        val bitmap = Bitmap.createBitmap(targetW, targetH, Bitmap.Config.ARGB_8888)
                        try {
                            Canvas(bitmap).drawColor(Color.WHITE)
                            page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                            val thumbFile = File(thumbsDir, "$id.jpg")
                            FileOutputStream(thumbFile).use { out ->
                                bitmap.compress(Bitmap.CompressFormat.JPEG, 80, out)
                            }
                            thumbFile
                        } finally {
                            bitmap.recycle()
                        }
                    }
                }
            }
        } catch (_: Exception) {
            null
        }
    }

    private fun resolveDisplayName(uri: Uri): String? {
        return context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
            ?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (idx >= 0) cursor.getString(idx) else null
                } else null
            }
    }

    private fun readIndexFromDisk(): List<DocSnapDocument> {
        if (!indexFile.exists()) return emptyList()
        return runCatching {
            val array = JSONArray(indexFile.readText())
            buildList {
                for (i in 0 until array.length()) {
                    val obj = array.getJSONObject(i)
                    add(
                        DocSnapDocument(
                            id = obj.getString("id"),
                            title = obj.getString("title"),
                            filePath = obj.getString("filePath"),
                            thumbnailPath = obj.optString("thumbnailPath").takeIf { it.isNotBlank() },
                            pageCount = obj.getInt("pageCount"),
                            sizeBytes = obj.getLong("sizeBytes"),
                            createdAtMillis = obj.getLong("createdAtMillis"),
                            sourceType = runCatching {
                                DocumentSourceType.valueOf(obj.getString("sourceType"))
                            }.getOrDefault(DocumentSourceType.SCAN)
                        )
                    )
                }
            }
        }.getOrDefault(emptyList())
    }

    private fun writeIndexToDisk(docs: List<DocSnapDocument>) {
        val array = JSONArray()
        for (doc in docs) {
            array.put(
                JSONObject().apply {
                    put("id", doc.id)
                    put("title", doc.title)
                    put("filePath", doc.filePath)
                    put("thumbnailPath", doc.thumbnailPath ?: "")
                    put("pageCount", doc.pageCount)
                    put("sizeBytes", doc.sizeBytes)
                    put("createdAtMillis", doc.createdAtMillis)
                    put("sourceType", doc.sourceType.name)
                }
            )
        }
        val tmp = File(indexFile.parentFile, "${indexFile.name}.tmp")
        tmp.writeText(array.toString())
        if (!tmp.renameTo(indexFile)) {
            tmp.copyTo(indexFile, overwrite = true)
            tmp.delete()
        }
    }
}
