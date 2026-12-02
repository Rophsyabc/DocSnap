package com.apreesoarlDoc.docsnap.ui.tools

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DocumentScanner
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.apreesoarlDoc.docsnap.data.model.DocumentSourceType
import com.apreesoarlDoc.docsnap.data.pdf.PdfOcrEngine
import com.apreesoarlDoc.docsnap.data.pdf.PdfOcrResult
import com.apreesoarlDoc.docsnap.data.repository.DocumentRepository
import com.apreesoarlDoc.docsnap.ui.util.formatFileSize
import kotlinx.coroutines.launch
import java.io.File

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun OcrTextScreen(
    initialDocId: String?,
    documentRepository: DocumentRepository,
    ocrEngine: PdfOcrEngine,
    isPro: Boolean,
    hasBonusCredits: Boolean,
    onRequestUnlockGate: (String) -> Unit,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }
    val docs by documentRepository.documents.collectAsState()
    var activeDocId by remember(initialDocId) { mutableStateOf(initialDocId) }
    val doc = remember(activeDocId, docs) { docs.firstOrNull { it.id == activeDocId } }

    var extractedText by remember { mutableStateOf("") }
    var isScanning by remember { mutableStateOf(false) }
    var hasRun by remember { mutableStateOf(false) }
    var errorMessage by remember { mutableStateOf<String?>(null) }

    val importPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri != null) {
            scope.launch {
                val imported = documentRepository.importFromUri(uri, sourceType = DocumentSourceType.IMPORTED)
                if (imported != null) {
                    activeDocId = imported.id
                    extractedText = ""
                    hasRun = false
                }
            }
        }
    }

    LaunchedEffect(doc?.id) {
        extractedText = ""
        hasRun = false
        errorMessage = null
    }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                title = { Text("Offline OCR Text") },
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
                    "Extract copyable text offline from any scanned PDF.",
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
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(doc.title, maxLines = 1, style = MaterialTheme.typography.titleMedium)
                    Text(
                        "${doc.pageCount} pages • On-device ML Kit OCR",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Button(
                    enabled = !isScanning,
                    onClick = {
                        if (!isPro && !hasBonusCredits) {
                            onRequestUnlockGate("Watch a 15-sec ad to unlock Offline OCR (+5 credits) or upgrade to Pro.")
                            return@Button
                        }
                        scope.launch {
                            isScanning = true
                            errorMessage = null
                            when (val res = ocrEngine.extractText(File(doc.filePath))) {
                                is PdfOcrResult.Success -> {
                                    extractedText = res.fullText
                                    hasRun = true
                                    isScanning = false
                                    if (res.fullText.isBlank()) {
                                        snackbarHostState.showSnackbar("No readable text detected on these pages.")
                                    }
                                }
                                is PdfOcrResult.Failure -> {
                                    isScanning = false
                                    errorMessage = res.message
                                }
                            }
                        }
                    }
                ) {
                    if (isScanning) {
                        CircularProgressIndicator(color = MaterialTheme.colorScheme.onPrimary, strokeWidth = 2.dp)
                    } else {
                        Icon(Icons.Rounded.DocumentScanner, contentDescription = null)
                        Text(if (hasRun) " Re-scan" else " Extract Text")
                    }
                }
            }

            errorMessage?.let { msg ->
                Text(msg, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
            }

            OutlinedTextField(
                value = extractedText,
                onValueChange = { extractedText = it },
                placeholder = { Text("Tap Extract Text to recognize text offline across all pages...") },
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedButton(
                    enabled = extractedText.isNotBlank(),
                    onClick = {
                        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                        cm.setPrimaryClip(ClipData.newPlainText("DocSnap OCR", extractedText))
                        scope.launch { snackbarHostState.showSnackbar("Copied text to clipboard") }
                    },
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(Icons.Rounded.ContentCopy, contentDescription = null)
                    Text(" Copy")
                }

                OutlinedButton(
                    enabled = extractedText.isNotBlank(),
                    onClick = {
                        val share = Intent(Intent.ACTION_SEND).apply {
                            type = "text/plain"
                            putExtra(Intent.EXTRA_SUBJECT, "${doc.title} (OCR)")
                            putExtra(Intent.EXTRA_TEXT, extractedText)
                        }
                        context.startActivity(Intent.createChooser(share, "Share Extracted Text"))
                    },
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(Icons.Rounded.Share, contentDescription = null)
                    Text(" Share")
                }

                Button(
                    enabled = extractedText.isNotBlank(),
                    onClick = {
                        scope.launch {
                            val res = documentRepository.saveTextToDownloads("${doc.title}_ocr", extractedText)
                            snackbarHostState.showSnackbar(
                                res.fold(
                                    onSuccess = { path -> "Saved to $path" },
                                    onFailure = { err -> err.localizedMessage ?: "Failed to save .txt" }
                                )
                            )
                        }
                    },
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(Icons.Rounded.Download, contentDescription = null)
                    Text(" .TXT")
                }
            }
        }
    }
}
