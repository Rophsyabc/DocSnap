package com.apreesoarlDoc.docsnap.ui.scanner

import android.net.Uri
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
import androidx.compose.material.icons.rounded.Badge
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.PictureAsPdf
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.apreesoarlDoc.docsnap.data.model.DocumentSourceType
import com.apreesoarlDoc.docsnap.data.pdf.IdCardLayoutEngine
import com.apreesoarlDoc.docsnap.data.pdf.PdfOperationResult
import com.apreesoarlDoc.docsnap.data.repository.DocumentRepository
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun IdCardScanScreen(
    idCardEngine: IdCardLayoutEngine,
    documentRepository: DocumentRepository,
    checkCanExport: suspend () -> Boolean,
    consumeExportCredit: suspend () -> Unit,
    onRequestUnlockGate: (String) -> Unit,
    onPdfCreated: (documentId: String) -> Unit,
    onBack: () -> Unit
) {
    val scope = rememberCoroutineScope()
    var frontUri by remember { mutableStateOf<Uri?>(null) }
    var backUri by remember { mutableStateOf<Uri?>(null) }
    var isBuilding by remember { mutableStateOf(false) }
    var errorMessage by remember { mutableStateOf<String?>(null) }

    val scanFront = rememberDocScannerLauncher(
        pageLimit = 1,
        includePdf = false,
        onJpegPagesResult = { pages ->
            frontUri = pages.firstOrNull()
            errorMessage = null
        },
        onError = { errorMessage = it }
    )

    val scanBack = rememberDocScannerLauncher(
        pageLimit = 1,
        includePdf = false,
        onJpegPagesResult = { pages ->
            backUri = pages.firstOrNull()
            errorMessage = null
        },
        onError = { errorMessage = it }
    )

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("ID Card / Passport A4") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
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
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Card(
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer)
            ) {
                Row(
                    modifier = Modifier.padding(16.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Icons.Rounded.Badge, contentDescription = null)
                    Column {
                        Text(
                            "2-Sided Single A4 Page",
                            style = MaterialTheme.typography.titleMedium
                        )
                        Text(
                            "Scan front & back of any National ID, Voter's Card, or Driver's License onto one printable A4 PDF.",
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                }
            }

            SideStepCard(
                stepNumber = "Step 1",
                title = "Scan Front Side",
                isDone = frontUri != null,
                onScanClick = scanFront
            )

            SideStepCard(
                stepNumber = "Step 2",
                title = "Scan Back Side",
                isDone = backUri != null,
                onScanClick = scanBack
            )

            errorMessage?.let { msg ->
                Text(
                    text = msg,
                    color = MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.bodyMedium
                )
            }

            Spacer(Modifier.weight(1f))

            Button(
                onClick = {
                    val front = frontUri ?: return@Button
                    val back = backUri ?: return@Button
                    scope.launch {
                        if (!checkCanExport()) {
                            onRequestUnlockGate("You've used today's 3 free exports.")
                            return@launch
                        }
                        isBuilding = true
                        errorMessage = null
                        val outFile = documentRepository.newWorkingPdfFile("id_card")
                        when (val result = idCardEngine.createTwoSidedA4Pdf(front, back, outFile)) {
                            is PdfOperationResult.Success -> {
                                val doc = documentRepository.registerFile(
                                    file = result.outputFile,
                                    title = "ID_Card_A4_${System.currentTimeMillis() / 1000}",
                                    pageCount = result.pageCount,
                                    sourceType = DocumentSourceType.ID_CARD
                                )
                                consumeExportCredit()
                                isBuilding = false
                                onPdfCreated(doc.id)
                            }
                            is PdfOperationResult.Failure -> {
                                isBuilding = false
                                errorMessage = result.message
                            }
                        }
                    }
                },
                enabled = frontUri != null && backUri != null && !isBuilding,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(54.dp)
            ) {
                if (isBuilding) {
                    CircularProgressIndicator(
                        color = MaterialTheme.colorScheme.onPrimary,
                        strokeWidth = 2.dp
                    )
                } else {
                    Icon(Icons.Rounded.PictureAsPdf, contentDescription = null)
                    Spacer(Modifier.padding(4.dp))
                    Text("Generate Printable A4 PDF")
                }
            }
        }
    }
}

@Composable
private fun SideStepCard(
    stepNumber: String,
    title: String,
    isDone: Boolean,
    onScanClick: () -> Unit
) {
    Card(
        shape = RoundedCornerShape(14.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column {
                Text(stepNumber, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                Text(title, style = MaterialTheme.typography.titleMedium)
                Text(
                    if (isDone) "Captured & auto-cropped" else "Tap to capture",
                    style = MaterialTheme.typography.bodySmall,
                    color = if (isDone) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            if (isDone) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        Icons.Rounded.CheckCircle,
                        contentDescription = "Captured",
                        tint = MaterialTheme.colorScheme.tertiary
                    )
                    OutlinedButton(onClick = onScanClick) {
                        Text("Retake")
                    }
                }
            } else {
                Button(onClick = onScanClick) {
                    Text("Scan")
                }
            }
        }
    }
}
