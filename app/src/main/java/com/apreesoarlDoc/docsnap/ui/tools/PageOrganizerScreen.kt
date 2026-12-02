package com.apreesoarlDoc.docsnap.ui.tools

import android.graphics.Bitmap
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.RotateRight
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.CallSplit
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import com.apreesoarlDoc.docsnap.data.model.DocumentSourceType
import com.apreesoarlDoc.docsnap.data.pdf.PageTransformSpec
import com.apreesoarlDoc.docsnap.data.pdf.PdfOperationResult
import com.apreesoarlDoc.docsnap.data.pdf.PdfPageOrganizerEngine
import com.apreesoarlDoc.docsnap.data.repository.DocumentRepository
import com.apreesoarlDoc.docsnap.ui.util.formatFileSize
import com.apreesoarlDoc.docsnap.ui.util.renderPdfPageBitmap
import kotlinx.coroutines.launch
import java.io.File

private data class EditablePageItem(
    val sourcePageIndex: Int,
    val additionalRotationDeg: Int = 0,
    val selectedForExtract: Boolean = false
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PageOrganizerScreen(
    initialDocId: String?,
    documentRepository: DocumentRepository,
    organizerEngine: PdfPageOrganizerEngine,
    checkCanExport: suspend () -> Boolean,
    consumeExportCredit: suspend () -> Unit,
    onRequestUnlockGate: (String) -> Unit,
    onOrganized: (documentId: String) -> Unit,
    onBack: () -> Unit
) {
    val scope = rememberCoroutineScope()
    val docs by documentRepository.documents.collectAsState()
    var activeDocId by remember(initialDocId) { mutableStateOf(initialDocId) }
    val doc = remember(activeDocId, docs) { docs.firstOrNull { it.id == activeDocId } }

    val pageItems = remember { mutableStateListOf<EditablePageItem>() }
    var isSaving by remember { mutableStateOf(false) }
    var errorMessage by remember { mutableStateOf<String?>(null) }

    val importPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri != null) {
            scope.launch {
                val imported = documentRepository.importFromUri(uri, sourceType = DocumentSourceType.IMPORTED)
                if (imported != null) {
                    activeDocId = imported.id
                }
            }
        }
    }

    LaunchedEffect(doc?.id) {
        pageItems.clear()
        val count = doc?.pageCount ?: 0
        for (i in 0 until count) {
            pageItems.add(EditablePageItem(sourcePageIndex = i))
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Edit & Organize Pages") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
                    }
                },
                actions = {
                    OutlinedButton(
                        onClick = { importPicker.launch(arrayOf("application/pdf")) },
                        modifier = Modifier.padding(end = 8.dp)
                    ) {
                        Icon(Icons.Rounded.FolderOpen, contentDescription = null)
                        Text(" Pick PDF")
                    }
                }
            )
        }
    ) { padding ->
        if (doc == null) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding)
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    "Select a PDF to rotate, reorder, delete, or split pages.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                LazyColumn(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(docs, key = { it.id }) { item ->
                        Card(
                            onClick = { activeDocId = item.id },
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.padding(14.dp)) {
                                Text(item.title, style = MaterialTheme.typography.titleMedium)
                                Text(
                                    "${item.pageCount} pages • ${formatFileSize(item.sizeBytes)}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            }
            return@Scaffold
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(
                "${doc.title} • ${pageItems.size} pages remaining",
                style = MaterialTheme.typography.titleMedium
            )

            LazyColumn(
                modifier = Modifier.weight(1f),
                contentPadding = PaddingValues(vertical = 4.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                itemsIndexed(pageItems, key = { _, item -> item.sourcePageIndex }) { index, item ->
                    var thumb by remember(doc.id, item.sourcePageIndex) { mutableStateOf<Bitmap?>(null) }
                    LaunchedEffect(doc.id, item.sourcePageIndex) {
                        thumb = renderPdfPageBitmap(File(doc.filePath), item.sourcePageIndex, maxWidthPx = 240)
                    }

                    Card(shape = RoundedCornerShape(12.dp)) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Checkbox(
                                checked = item.selectedForExtract,
                                onCheckedChange = { checked ->
                                    pageItems[index] = item.copy(selectedForExtract = checked)
                                }
                            )
                            Box(
                                modifier = Modifier
                                    .size(width = 48.dp, height = 64.dp)
                                    .clip(RoundedCornerShape(6.dp))
                                    .background(MaterialTheme.colorScheme.surfaceVariant),
                                contentAlignment = Alignment.Center
                            ) {
                                thumb?.let { bmp ->
                                    Image(
                                        bitmap = bmp.asImageBitmap(),
                                        contentDescription = null,
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier
                                            .fillMaxSize()
                                            .rotate(item.additionalRotationDeg.toFloat())
                                    )
                                }
                            }
                            Spacer(Modifier.width(10.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text("Page ${item.sourcePageIndex + 1}", style = MaterialTheme.typography.titleSmall)
                                if (item.additionalRotationDeg != 0) {
                                    Text(
                                        "Rotated +${item.additionalRotationDeg}°",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                }
                            }
                            IconButton(onClick = {
                                pageItems[index] = item.copy(
                                    additionalRotationDeg = (item.additionalRotationDeg + 90) % 360
                                )
                            }) {
                                Icon(Icons.AutoMirrored.Rounded.RotateRight, contentDescription = "Rotate 90°")
                            }
                            IconButton(
                                enabled = index > 0,
                                onClick = {
                                    val moved = pageItems.removeAt(index)
                                    pageItems.add(index - 1, moved)
                                }
                            ) {
                                Icon(Icons.Rounded.ArrowUpward, contentDescription = "Move Up")
                            }
                            IconButton(
                                enabled = index < pageItems.lastIndex,
                                onClick = {
                                    val moved = pageItems.removeAt(index)
                                    pageItems.add(index + 1, moved)
                                }
                            ) {
                                Icon(Icons.Rounded.ArrowDownward, contentDescription = "Move Down")
                            }
                            IconButton(
                                enabled = pageItems.size > 1,
                                onClick = { pageItems.removeAt(index) }
                            ) {
                                Icon(
                                    Icons.Rounded.DeleteOutline,
                                    contentDescription = "Delete page",
                                    tint = if (pageItems.size > 1) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.outline
                                )
                            }
                        }
                    }
                }
            }

            errorMessage?.let {
                Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
            }

            val selectedPages = pageItems.filter { it.selectedForExtract }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (selectedPages.isNotEmpty()) {
                    OutlinedButton(
                        enabled = !isSaving,
                        onClick = {
                            scope.launch {
                                if (!checkCanExport()) {
                                    onRequestUnlockGate("Daily free limit reached.")
                                    return@launch
                                }
                                isSaving = true
                                errorMessage = null
                                val specs = selectedPages.map {
                                    PageTransformSpec(it.sourcePageIndex, it.additionalRotationDeg)
                                }
                                val outFile = documentRepository.newWorkingPdfFile("split")
                                when (val res = organizerEngine.rebuildPdf(File(doc.filePath), outFile, specs)) {
                                    is PdfOperationResult.Success -> {
                                        val saved = documentRepository.registerFile(
                                            file = res.outputFile,
                                            title = "${doc.title}_extracted",
                                            pageCount = res.pageCount,
                                            sourceType = DocumentSourceType.ORGANIZED
                                        )
                                        consumeExportCredit()
                                        isSaving = false
                                        onOrganized(saved.id)
                                    }
                                    is PdfOperationResult.Failure -> {
                                        isSaving = false
                                        errorMessage = res.message
                                    }
                                }
                            }
                        },
                        modifier = Modifier
                            .weight(1f)
                            .height(52.dp)
                    ) {
                        Icon(Icons.Rounded.CallSplit, contentDescription = null)
                        Text(" Split (${selectedPages.size})")
                    }
                }

                Button(
                    enabled = pageItems.isNotEmpty() && !isSaving,
                    onClick = {
                        scope.launch {
                            if (!checkCanExport()) {
                                onRequestUnlockGate("Daily free limit reached.")
                                return@launch
                            }
                            isSaving = true
                            errorMessage = null
                            val specs = pageItems.map {
                                PageTransformSpec(it.sourcePageIndex, it.additionalRotationDeg)
                            }
                            val outFile = documentRepository.newWorkingPdfFile("organized")
                            when (val res = organizerEngine.rebuildPdf(File(doc.filePath), outFile, specs)) {
                                is PdfOperationResult.Success -> {
                                    val saved = documentRepository.registerFile(
                                        file = res.outputFile,
                                        title = "${doc.title}_edited",
                                        pageCount = res.pageCount,
                                        sourceType = DocumentSourceType.ORGANIZED
                                    )
                                    consumeExportCredit()
                                    isSaving = false
                                    onOrganized(saved.id)
                                }
                                is PdfOperationResult.Failure -> {
                                    isSaving = false
                                    errorMessage = res.message
                                }
                            }
                        }
                    },
                    modifier = Modifier
                        .weight(1.2f)
                        .height(52.dp)
                ) {
                    if (isSaving) {
                        CircularProgressIndicator(color = MaterialTheme.colorScheme.onPrimary, strokeWidth = 2.dp)
                    } else {
                        Icon(Icons.Rounded.Check, contentDescription = null)
                        Text(" Save PDF")
                    }
                }
            }
        }
    }
}
