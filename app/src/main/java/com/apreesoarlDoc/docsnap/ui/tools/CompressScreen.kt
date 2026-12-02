package com.apreesoarlDoc.docsnap.ui.tools

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Compress
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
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
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.apreesoarlDoc.docsnap.data.model.DocSnapDocument
import com.apreesoarlDoc.docsnap.data.model.DocumentSourceType
import com.apreesoarlDoc.docsnap.data.pdf.CompressionPreset
import com.apreesoarlDoc.docsnap.data.pdf.PdfCompressEngine
import com.apreesoarlDoc.docsnap.data.pdf.PdfOperationResult
import com.apreesoarlDoc.docsnap.data.repository.DocumentRepository
import com.apreesoarlDoc.docsnap.ui.util.formatFileSize
import kotlinx.coroutines.launch
import java.io.File

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CompressScreen(
    initialDocId: String?,
    documentRepository: DocumentRepository,
    compressEngine: PdfCompressEngine,
    isPro: Boolean,
    hasBonusCredits: Boolean,
    checkCanExport: suspend () -> Boolean,
    consumeExportCredit: suspend () -> Unit,
    onRequestUnlockGate: (String) -> Unit,
    onCompressed: (documentId: String) -> Unit,
    onBack: () -> Unit
) {
    val scope = rememberCoroutineScope()
    val docs by documentRepository.documents.collectAsState()
    var selectedDoc by remember(initialDocId, docs) {
        mutableStateOf(
            docs.firstOrNull { it.id == initialDocId } ?: docs.firstOrNull()
        )
    }
    var selectedPreset by remember { mutableStateOf(CompressionPreset.LOW) }
    var isCompressing by remember { mutableStateOf(false) }
    var statusMessage by remember { mutableStateOf<String?>(null) }

    val importPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri != null) {
            scope.launch {
                val imported = documentRepository.importFromUri(uri, sourceType = DocumentSourceType.IMPORTED)
                if (imported != null) {
                    selectedDoc = imported
                    statusMessage = null
                }
            }
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Compress PDF Size") },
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
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            selectedDoc?.let { doc ->
                Card(
                    shape = RoundedCornerShape(14.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(14.dp)) {
                        Text(doc.title, style = MaterialTheme.typography.titleMedium)
                        Text(
                            "Current size: ${formatFileSize(doc.sizeBytes)} • ${doc.pageCount} pages",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            } ?: Text(
                "Import or scan a PDF first to compress it.",
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            Text("Compression Level", style = MaterialTheme.typography.titleMedium)

            CompressionPreset.entries.forEach { preset ->
                val isSelected = preset == selectedPreset
                val needsGate = preset.requiresUnlock && !isPro && !hasBonusCredits
                Card(
                    onClick = { selectedPreset = preset },
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(
                        width = if (isSelected) 2.dp else 1.dp,
                        color = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline
                    ),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(preset.label, style = MaterialTheme.typography.titleMedium)
                            Text(
                                preset.description,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        if (needsGate) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Icon(
                                    Icons.Rounded.Lock,
                                    contentDescription = "Rewarded Ad or Pro",
                                    tint = MaterialTheme.colorScheme.primary
                                )
                                Text(
                                    "Ad / Pro",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                        }
                    }
                }
            }

            statusMessage?.let { msg ->
                Text(msg, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium)
            }

            Spacer(Modifier.weight(1f))

            Button(
                onClick = {
                    val doc = selectedDoc ?: return@Button
                    scope.launch {
                        if (selectedPreset.requiresUnlock && !isPro && !hasBonusCredits) {
                            onRequestUnlockGate("Watch a 15-sec ad to unlock High-Ratio PDF Compression (+5 credits) or upgrade to Pro.")
                            return@launch
                        }
                        if (!checkCanExport()) {
                            onRequestUnlockGate("Daily free limit reached.")
                            return@launch
                        }

                        isCompressing = true
                        statusMessage = null
                        val outFile = documentRepository.newWorkingPdfFile("compressed")
                        when (val result = compressEngine.compress(File(doc.filePath), outFile, selectedPreset)) {
                            is PdfOperationResult.Success -> {
                                val saved = documentRepository.registerFile(
                                    file = result.outputFile,
                                    title = "${doc.title}_compressed",
                                    pageCount = result.pageCount,
                                    sourceType = DocumentSourceType.COMPRESSED
                                )
                                consumeExportCredit()
                                isCompressing = false
                                onCompressed(saved.id)
                            }
                            is PdfOperationResult.Failure -> {
                                isCompressing = false
                                statusMessage = result.message
                            }
                        }
                    }
                },
                enabled = selectedDoc != null && !isCompressing,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp)
            ) {
                if (isCompressing) {
                    CircularProgressIndicator(
                        color = MaterialTheme.colorScheme.onPrimary,
                        strokeWidth = 2.dp
                    )
                } else {
                    Icon(Icons.Rounded.Compress, contentDescription = null)
                    Text("  Compress PDF")
                }
            }
        }
    }
}
