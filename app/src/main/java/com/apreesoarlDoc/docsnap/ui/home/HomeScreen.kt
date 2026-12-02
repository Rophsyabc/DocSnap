package com.apreesoarlDoc.docsnap.ui.home

import android.content.Intent
import android.graphics.BitmapFactory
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.MergeType
import androidx.compose.material.icons.rounded.Badge
import androidx.compose.material.icons.rounded.Compress
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.DocumentScanner
import androidx.compose.material.icons.rounded.Draw
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.PictureAsPdf
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.TextSnippet
import androidx.compose.material.icons.rounded.ViewCarousel
import androidx.compose.material.icons.rounded.WorkspacePremium
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.apreesoarlDoc.docsnap.data.model.DocSnapDocument
import com.apreesoarlDoc.docsnap.data.model.DocumentSourceType
import com.apreesoarlDoc.docsnap.data.repository.DocumentRepository
import com.apreesoarlDoc.docsnap.data.scanner.ScannerModuleState
import com.apreesoarlDoc.docsnap.monetization.QuotaState
import com.apreesoarlDoc.docsnap.ui.scanner.rememberDocScannerLauncher
import com.apreesoarlDoc.docsnap.ui.util.formatFileSize
import com.apreesoarlDoc.docsnap.ui.util.formatTimestamp
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(
    documentRepository: DocumentRepository,
    quotaState: QuotaState,
    isPro: Boolean,
    scannerModuleState: ScannerModuleState,
    checkCanExport: suspend () -> Boolean,
    consumeExportCredit: suspend () -> Unit,
    onRequestUnlockGate: (String) -> Unit,
    onOpenProPaywall: () -> Unit,
    onOpenDocument: (String) -> Unit,
    onOpenIdCardMode: () -> Unit,
    onOpenMergeMode: () -> Unit,
    onOpenCompressMode: (String?) -> Unit,
    onOpenSignMode: (String?) -> Unit,
    onOpenOrganizeMode: (String?) -> Unit,
    onOpenOcrMode: (String?) -> Unit,
    onOpenProtectMode: (String?) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }
    val documents by documentRepository.documents.collectAsState()
    var renameTarget by remember { mutableStateOf<DocSnapDocument?>(null) }

    val launchScanner = rememberDocScannerLauncher(
        pageLimit = 30,
        includePdf = true,
        onPdfResult = { pdfUri, pageCount, _ ->
            scope.launch {
                val imported = documentRepository.importFromUri(
                    uri = pdfUri,
                    suggestedTitle = "DocSnap_${System.currentTimeMillis() / 1000}",
                    sourceType = DocumentSourceType.SCAN,
                    knownPageCount = pageCount
                )
                if (imported != null) {
                    consumeExportCredit()
                    onOpenDocument(imported.id)
                } else {
                    snackbarHostState.showSnackbar("Failed to save scanned PDF.")
                }
            }
        },
        onError = { err ->
            scope.launch { snackbarHostState.showSnackbar(err) }
        }
    )

    val importPdfPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri != null) {
            scope.launch {
                val doc = documentRepository.importFromUri(uri, sourceType = DocumentSourceType.IMPORTED)
                if (doc != null) {
                    onOpenDocument(doc.id)
                } else {
                    snackbarHostState.showSnackbar("Could not import PDF.")
                }
            }
        }
    }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text("DocSnap", fontWeight = FontWeight.Bold)
                        Text(
                            "No Account • No Watermark • 100% Offline",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                },
                actions = {
                    AssistChip(
                        onClick = onOpenProPaywall,
                        leadingIcon = {
                            Icon(
                                Icons.Rounded.WorkspacePremium,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                        },
                        label = {
                            Text(if (isPro) "PRO" else "${quotaState.totalRemaining} left")
                        },
                        modifier = Modifier.padding(end = 10.dp)
                    )
                }
            )
        },
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = {
                    scope.launch {
                        if (checkCanExport()) {
                            launchScanner()
                        } else {
                            onRequestUnlockGate("You've used today's 3 free PDF exports.")
                        }
                    }
                },
                icon = { Icon(Icons.Rounded.DocumentScanner, contentDescription = null) },
                text = { Text("Scan PDF") }
            )
        }
    ) { padding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            if (scannerModuleState is ScannerModuleState.Unavailable) {
                item {
                    Card(
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.secondaryContainer
                        ),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Text(
                            text = "Offline Scanner Setup: ${scannerModuleState.reason}",
                            style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier.padding(12.dp)
                        )
                    }
                }
            }

            item {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        QuickActionTile(
                            title = "Smart Scan",
                            subtitle = "Camera & Gallery",
                            icon = Icons.Rounded.DocumentScanner,
                            containerColor = MaterialTheme.colorScheme.primaryContainer,
                            modifier = Modifier.weight(1f),
                            onClick = {
                                scope.launch {
                                    if (checkCanExport()) {
                                        launchScanner()
                                    } else {
                                        onRequestUnlockGate("Daily free limit reached.")
                                    }
                                }
                            }
                        )
                        QuickActionTile(
                            title = "ID Card A4",
                            subtitle = "Front + Back",
                            icon = Icons.Rounded.Badge,
                            containerColor = Color(0xFFDCFCE7),
                            modifier = Modifier.weight(1f),
                            onClick = onOpenIdCardMode
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        QuickActionTile(
                            title = "Merge PDFs",
                            subtitle = "Lossless combine",
                            icon = Icons.AutoMirrored.Rounded.MergeType,
                            containerColor = Color(0xFFFEF3C7),
                            modifier = Modifier.weight(1f),
                            onClick = onOpenMergeMode
                        )
                        QuickActionTile(
                            title = "Compress PDF",
                            subtitle = "Shrink for portals",
                            icon = Icons.Rounded.Compress,
                            containerColor = Color(0xFFF3E8FF),
                            modifier = Modifier.weight(1f),
                            onClick = { onOpenCompressMode(documents.firstOrNull()?.id) }
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        QuickActionTile(
                            title = "Fill & Sign",
                            subtitle = "Sign, text, date, ✓",
                            icon = Icons.Rounded.Draw,
                            containerColor = Color(0xFFFFE4E6),
                            modifier = Modifier.weight(1f),
                            onClick = { onOpenSignMode(null) }
                        )
                        QuickActionTile(
                            title = "Edit Pages",
                            subtitle = "Rotate, reorder, split",
                            icon = Icons.Rounded.ViewCarousel,
                            containerColor = Color(0xFFE0E7FF),
                            modifier = Modifier.weight(1f),
                            onClick = { onOpenOrganizeMode(documents.firstOrNull()?.id) }
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        QuickActionTile(
                            title = "Offline OCR",
                            subtitle = "Extract & copy text",
                            icon = Icons.Rounded.TextSnippet,
                            containerColor = Color(0xFFCCFBF1),
                            modifier = Modifier.weight(1f),
                            onClick = { onOpenOcrMode(documents.firstOrNull()?.id) }
                        )
                        QuickActionTile(
                            title = "Lock PDF",
                            subtitle = "Password protect",
                            icon = Icons.Rounded.Lock,
                            containerColor = Color(0xFFF1F5F9),
                            modifier = Modifier.weight(1f),
                            onClick = { onOpenProtectMode(documents.firstOrNull()?.id) }
                        )
                    }
                }
            }

            item {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 6.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Recent PDFs (${documents.size})",
                        style = MaterialTheme.typography.titleMedium
                    )
                    TextButton(onClick = { importPdfPicker.launch(arrayOf("application/pdf")) }) {
                        Icon(Icons.Rounded.FolderOpen, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Import PDF")
                    }
                }
            }

            if (documents.isEmpty()) {
                item {
                    Card(
                        shape = RoundedCornerShape(16.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(28.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                Icons.Rounded.PictureAsPdf,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(40.dp)
                            )
                            Text("No PDFs Yet", style = MaterialTheme.typography.titleMedium)
                            Text(
                                "Tap Scan PDF to capture receipts, contracts, or IDs offline—zero watermarks.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            } else {
                items(documents, key = { it.id }) { doc ->
                    DocumentRowCard(
                        doc = doc,
                        onOpen = { onOpenDocument(doc.id) },
                        onSign = { onOpenSignMode(doc.id) },
                        onOrganize = { onOpenOrganizeMode(doc.id) },
                        onOcr = { onOpenOcrMode(doc.id) },
                        onCompress = { onOpenCompressMode(doc.id) },
                        onProtect = { onOpenProtectMode(doc.id) },
                        onShare = {
                            context.startActivity(
                                Intent.createChooser(
                                    documentRepository.createShareIntent(doc),
                                    "Share PDF"
                                )
                            )
                        },
                        onRename = { renameTarget = doc },
                        onDelete = {
                            scope.launch { documentRepository.deleteDocument(doc.id) }
                        }
                    )
                }
            }

            item { Spacer(Modifier.height(72.dp)) }
        }
    }

    renameTarget?.let { target ->
        var text by remember(target) { mutableStateOf(target.title) }
        AlertDialog(
            onDismissRequest = { renameTarget = null },
            title = { Text("Rename PDF") },
            text = {
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it },
                    singleLine = true
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    scope.launch {
                        documentRepository.renameDocument(target.id, text)
                        renameTarget = null
                    }
                }) { Text("Save") }
            },
            dismissButton = {
                TextButton(onClick = { renameTarget = null }) { Text("Cancel") }
            }
        )
    }
}

