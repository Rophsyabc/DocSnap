package com.apreesoarlDoc.docsnap.ui.tools

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.automirrored.rounded.MergeType
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.apreesoarlDoc.docsnap.data.model.DocSnapDocument
import com.apreesoarlDoc.docsnap.data.model.DocumentSourceType
import com.apreesoarlDoc.docsnap.data.pdf.PdfMergeEngine
import com.apreesoarlDoc.docsnap.data.pdf.PdfOperationResult
import com.apreesoarlDoc.docsnap.data.repository.DocumentRepository
import com.apreesoarlDoc.docsnap.ui.util.formatFileSize
import kotlinx.coroutines.launch
import java.io.File

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MergeScreen(
    documentRepository: DocumentRepository,
    mergeEngine: PdfMergeEngine,
    checkCanExport: suspend () -> Boolean,
    consumeExportCredit: suspend () -> Unit,
    onRequestUnlockGate: (String) -> Unit,
    onMerged: (documentId: String) -> Unit,
    onBack: () -> Unit
) {
    val scope = rememberCoroutineScope()
    val libraryDocs by documentRepository.documents.collectAsState()
    val selectedQueue = remember { mutableStateListOf<DocSnapDocument>() }
    var outputTitle by remember { mutableStateOf("Merged_${System.currentTimeMillis() / 1000}") }
    var isMerging by remember { mutableStateOf(false) }
    var errorMessage by remember { mutableStateOf<String?>(null) }

    val importPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenMultipleDocuments()
    ) { uris: List<Uri> ->
        if (uris.isNotEmpty()) {
            scope.launch {
                for (uri in uris) {
                    val imported = documentRepository.importFromUri(uri, sourceType = DocumentSourceType.IMPORTED)
                    if (imported != null && selectedQueue.none { it.id == imported.id }) {
                        selectedQueue.add(imported)
                    }
                }
            }
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Merge PDFs") },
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
                        Icon(Icons.Rounded.Add, contentDescription = null)
                        Text("Import")
                    }
                }
            )
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            OutlinedTextField(
                value = outputTitle,
                onValueChange = { outputTitle = it },
                label = { Text("Merged PDF Name") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )

            Text(
                text = "Merge Order (${selectedQueue.size} selected • ${selectedQueue.sumOf { it.pageCount }} pages)",
                style = MaterialTheme.typography.titleMedium
            )

            LazyColumn(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                itemsIndexed(selectedQueue, key = { _, item -> "q_${item.id}" }) { index, doc ->
                    Card(shape = RoundedCornerShape(12.dp)) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "${index + 1}.",
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.padding(end = 10.dp)
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(doc.title, maxLines = 1, style = MaterialTheme.typography.bodyLarge)
                                Text(
                                    "${doc.pageCount} pages • ${formatFileSize(doc.sizeBytes)}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            IconButton(
                                enabled = index > 0,
                                onClick = {
                                    val item = selectedQueue.removeAt(index)
                                    selectedQueue.add(index - 1, item)
                                }
                            ) {
                                Icon(Icons.Rounded.ArrowUpward, contentDescription = "Move Up")
                            }
                            IconButton(
                                enabled = index < selectedQueue.lastIndex,
                                onClick = {
                                    val item = selectedQueue.removeAt(index)
                                    selectedQueue.add(index + 1, item)
                                }
                            ) {
                                Icon(Icons.Rounded.ArrowDownward, contentDescription = "Move Down")
                            }
                            IconButton(onClick = { selectedQueue.removeAt(index) }) {
                                Icon(Icons.Rounded.Close, contentDescription = "Remove")
                            }
                        }
                    }
                }

                if (libraryDocs.isNotEmpty()) {
                    item {
                        Spacer(Modifier.height(8.dp))
                        Text("Pick from DocSnap Library", style = MaterialTheme.typography.titleMedium)
                    }
                    itemsIndexed(libraryDocs, key = { _, item -> "lib_${item.id}" }) { _, doc ->
                        val isChecked = selectedQueue.any { it.id == doc.id }
                        Card(
                            onClick = {
                                if (isChecked) {
                                    selectedQueue.removeAll { it.id == doc.id }
                                } else {
                                    selectedQueue.add(doc)
                                }
                            },
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Checkbox(
                                    checked = isChecked,
                                    onCheckedChange = { checked ->
                                        if (checked && !isChecked) selectedQueue.add(doc)
                                        if (!checked) selectedQueue.removeAll { it.id == doc.id }
                                    }
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(doc.title, maxLines = 1)
                                    Text(
                                        "${doc.pageCount} pages • ${formatFileSize(doc.sizeBytes)}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    }
                }
            }

            errorMessage?.let { msg ->
                Text(msg, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium)
            }

            Button(
                onClick = {
                    scope.launch {
                        if (!checkCanExport()) {
                            onRequestUnlockGate("Daily free merge/export limit reached.")
                            return@launch
                        }
                        isMerging = true
                        errorMessage = null
                        val outFile = documentRepository.newWorkingPdfFile("merged")
                        val inputs = selectedQueue.map { File(it.filePath) }
                        when (val result = mergeEngine.merge(inputs, outFile)) {
                            is PdfOperationResult.Success -> {
                                val saved = documentRepository.registerFile(
                                    file = result.outputFile,
                                    title = outputTitle,
                                    pageCount = result.pageCount,
                                    sourceType = DocumentSourceType.MERGED
                                )
                                consumeExportCredit()
                                isMerging = false
                                onMerged(saved.id)
                            }
                            is PdfOperationResult.Failure -> {
                                isMerging = false
                                errorMessage = result.message
                            }
                        }
                    }
                },
                enabled = selectedQueue.size >= 2 && !isMerging,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp)
            ) {
                if (isMerging) {
                    CircularProgressIndicator(
                        color = MaterialTheme.colorScheme.onPrimary,
                        strokeWidth = 2.dp
                    )
                } else {
                    Icon(Icons.AutoMirrored.Rounded.MergeType, contentDescription = null)
                    Text("  Merge ${selectedQueue.size} PDFs Losslessly")
                }
            }
        }
    }
}