@Composable
private fun QuickActionTile(
    title: String,
    subtitle: String,
    icon: ImageVector,
    containerColor: Color,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Card(
        onClick = onClick,
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = containerColor),
        modifier = modifier
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Icon(icon, contentDescription = null, tint = Color(0xFF0F172A))
            Text(title, style = MaterialTheme.typography.titleMedium, color = Color(0xFF0F172A))
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = Color(0xFF334155))
        }
    }
}

@Composable
private fun DocumentRowCard(
    doc: DocSnapDocument,
    onOpen: () -> Unit,
    onSign: () -> Unit,
    onOrganize: () -> Unit,
    onOcr: () -> Unit,
    onCompress: () -> Unit,
    onProtect: () -> Unit,
    onShare: () -> Unit,
    onRename: () -> Unit,
    onDelete: () -> Unit
) {
    var menuExpanded by remember { mutableStateOf(false) }
    val thumbBitmap = remember(doc.thumbnailPath) {
        doc.thumbnailPath?.let { path ->
            runCatching { BitmapFactory.decodeFile(path) }.getOrNull()
        }
    }

    Card(
        onClick = onOpen,
        shape = RoundedCornerShape(14.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(width = 48.dp, height = 64.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(MaterialTheme.colorScheme.surfaceVariant),
                contentAlignment = Alignment.Center
            ) {
                if (thumbBitmap != null) {
                    Image(
                        bitmap = thumbBitmap.asImageBitmap(),
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                } else {
                    Icon(
                        Icons.Rounded.PictureAsPdf,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary
                    )
                }
            }

            Spacer(Modifier.width(12.dp))

            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(doc.title, maxLines = 1, style = MaterialTheme.typography.titleMedium)
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Surface(
                        color = MaterialTheme.colorScheme.primaryContainer,
                        shape = RoundedCornerShape(6.dp)
                    ) {
                        Text(
                            doc.sourceType.badgeLabel,
                            style = MaterialTheme.typography.labelSmall,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                        )
                    }
                    Text(
                        "${doc.pageCount}p • ${formatFileSize(doc.sizeBytes)}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Text(
                    formatTimestamp(doc.createdAtMillis),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            Box {
                IconButton(onClick = { menuExpanded = true }) {
                    Icon(Icons.Rounded.MoreVert, contentDescription = "Document options")
                }
                DropdownMenu(
                    expanded = menuExpanded,
                    onDismissRequest = { menuExpanded = false }
                ) {
                    DropdownMenuItem(
                        text = { Text("Fill & Sign") },
                        leadingIcon = { Icon(Icons.Rounded.Draw, null) },
                        onClick = { menuExpanded = false; onSign() }
                    )
                    DropdownMenuItem(
                        text = { Text("Edit Pages") },
                        leadingIcon = { Icon(Icons.Rounded.ViewCarousel, null) },
                        onClick = { menuExpanded = false; onOrganize() }
                    )
                    DropdownMenuItem(
                        text = { Text("Extract Text (OCR)") },
                        leadingIcon = { Icon(Icons.Rounded.TextSnippet, null) },
                        onClick = { menuExpanded = false; onOcr() }
                    )
                    DropdownMenuItem(
                        text = { Text("Compress") },
                        leadingIcon = { Icon(Icons.Rounded.Compress, null) },
                        onClick = { menuExpanded = false; onCompress() }
                    )
                    DropdownMenuItem(
                        text = { Text("Lock with Password") },
                        leadingIcon = { Icon(Icons.Rounded.Lock, null) },
                        onClick = { menuExpanded = false; onProtect() }
                    )
                    DropdownMenuItem(
                        text = { Text("Share") },
                        leadingIcon = { Icon(Icons.Rounded.Share, null) },
                        onClick = { menuExpanded = false; onShare() }
                    )
                    DropdownMenuItem(
                        text = { Text("Rename") },
                        onClick = { menuExpanded = false; onRename() }
                    )
                    DropdownMenuItem(
                        text = { Text("Delete", color = MaterialTheme.colorScheme.error) },
                        leadingIcon = {
                            Icon(Icons.Rounded.Delete, null, tint = MaterialTheme.colorScheme.error)
                        },
                        onClick = { menuExpanded = false; onDelete() }
                    )
                }
            }
        }
    }
}
